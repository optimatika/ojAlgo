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
package org.ojalgo.optimisation.linear;

import static org.ojalgo.function.constant.PrimitiveMath.*;

import java.util.ArrayList;
import java.util.List;

import org.ojalgo.optimisation.ConstraintsMetaData;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ModelEntity;
import org.ojalgo.optimisation.Optimisation.ConstraintType;
import org.ojalgo.type.keyvalue.EntryPair;

/**
 * Presolve of an LP, applied when the simplex is built from a model with no integer variables, and the solver
 * will not be given bounds the model does not have (see
 * {@link org.ojalgo.optimisation.ExpressionsBasedModel.IntegrationProperty#SOLVER_ONLY_BOUNDS}): continuous
 * column singletons in one-sided inequality rows, and in equality rows, are substituted out.
 * <p>
 * A column y, with cost c ≠ 0 (minimisation, adjusted), that appears in only one row r, a one-sided
 * inequality with coefficient a: the cost pushes the row to its limit T – the upper limit if c·a &lt; 0, else
 * the lower. If y's bound in that direction is implied by the row, given the bounds of the other variables (s
 * is the row's activity over them), then at an optimum y = (T − s) / a. y can be substituted out:
 * <ul>
 * <li>The costs of the other variables become c<sub>k</sub> − c·a<sub>k</sub>/a, and y is fixed at 0 in the
 * LP.
 * <li>y's other bound Q becomes a limit on s, T − a·Q, on the same side as T. If Q is infinite the row is
 * removed. If the row has one other variable it becomes a bound on that variable. Otherwise nothing is
 * substituted.
 * </ul>
 * A column y, with any cost, that appears in only one row r, an equality with coefficient a and right-hand
 * side T: y = (T − s) / a. If both of y's bounds are implied by the row, y and the row are removed, and the
 * costs of the other variables shifted as above.
 * <p>
 * After the LP is solved, y, the objective value, the dual multiplier of the removed row and the reduced
 * gradients are recovered. The LP's bounds of y, and of a variable bounded by a removed row, are not those of
 * the model. Those variables, and all others in the removed rows, can not be updated in place.
 */
final class ColumnSingletons {

    /**
     * One column singleton, substituted out.
     */
    static final class Substitution {

        /**
         * The bound on {@link #boundColumn}, the row's limit on s, NaN if there is none.
         */
        final double bound;
        /**
         * The variable that the row became a bound on, -1 if it was removed.
         */
        final int boundColumn;
        /**
         * Tightens the upper bound of {@link #boundColumn}, else the lower.
         */
        final boolean boundUpper;
        /**
         * y's coefficient in the row, a.
         */
        final double coefficient;
        /**
         * The coefficients of the other variables in the row.
         */
        final double[] coefficients;
        /**
         * The other variables in the row.
         */
        final int[] columns;
        /**
         * y's cost, minimisation and adjusted, c.
         */
        final double cost;
        /**
         * y's lower bound in the model.
         */
        final double lower;
        /**
         * The row that was removed.
         */
        final Expression row;
        /**
         * The limit the row is pushed to, or its right-hand side, T.
         */
        final double target;
        /**
         * {@link ConstraintType#UPPER} or {@link ConstraintType#LOWER}, the limit the row is pushed to, or
         * {@link ConstraintType#EQUALITY}.
         */
        final ConstraintType type;
        /**
         * y's upper bound in the model.
         */
        final double upper;
        /**
         * y, the substituted variable.
         */
        final int variable;

        Substitution(final double bound, final int boundColumn, final boolean boundUpper, final double coefficient, final double[] coefficients,
                final int[] columns, final double cost, final double lower, final Expression row, final double target, final ConstraintType type,
                final double upper, final int variable) {
            this.bound = bound;
            this.boundColumn = boundColumn;
            this.boundUpper = boundUpper;
            this.coefficient = coefficient;
            this.coefficients = coefficients;
            this.columns = columns;
            this.cost = cost;
            this.lower = lower;
            this.row = row;
            this.target = target;
            this.type = type;
            this.upper = upper;
            this.variable = variable;
        }

    }

    /**
     * Relative tolerance when testing whether a bound is implied, or a value is at a bound.
     */
    private static final double TOLERANCE = 1E-9;

    /**
     * Any column singleton, with a cost unless the row is an equality.
     */
    private static boolean isAnyCandidate(final int[] columns, final int[] occurrences, final double[] cost, final boolean equality) {
        for (int j : columns) {
            if (occurrences[j] == 1 && (equality || cost[j] != ZERO)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAtBound(final double value, final double bound) {
        return Double.isFinite(bound) && Math.abs(value - bound) <= TOLERANCE * (ONE + Math.abs(bound));
    }

    /**
     * Is the lower bound implied, given the smallest value the row allows?
     */
    private static boolean isImpliedLower(final double least, final double lower) {
        return !Double.isFinite(lower) || least >= lower - TOLERANCE * (ONE + Math.abs(lower));
    }

    /**
     * Is the upper bound implied, given the largest value the row allows?
     */
    private static boolean isImpliedUpper(final double most, final double upper) {
        return !Double.isFinite(upper) || most <= upper + TOLERANCE * (ONE + Math.abs(upper));
    }

    /**
     * The largest value of a·x within the bounds.
     */
    private static double maximum(final double a, final double lower, final double upper) {
        return a > ZERO ? a * upper : a < ZERO ? a * lower : ZERO;
    }

    /**
     * The smallest value of a·x within the bounds.
     */
    private static double minimum(final double a, final double lower, final double upper) {
        return a > ZERO ? a * lower : a < ZERO ? a * upper : ZERO;
    }

    /**
     * The first column singleton in the row that can be substituted out, if any.
     */
    private static Substitution substitute(final Expression row, final int[] columns, final double[] coefficients, final double rowLower, final double rowUpper,
            final double[] cost, final double[] lower, final double[] upper, final int[] occurrences) {

        int length = columns.length;

        double finiteMin = ZERO;
        double finiteMax = ZERO;
        int infiniteMin = 0;
        int infiniteMax = 0;

        for (int q = 0; q < length; q++) {
            int j = columns[q];
            double min = ColumnSingletons.minimum(coefficients[q], lower[j], upper[j]);
            double max = ColumnSingletons.maximum(coefficients[q], lower[j], upper[j]);
            if (Double.isFinite(min)) {
                finiteMin += min;
            } else {
                infiniteMin++;
            }
            if (Double.isFinite(max)) {
                finiteMax += max;
            } else {
                infiniteMax++;
            }
        }

        boolean equality = rowLower == rowUpper;

        for (int p = 0; p < length; p++) {

            int y = columns[p];
            double c = cost[y];
            double a = coefficients[p];

            if (occurrences[y] != 1 || a == ZERO || c == ZERO && !equality) {
                continue;
            }

            double ly = lower[y];
            double uy = upper[y];

            double minY = ColumnSingletons.minimum(a, ly, uy);
            double maxY = ColumnSingletons.maximum(a, ly, uy);
            boolean finiteMinY = Double.isFinite(minY);
            boolean finiteMaxY = Double.isFinite(maxY);
            double othersMin = infiniteMin - (finiteMinY ? 0 : 1) > 0 ? NEGATIVE_INFINITY : finiteMin - (finiteMinY ? minY : ZERO);
            double othersMax = infiniteMax - (finiteMaxY ? 0 : 1) > 0 ? POSITIVE_INFINITY : finiteMax - (finiteMaxY ? maxY : ZERO);

            ConstraintType type;
            double target;
            double opposite;

            if (equality) {

                type = ConstraintType.EQUALITY;
                target = rowUpper;
                opposite = NaN;

                double least = a > ZERO ? (target - othersMax) / a : (target - othersMin) / a;
                double most = a > ZERO ? (target - othersMin) / a : (target - othersMax) / a;
                if (!ColumnSingletons.isImpliedLower(least, ly) || !ColumnSingletons.isImpliedUpper(most, uy)) {
                    continue;
                }

            } else {

                boolean upperSide = c * a < ZERO;
                type = upperSide ? ConstraintType.UPPER : ConstraintType.LOWER;
                target = upperSide ? rowUpper : rowLower;
                if (!Double.isFinite(target)) {
                    continue;
                }

                boolean implied;
                if (c > ZERO) {
                    double least = a > ZERO ? (target - othersMax) / a : (target - othersMin) / a;
                    implied = ColumnSingletons.isImpliedLower(least, ly);
                } else {
                    double most = a > ZERO ? (target - othersMin) / a : (target - othersMax) / a;
                    implied = ColumnSingletons.isImpliedUpper(most, uy);
                }
                if (!implied) {
                    continue;
                }

                opposite = c > ZERO ? uy : ly;
                if (Double.isFinite(opposite) && (length != 2 || coefficients[1 - p] == ZERO)) {
                    continue;
                }
            }

            int[] otherColumns = new int[length - 1];
            double[] otherCoefficients = new double[length - 1];
            for (int q = 0, o = 0; q < length; q++) {
                if (q != p) {
                    otherColumns[o] = columns[q];
                    otherCoefficients[o] = coefficients[q];
                    o++;
                }
            }

            if (Double.isFinite(opposite)) {
                double ak = otherCoefficients[0];
                double bound = (target - a * opposite) / ak;
                boolean boundUpper = type == ConstraintType.UPPER == ak > ZERO;
                return new Substitution(bound, otherColumns[0], boundUpper, a, otherCoefficients, otherColumns, c, ly, row, target, type, uy, y);
            } else {
                return new Substitution(NaN, -1, false, a, otherCoefficients, otherColumns, c, ly, row, target, type, uy, y);
            }
        }

        return null;
    }

    /**
     * @param rows            The constraints, as the simplex is built from them
     * @param rowColumns      The variables (free variable indices) of each row
     * @param rowCoefficients Their coefficients, adjusted
     * @param rowLower        The lower limit of each row, adjusted, -∞ if there is none
     * @param rowUpper        The upper limit of each row, adjusted, +∞ if there is none
     * @param cost            The objective, minimisation and adjusted
     * @param lower           The variables' lower bounds
     * @param upper           The variables' upper bounds
     * @return null if there is nothing to substitute
     */
    static ColumnSingletons of(final List<Expression> rows, final int[][] rowColumns, final double[][] rowCoefficients, final double[] rowLower,
            final double[] rowUpper, final double[] cost, final double[] lower, final double[] upper) {

        int nbRows = rowColumns.length;
        int nbColumns = cost.length;

        int[] occurrences = new int[nbColumns];
        for (int r = 0; r < nbRows; r++) {
            for (int j : rowColumns[r]) {
                occurrences[j]++;
            }
        }

        List<Substitution> substitutions = new ArrayList<>();
        boolean[] removed = new boolean[nbRows];

        for (int r = 0; r < nbRows; r++) {

            int[] columns = rowColumns[r];

            boolean equality = rowLower[r] == rowUpper[r];

            if (!equality && Double.isFinite(rowLower[r]) == Double.isFinite(rowUpper[r]) || columns.length < 2
                    || !ColumnSingletons.isAnyCandidate(columns, occurrences, cost, equality)) {
                continue;
            }

            Substitution substitution = ColumnSingletons.substitute(rows.get(r), columns, rowCoefficients[r], rowLower[r], rowUpper[r], cost, lower, upper,
                    occurrences);

            if (substitution != null) {
                substitutions.add(substitution);
                removed[r] = true;
            }
        }

        if (substitutions.isEmpty()) {
            return null;
        }

        int nbSubstitutions = substitutions.size();

        boolean[] involved = new boolean[nbColumns];
        double[] tightenedLower = lower.clone();
        double[] tightenedUpper = upper.clone();

        for (Substitution substitution : substitutions) {
            involved[substitution.variable] = true;
            for (int j : substitution.columns) {
                involved[j] = true;
            }
            int k = substitution.boundColumn;
            if (k >= 0) {
                if (substitution.boundUpper) {
                    tightenedUpper[k] = Math.min(tightenedUpper[k], substitution.bound);
                } else {
                    tightenedLower[k] = Math.max(tightenedLower[k], substitution.bound);
                }
            }
        }

        boolean[] decisive = new boolean[nbSubstitutions];
        boolean[] decidedLower = new boolean[nbColumns];
        boolean[] decidedUpper = new boolean[nbColumns];

        for (int t = 0; t < nbSubstitutions; t++) {
            Substitution substitution = substitutions.get(t);
            int k = substitution.boundColumn;
            if (k >= 0) {
                if (substitution.boundUpper) {
                    if (!decidedUpper[k] && substitution.bound < upper[k] && substitution.bound == tightenedUpper[k]) {
                        decisive[t] = true;
                        decidedUpper[k] = true;
                    }
                } else if (!decidedLower[k] && substitution.bound > lower[k] && substitution.bound == tightenedLower[k]) {
                    decisive[t] = true;
                    decidedLower[k] = true;
                }
            }
        }

        return new ColumnSingletons(decisive, involved, removed, substitutions.toArray(new Substitution[nbSubstitutions]));
    }

    /**
     * Per substitution: its bound is the one the LP has for {@link Substitution#boundColumn}, and tighter
     * than the model's. If the LP's solution is at that bound, the dual multiplier belongs to the removed
     * row.
     */
    private final boolean[] myDecisive;
    /**
     * Per variable: in a removed row.
     */
    private final boolean[] myInvolved;
    /**
     * Per row (constraint): removed.
     */
    private final boolean[] myRemoved;
    private final Substitution[] mySubstitutions;

    ColumnSingletons(final boolean[] decisive, final boolean[] involved, final boolean[] removed, final Substitution[] substitutions) {
        super();
        myDecisive = decisive;
        myInvolved = involved;
        myRemoved = removed;
        mySubstitutions = substitutions;
    }

    int countSubstitutions() {
        return mySubstitutions.length;
    }

    /**
     * The constraints of the LP, followed by the removed rows.
     */
    ConstraintsMetaData extend(final ConstraintsMetaData constraints, final boolean adjusted) {

        int nbConstraints = constraints.size();

        ConstraintsMetaData retVal = ConstraintsMetaData.newEntityMap(nbConstraints + mySubstitutions.length);

        for (int i = 0; i < nbConstraints; i++) {
            EntryPair<ModelEntity<?>, ConstraintType> entry = constraints.getEntry(i);
            retVal.setEntry(i, entry.left(), entry.right(), constraints.isNegated(i), constraints.isAdjusted(i));
        }
        for (int t = 0; t < mySubstitutions.length; t++) {
            Substitution substitution = mySubstitutions[t];
            retVal.setEntry(nbConstraints + t, substitution.row, substitution.type, substitution.type == ConstraintType.LOWER, adjusted);
        }

        retVal.setMultiplierScale(constraints.getMultiplierScale());

        return retVal;
    }

    boolean isInvolved(final int column) {
        return column >= 0 && column < myInvolved.length && myInvolved[column];
    }

    boolean isRemoved(final int row) {
        return myRemoved[row];
    }

    /**
     * The dual multipliers of the removed rows, and corrects the reduced gradients of the substituted
     * variables and of the variables bounded by removed rows. With the convention d = c + A'π a removed row
     * has π = −c/a, and y has d = 0. If the LP's solution is at a bound from a removed row, that variable's
     * reduced gradient moves to the row: π = −c/a + ε with ε = −F·g<sub>k</sub>/a<sub>k</sub>, so that
     * g<sub>k</sub> = 0 and g<sub>y</sub> = a·ε/F. That is done also if y is at a bound, and the signs of
     * g<sub>y</sub> and π remain valid – as a bounded simplex would have it. The same for an equality row
     * with a single other variable k, where π has no sign to keep. There the LP's bound on k may be one that
     * presolve derived from the row and y's bound.
     *
     * @param solution    The recovered solution, see {@link #recoverSolution(double[])}
     * @param gradients   The LP's reduced gradients, divided by the objective adjustment factor. Corrected in
     *                    place.
     * @param factor      The objective adjustment factor, F
     * @param certificate The gradients are those of an infeasibility certificate, the objective plays no part
     * @return The dual multipliers of the removed rows, negated for those pushed to their lower limit, as the
     *         LP's constraints are
     */
    double[] recoverDuals(final double[] solution, final double[] gradients, final double factor, final boolean certificate) {

        double[] retVal = new double[mySubstitutions.length];

        for (int t = 0; t < mySubstitutions.length; t++) {
            Substitution substitution = mySubstitutions[t];

            double base = certificate ? ZERO : -substitution.cost / substitution.coefficient;
            double shift = ZERO;

            boolean equality = substitution.type == ConstraintType.EQUALITY;

            int k = equality && substitution.columns.length == 1 ? substitution.columns[0] : substitution.boundColumn;
            if (k >= 0 && gradients[k] != ZERO) {

                double candidate = -factor * gradients[k] / substitution.coefficients[0];

                boolean atBound = myDecisive[t] && (substitution.boundUpper ? gradients[k] < ZERO : gradients[k] > ZERO);

                if (!atBound && !certificate) {
                    double gy = substitution.coefficient * candidate;
                    double value = solution[substitution.variable];
                    boolean valid = ColumnSingletons.isAtBound(value, substitution.lower) && gy >= ZERO
                            || ColumnSingletons.isAtBound(value, substitution.upper) && gy <= ZERO;
                    atBound = valid && (equality || base * (base + candidate) >= ZERO);
                }

                if (atBound) {
                    shift = candidate;
                    gradients[k] = ZERO;
                }
            }

            double multiplier = base + shift;
            retVal[t] = substitution.type == ConstraintType.LOWER ? -multiplier : multiplier;
            gradients[substitution.variable] = substitution.coefficient * shift / factor;
        }

        return retVal;
    }

    /**
     * Sets the values of the substituted variables, y = (T − s) / a within its bounds.
     *
     * @return What the substituted variables add to the LP's objective value, minimisation and adjusted
     */
    double recoverSolution(final double[] solution) {

        double retVal = ZERO;

        for (Substitution substitution : mySubstitutions) {

            double activity = ZERO;
            for (int k = 0; k < substitution.columns.length; k++) {
                activity += substitution.coefficients[k] * solution[substitution.columns[k]];
            }

            double value = Math.max(substitution.lower, Math.min(substitution.upper, (substitution.target - activity) / substitution.coefficient));

            solution[substitution.variable] = value;
            retVal += substitution.cost * (value + activity / substitution.coefficient);
        }

        return retVal;
    }

    /**
     * Shifts the costs of the other variables in the removed rows, fixes the substituted variables at 0 and
     * tightens the bounds of the variables bounded by removed rows.
     */
    void reduce(final double[] cost, final double[] lower, final double[] upper) {

        for (Substitution substitution : mySubstitutions) {

            for (int k = 0; k < substitution.columns.length; k++) {
                cost[substitution.columns[k]] -= substitution.cost * substitution.coefficients[k] / substitution.coefficient;
            }

            int y = substitution.variable;
            cost[y] = ZERO;
            lower[y] = ZERO;
            upper[y] = ZERO;

            int k = substitution.boundColumn;
            if (k >= 0) {
                if (substitution.boundUpper) {
                    upper[k] = Math.min(upper[k], substitution.bound);
                } else {
                    lower[k] = Math.max(lower[k], substitution.bound);
                }
            }
        }
    }

}
