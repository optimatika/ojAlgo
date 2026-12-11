package org.ojalgo.optimisation;

import static org.ojalgo.function.constant.PrimitiveMath.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.ojalgo.function.multiary.MultiaryFunction;
import org.ojalgo.matrix.store.R064CSR;
import org.ojalgo.structure.Structure1D.IntIndex;

public final class OptimisationData {

    /**
     * The smallest and largest value of a row's activity, a·x, with x within bounds: the sum of the finite
     * contributions, and the number of infinite ones.
     */
    public static final class Activity {

        /**
         * The largest value of a·x within the bounds.
         */
        public static double maximum(final double a, final double lower, final double upper) {
            return a > ZERO ? a * upper : a < ZERO ? a * lower : ZERO;
        }

        /**
         * The smallest value of a·x within the bounds.
         */
        public static double minimum(final double a, final double lower, final double upper) {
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
        public double maximumWithout(final double term) {
            if (Double.isFinite(term)) {
                return infiniteMaximum > 0 ? POSITIVE_INFINITY : finiteMaximum - term;
            } else {
                return infiniteMaximum > 1 ? POSITIVE_INFINITY : finiteMaximum;
            }
        }

        /**
         * The smallest value of the other terms, without one term whose smallest value is given.
         */
        public double minimumWithout(final double term) {
            if (Double.isFinite(term)) {
                return infiniteMinimum > 0 ? NEGATIVE_INFINITY : finiteMinimum - term;
            } else {
                return infiniteMinimum > 1 ? NEGATIVE_INFINITY : finiteMinimum;
            }
        }

    }

    private static final boolean ADJUSTED_BOUNDS = false;
    private static final boolean ADJUSTED_CONSTRAINTS = true;
    private static final boolean ADJUSTED_OBJECTIVE = true;

    public static OptimisationData of(final ExpressionsBasedModel model, final ExpressionsBasedModel.Integration<?> integration) {

        Set<IntIndex> fixedVariables = model.getFixedVariables();
        List<Variable> freeVariables = model.getFreeVariables();

        int nbCols = freeVariables.size();

        double[] colLow = new double[nbCols];
        double[] colUpp = new double[nbCols];
        int[] colVar = new int[nbCols];
        boolean[] colInt = new boolean[nbCols];

        int[] varCol = new int[model.countVariables()];
        Arrays.fill(varCol, -1);

        for (int col = 0; col < nbCols; col++) {
            Variable variable = freeVariables.get(col);
            colLow[col] = variable.getLowerLimit(ADJUSTED_BOUNDS, NEGATIVE_INFINITY);
            colUpp[col] = variable.getUpperLimit(ADJUSTED_BOUNDS, POSITIVE_INFINITY);
            colVar[col] = model.indexOf(variable);
            colInt[col] = variable.isInteger();
            varCol[colVar[col]] = col;
        }

        Expression objective = model.objective().compensate(fixedVariables);
        MultiaryFunction.TwiceDifferentiable<Double> function = integration.toFunction(objective, nbCols, model, ADJUSTED_OBJECTIVE);
        double objectiveFactor = ADJUSTED_OBJECTIVE ? objective.getAdjustmentFactor() : ONE;

        AtomicInteger capacity = new AtomicInteger();

        // The inequalities first, then the equalities
        List<Expression> constraints = new ArrayList<>();
        List<Expression> equalities = new ArrayList<>();
        model.constraints().filter(c -> !c.isAnyQuadraticFactorNonZero()).forEach(constraint -> {
            Expression compensated = constraint.compensate(fixedVariables);
            if (compensated.isEqualityConstraint()) {
                equalities.add(compensated);
            } else {
                constraints.add(compensated);
            }
            capacity.addAndGet(constraint.countLinearFactors());
        });
        constraints.addAll(equalities);

        int nbEqus = equalities.size();
        int nbRows = constraints.size();

        double[] rowLow = new double[nbRows];
        double[] rowUpp = new double[nbRows];

        int[] pointers = new int[nbRows + 1];
        int[] indices = new int[capacity.intValue()];
        double[] values = new double[capacity.intValue()];

        int k = 0;
        for (int row = 0; row < nbRows; row++) {
            Expression constraint = constraints.get(row);
            if (constraint.isEqualityConstraint()) {
                rowLow[row] = rowUpp[row] = constraint.getUpperLimit(ADJUSTED_CONSTRAINTS, ZERO);
            } else {
                rowLow[row] = constraint.getLowerLimit(ADJUSTED_CONSTRAINTS, NEGATIVE_INFINITY);
                rowUpp[row] = constraint.getUpperLimit(ADJUSTED_CONSTRAINTS, POSITIVE_INFINITY);
            }
            for (IntIndex key : constraint.getLinearKeySet()) {
                indices[k] = model.indexOfFreeVariable(key.index);
                values[k] = constraint.doubleValue(key, ADJUSTED_CONSTRAINTS);
                k++;
            }
            pointers[row + 1] = k;
        }

        R064CSR body = new R064CSR(nbRows, nbCols, values, indices, pointers);

        return new OptimisationData(colLow, colUpp, colVar, colInt, varCol, function, objectiveFactor, constraints, rowLow, rowUpp, body, nbEqus);
    }

    /**
     * The number of constraints
     */
    public final int m;
    /**
     * The number of variables
     */
    public final int n;

    private final boolean[] myColIntegers;
    private final double[] myColLower;
    private final double[] myColUpper;
    private final int[] myColVariables;
    private final int myEqualities;
    private final MultiaryFunction.TwiceDifferentiable<Double> myObjective;
    private final double myObjectiveFactor;
    private final R064CSR myRowBody;
    private final List<Expression> myRowConstraints;
    private final double[] myRowLower;
    private final double[] myRowUpper;
    private final int[] myVarColumns;

    OptimisationData(final double[] columnLower, final double[] columnUpper, final int[] columnVariables, final boolean[] columnIntegers,
            final int[] variableColumns, final MultiaryFunction.TwiceDifferentiable<Double> objective, final double objectiveFactor,
            final List<Expression> rowConstraints, final double[] rowLower, final double[] rowUpper, final R064CSR body, final int equalities) {

        super();

        myObjective = objective;
        myObjectiveFactor = objectiveFactor;

        myColLower = columnLower;
        myColUpper = columnUpper;
        myColVariables = columnVariables;
        myColIntegers = columnIntegers;
        myVarColumns = variableColumns;
        myRowConstraints = rowConstraints;
        myRowLower = rowLower;
        myRowUpper = rowUpper;
        myRowBody = body;

        m = body.getRowDim();
        n = body.getColDim();
        myEqualities = equalities;
    }

    /**
     * The row's activity, with the columns within the given bounds.
     */
    public Activity activity(final int row, final double[] lower, final double[] upper) {

        double finiteMinimum = ZERO;
        double finiteMaximum = ZERO;
        int infiniteMinimum = 0;
        int infiniteMaximum = 0;

        for (int k = myRowBody.pointers[row], limit = myRowBody.pointers[row + 1]; k < limit; k++) {
            int j = myRowBody.indices[k];
            double min = Activity.minimum(myRowBody.values[k], lower[j], upper[j]);
            double max = Activity.maximum(myRowBody.values[k], lower[j], upper[j]);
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

    /**
     * Per column, whether its variable is integer. Not to be modified.
     */
    public boolean[] getColIntegers() {
        return myColIntegers;
    }

    /**
     * Per column, the lower bound, −∞ if there is none. Not to be modified.
     */
    public double[] getColLower() {
        return myColLower;
    }

    /**
     * Per column, the upper bound, +∞ if there is none. Not to be modified.
     */
    public double[] getColUpper() {
        return myColUpper;
    }

    /**
     * Per column, the model index of its variable, in increasing order. Not to be modified.
     */
    public int[] getColVariables() {
        return myColVariables;
    }

    /**
     * The objective function over the columns, without sense. Its coefficients and constant are those of the
     * model's objective multiplied by {@link #getObjectiveFactor()}.
     */
    public MultiaryFunction.TwiceDifferentiable<Double> getObjective() {
        return myObjective;
    }

    /**
     * The factor the objective function's coefficients and constant are multiplied by, 1 if they are not
     * adjusted.
     */
    public double getObjectiveFactor() {
        return myObjectiveFactor;
    }

    /**
     * The constraints' coefficients, m rows by n columns, sorted by column within each row. Not to be
     * modified.
     */
    public R064CSR getRowBody() {
        return myRowBody;
    }

    /**
     * Per row, the model's constraint, with the fixed variables compensated for. The inequalities first, then
     * the equalities. Not to be modified.
     */
    public List<Expression> getRowConstraints() {
        return myRowConstraints;
    }

    /**
     * Per row, the lower limit, −∞ if there is none. Equal to the upper limit for an equality. Not to be
     * modified.
     */
    public double[] getRowLower() {
        return myRowLower;
    }

    /**
     * Per row, the upper limit, +∞ if there is none. Equal to the lower limit for an equality. Not to be
     * modified.
     */
    public double[] getRowUpper() {
        return myRowUpper;
    }

    /**
     * Per model variable, its column, −1 if it is fixed (not a column). Not to be modified.
     */
    public int[] getVarColumns() {
        return myVarColumns;
    }

    /**
     * The same, with other bounds on the columns. Everything else is shared with this instance.
     *
     * @param lower Per column, the lower bound, −∞ if there is none. Not to be modified after this call.
     * @param upper Per column, the upper bound, +∞ if there is none. Not to be modified after this call.
     */
    public OptimisationData withBounds(final double[] lower, final double[] upper) {
        return new OptimisationData(lower, upper, myColVariables, myColIntegers, myVarColumns, myObjective, myObjectiveFactor, myRowConstraints, myRowLower,
                myRowUpper, myRowBody, myEqualities);
    }

    /**
     * The same, with another objective function. Everything else is shared with this instance.
     *
     * @param objective The objective function over the columns, without sense, with its coefficients and
     *                  constant multiplied by {@link #getObjectiveFactor()}. Not to be modified after this
     *                  call.
     */
    public OptimisationData withObjective(final MultiaryFunction.TwiceDifferentiable<Double> objective) {
        return new OptimisationData(myColLower, myColUpper, myColVariables, myColIntegers, myVarColumns, objective, myObjectiveFactor, myRowConstraints,
                myRowLower, myRowUpper, myRowBody, myEqualities);
    }

    /**
     * The same, without some of the rows. The rows that are kept stay in the same order. The columns and the
     * objective function are shared with this instance.
     *
     * @param removed Per row, whether it is left out
     */
    public OptimisationData withoutRows(final boolean[] removed) {

        int nbRows = 0;
        int nbNonzeros = 0;
        for (int row = 0; row < m; row++) {
            if (!removed[row]) {
                nbRows++;
                nbNonzeros += myRowBody.pointers[row + 1] - myRowBody.pointers[row];
            }
        }

        List<Expression> rowConstraints = new ArrayList<>(nbRows);
        double[] rowLower = new double[nbRows];
        double[] rowUpper = new double[nbRows];
        int[] pointers = new int[nbRows + 1];
        int[] indices = new int[nbNonzeros];
        double[] values = new double[nbNonzeros];

        for (int row = 0, i = 0; row < m; row++) {
            if (!removed[row]) {
                int first = myRowBody.pointers[row];
                int length = myRowBody.pointers[row + 1] - first;
                rowConstraints.add(myRowConstraints.get(row));
                rowLower[i] = myRowLower[row];
                rowUpper[i] = myRowUpper[row];
                System.arraycopy(myRowBody.indices, first, indices, pointers[i], length);
                System.arraycopy(myRowBody.values, first, values, pointers[i], length);
                pointers[i + 1] = pointers[i] + length;
                i++;
            }
        }

        R064CSR body = new R064CSR(nbRows, n, values, indices, pointers);

        return new OptimisationData(myColLower, myColUpper, myColVariables, myColIntegers, myVarColumns, myObjective, myObjectiveFactor, rowConstraints,
                rowLower, rowUpper, body, myEqualities);
    }

}
