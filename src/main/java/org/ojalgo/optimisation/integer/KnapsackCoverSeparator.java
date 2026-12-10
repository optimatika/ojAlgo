/*
 * Copyright 1997-2026 Optimatika
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package org.ojalgo.optimisation.integer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.optimisation.integer.IntegerStrategy.CutType;
import org.ojalgo.optimisation.integer.NodeSolver.CutRound;
import org.ojalgo.structure.Structure1D.IntIndex;

/**
 * Generates lifted knapsack cover cuts for constraints involving binary variables.
 * <p>
 * For a constraint {@code sum(a_j * x_j) <= b} with binary variables, a cover C is a subset where
 * {@code sum_{C}(a_j) > b}. The basic cover inequality {@code sum_{C}(x_j) <= |C| - 1} is strengthened via a
 * superadditive lifting function that assigns non-zero coefficients to non-cover variables and potentially
 * larger coefficients to cover variables with large original coefficients.
 * <p>
 * The lifting function is sequence-independent (superadditive), so all variables are lifted in a single pass
 * without solving knapsack subproblems, and the cover does not need to be minimal.
 * <p>
 * The rows are read from cached arrays (see {@link Row}), the variables are classified once per call, and the
 * knapsack right-hand side is computed in exact long arithmetic when the numbers are integers – the same
 * values as the exact (BigDecimal) computation, which is the fallback.
 */
final class KnapsackCoverSeparator extends NodeSolver.Separator {

    /**
     * The non-zero linear part of a constraint as arrays, in the iteration order of the expression's
     * coefficient map. The node models share that map with the integer model (shallow copies), and it does
     * not change during a solve, so a row is built once and reused at every node – as long as the expression
     * has the same map (entry set) it was built from.
     */
    private static final class Row {

        /**
         * The coefficients as long, if all are integers of at most {@link #MAX_DIGITS} digits, otherwise null
         */
        final long[] integers;
        final int[] indices;
        /**
         * The absolute values of the coefficients, as double
         */
        final double[] magnitudes;
        /**
         * The entry set of the coefficient map this was built from
         */
        final Set<Entry<IntIndex, BigDecimal>> source;
        final BigDecimal[] values;

        Row(final long[] integers, final int[] indices, final double[] magnitudes, final Set<Entry<IntIndex, BigDecimal>> source, final BigDecimal[] values) {
            super();
            this.integers = integers;
            this.indices = indices;
            this.magnitudes = magnitudes;
            this.source = source;
            this.values = values;
        }

    }

    private static final byte BINARY = 1;
    private static final byte BOUND_MISSING = 0;
    private static final byte BOUND_ONE = 2;
    private static final byte BOUND_OTHER = 3;
    private static final byte BOUND_ZERO = 1;
    /**
     * Feasibility tolerance used when classifying coefficients against the lifting function's breakpoints,
     * and (scaled) as the minimum excess a cover must have over the right-hand side. A cover that exceeds the
     * capacity by less than this is treated as not being a cover at all, so that sub-tolerance noise in the
     * right-hand side (of cut rows, or an objective cutoff) is never amplified into a unit-sized error.
     */
    private static final double FEASTOL = 1e-6;
    /**
     * Integers with at most this many digits are exactly representable as double.
     */
    private static final int MAX_DIGITS = 15;
    /**
     * 2^53: the long arithmetic result is used only if within this, where every long is exactly representable
     * as double.
     */
    private static final long MAX_EXACT = 1L << 53;
    private static final byte NOT_BINARY = 2;
    private static final long NOT_INTEGER = Long.MIN_VALUE;
    /**
     * The capacity of the row cache, see {@link #myRowsCapacity}: this many rows per model expression, but at
     * least {@link #ROWS_MIN}.
     */
    private static final int ROWS_FACTOR = 4;
    private static final int ROWS_MIN = 1024;
    /**
     * Sorting by insertion, instead of {@link Arrays#sort(Object[], java.util.Comparator)}, up to this length
     */
    private static final int SHORT = 64;

    private static byte kind(final BigDecimal bound) {
        if (bound == null) {
            return BOUND_MISSING;
        }
        if (bound.signum() == 0) {
            return BOUND_ZERO;
        }
        if (bound.compareTo(BigDecimal.ONE) == 0) {
            return BOUND_ONE;
        }
        return BOUND_OTHER;
    }

    /**
     * Stable sort of the first length positions of order by decreasing key: the same order as
     * {@link Arrays#sort(Object[], java.util.Comparator)} with a comparator on the keys gives, without boxing
     * for short arrays.
     */
    private static void sortDecreasing(final int[] order, final int length, final double[] keys) {
        if (length <= SHORT) {
            for (int i = 1; i < length; i++) {
                int current = order[i];
                double key = keys[current];
                int j = i - 1;
                while (j >= 0 && Double.compare(keys[order[j]], key) < 0) {
                    order[j + 1] = order[j];
                    j--;
                }
                order[j + 1] = current;
            }
        } else {
            Integer[] boxed = new Integer[length];
            for (int i = 0; i < length; i++) {
                boxed[i] = Integer.valueOf(order[i]);
            }
            Arrays.sort(boxed, (a, b) -> Double.compare(keys[b], keys[a]));
            for (int i = 0; i < length; i++) {
                order[i] = boxed[i].intValue();
            }
        }
    }

    /**
     * The value as long if it is an integer of at most {@link #MAX_DIGITS} digits, otherwise
     * {@link #NOT_INTEGER}.
     */
    private static long toLong(final BigDecimal value) {
        if (value.signum() == 0) {
            return 0L;
        }
        BigDecimal integer = value.scale() > 0 ? value.stripTrailingZeros() : value;
        if (integer.scale() > 0 || integer.precision() - integer.scale() > MAX_DIGITS) {
            return NOT_INTEGER;
        }
        return integer.longValue();
    }

    private int[] myBinaries = new int[0];
    private double[] myCoefficients = new double[0];
    private boolean[] myComplemented = new boolean[0];
    /**
     * Per model variable, for the variables that are not binary (at this node): the kind of its lower and
     * upper bounds, and their values as long ({@link #NOT_INTEGER} if not integers).
     */
    private byte[] myLowerKinds = new byte[0];
    private long[] myLowerLongs = new long[0];
    private final Map<String, Row> myRows = new HashMap<>();
    /**
     * The cache is cleared when it grows beyond this, so that the cuts of nodes long gone are not kept.
     */
    private int myRowsCapacity = 0;
    /**
     * The solve the cached rows are from
     */
    private CutStatistics myRowsFor = null;
    /**
     * Per model variable, whether it is {@link #BINARY} at this node, {@link #NOT_BINARY} or not yet known
     * (0) this call.
     */
    private byte[] myStates = new byte[0];
    private byte[] myUpperKinds = new byte[0];
    private long[] myUpperLongs = new long[0];

    KnapsackCoverSeparator() {
        super();
    }

    /**
     * The right-hand side of the knapsack, exactly: the limit (negated for a lower limit), plus the
     * coefficients of the complemented binaries (those with negative coefficients), less the smallest
     * contribution of the other variables within their bounds.
     */
    private BigDecimal decimalRHS(final ExpressionsBasedModel model, final Row row, final BigDecimal limit, final boolean negate) {

        BigDecimal retVal = negate ? limit.negate() : limit;

        for (int k = 0; k < row.indices.length; k++) {
            int index = row.indices[k];
            BigDecimal value = row.values[k];
            boolean positive = value.signum() > 0 != negate;

            if (myStates[index] == BINARY) {
                if (!positive) {
                    retVal = negate ? retVal.add(value) : retVal.subtract(value);
                }
            } else {
                byte kind = positive ? myLowerKinds[index] : myUpperKinds[index];
                if (kind != BOUND_ZERO) {
                    BigDecimal contribution = value;
                    if (kind != BOUND_ONE) {
                        Variable variable = model.getVariable(index);
                        contribution = value.multiply(positive ? variable.getLowerLimit() : variable.getUpperLimit());
                    }
                    retVal = negate ? retVal.add(contribution) : retVal.subtract(contribution);
                }
            }
        }

        return retVal;
    }

    /**
     * The row of the expression, from the cache if built from the expression's current coefficient map.
     */
    private Row getRow(final Expression constraint) {

        Set<Entry<IntIndex, BigDecimal>> entries = constraint.getLinearEntrySet();

        Row retVal = myRows.get(constraint.getName());

        if (retVal == null || retVal.source != entries) {

            int size = entries.size();
            int[] indices = new int[size];
            BigDecimal[] values = new BigDecimal[size];
            double[] magnitudes = new double[size];
            long[] integers = new long[size];
            boolean integral = true;

            int k = 0;
            for (Entry<IntIndex, BigDecimal> entry : entries) {
                BigDecimal value = entry.getValue();
                if (value.signum() != 0) {
                    indices[k] = entry.getKey().index;
                    values[k] = value;
                    magnitudes[k] = Math.abs(value.doubleValue());
                    if (integral) {
                        long integer = KnapsackCoverSeparator.toLong(value);
                        if (integer == NOT_INTEGER) {
                            integral = false;
                        } else {
                            integers[k] = integer;
                        }
                    }
                    k++;
                }
            }

            if (k < size) {
                indices = Arrays.copyOf(indices, k);
                values = Arrays.copyOf(values, k);
                magnitudes = Arrays.copyOf(magnitudes, k);
                integers = Arrays.copyOf(integers, k);
            }

            retVal = new Row(integral ? integers : null, indices, magnitudes, entries, values);

            if (myRows.size() >= myRowsCapacity) {
                myRows.clear();
            }
            myRows.put(constraint.getName(), retVal);
        }

        return retVal;
    }

    /**
     * The same as {@link #decimalRHS(ExpressionsBasedModel, Row, BigDecimal, boolean)}, in long arithmetic,
     * or {@link #NOT_INTEGER} if the limit or a bound that is needed is not an integer, on overflow, or if
     * the result is beyond {@link #MAX_EXACT}. Requires {@link Row#integers}.
     */
    private long integerRHS(final Row row, final BigDecimal limit, final boolean negate) {

        long retVal = KnapsackCoverSeparator.toLong(limit);
        if (retVal == NOT_INTEGER) {
            return NOT_INTEGER;
        }

        try {

            if (negate) {
                retVal = Math.negateExact(retVal);
            }

            for (int k = 0; k < row.indices.length; k++) {
                int index = row.indices[k];
                long coefficient = negate ? -row.integers[k] : row.integers[k];

                if (myStates[index] == BINARY) {
                    if (coefficient < 0L) {
                        retVal = Math.subtractExact(retVal, coefficient);
                    }
                } else {
                    byte kind = coefficient > 0L ? myLowerKinds[index] : myUpperKinds[index];
                    if (kind == BOUND_ONE) {
                        retVal = Math.subtractExact(retVal, coefficient);
                    } else if (kind == BOUND_OTHER) {
                        long bound = coefficient > 0L ? myLowerLongs[index] : myUpperLongs[index];
                        if (bound == NOT_INTEGER) {
                            return NOT_INTEGER;
                        }
                        retVal = Math.subtractExact(retVal, Math.multiplyExact(coefficient, bound));
                    }
                }
            }

        } catch (ArithmeticException overflow) {
            return NOT_INTEGER;
        }

        return Math.abs(retVal) <= MAX_EXACT ? retVal : NOT_INTEGER;
    }

    /**
     * Start a call: forget the variable states of the previous one, and the cached rows if from another
     * solve.
     */
    private void prepare(final CutRound round) {

        ExpressionsBasedModel model = round.model;

        if (myRowsFor != round.statistics) {
            myRows.clear();
            myRowsFor = round.statistics;
            myRowsCapacity = Math.max(ROWS_MIN, ROWS_FACTOR * model.countExpressions());
        }

        int nbVariables = model.countVariables();
        if (myStates.length < nbVariables) {
            myStates = new byte[nbVariables];
            myLowerKinds = new byte[nbVariables];
            myUpperKinds = new byte[nbVariables];
            myLowerLongs = new long[nbVariables];
            myUpperLongs = new long[nbVariables];
        } else {
            Arrays.fill(myStates, (byte) 0);
        }
    }

    /**
     * Whether the model variable is {@link #BINARY} at this node, or {@link #NOT_BINARY} (then also
     * classifying its bounds), determined once per call.
     */
    private byte state(final ExpressionsBasedModel model, final int index) {
        byte retVal = myStates[index];
        if (retVal == 0) {
            Variable variable = model.getVariable(index);
            if (variable.isBinary()) {
                retVal = BINARY;
            } else {
                retVal = NOT_BINARY;
                BigDecimal lower = variable.getLowerLimit();
                BigDecimal upper = variable.getUpperLimit();
                myLowerKinds[index] = KnapsackCoverSeparator.kind(lower);
                myUpperKinds[index] = KnapsackCoverSeparator.kind(upper);
                myLowerLongs[index] = lower != null ? KnapsackCoverSeparator.toLong(lower) : NOT_INTEGER;
                myUpperLongs[index] = upper != null ? KnapsackCoverSeparator.toLong(upper) : NOT_INTEGER;
            }
            myStates[index] = retVal;
        }
        return retVal;
    }

    private int trySeparate(final CutRound round, final Expression constraint, final Row row, final boolean useUpper) {

        BigDecimal limit = useUpper ? constraint.getUpperLimit() : constraint.getLowerLimit();
        if (limit == null) {
            return 0;
        }

        ExpressionsBasedModel model = round.model;
        Optimisation.Result solution = round.solution;

        boolean negate = !useUpper;

        int size = row.indices.length;

        if (myBinaries.length < size) {
            myBinaries = new int[size];
            myCoefficients = new double[size];
            myComplemented = new boolean[size];
        }

        int n = 0;
        for (int k = 0; k < size; k++) {
            int index = row.indices[k];
            boolean positive = row.values[k].signum() > 0 != negate;
            if (this.state(model, index) == BINARY) {
                myBinaries[n] = index;
                myCoefficients[n] = row.magnitudes[k];
                myComplemented[n] = !positive;
                n++;
            } else if ((positive ? myLowerKinds[index] : myUpperKinds[index]) == BOUND_MISSING) {
                return 0;
            }
        }

        if (n < 2) {
            return 0;
        }

        double rhsD;
        long integerRHS = row.integers != null ? this.integerRHS(row, limit, negate) : NOT_INTEGER;
        if (integerRHS != NOT_INTEGER) {
            if (integerRHS <= 0L) {
                return 0;
            }
            rhsD = integerRHS;
        } else {
            BigDecimal effectiveRHS = this.decimalRHS(model, row, limit, negate);
            if (effectiveRHS.signum() <= 0) {
                return 0;
            }
            rhsD = effectiveRHS.doubleValue();
        }

        double minLambda = Math.max(10.0 * FEASTOL, FEASTOL * rhsD);

        double totalSum = 0;
        for (int i = 0; i < n; i++) {
            totalSum += myCoefficients[i];
        }
        if (totalSum - rhsD <= minLambda) {
            return 0;
        }

        double[] lpVals = new double[n];
        for (int i = 0; i < n; i++) {
            double val = solution.doubleValue(myBinaries[i]);
            lpVals[i] = myComplemented[i] ? 1.0 - val : val;
        }

        double[] contributions = new double[n];
        int[] order = new int[n];
        for (int i = 0; i < n; i++) {
            contributions[i] = lpVals[i] * myCoefficients[i];
            order[i] = i;
        }
        KnapsackCoverSeparator.sortDecreasing(order, n, contributions);

        int coverSize = 0;
        double coverSumD = 0;
        for (int i = 0; i < n; i++) {
            coverSize++;
            coverSumD += myCoefficients[order[i]];
            if (coverSumD - rhsD > minLambda) {
                break;
            }
        }

        double lambda = coverSumD - rhsD;
        if (lambda <= minLambda) {
            return 0;
        }

        if (coverSize < 2) {
            return 0;
        }

        int[] coverIdx = Arrays.copyOf(order, coverSize);
        KnapsackCoverSeparator.sortDecreasing(coverIdx, coverSize, myCoefficients);

        double abar = myCoefficients[coverIdx[0]];
        double sigma = lambda;
        for (int i = 1; i < coverSize; i++) {
            double ai = myCoefficients[coverIdx[i]];
            double delta = abar - ai;
            double kdelta = i * delta;
            if (kdelta < sigma) {
                abar = ai;
                sigma -= kdelta;
            } else {
                abar -= sigma / i;
                sigma = 0;
                break;
            }
        }
        if (sigma > 0) {
            abar = rhsD / coverSize;
        }

        double[] partialSums = new double[coverSize];
        partialSums[0] = Math.min(abar, myCoefficients[coverIdx[0]]);
        for (int i = 1; i < coverSize; i++) {
            partialSums[i] = partialSums[i - 1] + Math.min(abar, myCoefficients[coverIdx[i]]);
        }

        boolean[] isCMinus = new boolean[n];
        for (int i = 0; i < coverSize; i++) {
            int k = coverIdx[i];
            if (myCoefficients[k] <= abar + FEASTOL) {
                isCMinus[k] = true;
            }
        }

        int[] lifted = new int[n];
        double lhsValue = 0;

        for (int i = 0; i < n; i++) {
            if (isCMinus[i]) {
                lifted[i] = 1;
            } else {
                double z = myCoefficients[i];
                int g = 0;
                for (int h = 0; h < coverSize; h++) {
                    if (z > partialSums[h] + FEASTOL) {
                        g = h + 1;
                    } else {
                        break;
                    }
                }
                lifted[i] = g;
            }
            lhsValue += lifted[i] * lpVals[i];
        }

        double violation = lhsValue - (coverSize - 1);
        if (violation <= 0) {
            return 0;
        }

        Expression cut = this.newCut(round);

        long cutRHS = coverSize - 1;
        for (int i = 0; i < n; i++) {
            if (lifted[i] == 0) {
                continue;
            }
            int idx = myBinaries[i];
            if (myComplemented[i]) {
                cut.add(idx, BigDecimal.valueOf(-lifted[i]));
                cutRHS -= lifted[i];
            } else {
                cut.add(idx, BigDecimal.valueOf(lifted[i]));
            }
        }

        cut.upper(BigDecimal.valueOf(cutRHS));

        return this.accept(round, cut) ? 1 : 0;
    }

    @Override
    int generateCuts(final CutRound round) {

        this.beginRound(round);
        this.prepare(round);

        List<Expression> expressions = new ArrayList<>(round.model.getExpressions());

        for (Expression constraint : expressions) {

            if (!this.isRoomForMore()) {
                break;
            }

            if (constraint.isObjective() || !constraint.isInteger()) {
                continue;
            }

            if (constraint.isAnyQuadraticFactorNonZero()) {
                continue;
            }

            if (!constraint.isUpperLimitSet() && !constraint.isLowerLimitSet()) {
                continue;
            }

            Row row = this.getRow(constraint);

            if (constraint.isUpperLimitSet()) {
                this.trySeparate(round, constraint, row, true);
            }
            if (this.isRoomForMore() && constraint.isLowerLimitSet()) {
                this.trySeparate(round, constraint, row, false);
            }
        }

        return this.endRound(round);
    }

    /**
     * Knapsack Cover
     */
    @Override
    CutType type() {
        return CutType.KNAPSACK_COVER;
    }

}
