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

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.ojalgo.array.ArrayR064;
import org.ojalgo.array.operation.IndexOf;
import org.ojalgo.equation.Equation;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.optimisation.convex.ConvexData;
import org.ojalgo.optimisation.integer.IntegerStrategy.CutConfiguration;
import org.ojalgo.optimisation.linear.SimplexStore.ColumnState;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Access2D;
import org.ojalgo.structure.Access2D.RowView;
import org.ojalgo.structure.Mutate1D;
import org.ojalgo.structure.Mutate2D;
import org.ojalgo.structure.Primitive1D;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.type.context.NumberContext;

/**
 * Revised simplex solver family, intended as the successor to {@link SimplexTableauSolver}.
 * <p>
 * Unlike the tableau solver, this family natively supports explicit finite lower and upper bounds on
 * variables. Non-basic variables are tracked at their lower bound, upper bound, or as unbounded via
 * {@link SimplexStore.ColumnState}. The basis inverse is maintained in factored form through a
 * {@link BasisRepresentation} rather than stored in an explicit tableau.
 * <p>
 * Concrete subclasses implement different simplex strategies:
 * <ul>
 * <li>{@link PhasedSimplexSolver} — dual phase-1 then primal phase-2 (the default and most general).
 * <li>{@link DualSimplexSolver} — pure dual simplex; requires dual feasibility (all variables bounded).
 * <li>{@link PrimalSimplexSolver} — pure primal simplex; requires an already feasible starting basis.
 * </ul>
 * This solver is selected by default when the {@link LinearSolver.Builder} has modified variable bounds, or
 * when {@link LinearSolver.Configuration#dual()} is explicitly requested.
 */
abstract class SimplexSolver extends LinearSolver {

    enum Direction {
        DECREASE, INCREASE, STAY;
    }

    /**
     * Enter to {@link ColumnState#BASIS} from either {@link ColumnState#LOWER}, {@link ColumnState#UPPER}, or
     * {@link ColumnState#UNBOUNDED}.
     * <p>
     * In case of a bound-switch nothing enters the basis. In such case this type declares "the switch" rather
     * than the enter-part of a normal basis-update.
     *
     * @author apete
     */
    static final class EnterInfo {

        private final int[] myExcluded;

        /**
         * The variable (indicated by {@link #index}) that will enter the basis, will either increase or
         * decrease when entering.
         */
        Direction direction = Direction.STAY;
        ColumnState from = ColumnState.BASIS;
        int index = -1;

        EnterInfo(final int[] excluded) {
            super();
            myExcluded = excluded;
        }

        @Override
        public boolean equals(final Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof EnterInfo other) || direction != other.direction || from != other.from || index != other.index) {
                return false;
            }
            return true;
        }

        @Override
        public int hashCode() {
            final int prime = 31;
            int result = 1;
            result = prime * result + (direction == null ? 0 : direction.hashCode());
            result = prime * result + (from == null ? 0 : from.hashCode());
            return prime * result + index;
        }

        @Override
        public String toString() {
            return this.column() + "(" + index + ") " + from + " " + direction;
        }

        int column() {
            return index >= 0 ? myExcluded[index] : index;
        }

        void column(final int column) {
            index = this.indexOf(column);
        }

        int indexOf(final int column) {
            return IndexOf.indexOf(myExcluded, column);
        }

        void reset() {
            index = -1;
            from = ColumnState.BASIS;
            direction = Direction.STAY;
        }

    }

    /**
     * Exit from {@link ColumnState#BASIS} to either {@link ColumnState#LOWER} or {@link ColumnState#UPPER}.
     * <p>
     * In case of a bound-switch nothing leaves the basis, and this type bears no meaning.
     *
     * @author apete
     */
    static final class ExitInfo {

        private final int[] myIncluded;

        /**
         * The variable (indicated by {@link #index}) that will exit the basis, will either increase or
         * decrease when exiting.
         */
        Direction direction = Direction.STAY;
        int index = -1;
        ColumnState to = ColumnState.BASIS;

        ExitInfo(final int[] included) {
            super();
            myIncluded = included;
        }

        @Override
        public boolean equals(final Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof ExitInfo other) || direction != other.direction || index != other.index || to != other.to) {
                return false;
            }
            return true;
        }

        @Override
        public int hashCode() {
            final int prime = 31;
            int result = 1;
            result = prime * result + (direction == null ? 0 : direction.hashCode());
            result = prime * result + index;
            return prime * result + (to == null ? 0 : to.hashCode());
        }

        @Override
        public String toString() {
            return this.column() + "(" + index + ") " + direction + " " + to;
        }

        int column() {
            return index >= 0 ? myIncluded[index] : index;
        }

        int indexOf(final int column) {
            return IndexOf.indexOf(myIncluded, column);
        }

        void reset() {
            index = -1;
            to = ColumnState.BASIS;
            direction = Direction.STAY;
        }

        int row() {
            return index;
        }

    }

    static final class IterDescr {

        final EnterInfo enter;
        final ExitInfo exit;

        IterDescr(final SimplexStore simplex) {
            super();
            enter = new EnterInfo(simplex.excluded);
            exit = new ExitInfo(simplex.included);
        }

        @Override
        public boolean equals(final Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof IterDescr other)) {
                return false;
            }
            if (enter == null) {
                if (other.enter != null) {
                    return false;
                }
            } else if (!enter.equals(other.enter)) {
                return false;
            }
            if (exit == null) {
                if (other.exit != null) {
                    return false;
                }
            } else if (!exit.equals(other.exit)) {
                return false;
            }
            return true;
        }

        @Override
        public int hashCode() {
            final int prime = 31;
            int result = 1;
            result = prime * result + (enter == null ? 0 : enter.hashCode());
            return prime * result + (exit == null ? 0 : exit.hashCode());
        }

        @Override
        public String toString() {
            if (this.isBasisUpdate()) {
                return exit.toString() + " -> " + enter.toString();
            } else if (this.isBoundFlip()) {
                return enter.toString() + " -> " + exit.to;
            } else {
                return "-";
            }
        }

        int column() {
            return enter.column();
        }

        /**
         * Normal basis update – one variable leaves the basis and another enters.
         */
        boolean isBasisUpdate() {
            return enter.index >= 0 && exit.index >= 0;
        }

        /**
         * Change from {@link ColumnState#LOWER} to {@link ColumnState#UPPER} or vice versa. (No change in
         * basis.)
         */
        boolean isBoundFlip() {
            return enter.index >= 0 && enter.direction != Direction.STAY && enter.direction == exit.direction;
        }

        boolean isNoOperation() {
            return !this.isBasisUpdate() && !this.isBoundFlip();
        }

        void markAsBoundFlip() {
            exit.reset();
            if (enter.direction == Direction.INCREASE) {
                exit.direction = Direction.INCREASE;
                exit.to = ColumnState.UPPER;
            } else {
                exit.direction = Direction.DECREASE;
                exit.to = ColumnState.LOWER;
            }
        }

        void reset() {
            exit.reset();
            enter.reset();
        }

        int row() {
            return exit.row();
        }

    }

    /**
     * Must be false. The simplex handles variable bounds natively, not as constraint rows, so adjusting them
     * would mean rescaling the variables themselves (column scaling is the store's equilibrator's job).
     * Bounds are passed directly into the simplex store's primal bound arrays, in model units.
     */
    private static final boolean ADJUSTED_BOUNDS = false;
    /**
     * Should constraint coefficients and right-hand-sides be read in their numerically-adjusted form? Row
     * scaling improves the conditioning of the constraint matrix the simplex factors.
     */
    private static final boolean ADJUSTED_CONSTRAINTS = true;
    /**
     * Should the objective's linear coefficients be read in their numerically-adjusted form? Scaling the cost
     * row keeps reduced-cost magnitudes within the simplex's absolute tolerances. The reported value and
     * reduced costs are un-scaled at the result boundary via
     * {@code LinearStructure.getObjectiveAdjustmentFactor()}.
     */
    private static final boolean ADJUSTED_OBJECTIVE = true;

    /**
     * Reduced costs this small count as zero – dual feasible, not worth entering.
     */
    private static final NumberContext COST = NumberContext.of(8);
    /**
     * Decides whether a basic variable outside its bounds counts as infeasible. Too loose and a marginally
     * infeasible problem is reported OPTIMAL; too tight and a valid solution's residuals are read as
     * infeasibility.
     */
    private static final NumberContext INFEASIBILITY = NumberContext.of(10);
    /**
     * Base size of the cost perturbation, see {@link #perturbCosts()}. Relative to the (scaled) reduced cost,
     * and at least 5 times the {@link #COST} tolerance.
     */
    private static final double PERTURBATION = 5E-7;
    /**
     * Elements of the pivot row (dual simplex) or column (primal simplex) this small are not pivots. In the
     * dual simplex such an element still enters, if there are no others, when together with the other small
     * elements it can remove the infeasibility, see {@link #judgeInfeasibility(ExitInfo)}. In the primal
     * simplex such an element still bounds a step of (almost) zero length, if no other element bounds the
     * step, see {@link #PIVOT_GROWTH}, and a step that would otherwise take its basic variable past its
     * bound, see {@link #PIVOT_BLOCKING}.
     */
    private static final NumberContext PIVOT = NumberContext.of(6);
    /**
     * A row of the primal pivot column, with an element small by {@link #PIVOT} but not small by this
     * relative to the largest element of the column (1e-8 relative), and not smaller than
     * {@link #PIVOT_FLOOR}, still bounds the step if the step that the other rows and the range of the
     * entering variable allow would take its basic variable past its bound by more than
     * {@link Optimisation.Options#feasibility}, as an unbounded step always does. The step it allows itself
     * must not be negative beyond the {@link #RATIO_RELAX} tolerance. When no other row bounds the step, it
     * must also not take a row whose element is too small to bound the step by these rules, and whose basic
     * variable is not already past its bound, past that bound by more than the feasibility tolerance.
     */
    private static final NumberContext PIVOT_BLOCKING = NumberContext.ofPrecision(9);
    /**
     * Elements of the primal pivot column smaller than this never bound the step, see {@link #PIVOT_GROWTH},
     * and elements of the dual pivot row smaller than this count as zero: they neither enter nor reach
     * anything, see {@link #judgeInfeasibility(ExitInfo)}. {@link SparseDecomposition} considers a basis with
     * a smaller pivot singular. Such an element is typically the rounding error of an element that is 0 – a
     * refactorisation can turn a row of zeros into a row of those – so it must not decide anything.
     */
    private static final double PIVOT_FLOOR = 1E-11;
    /**
     * A pivot must also be large relative to the largest element of the pivot column (primal simplex), or
     * relative to the largest element among the dual candidates, those that move the leaving variable towards
     * its bound (dual simplex), 1e-9 relative, no absolute tolerance. A dual candidate whose element is small
     * by {@link #PIVOT} must be large relative to the largest element of the whole pivot row. Smaller
     * elements neither limit the step nor become pivots, and in the dual simplex they count as zero. Without
     * a regular dual candidate the basis is refactorised (if it has been updated) and the iteration repeated,
     * before anything else is done (see {@link SimplexStore#refactorise()}). If this or {@link #PIVOT}
     * rejects all the primal rows that bound the step, the basis is refactorised the same way, and if it had
     * not been updated those rows are accepted after all. A row with an element small by {@link #PIVOT} is
     * accepted only if its element is not small by this as well, not smaller than {@link #PIVOT_FLOOR}, and
     * the step it allows (negative if its basic variable is already past the bound it exits to) is within the
     * {@link #RATIO_RELAX} tolerance of zero.
     */
    private static final NumberContext PIVOT_GROWTH = NumberContext.ofPrecision(10);
    /**
     * The most times {@link #iterateToOptimal(IterDescr, boolean)} follows dual iterations, that ended primal
     * feasible but not dual feasible, with primal iterations. After that the state stays FEASIBLE.
     */
    private static final int PRIMAL_ROUNDS = 10;
    /**
     * How far from its other bound a provisional bound is placed, see
     * {@link #placeAtProvisionalBound(int, double)}: this many times max(1, |other bound|). Too close and the
     * provisional bound is often still active when the iterations are done, too far and the values of the
     * basic variables lose accuracy.
     */
    private static final double PROVISIONAL_BOUND = 1E8;
    /**
     * Slack added to the primal ratio-test numerators, bounding how far a basic variable may drift outside
     * its bounds in a single pivot. Distinct from {@link #INFEASIBILITY}, which decides whether such a drift
     * counts as infeasible at all.
     */
    private static final NumberContext RATIO_RELAX = NumberContext.of(9);
    /**
     * The number of most recent states, see {@link SimplexStore#getStateHash()}, that the dual and primal
     * iteration loops remember, see {@link #isCycling()}.
     */
    private static final int RECENT_STATES = 32;
    /**
     * The dual and primal iteration loops end with state FAILED when more than this many of their iterations
     * ended in a state they had recently been in, see {@link #isCycling()}.
     */
    private static final int REPEATED_STATES = 100;
    /**
     * The dual iterations perturb the costs, see {@link #perturbCosts()}, once this many pivots have not
     * moved the dual objective forward. In phase 1 the costs are perturbed from the start. The primal
     * iterations perturb the bounds, see {@link #perturbBounds()}, after at least as many consecutive pivots
     * that did not move the primal solution as there are constraints. Long degenerate stretches that end by
     * themselves are common, and perturbing them makes the path longer.
     */
    private static final int STALLED_PIVOTS = 10;

    /**
     * Any variable declared integer, fixed or not, also in a relaxed model: then the LP is part of a
     * branch-and-bound, where its variables are updated, and no column singletons are substituted out.
     */
    private static boolean isAnyInteger(final ExpressionsBasedModel model) {
        for (Variable variable : model.getVariables()) {
            if (variable.isInteger()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Between 1 and 2 times {@link #PERTURBATION} times (1 + |value|), where the value is a reduced cost or a
     * bound. The factor in [1, 2) is a fixed pseudo-random function of the column index, so that equal values
     * become different, but the same problem is always perturbed the same way.
     */
    private static double perturbation(final int column, final double value) {

        long hash = (column + 1L) * 0x9E3779B97F4A7C15L;
        hash ^= hash >>> 31;
        hash *= 0xBF58476D1CE4E5B9L;
        hash ^= hash >>> 29;

        double factor = ONE + (hash >>> 11) * 0x1.0p-53;

        return PERTURBATION * (ONE + Math.abs(value)) * factor;
    }

    private static void setRow(final Mutate2D body, final int row, final int[] columns, final double[] coefficients) {
        for (int k = 0; k < columns.length; k++) {
            body.set(row, columns[k], coefficients[k]);
        }
    }

    static <S extends SimplexStore> S build(final ExpressionsBasedModel model, final Function<LinearStructure, S> factory) {
        return SimplexSolver.build(model, factory, false);
    }

    /**
     * Builds the simplex from the model's free variables and constraints. If no variable is integer, and the
     * solver will not be given other bounds than the model's, column singletons are substituted out first,
     * see {@link ColumnSingletons}.
     *
     * @param solverOnlyBounds The solver will be given bounds the model does not have, see
     *                         {@link ExpressionsBasedModel.IntegrationProperty#SOLVER_ONLY_BOUNDS}
     */
    static <S extends SimplexStore> S build(final ExpressionsBasedModel model, final Function<LinearStructure, S> factory, final boolean solverOnlyBounds) {

        Set<IntIndex> fixedVariables = model.getFixedVariables();
        List<Variable> freeVariables = model.getFreeVariables();

        int nbProbVars = freeVariables.size();

        double[] varLower = new double[nbProbVars];
        double[] varUpper = new double[nbProbVars];
        for (int j = 0; j < nbProbVars; j++) {
            Variable variable = freeVariables.get(j);
            varLower[j] = variable.getLowerLimit(ADJUSTED_BOUNDS, NEGATIVE_INFINITY);
            varUpper[j] = variable.getUpperLimit(ADJUSTED_BOUNDS, POSITIVE_INFINITY);
        }

        Expression objective = model.objective().compensate(fixedVariables);
        boolean negate = model.getOptimisationSense() == Optimisation.Sense.MAX;
        double[] cost = new double[nbProbVars];
        for (IntIndex key : objective.getLinearKeySet()) {
            double weight = objective.doubleValue(key, ADJUSTED_OBJECTIVE);
            cost[model.indexOfFreeVariable(key)] = negate ? -weight : weight;
        }

        List<Expression> constraints = model.constraints().map(constraint -> constraint.compensate(fixedVariables)).collect(Collectors.toList());
        int nbRows = constraints.size();

        int[][] rowColumns = new int[nbRows][];
        double[][] rowCoefficients = new double[nbRows][];
        double[] rowLower = new double[nbRows];
        double[] rowUpper = new double[nbRows];

        for (int r = 0; r < nbRows; r++) {
            Expression constraint = constraints.get(r);
            Set<IntIndex> keys = constraint.getLinearKeySet();
            int[] columns = new int[keys.size()];
            double[] coefficients = new double[keys.size()];
            int k = 0;
            for (IntIndex key : keys) {
                columns[k] = model.indexOfFreeVariable(key);
                coefficients[k] = constraint.doubleValue(key, ADJUSTED_CONSTRAINTS);
                k++;
            }
            rowColumns[r] = columns;
            rowCoefficients[r] = coefficients;
            if (constraint.isEqualityConstraint()) {
                rowLower[r] = rowUpper[r] = constraint.getUpperLimit(ADJUSTED_CONSTRAINTS, ZERO);
            } else {
                rowLower[r] = constraint.isLowerConstraint() ? constraint.getLowerLimit(ADJUSTED_CONSTRAINTS, NEGATIVE_INFINITY) : NEGATIVE_INFINITY;
                rowUpper[r] = constraint.isUpperConstraint() ? constraint.getUpperLimit(ADJUSTED_CONSTRAINTS, POSITIVE_INFINITY) : POSITIVE_INFINITY;
            }
        }

        ColumnSingletons singletons = solverOnlyBounds || SimplexSolver.isAnyInteger(model) ? null
                : ColumnSingletons.of(constraints, rowColumns, rowCoefficients, rowLower, rowUpper, cost, varLower, varUpper);

        int[] upperRows = new int[nbRows];
        int[] lowerRows = new int[nbRows];
        int[] equalRows = new int[nbRows];
        int nbUpConstr = 0;
        int nbLoConstr = 0;
        int nbEqConstr = 0;

        for (int r = 0; r < nbRows; r++) {
            if (singletons != null && singletons.isRemoved(r)) {
                continue;
            }
            Expression constraint = constraints.get(r);
            if (constraint.isEqualityConstraint()) {
                equalRows[nbEqConstr++] = r;
            } else {
                if (constraint.isLowerConstraint()) {
                    lowerRows[nbLoConstr++] = r;
                }
                if (constraint.isUpperConstraint()) {
                    upperRows[nbUpConstr++] = r;
                }
            }
        }

        int nbSlckVars = nbUpConstr + nbLoConstr;

        LinearStructure structure = new LinearStructure(true, nbUpConstr + nbLoConstr, nbEqConstr, nbProbVars, 0, 0, nbSlckVars);
        structure.columnSingletons = singletons;

        S simplex = factory.apply(structure);
        double[] lowerBounds = simplex.getLowerBounds();
        double[] upperBounds = simplex.getUpperBounds();

        Mutate2D mtrxA = simplex.constraintsBody();
        Mutate1D mtrxB = simplex.constraintsRHS();
        Mutate1D mtrxC = simplex.objective();

        for (int i = 0; i < nbUpConstr; i++) {
            int r = upperRows[i];
            SimplexSolver.setRow(mtrxA, i, rowColumns[r], rowCoefficients[r]);
            mtrxA.set(i, nbProbVars + i, ONE);
            mtrxB.set(i, rowUpper[r]);
            lowerBounds[nbProbVars + i] = ZERO;
            upperBounds[nbProbVars + i] = POSITIVE_INFINITY;
            structure.setConstraintMap(i, constraints.get(r), ConstraintType.UPPER, false, ADJUSTED_CONSTRAINTS);
        }

        for (int i = 0; i < nbLoConstr; i++) {
            int r = lowerRows[i];
            SimplexSolver.setRow(mtrxA, nbUpConstr + i, rowColumns[r], rowCoefficients[r]);
            mtrxA.set(nbUpConstr + i, nbProbVars + nbUpConstr + i, ONE);
            mtrxB.set(nbUpConstr + i, rowLower[r]);
            lowerBounds[nbProbVars + nbUpConstr + i] = NEGATIVE_INFINITY;
            upperBounds[nbProbVars + nbUpConstr + i] = ZERO;
            structure.setConstraintMap(nbUpConstr + i, constraints.get(r), ConstraintType.LOWER, true, ADJUSTED_CONSTRAINTS);
        }

        for (int i = 0; i < nbEqConstr; i++) {
            int r = equalRows[i];
            SimplexSolver.setRow(mtrxA, nbUpConstr + nbLoConstr + i, rowColumns[r], rowCoefficients[r]);
            mtrxA.set(nbUpConstr + nbLoConstr + i, nbProbVars + nbSlckVars + i, ONE);
            mtrxB.set(nbUpConstr + nbLoConstr + i, rowUpper[r]);
            lowerBounds[nbProbVars + nbSlckVars + i] = ZERO;
            upperBounds[nbProbVars + nbSlckVars + i] = ZERO;
            structure.setConstraintMap(nbUpConstr + nbLoConstr + i, constraints.get(r), ConstraintType.EQUALITY, false, ADJUSTED_CONSTRAINTS);
        }

        for (int i = 0; i < nbProbVars; i++) {
            lowerBounds[i] = varLower[i];
            upperBounds[i] = varUpper[i];
            structure.positivePartVariables[i] = model.indexOf(freeVariables.get(i));
        }

        if (singletons != null) {
            singletons.reduce(cost, lowerBounds, upperBounds);
        }

        structure.setObjectiveAdjustmentFactor(ADJUSTED_OBJECTIVE ? objective.getAdjustmentFactor() : ONE);
        for (int j = 0; j < nbProbVars; j++) {
            if (cost[j] != ZERO) {
                mtrxC.set(j, cost[j]);
            }
        }

        return simplex;
    }

    static Optimisation.Result doSolveConvexAsPrimal(final ConvexData<Double> convex, final Optimisation.Options options, final boolean zeroC) {

        int nbCvxVars = convex.countVariables();
        int nbCvxEqus = convex.countEqualityConstraints();
        int nbCvxInes = convex.countInequalityConstraints();

        MatrixStore<Double> cvxC = convex.getObjective().getLinearFactors(true);
        MatrixStore<Double> cvxBE = convex.getBE();
        MatrixStore<Double> cvxBI = convex.getBI();

        LinearStructure structure = new LinearStructure(false, nbCvxInes, nbCvxEqus, nbCvxVars, 0, 0, nbCvxInes);

        SimplexStore store = SimplexStore.newStoreFactory(options).apply(structure);

        double[] lb = store.getLowerBounds();
        double[] ub = store.getUpperBounds();
        for (int j = 0; j < nbCvxVars; j++) {
            lb[j] = NEGATIVE_INFINITY;
            ub[j] = POSITIVE_INFINITY;
        }
        for (int j = 0; j < nbCvxInes; j++) {
            lb[nbCvxVars + j] = ZERO;
            ub[nbCvxVars + j] = POSITIVE_INFINITY;
        }
        for (int j = 0; j < structure.nbArti; j++) {
            lb[nbCvxVars + nbCvxInes + j] = ZERO;
            ub[nbCvxVars + nbCvxInes + j] = ZERO;
        }

        Mutate2D constrBody = store.constraintsBody();
        Mutate1D constrRHS = store.constraintsRHS();
        Mutate1D objective = store.objective();

        if (!zeroC) {
            for (int j = 0; j < nbCvxVars; j++) {
                objective.set(j, -cvxC.doubleValue(j));
            }
        }

        for (RowView<Double> rowAI : convex.getRowsAI()) {
            rowAI.nonzeros().forEach(nz -> constrBody.set(rowAI.row(), nz.index(), nz.doubleValue()));
            constrBody.set(rowAI.row(), nbCvxVars + rowAI.row(), ONE);
            constrRHS.set(rowAI.row(), cvxBI.doubleValue(rowAI.row()));
        }

        for (RowView<Double> rowAE : convex.getRowsAE()) {
            rowAE.nonzeros().forEach(nz -> constrBody.set(nbCvxInes + rowAE.row(), nz.index(), nz.doubleValue()));
            constrRHS.set(nbCvxInes + rowAE.row(), cvxBE.doubleValue(rowAE.row()));
        }

        for (int j = 0; j < nbCvxEqus; j++) {
            constrBody.set(nbCvxInes + j, nbCvxVars + nbCvxInes + j, ONE);
        }

        LinearSolver solver = store.newPhasedSimplexSolver(options);

        Result result = solver.solve();
        Access1D<?> multiplierNumbers = result.getDualSolution().map(Supplier::get).get();

        State retState = result.getState();

        double retValue = result.getValue();

        Primitive1D retSolution = new Primitive1D() {

            @Override
            public double doubleValue(final int index) {
                return result.doubleValue(index);
            }

            @Override
            public void set(final int index, final double value) {
                throw new IllegalArgumentException();
            }

            @Override
            public int size() {
                return nbCvxVars;
            }

        };

        Primitive1D retMultipliers = new Primitive1D() {

            @Override
            public double doubleValue(final int index) {
                if (index < nbCvxEqus) {
                    return multiplierNumbers.doubleValue(nbCvxInes + index);
                } else {
                    return multiplierNumbers.doubleValue(index - nbCvxEqus);
                }
            }

            @Override
            public void set(final int index, final double value) {
                throw new IllegalArgumentException();
            }

            @Override
            public int size() {
                return nbCvxEqus + nbCvxInes;
            }

        };

        Optimisation.Result retVal = new Optimisation.Result(retState, retValue, retSolution);
        retVal.withDualSolution(() -> retMultipliers);
        return retVal;
    }

    /**
     * Set by {@link #testDualEnterRatio}, when no regular candidate enters: the number of candidates, regular
     * or with elements that are small only by {@link #PIVOT}, first in the ratio cache, and how far they can
     * move the exit variable together, the sum of their elements times their ranges.
     */
    private int myFallbackCount = 0;
    private double myFallbackReach = ZERO;
    /**
     * Where the dual simplex concluded INFEASIBLE: the basis position (row) of a basic variable outside its
     * bounds that no non-basic variable can bring back, or -1. That row of the basis inverse is a dual ray,
     * an infeasibility certificate, see {@link #extractDualMultipliers()}.
     */
    private int myFarkasRow = -1;
    /**
     * +1 if the basic variable at {@link #myFarkasRow} is below its lower bound, -1 if it is above its upper
     * bound.
     */
    private double myFarkasSign = ZERO;
    /**
     * Set by {@link #walkDualEnter(EnterInfo, int, double, boolean)}: the number of candidates, first in the
     * ratio cache, that switch bounds.
     */
    private int myFlipCount = 0;
    /**
     * The values of the basic variables have been updated by primal iterations, or for variables that
     * switched bounds in dual iterations, since they were last recomputed, see
     * {@link #isRecomputedInfeasible()}.
     */
    private boolean myIncrementallyUpdated = false;
    /**
     * Reused across solves. {@link IterDescr} only captures the (stable, lifetime-fixed) {@code excluded}
     * /{@code included} arrays of the store, so a single instance can be {@code reset()} and reused every
     * {@link #prepareToIterate(boolean)} instead of allocating one per solve — cuts per-B&B-node GC pressure.
     * Lazily created on first use.
     */
    private IterDescr myIteration = null;
    /**
     * See {@link #isCycling()} and {@link #forgetStates()}.
     */
    private int myNbRepeatedStates = 0;
    private long myNbStates = 0L;
    /**
     * The bounds of the variables flagged here are perturbed, see {@link #perturbBounds()}, and their
     * unperturbed bounds are kept in the other two arrays, to be restored by {@link #restoreBounds()}. Sized
     * to the number of variables, allocated lazily on first use.
     */
    private boolean[] myPerturbedBounds = null;
    private int myPerturbedCount = 0;
    private double[] myPerturbedLower = null;
    private double[] myPerturbedUpper = null;
    /**
     * Set by {@link #testPrimalExitRatio}: the step is unbounded only because {@link #PIVOT} or
     * {@link #PIVOT_GROWTH} rejected rows that bound it, rows that are accepted when the test is not strict.
     */
    private boolean myPivotLimited = false;
    /**
     * For each variable, 0 if it has no provisional bound, see {@link #placeAtProvisionalBound(int, double)},
     * otherwise the distance from its other bound: positive if the provisional bound replaced an infinite
     * upper bound, negative if it replaced an infinite lower bound. Allocated lazily.
     */
    private double[] myProvisional = null;
    /**
     * For each variable with a provisional bound: its finite bound on the other side, unshifted, as it was
     * when the provisional bound was placed. Restored exactly by {@link #releaseProvisionalBound(int)} –
     * computing it back from the provisional bound would lose its low order digits. Allocated with
     * {@link #myProvisional}.
     */
    private double[] myProvisionalFinite = null;
    /**
     * For each variable with a provisional bound: has it been reversed, see
     * {@link #reverseProvisionalBound(int)}? Allocated with {@link #myProvisional}.
     */
    private boolean[] myProvisionalReversed = null;
    /**
     * The number of variables with a provisional bound, see {@link #myProvisional}.
     */
    private int myProvisionalCount = 0;
    /**
     * Did the dual iterations end infeasible with a certificate that involves a variable at its provisional
     * bound, see {@link #isProvisionalInCertificate(ExitInfo)}?
     */
    private boolean myProvisionalInCertificate = false;
    /**
     * Scratch storage shared between the two passes of the Harris ratio tests. Pass 1 fills these arrays for
     * every valid candidate; pass 2 reads them sequentially. {@code myRatioCacheRelaxed} is used to apply the
     * growth limit after pass 1. Sized to fit either {@code excluded.length} (dual enter test) or
     * {@code included.length} (primal exit test). Allocated lazily on first use.
     * <p>
     * {@code myRatioCacheExitDirection[k]} encodes the (direction, destination) pair for the cached row in
     * {@link #testPrimalExitRatio}: {@code true} = exit variable INCREASEs to its UPPER bound, {@code false}
     * = exit variable DECREASEs to its LOWER bound.
     */
    private boolean[] myRatioCacheExitDirection;
    private int[] myRatioCacheIdx;
    private double[] myRatioCacheRelaxed;
    private double[] myRatioCacheScale;
    private ColumnState[] myRatioCacheState;
    private double[] myRatioCacheTrueRatio;
    /**
     * The {@link #RECENT_STATES} most recent states, see {@link #isCycling()}, as a ring buffer.
     */
    private final long[] myRecentStates = new long[RECENT_STATES];
    /**
     * Variables that the primal iterations do not choose to enter, because their pivot made the basis
     * singular, and how many they are, see {@link #reject(IterDescr)}. Sized to the number of variables,
     * allocated lazily on first use.
     */
    private boolean[] myRejected = null;
    private int myRejectedCount = 0;
    /**
     * All the candidates to enter had been rejected, and are candidates again, see
     * {@link #resetRejected(boolean)}. Until the next pivot, a pivot that makes the basis singular is final.
     */
    private boolean myRejectedExhausted = false;

    /**
     * The simplex data structure (tableau) the algorithm operates on.
     */
    private final SimplexStore mySimplex;

    SimplexSolver(final Optimisation.Options solverOptions, final SimplexStore simplexStore) {
        super(solverOptions);
        mySimplex = simplexStore;
    }

    @Override
    public boolean fixVariable(final int index, final double value) {
        return this.updateRange(index, value, value);
    }

    @Override
    public final Collection<Equation> generateCutCandidates(final boolean[] integer, final CutConfiguration configuration) {

        NumberContext integralityTolerance = options.integer().getIntegralityTolerance();

        return mySimplex.generateCutCandidates(integer, integralityTolerance, configuration.fractionality, configuration.relaxation);
    }

    @Override
    public Optional<ExpressionsBasedModel.EntityMap> getEntityMap() {
        return mySimplex.structure.isEntityMap() ? Optional.of(mySimplex.structure) : Optional.empty();
    }

    /**
     * {@inheritDoc}
     * <p>
     * Refused (returns {@code false}, nothing is modified) after a failed run: the basis where an INFEASIBLE
     * (dual unbounded) or otherwise failed run stopped is no starting point for a warm re-solve. The dual
     * simplex has moved along a ray, the basic values are huge and the tableau/factorisation is poorly
     * conditioned, and a re-solve from there typically ends with a spurious INFEASIBLE or garbage. The caller
     * should rebuild the solver instead.
     * <p>
     * Refused also for a variable in a row that was removed when a column singleton was substituted out, see
     * {@link ColumnSingletons}. The substitution depends on its bounds.
     * <p>
     * The range may be tightened or loosened, also to infinity. The next solve continues from where the last
     * one ended. If a non-basic variable loses the bound it was at, the basis is neither primal nor dual
     * feasible, and that solve does both phases, starting from that basis.
     */
    @Override
    public boolean updateRange(final int index, final double lower, final double upper) {

        ColumnSingletons singletons = mySimplex.structure.columnSingletons;

        if (state.isFailure() || singletons != null && singletons.isInvolved(index)) {
            return false;
        }

        boolean changed = mySimplex.updateRange(index, lower, upper);

        if (changed) {

            this.invalidateCache();

            if (state.isSuccess() && mySimplex.isExcluded(index) && !this.moveToBound(index)) {
                state = State.UNEXPLORED;
            } else if (state.isOptimal()) {
                state = State.APPROXIMATE;
            }
        }

        return true;
    }

    private void ensureRatioCacheCapacity(final int needed) {
        if (myRatioCacheIdx == null || myRatioCacheIdx.length < needed) {
            myRatioCacheIdx = new int[needed];
            myRatioCacheRelaxed = new double[needed];
            myRatioCacheScale = new double[needed];
            myRatioCacheTrueRatio = new double[needed];
            myRatioCacheState = new ColumnState[needed];
            myRatioCacheExitDirection = new boolean[needed];
        }
    }

    /**
     * Those of the LP's constraints, followed by those of the rows removed by {@link ColumnSingletons}.
     */
    private Access1D<?> extractMultipliers() {

        ColumnSingletons singletons = mySimplex.structure.columnSingletons;

        int nbConstraints = mySimplex.structure.countConstraints() + (singletons != null ? singletons.countSubstitutions() : 0);

        return new Access1D<Double>() {

            @Override
            public double doubleValue(final int index) {
                return SimplexSolver.this.getDualMultiplier(index);
            }

            @Override
            public Double get(final long index) {
                return Double.valueOf(this.doubleValue(index));
            }

            @Override
            public int size() {
                return nbConstraints;
            }

            @Override
            public String toString() {
                return Access1D.toString(this);
            }
        };
    }

    /**
     * The solution in model units, the variables substituted out by {@link ColumnSingletons} included.
     */
    private double[] extractRecoveredSolution() {
        double[] solution = this.extractSolution();
        mySimplex.unscaleSolution(solution);
        mySimplex.structure.columnSingletons.recoverSolution(solution);
        return solution;
    }

    private double[] extractSolution() {
        return mySimplex.extractSolution();
    }

    private double extractValue() {
        return mySimplex.extractValue();
    }

    /**
     * The candidates passed by {@link #walkDualEnter(EnterInfo, int, double, boolean)}, first in the ratio
     * cache, switch to their other bound.
     */
    private void flipBounds() {

        if (myFlipCount > 0) {
            myIncrementallyUpdated = true;
        }

        int[] excluded = mySimplex.excluded;

        for (int k = 0; k < myFlipCount; k++) {
            int j = excluded[myRatioCacheIdx[k]];
            if (myRatioCacheState[k] == ColumnState.LOWER) {
                mySimplex.setToUpper(j);
            } else {
                mySimplex.setToLower(j);
            }
        }

        if (myFlipCount > 0 && this.isLogDebug()) {
            this.log("Switched bounds of {} candidates", myFlipCount);
        }
    }

    /**
     * Called when an iteration loop starts: no states are recent, and none have been repeated.
     */
    private void forgetStates() {
        myNbRepeatedStates = 0;
        myNbStates = 0L;
    }

    private boolean getDualExitCandidate(final IterDescr iteration) {

        if (iteration != null && this.isLogDebug()) {
            this.log();
            this.log("getDualExitCandidate");
        }

        boolean retVal = false;

        boolean printable = mySimplex.isPrintable();

        ExitInfo exit = null;
        if (iteration != null) {
            exit = iteration.exit;
        }

        double largest = MACHINE_SMALLEST;
        int[] included = mySimplex.included;
        for (int ji = included.length - 1; ji >= 0; ji--) {
            int j = included[ji];

            double candidate = mySimplex.getInfeasibility(ji);
            double weight = mySimplex.edgeWeights[ji];
            double score = (candidate * candidate) / weight;

            if (printable && this.isLogDebug()) {
                this.log(1, "{}({}) {}", j, ji, candidate);
            }

            if (score > largest && !INFEASIBILITY.isZero(candidate)) {

                if (exit != null) {

                    exit.index = ji;

                    if (candidate > ZERO) {
                        exit.direction = Direction.DECREASE;
                        exit.to = ColumnState.UPPER;
                    } else {
                        exit.direction = Direction.INCREASE;
                        exit.to = ColumnState.LOWER;
                    }

                    if (this.isLogDebug()) {
                        this.log(2, "{}/{}={} => {}", candidate, weight, score, exit);
                    }
                }

                largest = score;
                retVal = true;
            }
        }

        if (iteration != null && this.isLogDebug()) {
            this.log("==>> {}", exit);
        }

        return retVal;
    }

    private double[] getLowerBounds() {

        double[] retVal = new double[mySimplex.n];

        for (int j = 0; j < retVal.length; j++) {
            retVal[j] = mySimplex.getOriginalLowerBound(j);
        }

        return retVal;
    }

    private boolean getPrimalEnterCandidate(final IterDescr iteration) {

        if (iteration != null && this.isLogDebug()) {
            this.log();
            this.log("getPrimalEnterCandidate");
        }

        boolean retVal = false;

        boolean printable = mySimplex.isPrintable();

        EnterInfo enter = null;
        if (iteration != null) {
            enter = iteration.enter;
        }

        int n = mySimplex.structure.countVariables();
        double largest = MACHINE_SMALLEST;
        int[] excluded = mySimplex.excluded;
        for (int je = 0; je < excluded.length; je++) {
            int j = excluded[je];
            if (j < n && (myRejectedCount == 0 || !myRejected[j])) {

                ColumnState columnState = mySimplex.getColumnState(j);
                double candidate = mySimplex.getReducedCost(je);
                double weight = mySimplex.edgeWeights[je];
                double score = (candidate * candidate) / weight;

                if (printable && this.isLogDebug()) {
                    this.log(1, "{}({}) {} @ {}", j, je, candidate, columnState);
                }

                if (score > largest && !COST.isZero(candidate)) {

                    if (candidate <= ZERO && columnState != ColumnState.UPPER) {

                        if (enter != null) {

                            enter.index = je;
                            enter.from = columnState;
                            enter.direction = Direction.INCREASE;

                            if (this.isLogDebug()) {
                                this.log(2, "{}/{}={} => {}", candidate, weight, score, enter);
                            }
                        }

                        largest = score;
                        retVal = true;

                    } else if (candidate >= ZERO && columnState != ColumnState.LOWER) {

                        if (enter != null) {

                            enter.index = je;
                            enter.from = columnState;
                            enter.direction = Direction.DECREASE;

                            if (this.isLogDebug()) {
                                this.log(2, "{}/{}={} => {}", candidate, weight, score, enter);
                            }
                        }

                        largest = score;
                        retVal = true;
                    }
                }
            }
        }

        if (iteration != null && this.isLogDebug()) {
            this.log("==>> {}", enter);
        }

        return retVal;
    }

    private double[] getUpperBounds() {

        double[] retVal = new double[mySimplex.n];

        for (int j = 0; j < retVal.length; j++) {
            retVal[j] = mySimplex.getOriginalUpperBound(j);
        }

        return retVal;
    }

    /**
     * Called after each counted iteration of the dual and primal iteration loops. The current state, see
     * {@link SimplexStore#getStateHash()}, is compared with the {@link #RECENT_STATES} most recent ones, and
     * then becomes one of them.
     *
     * @return true if, since the loop started, more than {@link #REPEATED_STATES} iterations ended in a state
     *         that was among the recent ones
     */
    private boolean isCycling() {

        long hash = mySimplex.getStateHash();

        for (int k = 0, limit = (int) Math.min(myNbStates, RECENT_STATES); k < limit; k++) {
            if (myRecentStates[k] == hash) {
                myNbRepeatedStates++;
                break;
            }
        }

        myRecentStates[(int) (myNbStates++ % RECENT_STATES)] = hash;

        return myNbRepeatedStates > REPEATED_STATES;
    }

    /**
     * INFEASIBLE, but not concluded by the dual simplex: there is no certificate, no dual multipliers and no
     * reduced gradients.
     */
    private boolean isInfeasibleWithoutCertificate() {
        return state == State.INFEASIBLE && myFarkasRow < 0;
    }

    /**
     * When no regular candidate enters, see {@link #testDualEnterRatio(IterDescr)}. The value of the basic
     * variable at the exit row is recomputed from the original right-hand side b, as y b - sum(a_j x_j),
     * where y is that row of the basis inverse, a_j the elements of the pivot row and x_j the values of the
     * non-basic variables. Its distance to the violated bound, the infeasibility, is judged relative to the
     * size of the terms, sum(|y_i b_i|) + sum(|a_j x_j|), at least 1, by {@link #INFEASIBILITY}. Over their
     * ranges r_j, the candidates can reduce it by at most sum(|a_j| r_j).
     *
     * @return {@link State#FEASIBLE} if the infeasibility is only rounding error, {@link State#INFEASIBLE} if
     *         the candidates can not remove it (then the row of the basis inverse is an infeasibility
     *         certificate), otherwise null: one of them enters
     */
    private State judgeInfeasibility(final ExitInfo exit) {

        double value = ZERO;
        double magnitude = ZERO;

        Primitive1D inverseRow = mySimplex.sliceInverseRow(exit.index);
        for (int i = 0; i < mySimplex.m; i++) {
            double term = inverseRow.doubleValue(i) * mySimplex.getOriginalRHS(i);
            value += term;
            magnitude += Math.abs(term);
        }

        int[] excluded = mySimplex.excluded;
        int[] candidates = mySimplex.getDualDirectionIndices();
        int nbCandidates = mySimplex.countDualDirection();
        for (int k = 0; k < nbCandidates; k++) {
            int je = candidates != null ? candidates[k] : k;
            int j = excluded[je];

            ColumnState columnState = mySimplex.getColumnState(j);
            double x = ZERO;
            if (columnState == ColumnState.LOWER) {
                x = mySimplex.getOriginalLowerBound(j);
            } else if (columnState == ColumnState.UPPER) {
                x = mySimplex.getOriginalUpperBound(j);
            }

            if (x != ZERO) {
                double term = mySimplex.getCurrentElement(exit, je) * x;
                value -= term;
                magnitude += Math.abs(term);
            }
        }

        int basic = exit.column();
        double infeasibility;
        if (exit.direction == Direction.INCREASE) {
            infeasibility = mySimplex.getOriginalLowerBound(basic) - value;
        } else {
            infeasibility = value - mySimplex.getOriginalUpperBound(basic);
        }

        if (INFEASIBILITY.isSmall(Math.max(ONE, magnitude), Math.max(ZERO, infeasibility))) {
            return State.FEASIBLE;
        }

        double margin = infeasibility - myFallbackReach;
        if (margin > ZERO && !INFEASIBILITY.isSmall(Math.max(ONE, magnitude + myFallbackReach), margin)) {
            return State.INFEASIBLE;
        }

        return null;
    }

    private void logCurrentState() {

        this.log();
        this.log("{} iteration {}, partition {}", state, this.countIterations(), mySimplex.toString());

        double[] lb = this.getLowerBounds();
        this.log("LB: {}", lb);
        double[] x = this.extractSolution();
        this.log(" X: {}", x);
        double[] ub = this.getUpperBounds();
        this.log("UB: {}", ub);

        for (int j = 0; j < x.length; j++) {
            if (lb[j] > x[j] || ub[j] < x[j]) {
                this.log("!!! {} < {} < {}", lb[j], x[j], ub[j]);
            }
        }

        if (mySimplex.isPrintable() && mySimplex instanceof Access2D<?>) {
            this.log(Arrays.toString(mySimplex.included), (Access2D<?>) mySimplex);
        } else {
            this.log(Arrays.toString(mySimplex.included));
        }
    }

    /**
     * The range of a non-basic variable has changed: move it to the bound it is at, or, if it was free
     * (unbounded) and no longer is, to the nearest of its bounds.
     *
     * @return false if there is no longer a bound where it is at
     */
    private boolean moveToBound(final int index) {

        double lower = mySimplex.getLowerBound(index);
        double upper = mySimplex.getUpperBound(index);

        ColumnState columnState = mySimplex.getColumnState(index);

        if (columnState == ColumnState.UNBOUNDED) {
            if (!Double.isFinite(lower) && !Double.isFinite(upper)) {
                return true;
            }
            columnState = Math.abs(lower) <= Math.abs(upper) ? ColumnState.LOWER : ColumnState.UPPER;
        }

        if (columnState == ColumnState.LOWER && Double.isFinite(lower)) {
            mySimplex.setToLower(index);
            return true;
        } else if (columnState == ColumnState.UPPER && Double.isFinite(upper)) {
            mySimplex.setToUpper(index);
            return true;
        } else {
            return false;
        }
    }

    /**
     * The iterations ended infeasible, with a certificate that involves a variable at its provisional bound,
     * see {@link #isProvisionalInCertificate(ExitInfo)}, or unbounded, with some variable at its provisional
     * bound (then the values of the solution may be too large to be accurate). Then phase 1 is redone the
     * other way, for the variables at their provisional bounds: they are moved to their original bounds and
     * given modified (phase 1) costs that keep the basis dual feasible. All provisional bounds are removed,
     * and the iterations continue as from the start of phase 1.
     */
    private void abandonProvisionalBounds(final IterDescr iteration) {

        myProvisionalInCertificate = false;

        int[] reverse = mySimplex.getExcludedReverseMap();
        double[] modified = new double[mySimplex.excluded.length];
        boolean[] modify = new boolean[mySimplex.excluded.length];

        for (int col = 0; col < myProvisional.length; col++) {
            if (myProvisional[col] != ZERO) {
                if (this.isAtProvisionalBound(col)) {
                    int je = reverse[col];
                    double reducedCost = mySimplex.getReducedCost(je);
                    modified[je] = myProvisional[col] > ZERO ? Math.max(ONE, reducedCost) : Math.min(NEG, reducedCost);
                    modify[je] = true;
                    if (!myProvisionalReversed[col]) {
                        this.moveFromProvisionalBound(col);
                    }
                }
                this.releaseProvisionalBound(col);
            }
        }

        mySimplex.recomputeBasicSolution();

        if (!mySimplex.isPhase1()) {
            mySimplex.phase1FromObjective();
        }
        for (int je = 0; je < modify.length; je++) {
            if (modify[je]) {
                mySimplex.shiftCost(je, modified[je] - mySimplex.getReducedCost(je));
            }
        }

        if (this.isLogDebug()) {
            this.log("Provisional bounds abandoned");
        }

        state = State.APPROXIMATE;
        myFarkasRow = -1;

        this.doDualIterations(iteration, true);

        this.switchToPhase2();

        this.doPrimalIterations(iteration, true, true);

        if (state.isOptimal() && (!this.verifyPrimalFeasibility() || this.isRecomputedInfeasible())) {
            state = State.APPROXIMATE;
            this.iterateToOptimal(iteration, true);
        }
    }

    /**
     * Moves the variable, non-basic at its (not reversed) provisional bound, to its other bound. The values
     * of the basic variables follow, as when the dual iterations flip a bound.
     */
    private void moveFromProvisionalBound(final int col) {
        if (myProvisional[col] > ZERO) {
            mySimplex.setToLower(col);
        } else {
            mySimplex.setToUpper(col);
        }
    }

    /**
     * Moves the bounds of the basic variables outwards, so that the primal steps are non-zero. Artificial and
     * fixed variables, and those already perturbed, are left as they are. The unperturbed bounds are kept,
     * and must be restored, see {@link #restoreBounds()}. The values of the basic variables then may be
     * outside their (unperturbed) bounds, by about the size of the perturbation, and dual iterations finish
     * the job.
     */
    private void perturbBounds() {

        if (myPerturbedBounds == null) {
            myPerturbedBounds = new boolean[mySimplex.n];
            myPerturbedLower = new double[mySimplex.n];
            myPerturbedUpper = new double[mySimplex.n];
        }

        int[] included = mySimplex.included;
        for (int i = 0; i < included.length; i++) {
            int j = included[i];

            double lower = mySimplex.getLowerBound(j);
            double upper = mySimplex.getUpperBound(j);

            if (myPerturbedBounds[j] || mySimplex.isArtificial(j) || lower >= upper) {
                continue;
            }

            myPerturbedBounds[j] = true;
            myPerturbedLower[j] = lower;
            myPerturbedUpper[j] = upper;
            myPerturbedCount++;

            if (Double.isFinite(lower)) {
                lower -= SimplexSolver.perturbation(j, lower);
            }
            if (Double.isFinite(upper)) {
                upper += SimplexSolver.perturbation(j, upper);
            }
            mySimplex.setBounds(j, lower, upper);
        }
    }

    /**
     * Moves the costs of the non-basic variables away from zero, in the direction that keeps the basis dual
     * feasible, so that the dual steps are non-zero. Fixed variables are left as they are.
     * <p>
     * Phase-1 costs are perturbed in place. Otherwise a copy of the original costs is installed as the
     * phase-1 objective and perturbed, and removing it restores the original costs. The basis may then not be
     * dual feasible, by about the size of the perturbation, and primal iterations finish the job.
     *
     * @return true if a copy of the original costs was installed
     */
    private boolean perturbCosts() {

        boolean install = !mySimplex.isPhase1();
        if (install) {
            mySimplex.phase1FromObjective();
        }

        int[] excluded = mySimplex.excluded;
        for (int je = 0; je < excluded.length; je++) {
            int j = excluded[je];

            if (mySimplex.isArtificial(j) || (mySimplex.getRange(j) <= ZERO)) {
                continue;
            }

            ColumnState columnState = mySimplex.getColumnState(j);
            if (columnState == ColumnState.LOWER) {
                mySimplex.shiftCost(je, SimplexSolver.perturbation(j, mySimplex.getReducedCost(je)));
            } else if (columnState == ColumnState.UPPER) {
                mySimplex.shiftCost(je, -SimplexSolver.perturbation(j, mySimplex.getReducedCost(je)));
            }
        }

        return install;
    }

    /**
     * A primal pivot made the basis singular – typically a pivot that is tiny relative to the other elements
     * of its column, in a badly scaled model. Undo it, if the store can, see
     * {@link SimplexStore#undoPivot(IterDescr)}, and do not choose the entering variable again until there
     * are no other candidates. When there are none, the rejected variables are candidates again, and the next
     * pivot that makes the basis singular is final.
     *
     * @return true if the pivot was undone
     */
    private boolean reject(final IterDescr iteration) {

        if (myRejectedExhausted || !mySimplex.undoPivot(iteration)) {
            return false;
        }

        if (myRejected == null) {
            myRejected = new boolean[mySimplex.n];
        }

        myRejected[iteration.enter.column()] = true;
        myRejectedCount++;

        mySimplex.resetEdgeWeights();

        return true;
    }

    /**
     * All rejected variables are candidates to enter again, see {@link #reject(IterDescr)}.
     *
     * @param exhausted true if they are because there are no other candidates
     * @return true if there were any rejected variables
     */
    private boolean resetRejected(final boolean exhausted) {

        myRejectedExhausted = exhausted;

        if (myRejectedCount == 0) {
            return false;
        }

        Arrays.fill(myRejected, false);
        myRejectedCount = 0;

        return true;
    }

    /**
     * The range of the variable, but infinite when it is not at its provisional bound, see
     * {@link #placeAtProvisionalBound(int, double)}: a variable may move away from its provisional bound, but
     * not to it. Then a non-basic variable at its other bound can not switch to the provisional bound, it
     * must enter the basis – as if there was no provisional bound.
     */
    private double getReachableRange(final int col) {
        if (myProvisionalCount > 0 && myProvisional[col] != ZERO && !myProvisionalReversed[col] && !this.isAtProvisionalBound(col)) {
            return POSITIVE_INFINITY;
        }
        return mySimplex.getRange(col);
    }

    /**
     * Does the infeasibility certificate, the exit row, involve a variable at its (not reversed) provisional
     * bound – does it have a nonzero element there? Then the certificate may not hold without the provisional
     * bound, also if the element is too small to pivot on.
     */
    private boolean isProvisionalInCertificate(final ExitInfo exit) {

        int[] excluded = mySimplex.excluded;
        int[] candidates = mySimplex.getDualDirectionIndices();
        int nbCandidates = mySimplex.countDualDirection();

        for (int k = 0; k < nbCandidates; k++) {
            int je = candidates != null ? candidates[k] : k;
            int j = excluded[je];
            if (myProvisional[j] != ZERO && !myProvisionalReversed[j] && this.isAtProvisionalBound(j) && mySimplex.getCurrentElement(exit, je) != ZERO) {
                return true;
            }
        }

        return false;
    }

    /**
     * Is any variable non-basic at its provisional bound (reversed or not)?
     */
    private boolean isAnyAtProvisionalBound() {
        for (int col = 0; col < myProvisional.length; col++) {
            if (myProvisional[col] != ZERO && this.isAtProvisionalBound(col)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Is the variable non-basic at its provisional bound (reversed or not)?
     */
    private boolean isAtProvisionalBound(final int col) {
        boolean upper = myProvisional[col] > ZERO != myProvisionalReversed[col];
        return mySimplex.getColumnState(col) == (upper ? ColumnState.UPPER : ColumnState.LOWER);
    }

    /**
     * Removes the provisional bound of the variable – its bound on that side is infinite again. The bound
     * on the other side is restored exactly, see {@link #myProvisionalFinite}, also when the provisional
     * bound was reversed, see {@link #reverseProvisionalBound(int)}, and if the variable is at it, it is
     * placed exactly there. A variable must not be at a (not reversed) provisional bound, see
     * {@link #moveFromProvisionalBound(int)}. Then the values of the basic variables must be recomputed.
     */
    private void releaseProvisionalBound(final int col) {

        if (myProvisional[col] > ZERO) {
            mySimplex.resetBounds(col, myProvisionalFinite[col], POSITIVE_INFINITY);
        } else {
            mySimplex.resetBounds(col, NEGATIVE_INFINITY, myProvisionalFinite[col]);
        }

        myProvisional[col] = ZERO;
        myProvisionalReversed[col] = false;
        myProvisionalCount--;
    }

    /**
     * The variable is non-basic at its provisional bound, with a reduced cost that wants it further out. The
     * provisional bound is reversed: the variable stays where it is, but that is now its bound on the other
     * side, and on this side it has no bound. Then the variable can enter the basis and move further out with
     * primal iterations, or show that the problem is unbounded. The original bound on the other side is
     * restored by {@link #releaseProvisionalBound(int)}.
     */
    private void reverseProvisionalBound(final int col) {

        if (myProvisional[col] > ZERO) {
            mySimplex.setBounds(col, mySimplex.getUpperBound(col), POSITIVE_INFINITY);
            mySimplex.lower(col);
        } else {
            mySimplex.setBounds(col, NEGATIVE_INFINITY, mySimplex.getLowerBound(col));
            mySimplex.upper(col);
        }

        myProvisionalReversed[col] = true;
    }

    /**
     * Restores the bounds that {@link #perturbBounds()} perturbed, and recomputes the values of the basic
     * variables. They may then be outside their bounds.
     */
    private void restoreBounds() {

        if (myPerturbedCount == 0) {
            return;
        }

        for (int j = 0; j < myPerturbedBounds.length; j++) {
            if (myPerturbedBounds[j]) {
                mySimplex.setBounds(j, myPerturbedLower[j], myPerturbedUpper[j]);
                myPerturbedBounds[j] = false;
            }
        }
        myPerturbedCount = 0;

        mySimplex.recomputeBasicSolution();
    }

    /**
     * Swaps two ratio cache entries.
     */
    private void swapRatioCache(final int k1, final int k2) {

        if (k1 == k2) {
            return;
        }

        int idx = myRatioCacheIdx[k1];
        myRatioCacheIdx[k1] = myRatioCacheIdx[k2];
        myRatioCacheIdx[k2] = idx;

        double relaxed = myRatioCacheRelaxed[k1];
        myRatioCacheRelaxed[k1] = myRatioCacheRelaxed[k2];
        myRatioCacheRelaxed[k2] = relaxed;

        double scale = myRatioCacheScale[k1];
        myRatioCacheScale[k1] = myRatioCacheScale[k2];
        myRatioCacheScale[k2] = scale;

        double trueRatio = myRatioCacheTrueRatio[k1];
        myRatioCacheTrueRatio[k1] = myRatioCacheTrueRatio[k2];
        myRatioCacheTrueRatio[k2] = trueRatio;

        ColumnState state = myRatioCacheState[k1];
        myRatioCacheState[k1] = myRatioCacheState[k2];
        myRatioCacheState[k2] = state;
    }

    /**
     * The bound flipping ratio test, see {@link #walkDualEnter(EnterInfo, int, double, boolean)}, among the
     * regular candidates: those with elements that are small neither by {@link #PIVOT} nor by
     * {@link #PIVOT_GROWTH}. If none enters, because there are none or because they can all switch bounds
     * without removing the infeasibility, they are kept together with the candidates with elements that are
     * small only by {@link #PIVOT}, see {@link #judgeInfeasibility(ExitInfo)}. Elements smaller than
     * {@link #PIVOT_FLOOR} are no candidates at all.
     *
     * @return true if a regular candidate enters
     */
    private boolean testDualEnterRatio(final IterDescr iteration) {

        if (this.isLogDebug()) {
            this.log();
            this.log("testDualEnterRatio");
        }

        boolean printable = mySimplex.isPrintable();

        ExitInfo exit = iteration.exit;
        Direction exitDirection = exit.direction;

        double tolerance = COST.getAbsoluteError();

        int n = mySimplex.structure.countVariables();
        int[] excluded = mySimplex.excluded;
        int[] candidates = mySimplex.getDualDirectionIndices();
        int nbCandidates = mySimplex.countDualDirection();

        this.ensureRatioCacheCapacity(excluded.length);

        // Pass 1: cache the candidates that move the exit variable towards its bound (idx, scale, relaxed
        // ratio, trueRatio, state), where the relaxed ratio is (gap + tolerance) / |denom|, and find the
        // largest of their elements as well as the largest element of the row.
        int cachedCount = 0;
        double largest = ZERO;
        double largestInRow = ZERO;

        for (int k = 0; k < nbCandidates; k++) {
            int je = candidates != null ? candidates[k] : k;
            int j = excluded[je];
            if (j >= n) {
                continue;
            }
            // A fixed variable can not move, so it does not limit the dual step
            double range = mySimplex.getRange(j);
            if ((range <= ZERO)) {
                continue;
            }

            double denom = mySimplex.getCurrentElement(exit, je);
            double scale = Math.abs(denom);
            largestInRow = Math.max(largestInRow, scale);
            if (scale < PIVOT_FLOOR) {
                continue;
            }

            ColumnState columnState = mySimplex.getColumnState(j);
            double relaxed;
            double trueRatio;

            if (columnState == ColumnState.UNBOUNDED) {
                relaxed = ZERO;
                trueRatio = ZERO;
            } else {
                double numer = mySimplex.getReducedCost(je);
                double gap = ZERO;
                boolean valid = false;

                if (exitDirection == Direction.INCREASE) {
                    if (columnState == ColumnState.LOWER && denom < ZERO) {
                        gap = numer;
                        valid = true;
                    } else if (columnState == ColumnState.UPPER && denom > ZERO) {
                        gap = -numer;
                        valid = true;
                    }
                } else if (exitDirection == Direction.DECREASE) {
                    if (columnState == ColumnState.LOWER && denom > ZERO) {
                        gap = numer;
                        valid = true;
                    } else if (columnState == ColumnState.UPPER && denom < ZERO) {
                        gap = -numer;
                        valid = true;
                    }
                }

                if (!valid) {
                    continue;
                }

                relaxed = Math.max(ZERO, gap + tolerance) / scale;
                trueRatio = Math.max(ZERO, gap) / scale;
            }

            if (printable && this.isLogDebug()) {
                this.log(1, "{}({}) relaxed = {}", j, je, relaxed);
            }

            largest = Math.max(largest, scale);

            myRatioCacheIdx[cachedCount] = je;
            myRatioCacheRelaxed[cachedCount] = relaxed;
            myRatioCacheScale[cachedCount] = scale;
            myRatioCacheTrueRatio[cachedCount] = trueRatio;
            myRatioCacheState[cachedCount] = columnState;
            cachedCount++;
        }

        // The regular candidates first in the cache, then those with elements that are small only by PIVOT
        int nbRegular = 0;
        for (int k = 0; k < cachedCount; k++) {
            double scale = myRatioCacheScale[k];
            if (!PIVOT.isZero(scale) && !PIVOT_GROWTH.isSmall(largest, scale)) {
                this.swapRatioCache(k, nbRegular++);
            }
        }
        int nbUsable = nbRegular;
        for (int k = nbRegular; k < cachedCount; k++) {
            if (!PIVOT_GROWTH.isSmall(largestInRow, myRatioCacheScale[k])) {
                this.swapRatioCache(k, nbUsable++);
            }
        }

        double infeasibility = Math.abs(mySimplex.getInfeasibility(exit.index));

        if (this.walkDualEnter(iteration.enter, nbRegular, infeasibility, false)) {
            myFallbackCount = 0;
            myFallbackReach = ZERO;
            return true;
        }

        double reach = ZERO;
        for (int k = 0; k < nbUsable; k++) {
            reach += myRatioCacheScale[k] * this.getReachableRange(excluded[myRatioCacheIdx[k]]);
        }
        myFallbackCount = nbUsable;
        myFallbackReach = reach;

        if (this.isLogDebug()) {
            this.log("==>> none enters, {} candidates ({} regular) reaching {}", nbUsable, nbRegular, reach);
        }

        return false;
    }

    /**
     * @param strict true: rows with elements small by {@link #PIVOT} or by {@link #PIVOT_GROWTH} do not bound
     *               the step, except as described at {@link #PIVOT_BLOCKING}; false: some more of them do,
     *               see {@link #PIVOT_GROWTH}
     */
    private boolean testPrimalExitRatio(final IterDescr iteration, final boolean strict) {

        if (this.isLogDebug()) {
            this.log();
            this.log("testPrimalExitRatio");
        }

        boolean printable = mySimplex.isPrintable();

        EnterInfo enter = iteration.enter;
        ExitInfo exit = iteration.exit;
        Direction enterDirection = enter.direction;

        double range = this.getReachableRange(enter.column());
        double tolerance = RATIO_RELAX.getAbsoluteError();

        int[] included = mySimplex.included;
        int[] candidates = mySimplex.getPrimalDirectionIndices();
        int nbCandidates = mySimplex.countPrimalDirection();

        this.ensureRatioCacheCapacity(included.length);

        // Pass 1: find the largest element of the column, and cache the candidates (idx, scale, relaxed ratio,
        // trueRatio, exit-to-upper), where the relaxed ratio is (gap + tolerance) / |denom|.
        int cachedCount = 0;
        double largest = ZERO;

        for (int k = nbCandidates - 1; k >= 0; k--) {
            int ji = candidates != null ? candidates[k] : k;
            double denom = mySimplex.getCurrentElement(ji, enter);
            double scale = Math.abs(denom);
            largest = Math.max(largest, scale);
            if (denom == ZERO) {
                continue;
            }

            double numer;
            boolean exitDirection;

            if (enterDirection == Direction.INCREASE) {
                if (denom < ZERO) {
                    numer = mySimplex.getUpperGap(ji);
                    exitDirection = true;
                } else {
                    numer = mySimplex.getLowerGap(ji);
                    exitDirection = false;
                }
            } else if (enterDirection == Direction.DECREASE) {
                if (denom < ZERO) {
                    numer = mySimplex.getLowerGap(ji);
                    exitDirection = false;
                } else {
                    numer = mySimplex.getUpperGap(ji);
                    exitDirection = true;
                }
            } else {
                throw new IllegalStateException();
            }

            double relaxed = (numer + tolerance) / scale;
            double trueRatio = numer / scale;

            if (printable && this.isLogDebug()) {
                this.log(1, "{}({}) relaxed = {}", included[ji], ji, relaxed);
            }

            myRatioCacheIdx[cachedCount] = ji;
            myRatioCacheRelaxed[cachedCount] = relaxed;
            myRatioCacheScale[cachedCount] = scale;
            myRatioCacheTrueRatio[cachedCount] = trueRatio;
            myRatioCacheExitDirection[cachedCount] = exitDirection;
            cachedCount++;
        }

        // The relaxed step that the rows passing both pivot limits allow, capped at the entering variable's range
        double thetaRegular = range;
        for (int k = 0; k < cachedCount; k++) {
            double scale = myRatioCacheScale[k];
            if (!PIVOT.isZero(scale) && !PIVOT_GROWTH.isSmall(largest, scale) && myRatioCacheRelaxed[k] < thetaRegular) {
                thetaRegular = myRatioCacheRelaxed[k];
            }
        }
        double feasibility = options.feasibility.epsilon();

        // Without a regular row that bounds the step, the step that a row with a small element allows can be
        // very long. It must not take a row that is not past its bound, but whose element is too small to bound
        // the step, past its bound.
        double thetaIgnored = POSITIVE_INFINITY;
        if (!Double.isFinite(thetaRegular)) {
            for (int k = 0; k < cachedCount; k++) {
                double scale = myRatioCacheScale[k];
                if (PIVOT.isZero(scale) && (scale < PIVOT_FLOOR || PIVOT_GROWTH.isSmall(largest, scale) || PIVOT_BLOCKING.isSmall(largest, scale))) {
                    double infeasibility = mySimplex.getInfeasibility(myRatioCacheIdx[k]);
                    double past = myRatioCacheExitDirection[k] ? infeasibility : -infeasibility;
                    if (past <= ZERO) {
                        thetaIgnored = Math.min(thetaIgnored, myRatioCacheTrueRatio[k] + feasibility / scale);
                    }
                }
            }
        }

        // Keep the cached candidates that pass the pivot limits (PIVOT absolute, PIVOT_GROWTH relative to the
        // largest element of the column), or that PIVOT_BLOCKING keeps, and compute the relaxed minimum
        // theta_max over them, capped at the entering variable's range.
        double thetaMax = range;
        int nbKept = 0;
        boolean rejectedBounding = false;

        for (int k = 0; k < cachedCount; k++) {
            double relaxed = myRatioCacheRelaxed[k];
            double scale = myRatioCacheScale[k];
            boolean small = PIVOT.isZero(scale);
            boolean growth = PIVOT_GROWTH.isSmall(largest, scale);
            boolean blocking = false;
            if (small) {
                if (growth || scale < PIVOT_FLOOR) {
                    continue;
                }
                // The step, negative if the exit variable is already past the bound it exits to (gaps are >= 0)
                double infeasibility = mySimplex.getInfeasibility(myRatioCacheIdx[k]);
                double past = myRatioCacheExitDirection[k] ? infeasibility : -infeasibility;
                double step = myRatioCacheTrueRatio[k] - past / scale;
                // Would the step the other rows allow, infinite if none of them bounds it, take the exit variable
                // past its bound?
                blocking = step >= -tolerance && !PIVOT_BLOCKING.isSmall(largest, scale) && (thetaRegular - myRatioCacheTrueRatio[k]) * scale > feasibility
                        && myRatioCacheTrueRatio[k] <= thetaIgnored;
                if (!blocking && Math.abs(step) > tolerance) {
                    continue;
                }
            }
            if (strict && (small || growth) && !blocking) {
                rejectedBounding |= Double.isFinite(relaxed);
                continue;
            }
            if (relaxed < thetaMax) {
                thetaMax = relaxed;
            }
            myRatioCacheIdx[nbKept] = myRatioCacheIdx[k];
            myRatioCacheScale[nbKept] = myRatioCacheScale[k];
            myRatioCacheTrueRatio[nbKept] = myRatioCacheTrueRatio[k];
            myRatioCacheExitDirection[nbKept] = myRatioCacheExitDirection[k];
            nbKept++;
        }
        myPivotLimited = rejectedBounding && !Double.isFinite(thetaMax);

        if (thetaMax >= range) {

            if (Double.isFinite(thetaMax)) {

                if (this.isLogDebug()) {
                    this.log("Bound switch!");
                }

                iteration.markAsBoundFlip();
            }
            // If thetaMax is non-finite, no candidate provides a bounded step:
            // the entering direction is unbounded. Caller will set State.UNBOUNDED.

            if (this.isLogDebug()) {
                this.log("==>> {}", exit);
            }

            return iteration.isBoundFlip();
        }

        // Pass 2: among kept rows with true ratio <= thetaMax, pick the largest |denom|.
        double bestScale = -ONE;

        for (int k = 0; k < nbKept; k++) {
            double scale = myRatioCacheScale[k];
            if (myRatioCacheTrueRatio[k] <= thetaMax && scale > bestScale) {
                bestScale = scale;
                exit.index = myRatioCacheIdx[k];
                if (myRatioCacheExitDirection[k]) {
                    exit.direction = Direction.INCREASE;
                    exit.to = ColumnState.UPPER;
                } else {
                    exit.direction = Direction.DECREASE;
                    exit.to = ColumnState.LOWER;
                }

                if (this.isLogDebug()) {
                    this.log(2, "{} (scale {}) => {}", myRatioCacheTrueRatio[k], scale, exit);
                }
            }
        }

        if (this.isLogDebug()) {
            this.log("==>> {}", exit);
        }

        return exit.index >= 0 || iteration.isBoundFlip();
    }

    private void update(final IterDescr iteration) {

        if (iteration.isBasisUpdate()) {

            if (this.isLogDebug()) {
                this.log();
                this.log("Pivoting: {}", iteration);
                this.log("==>> Row: {}, Exit: {}, Column/Enter: {}.", iteration.exit.index, iteration.exit.column(), iteration.enter.column());
                this.log("Cost={}, Pivot1={}, Pivot2={}, RHS={}, Inf={}", mySimplex.getReducedCost(iteration.enter.index),
                        mySimplex.getCurrentElement(iteration.exit, iteration.enter.index), mySimplex.getCurrentElement(iteration.exit.index, iteration.enter),
                        mySimplex.getCurrentRHS(iteration.exit.row()), mySimplex.getInfeasibility(iteration.exit.index));
            }

            mySimplex.pivot(iteration);

            mySimplex.calculateIteration(iteration);

        } else if (iteration.isBoundFlip()) {

            if (this.isLogDebug()) {
                this.log();
                this.log("Switching bounds: {}", iteration.enter);
                this.log("==>> Column: {}.", iteration.enter.column());
            }

            int j = iteration.enter.column();

            ColumnState from = iteration.enter.from;
            if (from == ColumnState.LOWER) {
                mySimplex.setToUpper(j);
            } else if (from == ColumnState.UPPER) {
                mySimplex.setToLower(j);
            } else if (from == ColumnState.UNBOUNDED) {
                state = State.UNBOUNDED;
            } else {
                throw new IllegalStateException();
            }

        } else if (this.isLogDebug()) {
            this.log();
            this.log("No update operation!");
        }

    }

    /**
     * Do all non-basic variables' reduced costs have the right sign, by the tolerance pricing uses
     * ({@link #COST})? Violations are logged.
     */
    private boolean verifyDualFeasibility() {

        boolean retVal = true;

        double epsilon = COST.getAbsoluteError();

        for (int je = 0, limit = mySimplex.excluded.length; je < limit; je++) {
            int j = mySimplex.excluded[je];

            if (mySimplex.isArtificial(j)) {
                continue;
            }

            ColumnState state = mySimplex.getColumnState(j);

            double rc = mySimplex.getReducedCost(je);
            double lb = mySimplex.getLowerBound(j);
            double ub = mySimplex.getUpperBound(j);

            switch (state) {
                case LOWER:
                    if (rc < -epsilon) {
                        this.log("!DF {}({}) {}, but {} and [{},{}]", j, je, state, rc, lb, ub);
                        retVal = false;
                    }
                    break;

                case UPPER:
                    if (rc > epsilon) {
                        this.log("!DF {}({}) {}, but {} and [{},{}]", j, je, state, rc, lb, ub);
                        retVal = false;
                    }
                    break;

                case UNBOUNDED:
                    // No reduced cost constraints for unbounded variables
                    break;

                default:
                    throw new IllegalStateException("Unexpected ColumnState for variable " + j + ": " + state);
            }
        }

        return retVal;
    }

    /**
     * The bound flipping ratio test, with Harris' tolerance, over the first count cached candidates. In order
     * of their ratios, bunches of candidates are passed: those with a true ratio not above the smallest
     * relaxed ratio of the remaining candidates. Passing a bunch reduces the slope of the dual objective,
     * initially the infeasibility of the exit variable, by sum(|a_j| r_j), where a_j are the elements and r_j
     * the ranges of the candidates. In the first bunch that would make the slope non-positive, the candidate
     * with the largest element enters, and the candidates of the bunches before it switch bounds, see
     * {@link #flipBounds()}. Those are first in the cache. Ratios that overflow are in the last bunch, and
     * candidates with a ratio or element that is not a number can not enter.
     *
     * @param force What to do if every bunch can be passed: true to let the last one decide the entering
     *              variable anyway, false to return false
     * @return true if a candidate enters
     */
    private boolean walkDualEnter(final EnterInfo enter, final int count, final double infeasibility, final boolean force) {

        int[] excluded = mySimplex.excluded;

        myFlipCount = 0;

        double slope = infeasibility;
        int first = 0;

        while (first < count) {

            double thetaMax = POSITIVE_INFINITY;
            for (int k = first; k < count; k++) {
                double relaxed = myRatioCacheRelaxed[k];
                if (relaxed < thetaMax) {
                    thetaMax = relaxed;
                }
            }

            // The bunch, moved to [first, limit)
            int limit = first;
            int best = -1;
            double bestScale = -ONE;
            double reduction = ZERO;
            for (int k = first; k < count; k++) {
                if (myRatioCacheTrueRatio[k] <= thetaMax) {
                    this.swapRatioCache(k, limit);
                    double scale = myRatioCacheScale[limit];
                    reduction += scale * this.getReachableRange(excluded[myRatioCacheIdx[limit]]);
                    if (scale > bestScale) {
                        bestScale = scale;
                        best = limit;
                    }
                    limit++;
                }
            }

            if (best < 0) {
                return false;
            }

            if (slope - reduction > ZERO && (limit < count || !force)) {
                if (limit == count) {
                    return false;
                }
                slope -= reduction;
                first = limit;
                continue;
            }

            myFlipCount = first;

            ColumnState columnState = myRatioCacheState[best];
            enter.index = myRatioCacheIdx[best];
            enter.from = columnState;
            enter.direction = columnState == ColumnState.UPPER ? Direction.DECREASE : Direction.INCREASE;

            if (this.isLogDebug()) {
                this.log("==>> {} (scale {}), switching {}", enter, bestScale, myFlipCount);
            }

            return true;
        }

        return false;
    }

    final SimplexSolver basis(final int[] basis) {
        mySimplex.resetBasis(basis);
        state = State.UNEXPLORED;
        return this;
    }

    /**
     * If the iterations stall the costs are perturbed, see {@link #perturbCosts()}. Original costs are back
     * in place on return, phase-1 costs remain perturbed. If they cycle, see {@link #isCycling()}, the costs
     * are perturbed, and if they still cycle the state is set to FAILED.
     */
    final void doDualIterations(final IterDescr iteration, final boolean resetEdgeWeights) {

        if (options.validate) {
            this.verifyDualFeasibility();
        }

        if (resetEdgeWeights) {
            mySimplex.resetEdgeWeights();
        }

        boolean perturbed = false;
        boolean installed = false;
        int nbStalled = 0;
        int stallLimit = mySimplex.isPhase1() ? 0 : STALLED_PIVOTS;

        this.forgetStates();

        boolean done = false;
        while (this.isIterationAllowed() && !done) {

            if (!perturbed && nbStalled >= stallLimit) {
                installed = this.perturbCosts();
                perturbed = true;
            }

            iteration.reset();

            if (mySimplex.isBasisSingular()) {

                state = State.FAILED;

            } else if (this.getDualExitCandidate(iteration)) {

                mySimplex.calculateDualDirection(iteration.exit);

                boolean pivot = this.testDualEnterRatio(iteration);

                if (!pivot) {

                    if (mySimplex.refactorise()) {
                        // Redo the iteration with the refactorised basis
                        continue;
                    }

                    State verdict = this.judgeInfeasibility(iteration.exit);

                    if (verdict == State.FEASIBLE) {
                        state = State.FEASIBLE;
                        done = true;
                    } else if (verdict == State.INFEASIBLE) {
                        state = State.INFEASIBLE;
                        myProvisionalInCertificate = myProvisionalCount > 0 && this.isProvisionalInCertificate(iteration.exit);
                        myFarkasRow = iteration.exit.index;
                        myFarkasSign = iteration.exit.direction == Direction.INCREASE ? ONE : NEG;
                    } else {
                        double infeasibility = Math.abs(mySimplex.getInfeasibility(iteration.exit.index));
                        pivot = this.walkDualEnter(iteration.enter, myFallbackCount, infeasibility, true);
                        if (!pivot) {
                            state = State.FAILED;
                        }
                    }
                }

                if (pivot) {

                    if (iteration.isBasisUpdate()) {
                        mySimplex.calculatePrimalDirection(iteration.enter);
                        if (!mySimplex.isPivotAccurate(iteration) && mySimplex.refactorise()) {
                            // Redo the iteration with the refactorised basis
                            continue;
                        }
                    }

                    // The dual step goes forward if this is positive
                    double reducedCost = mySimplex.getReducedCost(iteration.enter.index);
                    ColumnState from = iteration.enter.from;
                    double gap = from == ColumnState.LOWER ? reducedCost : from == ColumnState.UPPER ? -reducedCost : ZERO;

                    if (!perturbed) {
                        if (gap <= COST.getAbsoluteError()) {
                            nbStalled++;
                        }
                    } else if (gap < ZERO) {
                        // A reduced cost of the wrong sign, within tolerance, is shifted to zero, so that the
                        // dual step is zero rather than negative
                        mySimplex.shiftCost(iteration.enter.index, -reducedCost);
                    }

                    this.flipBounds();

                    if (iteration.isBasisUpdate()) {
                        mySimplex.updateDualEdgeWeights(iteration);
                    }

                    this.update(iteration);

                    this.incrementIterationsCount();

                    if (this.isCycling()) {
                        if (perturbed) {
                            state = State.FAILED;
                        } else {
                            // Perturb the costs, at the next iteration, before giving up
                            nbStalled = stallLimit;
                            this.forgetStates();
                        }
                    }
                }

            } else {

                state = State.FEASIBLE;
                done = true;
            }

            if (this.isLogDebug() && mySimplex.isPrintable()) {
                this.logCurrentState();
            }

            if (options.validate) {
                this.verifyDualFeasibility();
            }
        }

        if (installed) {
            // Back to the original costs
            mySimplex.removePhase1();
        }
    }

    /**
     * If the iterations cycle, see {@link #isCycling()}, the state is set to FAILED.
     *
     * @param perturbBounds true if the bounds may be perturbed, see {@link #perturbBounds()}, when the
     *                      iterations stall. They are restored before returning, and the values of the basic
     *                      variables may then be outside their bounds. Only a revised store can recompute
     *                      them, and only the caller can then continue with dual iterations.
     */
    final void doPrimalIterations(final IterDescr iteration, final boolean resetEdgeWeights, final boolean perturbBounds) {

        if (options.validate) {
            this.verifyPrimalFeasibility();
        }

        if (resetEdgeWeights) {
            mySimplex.resetEdgeWeights();
        }

        this.forgetStates();
        this.resetRejected(false);

        boolean perturbable = perturbBounds && mySimplex instanceof RevisedStore;
        int nbStalled = 0;
        int stallLimit = Math.max(STALLED_PIVOTS, mySimplex.m);

        boolean done = false;
        while (this.isIterationAllowed() && !done) {

            iteration.reset();

            if (mySimplex.isBasisSingular()) {

                state = State.FAILED;

            } else if (this.getPrimalEnterCandidate(iteration) || this.resetRejected(true) && this.getPrimalEnterCandidate(iteration)) {

                mySimplex.calculatePrimalDirection(iteration.enter);

                boolean bounded = this.testPrimalExitRatio(iteration, true);
                if (!bounded && myPivotLimited && !mySimplex.refactorise()) {
                    bounded = this.testPrimalExitRatio(iteration, false);
                }

                if (bounded) {

                    if (iteration.isBasisUpdate()) {

                        mySimplex.calculateDualDirection(iteration.exit);
                        if (!mySimplex.isPivotAccurate(iteration) && mySimplex.refactorise()) {
                            // Redo the iteration with the refactorised basis
                            continue;
                        }
                        mySimplex.updatePrimalEdgeWeights(iteration);

                        ExitInfo exit = iteration.exit;
                        double gap = exit.to == ColumnState.UPPER ? mySimplex.getUpperGap(exit.index) : mySimplex.getLowerGap(exit.index);
                        nbStalled = gap <= RATIO_RELAX.getAbsoluteError() ? nbStalled + 1 : 0;
                    }

                    this.update(iteration);

                    if (iteration.isBasisUpdate()) {
                        if (mySimplex.isBasisSingular() && this.reject(iteration)) {
                            // Try another entering variable
                            continue;
                        }
                        myRejectedExhausted = false;
                    }

                    myIncrementallyUpdated = true;

                    this.incrementIterationsCount();

                    if (perturbable && nbStalled >= stallLimit) {
                        this.perturbBounds();
                        nbStalled = 0;
                    }

                    if (this.isCycling()) {
                        state = State.FAILED;
                    }

                } else if (!myPivotLimited) {

                    state = State.UNBOUNDED;
                }

            } else {

                state = State.OPTIMAL;
                done = true;
            }

            if (this.isLogDebug() && mySimplex.isPrintable()) {
                this.logCurrentState();
            }

            if (options.validate) {
                this.verifyPrimalFeasibility();
            }
        }

        this.resetRejected(false);
        this.restoreBounds();
    }

    /**
     * When the dual simplex concluded INFEASIBLE, a dual ray instead: the direction in which the dual
     * multipliers can move without bound, staying dual feasible while the dual objective grows without bound.
     * It does not depend on the objective. Along it the reduced gradients change in the direction of
     * {@link #extractReducedGradients()}, and those are 0 for every variable whose bounds play no part in the
     * infeasibility. All NaN when INFEASIBLE was concluded some other way (crossing bounds).
     */
    @Override
    double[] extractDualMultipliers() {

        double[] duals = this.extractDualMultipliersOfLP();

        ColumnSingletons singletons = mySimplex.structure.columnSingletons;

        if (singletons == null || this.isInfeasibleWithoutCertificate()) {
            return duals;
        }

        double[] removed = singletons.recoverDuals(this.extractRecoveredSolution(), this.extractReducedGradientsOfLP(),
                mySimplex.structure.getObjectiveAdjustmentFactor(), state == State.INFEASIBLE);

        double[] retVal = Arrays.copyOf(duals, duals.length + removed.length);
        System.arraycopy(removed, 0, retVal, duals.length, removed.length);
        return retVal;
    }

    /**
     * When the dual simplex concluded INFEASIBLE, the direction in which the reduced gradients change along
     * the dual ray of {@link #extractDualMultipliers()} instead.
     */
    @Override
    double[] extractReducedGradients() {

        double[] gradients = this.extractReducedGradientsOfLP();

        ColumnSingletons singletons = mySimplex.structure.columnSingletons;

        if (singletons != null && !this.isInfeasibleWithoutCertificate()) {
            singletons.recoverDuals(this.extractRecoveredSolution(), gradients, mySimplex.structure.getObjectiveAdjustmentFactor(), state == State.INFEASIBLE);
        }

        return gradients;
    }

    /**
     * Those of the LP's constraints, as {@link #extractDualMultipliers()} but without the rows removed by
     * {@link ColumnSingletons}.
     */
    private double[] extractDualMultipliersOfLP() {
        double[] duals = new double[mySimplex.m];
        if (state != State.INFEASIBLE) {
            mySimplex.extractDualValues(duals);
        } else if (myFarkasRow >= 0) {
            mySimplex.extractInverseRow(myFarkasRow, duals);
            for (int i = 0; i < duals.length; i++) {
                duals[i] *= myFarkasSign;
            }
        } else {
            Arrays.fill(duals, NaN);
            return duals;
        }
        for (int i = 0; i < duals.length; i++) {
            if (mySimplex.structure.isConstraintNegated(i)) {
                duals[i] = -duals[i];
            }
        }
        mySimplex.unscaleDuals(duals);
        return duals;
    }

    /**
     * As {@link #extractReducedGradients()}, but those of the LP: not corrected for the substitutions of
     * {@link ColumnSingletons}.
     */
    private double[] extractReducedGradientsOfLP() {
        double[] gradients = new double[mySimplex.n];
        if (state != State.INFEASIBLE) {
            mySimplex.extractReducedCosts(gradients);
        } else if (myFarkasRow >= 0) {
            mySimplex.extractTableauRow(myFarkasRow, gradients);
            for (int j = 0; j < gradients.length; j++) {
                gradients[j] *= myFarkasSign;
            }
        } else {
            Arrays.fill(gradients, NaN);
            return gradients;
        }
        mySimplex.unscaleReducedCosts(gradients);
        // Map reduced costs back to model space: the objective was scaled by the adjustment factor when the
        // simplex was built, so the reduced costs come out scaled by the same factor.
        double objectiveScale = mySimplex.structure.getObjectiveAdjustmentFactor();
        if (objectiveScale != ONE) {
            for (int j = 0; j < gradients.length; j++) {
                gradients[j] /= objectiveScale;
            }
        }
        return gradients;
    }

    /**
     * With state INFEASIBLE the reduced gradient and the dual multipliers are those of the infeasibility
     * certificate, and without a certificate there are none.
     */
    final Result extractResult() {

        double[] solution = this.extractSolution();
        mySimplex.unscaleSolution(solution);

        double value = this.extractValue();

        ColumnSingletons singletons = mySimplex.structure.columnSingletons;
        if (singletons != null) {
            value += singletons.recoverSolution(solution);
        }

        // The objective was scaled by the adjustment factor at build time, so the value is in scaled units.
        // Divide by the factor to report the value in model space (consistent with the solution, reduced
        // costs and dual multipliers, which are all mapped back to model space).
        value /= mySimplex.structure.getObjectiveAdjustmentFactor();

        Result result = Optimisation.Result.of(value, state, solution);

        if (this.isLogDebug()) {
            this.log();
            this.log("{} {} {}", value, state, mySimplex.toString());
            this.log("LB: {}", this.getLowerBounds());
            this.log(" X: {}", solution);
            this.log("UB: {}", this.getUpperBounds());
        }

        if (this.isInfeasibleWithoutCertificate()) {
            return result;
        }

        result = result.withReducedGradient(() -> ArrayR064.wrap(this.extractReducedGradients()));

        if (singletons != null) {
            return result.withDualValues(singletons.extend(mySimplex.structure.constraints, ADJUSTED_CONSTRAINTS), this::extractMultipliers);
        } else if (mySimplex.structure.isEntityMap()) {
            return result.withDualValues(mySimplex.structure.constraints, this::extractMultipliers);
        } else {
            return result.withDualSolution(this::extractMultipliers);
        }
    }

    final boolean isDualFeasible() {
        return !this.getPrimalEnterCandidate(null);
    }

    /**
     * Bounds that cross (lower above upper) make the problem infeasible, and neither the primal nor the dual
     * iterations can ever resolve that: a basic variable with crossed bounds stays infeasible whatever the
     * pivots, so the dual simplex would cycle. Checked before iterating.
     */
    final boolean isInfeasibleByCrossedBounds() {
        if (mySimplex.isAnyBoundCrossed()) {
            state = State.INFEASIBLE;
            myFarkasRow = -1;
            return true;
        }
        return false;
    }

    final boolean isPrimalFeasible() {
        return !this.getDualExitCandidate(null);
    }

    /**
     * When the state is OPTIMAL and {@link #myIncrementallyUpdated}: the values of the basic variables are
     * recomputed, if the store can, see {@link SimplexStore#recomputeBasicSolution()}. Are they outside their
     * bounds, see {@link #verifyPrimalFeasibility()}? If so the state is set to APPROXIMATE.
     */
    final boolean isRecomputedInfeasible() {

        if (!state.isOptimal() || !myIncrementallyUpdated) {
            return false;
        }

        mySimplex.recomputeBasicSolution();
        myIncrementallyUpdated = false;

        if (this.verifyPrimalFeasibility()) {
            return false;
        }

        state = State.APPROXIMATE;
        return true;
    }

    /**
     * Dual iterations, and when they end primal feasible, primal iterations unless the basis is already dual
     * feasible, at most {@link #PRIMAL_ROUNDS} times. Repeated while {@link #isRecomputedInfeasible()}.
     */
    final void iterateToOptimal(final IterDescr iteration, final boolean resetEdgeWeights) {

        boolean reset = resetEdgeWeights;
        int nbPrimalRounds = 0;

        do {

            this.doDualIterations(iteration, reset);
            reset = true;

            if (state.isFeasible()) {
                if (this.isDualFeasible()) {
                    state = State.OPTIMAL;
                } else if (nbPrimalRounds++ < PRIMAL_ROUNDS) {
                    // Primal feasible but (marginally) not dual feasible - finish with primal iterations
                    // rather than reporting a merely FEASIBLE point
                    this.doPrimalIterations(iteration, true, true);
                }
            }

        } while (this.isRecomputedInfeasible());
    }

    /**
     * For a non-basic variable with one finite bound, whose cost points to the other, missing, bound: a
     * provisional bound there, {@link #PROVISIONAL_BOUND} away, and the variable at it. Then the starting
     * point is dual feasible with the variable's own cost. Done in {@link #setup(SimplexStore)}, before
     * iterating, and undone by {@link #releaseProvisionalBounds(IterDescr)}. In between the variable may move
     * away from the provisional bound, but not to it, see {@link #getReachableRange(int)}.
     *
     * @param col  The variable
     * @param cost Its cost: negative for a provisional upper bound (the lower bound must be finite), positive
     *             for a lower
     * @return false, and nothing done, if the cost is so large that its product with the provisional bound
     *         overflows
     */
    final boolean placeAtProvisionalBound(final int col, final double cost) {

        boolean upper = cost < ZERO;

        double other = upper ? mySimplex.getOriginalLowerBound(col) : mySimplex.getOriginalUpperBound(col);
        double distance = PROVISIONAL_BOUND * Math.max(ONE, Math.abs(other));

        if (!Double.isFinite(cost * (Math.abs(other) + distance))) {
            return false;
        }

        if (myProvisional == null) {
            myProvisional = new double[mySimplex.n];
            myProvisionalFinite = new double[mySimplex.n];
            myProvisionalReversed = new boolean[mySimplex.n];
        }

        if (upper) {
            double lower = mySimplex.getLowerBound(col);
            mySimplex.setBounds(col, lower, lower + distance);
            mySimplex.setToUpper(col);
            myProvisional[col] = distance;
            myProvisionalFinite[col] = other;
        } else {
            double upperBound = mySimplex.getUpperBound(col);
            mySimplex.setBounds(col, upperBound - distance, upperBound);
            mySimplex.setToLower(col);
            myProvisional[col] = -distance;
            myProvisionalFinite[col] = other;
        }

        myProvisionalCount++;

        return true;
    }

    final IterDescr prepareToIterate(final boolean cold) {

        state = State.UNEXPLORED;
        myFarkasRow = -1;
        myIncrementallyUpdated = false;

        this.invalidateCache();

        if (cold) {
            if (myProvisionalCount > 0) {
                Arrays.fill(myProvisional, ZERO);
                Arrays.fill(myProvisionalReversed, false);
                myProvisionalCount = 0;
            }
            myProvisionalInCertificate = false;
            this.setup(mySimplex);
        }

        mySimplex.prepareToIterate(cold);

        if (this.isLogDebug()) {
            this.logCurrentState();
        }

        if (myIteration == null) {
            myIteration = new IterDescr(mySimplex);
        } else {
            myIteration.reset();
        }
        return myIteration;
    }

    /**
     * Removes the provisional bounds that {@link #placeAtProvisionalBound(int, double)} added, when the
     * iterations ended optimal, or at least feasible. Those of variables that are basic, or at their other
     * bound, are simply removed. A variable that is still at its provisional bound, with a reduced cost of
     * (about) zero or one that points to its other bound, is moved there. One with a reduced cost that wants
     * it further out has its provisional bound reversed, see {@link #reverseProvisionalBound(int)}, and then
     * primal iterations continue – they may find the problem unbounded. When no variable needs that, all
     * provisional bounds are removed, and if any variable moved, the iterations continue.
     * <p>
     * When the iterations ended infeasible, with a certificate that involves a variable at its provisional
     * bound, or unbounded, with some variable at its provisional bound, phase 1 is redone without provisional
     * bounds, see {@link #abandonProvisionalBounds(IterDescr)}.
     * <p>
     * When the iterations ended some other way the provisional bounds are removed by
     * {@link #removeProvisionalBounds()}, after the result is extracted.
     */
    final void releaseProvisionalBounds(final IterDescr iteration) {

        double tolerance = COST.getAbsoluteError();

        while (myProvisionalCount > 0) {

            if (state == State.INFEASIBLE && myProvisionalInCertificate || state == State.UNBOUNDED && this.isAnyAtProvisionalBound()) {
                this.abandonProvisionalBounds(iteration);
                return;
            }

            if (!state.isSuccess() || !state.isFeasible()) {
                return;
            }

            int[] reverse = mySimplex.getExcludedReverseMap();

            boolean reversed = false;
            for (int col = 0; col < myProvisional.length; col++) {
                if (myProvisional[col] != ZERO && !myProvisionalReversed[col] && this.isAtProvisionalBound(col)) {
                    double reducedCost = mySimplex.getReducedCost(reverse[col]);
                    if (myProvisional[col] > ZERO ? reducedCost < -tolerance : reducedCost > tolerance) {
                        this.reverseProvisionalBound(col);
                        reversed = true;
                    }
                }
            }

            if (reversed) {
                state = State.FEASIBLE;
                this.doPrimalIterations(iteration, true, true);
                continue;
            }

            boolean moved = false;
            for (int col = 0; col < myProvisional.length; col++) {
                if (myProvisional[col] != ZERO) {
                    if (this.isAtProvisionalBound(col)) {
                        if (!myProvisionalReversed[col]) {
                            this.moveFromProvisionalBound(col);
                        }
                        moved = true;
                    }
                    this.releaseProvisionalBound(col);
                }
            }

            mySimplex.recomputeBasicSolution();

            if (moved || !this.verifyPrimalFeasibility()) {
                state = State.APPROXIMATE;
                this.iterateToOptimal(iteration, true);
            }
        }
    }

    /**
     * Removes the provisional bounds that {@link #releaseProvisionalBounds(IterDescr)} left, after the result
     * is extracted. A variable at its provisional bound is moved to its other bound.
     */
    final void removeProvisionalBounds() {

        if (myProvisionalCount == 0) {
            return;
        }

        for (int col = 0; col < myProvisional.length; col++) {
            if (myProvisional[col] != ZERO) {
                if (!myProvisionalReversed[col] && this.isAtProvisionalBound(col)) {
                    this.moveFromProvisionalBound(col);
                }
                this.releaseProvisionalBound(col);
            }
        }

        mySimplex.recomputeBasicSolution();
    }

    /**
     * <ul>
     * <li>Determine if non-basic variables are at their lower or upper bound (or if they are unbounded)
     * <li>Shift ranges/bounds so that (one of) the bound(s) is at zero
     * <li>Assumes that the ranges/bounds of basic variables are already defined this way.
     * </ul>
     */
    abstract void setup(SimplexStore simplex);

    void switchToPhase2() {
        mySimplex.removePhase1();
    }

    /**
     * Are all basic variables within their bounds, by {@link #INFEASIBILITY} – the same test as when the dual
     * iterations choose a leaving variable? Violations are logged.
     */
    final boolean verifyPrimalFeasibility() {

        boolean retVal = true;

        for (int i = 0, limit = mySimplex.included.length; i < limit; i++) {

            if (!INFEASIBILITY.isZero(mySimplex.getInfeasibility(i))) {
                int j = mySimplex.included[i];
                this.log("!PF {}({}) {}, but [{},{}]", j, i, mySimplex.getCurrentRHS(i), mySimplex.getLowerBound(j), mySimplex.getUpperBound(j));
                retVal = false;
            }
        }

        return retVal;
    }

}
