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

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

import org.ojalgo.ProgrammingError;
import org.ojalgo.array.ArrayR064;
import org.ojalgo.array.SparseArray;
import org.ojalgo.array.SparseArray.NonzeroView;
import org.ojalgo.function.multiary.LinearFunction;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.GenericSolver;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.UpdatableSolver;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.optimisation.convex.ConvexData;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Access2D;
import org.ojalgo.structure.Mutate1D;
import org.ojalgo.structure.Mutate2D;
import org.ojalgo.structure.Primitive1D;
import org.ojalgo.structure.Primitive2D;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.type.IndexSelector;

/**
 * Base class for ojAlgo's linear programming (LP) solvers. Several simplex-based subclasses exist, and the
 * exact problem form accepted may vary between them.
 * <p>
 * The recommended way to model and solve any LP (or optimisation problem in general) is to use
 * {@link ExpressionsBasedModel}. The model automatically selects a suitable solver and translates between the
 * user-friendly model representation and the solver's internal form. The {@link #INTEGRATION} field is the
 * bridge that makes this possible — it is an {@link ExpressionsBasedModel.Integration
 * ExpressionsBasedModel.Integration} registered by default so that {@link ExpressionsBasedModel} can delegate
 * to {@link LinearSolver} without any additional setup.
 * <p>
 * For more direct control, use {@link #newBuilder()} to create a {@link Builder}. The Builder accepts an LP
 * in standard form and produces a solver via {@link Builder#build()}.
 * <p>
 * Implements {@link UpdatableSolver} — after solving the solver can be updated in-place and re-solved without
 * rebuilding the entire problem.
 */
public abstract class LinearSolver extends GenericSolver implements UpdatableSolver {

    /**
     * Assembles a linear program and builds a {@link LinearSolver}. The problem is expressed as:
     *
     * <pre>{@code
     * min [c]'[x]
     * s.t. [AE][x] = [bE]
     *      [AI][x] <= [bI]
     *      [lb] <= [x] <= [ub]
     * }</pre>
     *
     * Objective: set via {@link #objective(double...)} or the convenience factory
     * {@link LinearSolver#newBuilder(double...)}.
     * <p>
     * Constraints:
     * <ul>
     * <li>{@link #inequality(double, double...)} / {@link #inequalities(Access2D, Access1D)} for [AI][x] <=
     * [bI]
     * <li>{@link #equality(double, double...)} / {@link #equalities(Access2D, Access1D)} for [AE][x] = [bE]
     * </ul>
     * The RHS may be negative; the implementation handles sign normalisation internally.
     * <p>
     * Variable bounds: every variable defaults to lower=0, upper=+Infinity (standard LP convention). Use
     * {@link #lower(double...)} and {@link #upper(double...)} to override per-variable or uniformly.
     * <p>
     * Building a solver: calling {@link #build(Optimisation.Options)} delegates to one of two simplex
     * implementations. When no explicit {@link Configuration} is set, the choice is automatic: if any
     * variable bounds have been modified (via {@link #lower(double...)} or {@link #upper(double...)}), the
     * revised simplex solver is used; otherwise the tableau solver is used. An explicit
     * {@link Configuration#primal()} or {@link Configuration#dual()} always overrides this default.
     * <ul>
     * <li>Tableau solver (default when bounds are unchanged / {@link Configuration#primal()}) — classic
     * 2-phase primal simplex operating on a full or sparse tableau. Requires all variables >= 0 (the
     * default).
     * <li>Revised simplex solver (default when bounds are modified / {@link Configuration#dual()}) — phased
     * dual/primal simplex using a factored basis inverse. Supports explicit finite lower and upper bounds on
     * variables.
     * </ul>
     */
    public static final class Builder extends GenericSolver.Builder<LinearSolver.Builder, LinearSolver> {

        private boolean myBoundsModified = false;

        Builder() {
            super();
        }

        @Override
        public LinearFunction<Double> getObjective() {
            LinearFunction<Double> retVal = this.getObjective(LinearFunction.class);
            if (retVal == null) {
                retVal = LinearFunction.factory(this.getFactory()).make(this.countVariables());
                super.setObjective(retVal);
            }
            return retVal;
        }

        public LinearSolver.Builder lower(final double... bounds) {
            myBoundsModified = true;
            double[] lowerBounds = this.getLowerBounds();
            for (int i = 0, limit = Math.min(lowerBounds.length, bounds.length); i < limit; i++) {
                lowerBounds[i] = bounds[i];
            }
            return this;
        }

        public LinearSolver.Builder lower(final double bound) {
            myBoundsModified = true;
            double[] lowerBounds = this.getLowerBounds();
            Arrays.fill(lowerBounds, bound);
            return this;
        }

        public LinearSolver.Builder lower(final int... bounds) {
            myBoundsModified = true;
            double[] lowerBounds = this.getLowerBounds();
            for (int i = 0, limit = Math.min(lowerBounds.length, bounds.length); i < limit; i++) {
                lowerBounds[i] = bounds[i];
            }
            return this;
        }

        public LinearSolver.Builder objective(final double... factors) {
            this.setNumberOfVariables(factors.length);
            this.getObjective().linear().fillMatching(this.getFactory().column(factors));
            return this;
        }

        public LinearSolver.Builder objective(final int index, final double value) {
            this.getObjective().linear().set(index, value);
            return this;
        }

        public LinearSolver.Builder objective(final MatrixStore<Double> mtrxC) {
            this.setObjective(LinearSolver.toObjectiveFunction(mtrxC));
            return this;
        }

        public LinearSolver.Builder range(final int index, final double lower, final double upper) {
            myBoundsModified = true;
            double[] lowerBounds = this.getLowerBounds();
            lowerBounds[index] = lower;
            double[] upperBounds = this.getUpperBounds();
            upperBounds[index] = upper;
            return this;
        }

        /**
         * Convert inequalities to equalities (adding slack variables) and make sure all RHS are non-negative.
         * <p>
         * Defines optimisation problems on the LP standard form:
         * <p>
         * min [C]<sup>T</sup>[X] <br>
         * when [AE][X] == [BE] <br>
         * and 0 <= [X] <br>
         * and 0 <= [BE] <br>
         * <p>
         * A Linear Program is in Standard Form if:
         * <ul>
         * <li>All constraints are equality constraints.
         * <li>All variables have a nonnegativity sign restriction.
         * </ul>
         * <p>
         * Further it is required that the constraint right hand sides are nonnegative (nonnegative elements
         * in [BE]). Don't think that's an actual LP standard form requirement, but it is commonly required,
         * and also here.
         * <p>
         * The LP standard form does not dictate if expressed on minimisation or maximisation form. Here it
         * should be a minimisation.
         *
         * @author apete
         */
        public LinearSolver.Builder toStandardForm() {

            int nbInequalites = this.countInequalityConstraints();
            int nbEqualites = this.countEqualityConstraints();
            int nbVariables = this.countVariables();

            LinearSolver.Builder retVal = LinearSolver.newBuilder();

            PhysicalStore<Double> mtrxC = null;

            PhysicalStore<Double> mtrxAE = null;
            PhysicalStore<Double> mtrxBE = null;

            if (nbEqualites > 0) {

                if (nbInequalites > 0) {

                    mtrxC = this.getC().below(nbInequalites).collect(this.getFactory());

                    mtrxAE = this.getAE().below(this.getAI()).right(nbInequalites).collect(this.getFactory());
                    mtrxAE.fillDiagonal(nbEqualites, nbVariables, ONE);

                    mtrxBE = this.getBE().below(this.getBI()).collect(this.getFactory());

                } else {

                    mtrxC = this.getC().collect(this.getFactory());

                    mtrxAE = this.getAE().collect(this.getFactory());

                    mtrxBE = this.getBE().collect(this.getFactory());

                }

            } else if (nbInequalites > 0) {

                mtrxC = this.getC().below(nbInequalites).collect(this.getFactory());

                mtrxAE = this.getAI().right(nbInequalites).collect(this.getFactory());
                mtrxAE.fillDiagonal(nbEqualites, nbVariables, ONE);

                mtrxBE = this.getBI().collect(this.getFactory());

            } else {

                throw new IllegalStateException("The problem is unconstrained!");
            }

            for (int i = 0; i < mtrxBE.getRowDim(); i++) {
                double rhs = mtrxBE.doubleValue(i, 0);
                if (rhs < ZERO) {
                    mtrxAE.modifyRow(i, NEGATE);
                    mtrxBE.set(i, 0, -rhs);
                }
            }

            retVal.objective(mtrxC);
            retVal.equalities(mtrxAE, mtrxBE);

            return retVal;
        }

        public LinearSolver.Builder upper(final double... bounds) {
            myBoundsModified = true;
            double[] upperBounds = this.getUpperBounds();
            for (int i = 0, limit = Math.min(upperBounds.length, bounds.length); i < limit; i++) {
                upperBounds[i] = bounds[i];
            }
            return this;
        }

        public LinearSolver.Builder upper(final double bound) {
            myBoundsModified = true;
            double[] upperBounds = this.getUpperBounds();
            Arrays.fill(upperBounds, bound);
            return this;
        }

        public LinearSolver.Builder upper(final int... bounds) {
            myBoundsModified = true;
            double[] upperBounds = this.getUpperBounds();
            for (int i = 0, limit = Math.min(upperBounds.length, bounds.length); i < limit; i++) {
                upperBounds[i] = bounds[i];
            }
            return this;
        }

        @Override
        protected LinearSolver doBuild(final Options options) {

            Boolean dualOrPrimal = options.linear().getDualOrPrimal();

            boolean dual = dualOrPrimal != null ? dualOrPrimal.booleanValue() : myBoundsModified;

            if (dual) {

                Function<LinearStructure, SimplexStore> storeFactory = SimplexStore.newStoreFactory(options);
                SimplexStore store = this.newSimplexStore(storeFactory);
                return store.newPhasedSimplexSolver(options);

            } else {

                Function<LinearStructure, SimplexTableau> tableauFactory = SimplexTableau.newTableauFactory(options);
                SimplexTableau tableau = this.newSimplexTableau(tableauFactory);
                return new SimplexTableauSolver(tableau, options);
            }
        }

        protected double[] getLowerBounds() {
            return super.getLowerBounds(ZERO).data;
        }

        protected double[] getUpperBounds() {
            return super.getUpperBounds(POSITIVE_INFINITY).data;
        }

        <S extends SimplexStore> S newSimplexStore(final Function<LinearStructure, S> storeFactory, final int... basis) {

            MatrixStore<Double> builderC = this.getObjective().getLinearFactors(false);

            double[] builderLB = this.getLowerBounds();
            double[] builderUB = this.getUpperBounds();

            int nbUpConstr = this.countInequalityConstraints();
            int nbLoConstr = 0;
            int nbEqConstr = this.countEqualityConstraints();

            int nbProbVars = builderC.size();
            int nbSlckVars = nbUpConstr + nbLoConstr;
            int nbArtiVars = basis.length == nbUpConstr + nbLoConstr + nbEqConstr ? 0 : nbEqConstr;

            LinearStructure structure = new LinearStructure(false, nbUpConstr + nbLoConstr, nbEqConstr, nbProbVars, 0, 0, nbSlckVars);

            S simplex = storeFactory.apply(structure);

            double[] lowerBounds = simplex.getLowerBounds();
            double[] upperBounds = simplex.getUpperBounds();

            Mutate2D mtrxA = simplex.constraintsBody();
            Mutate1D mtrxB = simplex.constraintsRHS();
            Mutate1D mtrxC = simplex.objective();

            for (int i = 0; i < nbUpConstr; i++) {
                for (NonzeroView<Double> nz : this.getAI(i).nonzeros()) {
                    mtrxA.set(i, nz.index(), nz.doubleValue());
                }
                mtrxA.set(i, nbProbVars + i, ONE);
                mtrxB.set(i, this.getBI(i));
                lowerBounds[nbProbVars + i] = ZERO;
                upperBounds[nbProbVars + i] = POSITIVE_INFINITY;
            }

            for (int i = 0; i < nbEqConstr; i++) {
                int row = nbUpConstr + nbLoConstr + i;
                for (NonzeroView<Double> nz : this.getAE(i).nonzeros()) {
                    mtrxA.set(row, nz.index(), nz.doubleValue());
                }
                mtrxB.set(row, this.getBE(i));
            }

            for (int j = 0; j < nbProbVars; j++) {
                lowerBounds[j] = builderLB[j];
                upperBounds[j] = builderUB[j];
                mtrxC.set(j, builderC.doubleValue(j));
            }

            for (int j = 0; j < nbArtiVars; j++) {
                mtrxA.set(nbUpConstr + nbLoConstr + j, nbProbVars + nbSlckVars + j, ONE);
                lowerBounds[nbProbVars + nbSlckVars + j] = ZERO;
                upperBounds[nbProbVars + nbSlckVars + j] = ZERO;
            }

            return simplex;
        }

        SimplexTableau newSimplexTableau(final Function<LinearStructure, SimplexTableau> tableauFactory) {

            int nbVars = this.countVariables();
            int nbEqus = this.countEqualityConstraints();
            int nbInes = this.countInequalityConstraints();

            IndexSelector ineqSign = new IndexSelector(nbInes);

            if (nbInes > 0) {

                MatrixStore<Double> mtrxBI = this.getBI();

                for (int i = 0; i < nbInes; i++) {
                    double valRHS = mtrxBI.doubleValue(i);
                    if (valRHS < ZERO) {
                        ineqSign.exclude(i);
                    } else {
                        ineqSign.include(i);
                    }
                }
            }

            int nbIdentSlackVars = ineqSign.countIncluded();
            int nbOtherSlackVars = ineqSign.countExcluded();

            LinearStructure structure = new LinearStructure(false, nbInes, nbEqus, nbVars, 0, nbOtherSlackVars, nbIdentSlackVars);

            SimplexTableau tableau = tableauFactory.apply(structure);

            Primitive2D constraintsBody = tableau.constraintsBody();
            Primitive1D constraintsRHS = tableau.constraintsRHS();
            Primitive1D objective = tableau.objective();

            structure.builderRows = new int[nbInes + nbEqus];

            if (nbInes > 0) {

                int insIdSlack = 0;
                int insGnSlack = 0;

                for (int i = 0; i < nbInes; i++) {

                    SparseArray<Double> body = this.getAI(i);
                    double valRHS = this.getBI(i);
                    boolean positive = ineqSign.isIncluded(i);

                    int row = positive ? insIdSlack : nbIdentSlackVars + insGnSlack;
                    int col = positive ? nbVars + nbOtherSlackVars + insIdSlack++ : nbVars + insGnSlack++;

                    structure.builderRows[i] = row;

                    for (NonzeroView<Double> nz : body.nonzeros()) {
                        constraintsBody.set(row, nz.index(), positive ? nz.doubleValue() : -nz.doubleValue());
                    }

                    constraintsBody.set(row, col, positive ? ONE : NEG);

                    constraintsRHS.set(row, positive ? valRHS : -valRHS);

                    structure.negated(row, !positive);
                }
            }

            if (nbEqus > 0) {

                MatrixStore<Double> mtrxAE = this.getAE();
                MatrixStore<Double> mtrxBE = this.getBE();

                for (int i = 0; i < nbEqus; i++) {

                    double valRHS = mtrxBE.doubleValue(i);
                    boolean positive = valRHS >= ZERO;

                    int row = nbInes + i;

                    structure.builderRows[row] = row;

                    for (int j = 0; j < nbVars; j++) {
                        double value = mtrxAE.doubleValue(i, j);
                        if (Math.abs(value) > MACHINE_EPSILON) {
                            constraintsBody.set(row, j, positive ? value : -value);
                        }
                    }

                    constraintsRHS.set(row, positive ? valRHS : -valRHS);

                    structure.negated(row, !positive);
                }
            }

            MatrixStore<Double> mtrxC = this.getC();

            for (int i = 0; i < nbVars; i++) {
                objective.set(i, mtrxC.doubleValue(i));
            }

            return tableau;
        }

    }

    public static final class Configuration {

        /**
         * The number of equilibration iterations when {@link Optimisation.Options#equilibration} is not set –
         * none. Most test cases are NOT helped by equilibration. But, in some cases it is beneficial, and
         * then it can make a big difference.
         */
        static final int DEFAULT_EQUILIBRATION = 0;

        private Boolean myDualOrPrimal = null;

        private Integer myEquilibrationIterations = null;

        /**
         * Force use of the newer (mainly) dual simplex implementation. If you don't specify which to use,
         * there is internal logic that switches implementation based on problem size.
         */
        public Configuration dual() {
            myDualOrPrimal = Boolean.TRUE;
            return this;
        }

        /**
         * The number of Ruiz-style equilibration iterations to perform.
         *
         * @deprecated v58.1 Use {@link Optimisation.Options#equilibration} instead, that applies to all
         *             solvers. If this is set, it takes precedence (for this solver).
         */
        @Deprecated
        public Configuration equilibration(final int nbIterations) {
            myEquilibrationIterations = nbIterations;
            return this;
        }

        /**
         * Force use of ojAlgo's original (classic 2-phase primal) simplex implementation.
         *
         * @see #dual()
         */
        public Configuration primal() {
            myDualOrPrimal = Boolean.FALSE;
            return this;
        }

        /**
         * TRUE for dual, FALSE for primal and null means "let the solver decide".
         */
        Boolean getDualOrPrimal() {
            return myDualOrPrimal;
        }

        /**
         * The number of equilibration iterations to do: as set with {@link #equilibration(int)}, else
         * {@link Optimisation.Options#equilibration}, else {@value #DEFAULT_EQUILIBRATION}.
         */
        int getEquilibrationIterations(final Optimisation.Options options) {
            if (myEquilibrationIterations != null) {
                return Math.max(0, myEquilibrationIterations.intValue());
            } else {
                return options.getEquilibration(DEFAULT_EQUILIBRATION);
            }
        }

    }

    /**
     * Bridges {@link ExpressionsBasedModel} and the LP simplex solvers. This integration translates a
     * high-level model into the internal simplex representation and maps solver results back to model
     * variables. It is registered by default (via {@link #INTEGRATION}) so that {@link ExpressionsBasedModel}
     * can automatically delegate LP problems to {@link LinearSolver}.
     * <p>
     * Internally delegates to either the older tableau-based primal simplex or the newer revised dual
     * simplex, depending on the {@link Configuration} and problem characteristics.
     */
    public static final class ModelIntegration extends ExpressionsBasedModel.Integration<LinearSolver> {

        @Override
        public LinearSolver build(final ExpressionsBasedModel model) {

            boolean newerDualSolver = true;
            if (Boolean.FALSE.equals(model.options.linear().getDualOrPrimal())) {
                newerDualSolver = false;
            }

            ExpressionsBasedModel.Integration.setSwitch(model, ExpressionsBasedModel.IntegrationProperty.PRIMAL_OR_DUAL_LP, newerDualSolver);

            if (newerDualSolver) {
                return NEWER_DUAL_SOLVER.build(model);
            } else {
                return OLDER_PRIMAL_SOLVER.build(model);
            }
        }

        @Override
        public boolean isCapable(final ExpressionsBasedModel model) {
            return OLDER_PRIMAL_SOLVER.isCapable(model) || NEWER_DUAL_SOLVER.isCapable(model);
        }

        /**
         * The simplex solver ignores any kick-starter, so there is nothing to extract or convert.
         */
        @Override
        public Result prepareSolverCandidate(final Result candidateModelState, final ExpressionsBasedModel model) {
            return null;
        }

        @Override
        public Result toModelState(final Result solverState, final ExpressionsBasedModel model) {
            if (ExpressionsBasedModel.Integration.isSwitch(model, ExpressionsBasedModel.IntegrationProperty.PRIMAL_OR_DUAL_LP)) {
                return NEWER_DUAL_SOLVER.toModelState(solverState, model);
            } else {
                return OLDER_PRIMAL_SOLVER.toModelState(solverState, model);
            }
        }

        @Override
        public Result toSolverState(final Result modelState, final ExpressionsBasedModel model) {
            if (ExpressionsBasedModel.Integration.isSwitch(model, ExpressionsBasedModel.IntegrationProperty.PRIMAL_OR_DUAL_LP)) {
                return NEWER_DUAL_SOLVER.toSolverState(modelState, model);
            } else {
                return OLDER_PRIMAL_SOLVER.toSolverState(modelState, model);
            }
        }

        @Override
        protected int getIndexInSolver(final ExpressionsBasedModel model, final Variable variable) {
            if (ExpressionsBasedModel.Integration.isSwitch(model, ExpressionsBasedModel.IntegrationProperty.PRIMAL_OR_DUAL_LP)) {
                return NEWER_DUAL_SOLVER.getIndexInSolver(model, variable);
            } else {
                return OLDER_PRIMAL_SOLVER.getIndexInSolver(model, variable);
            }
        }

        @Override
        protected Optimisation.Sense getSolverSense() {
            return Optimisation.Sense.MIN;
        }

    }

    /**
     * An integration to a new/alternative/experimental LP-solver. That solver is intended to replace the
     * current solver, but is not yet ready to do that. You're welcome to try it - just add this integration
     * by calling {@link ExpressionsBasedModel#addIntegration(ExpressionsBasedModel.Integration)}.
     */
    static final class NewIntegration extends ExpressionsBasedModel.Integration<SimplexSolver> {

        @Override
        public SimplexSolver build(final ExpressionsBasedModel model) {

            Options options = model.options;

            Function<LinearStructure, SimplexStore> storeFactory = SimplexStore.newStoreFactory(options);

            boolean solverOnlyBounds = ExpressionsBasedModel.Integration.isSwitch(model, ExpressionsBasedModel.IntegrationProperty.SOLVER_ONLY_BOUNDS);

            return SimplexSolver.build(model, storeFactory, solverOnlyBounds).newPhasedSimplexSolver(options);
        }

        @Override
        public boolean isCapable(final ExpressionsBasedModel model) {
            return !model.isAnyVariableInteger() && !model.isAnyExpressionQuadratic();
        }

        /**
         * The simplex solver ignores any kick-starter, so there is nothing to extract or convert.
         */
        @Override
        public Result prepareSolverCandidate(final Result candidateModelState, final ExpressionsBasedModel model) {
            return null;
        }

        @Override
        public Result toModelState(final Result solverState, final ExpressionsBasedModel model) {
            Result modelDuals = ExpressionsBasedModel.Integration.toModelDuals(solverState, model, this.getSolverSense());
            return ExpressionsBasedModel.Integration.expandFreeToFull(modelDuals, model, ArrayR064.FACTORY, modelDuals.getReducedGradient(),
                    this.getSolverSense());
        }

        @Override
        public Result toSolverState(final Result modelState, final ExpressionsBasedModel model) {
            return ExpressionsBasedModel.Integration.reduceFullToFree(modelState, model, ArrayR064.FACTORY);
        }

        @Override
        protected int getIndexInSolver(final ExpressionsBasedModel model, final Variable variable) {
            return ExpressionsBasedModel.Integration.getIndexOfFreeInSolver(model, variable);
        }

        @Override
        protected Optimisation.Sense getSolverSense() {
            return Optimisation.Sense.MIN;
        }

    }

    static final class OldIntegration extends ExpressionsBasedModel.Integration<SimplexTableauSolver> {

        /**
         * Maps a solver reduced-gradient (indexed by the simplex split-variable layout [positives | negatives
         * | slacks/artificials]) back to a model-indexed reduced gradient. For variables present in both
         * positives and negatives (x = x+ - x-) the two parts' reduced costs are each other's negation, and
         * the model rc is the positive part's; a variable with only a negative part (x = -x-) gets the
         * negation of that part's. If {@code negate} is true (MAX model — the solver minimises a negated
         * objective), these are negated so callers see rc in the model's optimisation sense. Variables
         * eliminated by presolve aren't present in the solver layout; their rc is reconstructed from the
         * model's objective (at {@code modelSolution}) and the model's dual values on {@code modelState}.
         */
        private static double[] toModelReducedGradient(final Access1D<?> solverRg, final ExpressionsBasedModel model, final boolean negate,
                final Result modelState, final Access1D<?> modelSolution) {

            double[] modelRg = new double[model.countVariables()];

            List<Variable> positives = model.getPositiveVariables();
            int nbPos = positives.size();
            for (int p = 0; p < nbPos; p++) {
                int idx = model.indexOf(positives.get(p));
                modelRg[idx] = solverRg.doubleValue(p);
            }

            List<Variable> negatives = model.getNegativeVariables();
            for (int n = 0; n < negatives.size(); n++) {
                Variable variable = negatives.get(n);
                if (!variable.isPositive()) {
                    modelRg[model.indexOf(variable)] = -solverRg.doubleValue(nbPos + n);
                }
            }

            if (negate) {
                for (int i = 0; i < modelRg.length; i++) {
                    modelRg[i] = -modelRg[i];
                }
            }

            for (IntIndex fixed : model.getFixedVariables()) {
                modelRg[fixed.index] = ExpressionsBasedModel.Integration.computeReducedCostFromMultipliers(model, fixed.index, modelState, modelSolution);
            }

            return modelRg;
        }

        private static ArrayR064 toModelVariableValues(final Access1D<?> solverVariableValues, final ExpressionsBasedModel model,
                final ArrayR064 modelVariableValues) {

            List<Variable> positiveVariables = model.getPositiveVariables();
            for (int p = 0; p < positiveVariables.size(); p++) {
                Variable variable = positiveVariables.get(p);
                int index = model.indexOf(variable);
                modelVariableValues.set(index, solverVariableValues.doubleValue(p));
            }

            List<Variable> negativeVariables = model.getNegativeVariables();
            for (int n = 0; n < negativeVariables.size(); n++) {
                Variable variable = negativeVariables.get(n);
                int index = model.indexOf(variable);
                modelVariableValues.add(index, -solverVariableValues.doubleValue(positiveVariables.size() + n));
            }

            return modelVariableValues;
        }

        @Override
        public SimplexTableauSolver build(final ExpressionsBasedModel model) {

            Options options = model.options;

            Function<LinearStructure, SimplexTableau> tableauFactory = SimplexTableau.newTableauFactory(options);

            SimplexTableau tableau = SimplexTableauSolver.build(model, tableauFactory);

            return new SimplexTableauSolver(tableau, options);
        }

        @Override
        public boolean isCapable(final ExpressionsBasedModel model) {
            return !model.isAnyVariableInteger() && !model.isAnyExpressionQuadratic();
        }

        /**
         * The simplex solver ignores any kick-starter, so there is nothing to extract or convert.
         */
        @Override
        public Result prepareSolverCandidate(final Result candidateModelState, final ExpressionsBasedModel model) {
            return null;
        }

        @Override
        public Result toModelState(final Result solverState, final ExpressionsBasedModel model) {

            ArrayR064 modelSolution = ArrayR064.make(model.countVariables());

            for (IntIndex fixed : model.getFixedVariables()) {
                modelSolution.set(fixed.index, model.getVariable(fixed.index).getValue().doubleValue());
            }

            OldIntegration.toModelVariableValues(solverState, model, modelSolution);

            Optimisation.Sense solverSense = this.getSolverSense();
            Optimisation.Sense modelSense = model.getOptimisationSense();
            boolean negate = solverSense != null && modelSense != null && solverSense != modelSense;

            Result modelDuals = ExpressionsBasedModel.Integration.toModelDuals(solverState, model, solverSense);

            Result retVal = modelDuals.withSolution(modelSolution);

            if (negate) {
                retVal = retVal.withNegatedValue();
            }
            retVal = retVal.withAdjustedValue(ExpressionsBasedModel.Integration.getObjectiveAdjustment(model));

            // withSolution above drops the reduced gradient because solverState's solution is in the
            // split (positive + negative + slack/artificial) layout, while modelSolution is indexed by
            // model variable. Map and re-attach it explicitly.
            Optional<Supplier<Access1D<?>>> solverRg = solverState.getReducedGradient();
            if (solverRg.isPresent()) {

                Supplier<Access1D<?>> mapped = () -> ArrayR064
                        .wrap(OldIntegration.toModelReducedGradient(solverRg.get().get(), model, negate, modelDuals, modelSolution));

                retVal = retVal.withReducedGradient(mapped);
            }

            return retVal;
        }

        @Override
        public Result toSolverState(final Result modelState, final ExpressionsBasedModel model) {

            List<Variable> tmpPositives = model.getPositiveVariables();
            List<Variable> tmpNegatives = model.getNegativeVariables();

            int tmpCountPositives = tmpPositives.size();
            int tmpCountNegatives = tmpNegatives.size();

            ArrayR064 solverSolution = ArrayR064.make(tmpCountPositives + tmpCountNegatives);

            for (int p = 0; p < tmpCountPositives; p++) {
                Variable tmpVariable = tmpPositives.get(p);
                int tmpIndex = model.indexOf(tmpVariable);
                solverSolution.set(p, MAX.invoke(modelState.doubleValue(tmpIndex), ZERO));
            }

            for (int n = 0; n < tmpCountNegatives; n++) {
                Variable tmpVariable = tmpNegatives.get(n);
                int tmpIndex = model.indexOf(tmpVariable);
                solverSolution.set(tmpCountPositives + n, MAX.invoke(-modelState.doubleValue(tmpIndex), ZERO));
            }

            return modelState.withSolution(solverSolution);
        }

        @Override
        protected int getIndexInSolver(final ExpressionsBasedModel model, final Variable variable) {

            int positivePart = model.indexOfPositiveVariable(variable);
            int negativePart = model.indexOfNegativeVariable(variable);

            if (positivePart >= 0 && negativePart >= 0) {
                // There is no single index, and changing only one of the parts is not enough
                return -1;
            }

            if (positivePart >= 0) {
                return positivePart;
            }

            if (negativePart >= 0) {
                return model.getPositiveVariables().size() + negativePart;
            }

            return -1;
        }

        @Override
        protected Optimisation.Sense getSolverSense() {
            return Optimisation.Sense.MIN;
        }

    }

    /**
     * The default {@link ExpressionsBasedModel.Integration} that allows {@link ExpressionsBasedModel} to
     * solve LP problems using {@link LinearSolver}. Registered automatically — users do not normally need to
     * reference this directly.
     */
    public static final ExpressionsBasedModel.Integration<LinearSolver> INTEGRATION = new ModelIntegration();

    static final NewIntegration NEWER_DUAL_SOLVER = new NewIntegration();

    /**
     * An integration to a old/classic/primal LP-solver.
     */
    static final OldIntegration OLDER_PRIMAL_SOLVER = new OldIntegration();

    public static LinearSolver.Builder newBuilder() {
        return new LinearSolver.Builder();
    }

    public static LinearSolver.Builder newBuilder(final double... objective) {
        return LinearSolver.newBuilder().objective(objective);
    }

    /**
     * @deprecated v55 Use {@link #newBuilder()} instead
     */
    @Deprecated
    public static LinearSolver.Builder newGeneralBuilder() {
        return LinearSolver.newBuilder();
    }

    /**
     * @deprecated v55 Use {@link #newBuilder(double...)} instead
     */
    @Deprecated
    public static LinearSolver.Builder newGeneralBuilder(final double... objective) {
        return LinearSolver.newBuilder(objective);
    }

    /**
     * Use {@link ModelIntegration#build(ExpressionsBasedModel)} directly instead, and then remember to also
     * use {@link ModelIntegration#toModelState(Optimisation.Result, ExpressionsBasedModel)} and
     * {@link ModelIntegration#toSolverState(Optimisation.Result, ExpressionsBasedModel)}.
     *
     * @deprecated v57 Use {@link #INTEGRATION} instead.
     */
    @Deprecated
    public static LinearSolver newSolver(final ExpressionsBasedModel model) {
        return INTEGRATION.build(model);
    }

    /**
     * @deprecated v55 Use {@link #newBuilder()} instead
     */
    @Deprecated
    public static LinearSolver.Builder newStandardBuilder() {
        return LinearSolver.newBuilder();
    }

    /**
     * @deprecated v55 Use {@link #newBuilder(double...)} instead
     */
    @Deprecated
    public static LinearSolver.Builder newStandardBuilder(final double... objective) {
        return LinearSolver.newBuilder(objective);
    }

    /**
     * Solves the linear part of a convex problem: the primal problem, with {@link SimplexSolver}.
     *
     * @param zeroC Disregard the objective (use 0) – only a feasible solution is needed, such as the initial
     *              solution for the active set solvers
     */
    public static Optimisation.Result solve(final ConvexData convex, final Optimisation.Options options, final boolean zeroC) {
        return SimplexSolver.doSolveConvexAsPrimal(convex, options, zeroC);
    }

    static LinearFunction<Double> toObjectiveFunction(final MatrixStore<Double> mtrxC) {

        ProgrammingError.throwIfNull(mtrxC);

        PhysicalStore<Double> tmpC = null;

        if (mtrxC instanceof PhysicalStore) {
            tmpC = (PhysicalStore<Double>) mtrxC;
        } else {
            tmpC = mtrxC.copy();
        }

        return LinearFunction.wrap(tmpC);
    }

    private transient double[] myCachedDualMultiplier = null;
    private transient double[] myCachedReducedGradient = null;

    protected LinearSolver(final Options solverOptions) {
        super(solverOptions);
    }

    /**
     * {@inheritDoc}
     * <p>
     * If the state is {@link Optimisation.State#INFEASIBLE} this is instead a multiplier of an infeasibility
     * certificate, or NaN if there is none, see {@link #getReducedGradient(int)}.
     */
    @Override
    public final double getDualMultiplier(final int index) {
        if (myCachedDualMultiplier == null) {
            myCachedDualMultiplier = this.extractDualMultipliers();
        }
        return myCachedDualMultiplier[index];
    }

    /**
     * {@inheritDoc}
     * <p>
     * If the state is {@link Optimisation.State#INFEASIBLE}, and the (dual) simplex solver found an
     * infeasibility certificate (a Farkas dual ray), the dual multipliers {@code y} (see
     * {@link #getDualMultiplier(int)}) and the reduced gradient {@code g} (this method) are that certificate
     * instead. It is the direction in which the dual solution can move without bound, and the objective plays
     * no part in it. With a problem built by {@link Builder}, and {@code y} ordered as the constraints in the
     * solver (the inequalities, then the equalities):
     * <ul>
     * <li>{@code g = [AI]'yI + [AE]'yE}: it combines the constraints, and {@code yI >= 0}, so any solution
     * would have {@code g'x <= [BI]'yI + [BE]'yE}.
     * <li>The minimum of {@code g'x} within the variable bounds is greater than that, so there is no
     * solution.
     * <li>If {@code g}<sub>j</sub> is 0 the bounds of variable j play no part. If it is positive the lower
     * bound does, if it is negative the upper bound – as with the reduced gradient at an optimum.
     * </ul>
     * The scale is arbitrary, and the certificate is only as exact as the solver's tolerances. If there is no
     * certificate, for instance because the bounds of a variable cross, this method and
     * {@link #getDualMultiplier(int)} return NaN, and the {@link Optimisation.Result} has neither dual values
     * nor a reduced gradient.
     */
    @Override
    public final double getReducedGradient(final int index) {
        if (myCachedReducedGradient == null) {
            myCachedReducedGradient = this.extractReducedGradients();
        }
        return myCachedReducedGradient[index];
    }

    /**
     * Extract the full array of dual multipliers (Lagrange multipliers) for all constraints, in original
     * (un-negated) sign convention.
     */
    abstract double[] extractDualMultipliers();

    /**
     * Extract the full array of reduced gradients for all variables.
     */
    abstract double[] extractReducedGradients();

    void invalidateCache() {
        myCachedDualMultiplier = null;
        myCachedReducedGradient = null;
    }

}
