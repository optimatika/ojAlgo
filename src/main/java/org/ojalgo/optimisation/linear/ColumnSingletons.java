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

import org.ojalgo.matrix.store.R064CSR;
import org.ojalgo.optimisation.ConstraintsMetaData;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.Optimisation.ConstraintType;

/**
 * Presolve of an LP, applied when the simplex is built from a model with no integer variables, and the solver
 * will not be given bounds the model does not have (see
 * {@link org.ojalgo.optimisation.ExpressionsBasedModel.IntegrationProperty#SOLVER_ONLY_BOUNDS}): continuous
 * column singletons in one-sided inequality rows, and in equality rows, are substituted out.
 * <p>
 * A column y, with cost c ≠ 0 (minimisation, adjusted), that appears in only one row r, a one-sided
 * inequality with coefficient a: the cost pushes the row to its limit T – the upper limit if c·a < 0, else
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
         * The row that was removed, its index in the {@link LinearData} substituted in.
         */
        final int row;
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
         * y, the substituted variable. Its cost and bounds are those of the {@link LinearData} substituted
         * in.
         */
        final int variable;

        Substitution(final double bound, final int boundColumn, final boolean boundUpper, final double coefficient, final int row, final double target,
                final ConstraintType type, final int variable) {
            this.bound = bound;
            this.boundColumn = boundColumn;
            this.boundUpper = boundUpper;
            this.coefficient = coefficient;
            this.row = row;
            this.target = target;
            this.type = type;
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
    private static boolean isAnyCandidate(final R064CSR rows, final int row, final int[] occurrences, final double[] cost, final boolean equality) {
        for (int k = rows.pointers[row], limit = rows.pointers[row + 1]; k < limit; k++) {
            int j = rows.indices[k];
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
     * The first column singleton in the row that can be substituted out, if any.
     */
    private static Substitution substitute(final LinearData data, final int row, final int[] occurrences) {

        R064CSR rows = data.rows;
        int first = rows.pointers[row];
        int limit = rows.pointers[row + 1];
        int length = limit - first;

        double rowLower = data.rowLower[row];
        double rowUpper = data.rowUpper[row];

        LinearData.Activity activity = data.activity(row, data.columnLower, data.columnUpper);

        boolean equality = rowLower == rowUpper;

        for (int p = first; p < limit; p++) {

            int y = rows.indices[p];
            double c = data.cost[y];
            double a = rows.values[p];

            if (occurrences[y] != 1 || a == ZERO || c == ZERO && !equality) {
                continue;
            }

            double ly = data.columnLower[y];
            double uy = data.columnUpper[y];

            double othersMin = activity.minimumWithout(LinearData.Activity.minimum(a, ly, uy));
            double othersMax = activity.maximumWithout(LinearData.Activity.maximum(a, ly, uy));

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
                if (Double.isFinite(opposite) && (length != 2 || rows.values[first + limit - 1 - p] == ZERO)) {
                    continue;
                }
            }

            if (Double.isFinite(opposite)) {
                int other = first + limit - 1 - p;
                double ak = rows.values[other];
                double bound = (target - a * opposite) / ak;
                boolean boundUpper = type == ConstraintType.UPPER == ak > ZERO;
                return new Substitution(bound, rows.indices[other], boundUpper, a, row, target, type, y);
            } else {
                return new Substitution(NaN, -1, false, a, row, target, type, y);
            }
        }

        return null;
    }

    /**
     * @param data The LP, as the simplex is built from the model
     * @return null if there is nothing to substitute
     */
    static ColumnSingletons of(final LinearData data) {

        R064CSR rows = data.rows;

        int nbRows = data.countRows();
        int nbColumns = data.countColumns();

        int[] occurrences = new int[nbColumns];
        for (int k = 0, limit = rows.pointers[nbRows]; k < limit; k++) {
            occurrences[rows.indices[k]]++;
        }

        List<Substitution> substitutions = new ArrayList<>();
        boolean[] removed = new boolean[nbRows];

        for (int r = 0; r < nbRows; r++) {

            boolean equality = data.rowLower[r] == data.rowUpper[r];

            if (!equality && Double.isFinite(data.rowLower[r]) == Double.isFinite(data.rowUpper[r]) || rows.pointers[r + 1] - rows.pointers[r] < 2
                    || !ColumnSingletons.isAnyCandidate(rows, r, occurrences, data.cost, equality)) {
                continue;
            }

            Substitution substitution = ColumnSingletons.substitute(data, r, occurrences);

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
        double[] tightenedLower = data.columnLower.clone();
        double[] tightenedUpper = data.columnUpper.clone();

        for (Substitution substitution : substitutions) {
            for (int k = rows.pointers[substitution.row], limit = rows.pointers[substitution.row + 1]; k < limit; k++) {
                involved[rows.indices[k]] = true;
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
                    if (!decidedUpper[k] && substitution.bound < data.columnUpper[k] && substitution.bound == tightenedUpper[k]) {
                        decisive[t] = true;
                        decidedUpper[k] = true;
                    }
                } else if (!decidedLower[k] && substitution.bound > data.columnLower[k] && substitution.bound == tightenedLower[k]) {
                    decisive[t] = true;
                    decidedLower[k] = true;
                }
            }
        }

        Substitution[] array = substitutions.toArray(new Substitution[nbSubstitutions]);

        LinearData reduced = ColumnSingletons.reduce(data, removed, array, tightenedLower, tightenedUpper);

        return new ColumnSingletons(data, decisive, involved, reduced, array);
    }

    /**
     * The LP with the substitutions made: the removed rows left out, the costs of the other variables in them
     * shifted, the substituted variables fixed at 0 and the bounds of the variables bounded by removed rows
     * tightened.
     *
     * @param lower The lower bounds, tightened by the removed rows. The substituted variables are fixed at 0
     *              here, and the array becomes the reduced LP's.
     * @param upper The upper bounds, as the lower
     */
    private static LinearData reduce(final LinearData data, final boolean[] removed, final Substitution[] substitutions, final double[] lower,
            final double[] upper) {

        R064CSR rows = data.rows;

        double[] cost = data.cost.clone();

        int nbRows = removed.length - substitutions.length;
        int nbNonzeros = rows.pointers[removed.length];

        for (Substitution substitution : substitutions) {

            int y = substitution.variable;
            int first = rows.pointers[substitution.row];
            int limit = rows.pointers[substitution.row + 1];

            for (int k = first; k < limit; k++) {
                int j = rows.indices[k];
                if (j != y) {
                    cost[j] -= data.cost[y] * rows.values[k] / substitution.coefficient;
                }
            }
            nbNonzeros -= limit - first;

            cost[y] = ZERO;
            lower[y] = ZERO;
            upper[y] = ZERO;
        }

        Expression[] rowConstraints = new Expression[nbRows];
        double[] rowLower = new double[nbRows];
        double[] rowUpper = new double[nbRows];
        int[] pointers = new int[nbRows + 1];
        int[] indices = new int[nbNonzeros];
        double[] values = new double[nbNonzeros];

        for (int r = 0, i = 0; r < removed.length; r++) {
            if (!removed[r]) {
                int first = rows.pointers[r];
                int length = rows.pointers[r + 1] - first;
                rowConstraints[i] = data.rowConstraints[r];
                rowLower[i] = data.rowLower[r];
                rowUpper[i] = data.rowUpper[r];
                System.arraycopy(rows.indices, first, indices, pointers[i], length);
                System.arraycopy(rows.values, first, values, pointers[i], length);
                pointers[i + 1] = pointers[i] + length;
                i++;
            }
        }

        R064CSR reducedRows = new R064CSR(nbRows, data.countColumns(), values, indices, pointers);

        return new LinearData(lower, upper, data.columnVariables, cost, data.objectiveFactor, rowConstraints, rowLower, rowUpper, reducedRows);
    }

    /**
     * The LP substituted in.
     */
    private final LinearData myData;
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
     * The LP with the substitutions made, see {@link #reduce(LinearData, boolean[], Substitution[])}.
     */
    private final LinearData myReduced;
    private final Substitution[] mySubstitutions;

    private ColumnSingletons(final LinearData data, final boolean[] decisive, final boolean[] involved, final LinearData reduced,
            final Substitution[] substitutions) {
        super();
        myData = data;
        myDecisive = decisive;
        myInvolved = involved;
        myReduced = reduced;
        mySubstitutions = substitutions;
    }

    /**
     * The position, in {@link LinearData#rows}, of the first variable in the substitution's row other than
     * the substituted one.
     */
    private int other(final Substitution substitution) {
        R064CSR rows = myData.rows;
        int k = rows.pointers[substitution.row];
        return rows.indices[k] != substitution.variable ? k : k + 1;
    }

    int countSubstitutions() {
        return mySubstitutions.length;
    }

    /**
     * The constraints of the LP, followed by the removed rows.
     */
    ConstraintsMetaData extend(final ConstraintsMetaData constraints, final boolean adjusted) {

        int nbConstraints = constraints.size();

        ConstraintsMetaData retVal = constraints.withAdditional(mySubstitutions.length);

        for (int t = 0; t < mySubstitutions.length; t++) {
            Substitution substitution = mySubstitutions[t];
            retVal.setEntry(nbConstraints + t, myData.rowConstraints[substitution.row], substitution.type, false, adjusted);
        }

        return retVal;
    }

    /**
     * The LP with the substitutions made: the removed rows left out, the costs of the other variables in them
     * shifted, the substituted variables fixed at 0 and the bounds of the variables bounded by removed rows
     * tightened.
     */
    LinearData getReduced() {
        return myReduced;
    }

    boolean isInvolved(final int column) {
        return column >= 0 && column < myInvolved.length && myInvolved[column];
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
     * @return The dual multipliers of the removed rows, π, those of signed rows as the LP's are (see
     *         {@link ConstraintsMetaData#setSignedRows(boolean)}): negative for a row pushed to its lower
     *         limit
     */
    double[] recoverDuals(final double[] solution, final double[] gradients, final double factor, final boolean certificate) {

        R064CSR rows = myData.rows;

        double[] retVal = new double[mySubstitutions.length];

        for (int t = 0; t < mySubstitutions.length; t++) {
            Substitution substitution = mySubstitutions[t];
            int y = substitution.variable;

            double base = certificate ? ZERO : -myData.cost[y] / substitution.coefficient;
            double shift = ZERO;

            boolean equality = substitution.type == ConstraintType.EQUALITY;
            boolean pair = rows.pointers[substitution.row + 1] - rows.pointers[substitution.row] == 2;
            int other = this.other(substitution);

            int k = equality && pair ? rows.indices[other] : substitution.boundColumn;
            if (k >= 0 && gradients[k] != ZERO) {

                double candidate = -factor * gradients[k] / rows.values[other];

                boolean atBound = myDecisive[t] && (substitution.boundUpper ? gradients[k] < ZERO : gradients[k] > ZERO);

                if (!atBound && !certificate) {
                    double gy = substitution.coefficient * candidate;
                    double value = solution[y];
                    boolean valid = ColumnSingletons.isAtBound(value, myData.columnLower[y]) && gy >= ZERO
                            || ColumnSingletons.isAtBound(value, myData.columnUpper[y]) && gy <= ZERO;
                    atBound = valid && (equality || base * (base + candidate) >= ZERO);
                }

                if (atBound) {
                    shift = candidate;
                    gradients[k] = ZERO;
                }
            }

            retVal[t] = base + shift;
            gradients[y] = substitution.coefficient * shift / factor;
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

            int y = substitution.variable;

            R064CSR rows = myData.rows;
            double activity = ZERO;
            for (int k = rows.pointers[substitution.row], limit = rows.pointers[substitution.row + 1]; k < limit; k++) {
                int j = rows.indices[k];
                if (j != y) {
                    activity += rows.values[k] * solution[j];
                }
            }

            double value = Math.max(myData.columnLower[y], Math.min(myData.columnUpper[y], (substitution.target - activity) / substitution.coefficient));

            solution[y] = value;
            retVal += myData.cost[y] * (value + activity / substitution.coefficient);
        }

        return retVal;
    }

}
