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
import java.util.Set;
import java.util.function.IntUnaryOperator;

import org.ojalgo.matrix.store.R064CSR;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.structure.Structure1D.IntIndex;

/**
 * An LP as the simplex is built from a model: minimise c·x subject to l ≤ A·x ≤ u, with x within its bounds.
 * One column per free (not fixed) variable, in the model's order. One row per constraint, the inequalities
 * first and then the equalities, each in the order the model lists them. Constraint coefficients and limits,
 * and the costs, are adjusted (scaled), see {@link SimplexSolver#ADJUSTED_CONSTRAINTS} and
 * {@link SimplexSolver#ADJUSTED_OBJECTIVE}. Only the structural part – no logical (slack) variables.
 * <p>
 * Immutable: the arrays are not to be modified.
 */
final class LinearData {

    /**
     * The smallest and largest value of a row's activity, a·x, with x within bounds: the sum of the finite
     * contributions, and the number of infinite ones.
     */
    static final class Activity {

        /**
         * The largest value of a·x within the bounds.
         */
        static double maximum(final double a, final double lower, final double upper) {
            return a > ZERO ? a * upper : a < ZERO ? a * lower : ZERO;
        }

        /**
         * The smallest value of a·x within the bounds.
         */
        static double minimum(final double a, final double lower, final double upper) {
            return a > ZERO ? a * lower : a < ZERO ? a * upper : ZERO;
        }

        final double finiteMaximum;
        final double finiteMinimum;
        final int infiniteMaximum;
        final int infiniteMinimum;

        Activity(final double finiteMaximum, final double finiteMinimum, final int infiniteMaximum, final int infiniteMinimum) {
            super();
            this.finiteMaximum = finiteMaximum;
            this.finiteMinimum = finiteMinimum;
            this.infiniteMaximum = infiniteMaximum;
            this.infiniteMinimum = infiniteMinimum;
        }

        /**
         * The largest value of the other terms, without one term whose largest value is given.
         */
        double maximumWithout(final double term) {
            if (Double.isFinite(term)) {
                return infiniteMaximum > 0 ? POSITIVE_INFINITY : finiteMaximum - term;
            } else {
                return infiniteMaximum > 1 ? POSITIVE_INFINITY : finiteMaximum;
            }
        }

        /**
         * The smallest value of the other terms, without one term whose smallest value is given.
         */
        double minimumWithout(final double term) {
            if (Double.isFinite(term)) {
                return infiniteMinimum > 0 ? NEGATIVE_INFINITY : finiteMinimum - term;
            } else {
                return infiniteMinimum > 1 ? NEGATIVE_INFINITY : finiteMinimum;
            }
        }

    }

    /**
     * The limits of the constraints, l and u, adjusted (see {@link SimplexSolver#ADJUSTED_CONSTRAINTS}): both
     * the right-hand side for an equality, otherwise −∞ and +∞ where there is none.
     */
    static void limits(final Expression[] constraints, final double[] lower, final double[] upper) {
        for (int i = 0; i < constraints.length; i++) {
            Expression constraint = constraints[i];
            if (constraint.isEqualityConstraint()) {
                lower[i] = upper[i] = constraint.getUpperLimit(SimplexSolver.ADJUSTED_CONSTRAINTS, ZERO);
            } else {
                lower[i] = constraint.getLowerLimit(SimplexSolver.ADJUSTED_CONSTRAINTS, NEGATIVE_INFINITY);
                upper[i] = constraint.getUpperLimit(SimplexSolver.ADJUSTED_CONSTRAINTS, POSITIVE_INFINITY);
            }
        }
    }

    static LinearData of(final ExpressionsBasedModel model) {

        Set<IntIndex> fixedVariables = model.getFixedVariables();
        List<Variable> freeVariables = model.getFreeVariables();

        int nbColumns = freeVariables.size();

        double[] columnLower = new double[nbColumns];
        double[] columnUpper = new double[nbColumns];
        int[] columnVariables = new int[nbColumns];
        for (int j = 0; j < nbColumns; j++) {
            Variable variable = freeVariables.get(j);
            columnLower[j] = variable.getLowerLimit(SimplexSolver.ADJUSTED_BOUNDS, NEGATIVE_INFINITY);
            columnUpper[j] = variable.getUpperLimit(SimplexSolver.ADJUSTED_BOUNDS, POSITIVE_INFINITY);
            columnVariables[j] = model.indexOf(variable);
        }

        Expression objective = model.objective().compensate(fixedVariables);
        boolean negate = model.getOptimisationSense() == Optimisation.Sense.MAX;
        double[] cost = new double[nbColumns];
        for (IntIndex key : objective.getLinearKeySet()) {
            double weight = objective.doubleValue(key, SimplexSolver.ADJUSTED_OBJECTIVE);
            cost[model.indexOfFreeVariable(key)] = negate ? -weight : weight;
        }
        double objectiveFactor = SimplexSolver.ADJUSTED_OBJECTIVE ? objective.getAdjustmentFactor() : ONE;

        List<Expression> inequalities = new ArrayList<>();
        List<Expression> equalities = new ArrayList<>();
        model.constraints().forEach(constraint -> {
            Expression compensated = constraint.compensate(fixedVariables);
            if (compensated.isEqualityConstraint()) {
                equalities.add(compensated);
            } else {
                inequalities.add(compensated);
            }
        });
        inequalities.addAll(equalities);
        Expression[] rowConstraints = inequalities.toArray(new Expression[inequalities.size()]);

        int nbRows = rowConstraints.length;

        double[] rowLower = new double[nbRows];
        double[] rowUpper = new double[nbRows];
        LinearData.limits(rowConstraints, rowLower, rowUpper);

        R064CSR rows = LinearData.rows(rowConstraints, model::indexOfFreeVariable, nbColumns);

        return new LinearData(columnLower, columnUpper, columnVariables, cost, objectiveFactor, rowConstraints, rowLower, rowUpper, rows);
    }

    /**
     * The rows of the constraints, over the columns, adjusted (see
     * {@link SimplexSolver#ADJUSTED_CONSTRAINTS}) and sorted by column within each row.
     *
     * @param constraints The constraints, over the variables that are columns
     * @param column      The column of a variable, given its model index
     * @param nbColumns   The number of columns
     */
    static R064CSR rows(final Expression[] constraints, final IntUnaryOperator column, final int nbColumns) {

        int nbRows = constraints.length;

        int capacity = 0;
        for (Expression constraint : constraints) {
            capacity += constraint.getLinearKeySet().size();
        }

        int[] pointers = new int[nbRows + 1];
        int[] indices = new int[capacity];
        double[] values = new double[capacity];

        int k = 0;
        for (int i = 0; i < nbRows; i++) {
            Expression constraint = constraints[i];
            for (IntIndex key : constraint.getLinearKeySet()) {
                indices[k] = column.applyAsInt(key.index);
                values[k] = constraint.doubleValue(key, SimplexSolver.ADJUSTED_CONSTRAINTS);
                k++;
            }
            pointers[i + 1] = k;
        }

        // The key sets are not sorted, the conversions sort (and keep any zero coefficients)
        return new R064CSR(nbRows, nbColumns, values, indices, pointers).toCSC().toCSR();
    }

    /**
     * Per column, the lower bound, −∞ if there is none.
     */
    final double[] columnLower;
    /**
     * Per column, the upper bound, +∞ if there is none.
     */
    final double[] columnUpper;
    /**
     * Per column, the model index of its variable, in increasing order.
     */
    final int[] columnVariables;
    /**
     * Per column, the cost, minimisation.
     */
    final double[] cost;
    /**
     * The objective's adjustment factor, 1 if the costs are not adjusted.
     */
    final double objectiveFactor;
    /**
     * Per row, the model's constraint (with the fixed variables compensated for).
     */
    final Expression[] rowConstraints;
    /**
     * Per row, the lower limit, −∞ if there is none. Equal to the upper limit for an equality.
     */
    final double[] rowLower;
    /**
     * A, the structural part of the rows, sorted by column within each row, see
     * {@link #rows(Expression[], IntUnaryOperator, int)}.
     */
    final R064CSR rows;
    /**
     * Per row, the upper limit, +∞ if there is none.
     */
    final double[] rowUpper;

    LinearData(final double[] columnLower, final double[] columnUpper, final int[] columnVariables, final double[] cost, final double objectiveFactor,
            final Expression[] rowConstraints, final double[] rowLower, final double[] rowUpper, final R064CSR rows) {
        super();
        this.columnLower = columnLower;
        this.columnUpper = columnUpper;
        this.columnVariables = columnVariables;
        this.cost = cost;
        this.objectiveFactor = objectiveFactor;
        this.rowConstraints = rowConstraints;
        this.rowLower = rowLower;
        this.rowUpper = rowUpper;
        this.rows = rows;
    }

    /**
     * The row's activity, with the columns within the given bounds.
     */
    Activity activity(final int row, final double[] lower, final double[] upper) {

        double finiteMinimum = ZERO;
        double finiteMaximum = ZERO;
        int infiniteMinimum = 0;
        int infiniteMaximum = 0;

        for (int k = rows.pointers[row], limit = rows.pointers[row + 1]; k < limit; k++) {
            int j = rows.indices[k];
            double min = Activity.minimum(rows.values[k], lower[j], upper[j]);
            double max = Activity.maximum(rows.values[k], lower[j], upper[j]);
            if (Double.isFinite(min)) {
                finiteMinimum += min;
            } else {
                infiniteMinimum++;
            }
            if (Double.isFinite(max)) {
                finiteMaximum += max;
            } else {
                infiniteMaximum++;
            }
        }

        return new Activity(finiteMaximum, finiteMinimum, infiniteMaximum, infiniteMinimum);
    }

    int countColumns() {
        return cost.length;
    }

    /**
     * The equalities are the last rows.
     */
    int countEqualities() {
        int retVal = 0;
        for (int i = 0; i < rowLower.length; i++) {
            if (rowLower[i] == rowUpper[i]) {
                retVal++;
            }
        }
        return retVal;
    }

    int countRows() {
        return rowLower.length;
    }

}
