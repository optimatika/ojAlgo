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
package org.ojalgo.optimisation.convex;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import org.ojalgo.array.ArrayR064;
import org.ojalgo.array.ArrayR256;
import org.ojalgo.array.SparseArray.NonzeroView;
import org.ojalgo.array.operation.AXPY;
import org.ojalgo.array.operation.DOT;
import org.ojalgo.array.operation.MULTIPLY;
import org.ojalgo.array.operation.NRMINF;
import org.ojalgo.function.constant.BigMath;
import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.function.special.MissingMath;
import org.ojalgo.matrix.store.ColumnsSupplier;
import org.ojalgo.matrix.store.GenericStore;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.matrix.store.R064CSC;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.optimisation.ConstraintsMetaData;
import org.ojalgo.optimisation.Equilibrator;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.ExpressionsBasedModel.EntityMap;
import org.ojalgo.optimisation.ModelEntity;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.UpdatableSolver;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.scalar.Quadruple;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.structure.Structure2D;
import org.ojalgo.structure.Structure2D.IntRowColumn;
import org.ojalgo.type.CalendarDateUnit;
import org.ojalgo.type.ReciprocalPair;
import org.ojalgo.type.context.NumberContext;
import org.ojalgo.type.keyvalue.EntryPair;

/**
 * This is an ojAlgo-based re-implementation of OSQP.
 * <p>
 * As such it targets problems of the form
 *
 * <pre>{@code
 *   minimise   ½ x' P x + q' x
 *   subject to l ≤ A x ≤ u
 * }</pre>
 *
 * using alternating-direction updates on a regularised KKT system. A sparse factorisation is reused across
 * iterations while primal/dual residuals and penalty parameters are updated in an ADMM-like fashion. Compared
 * to the C reference implementation, some things are done differently and not all features and configurations
 * are present/supported. It does however follow the core concepts described in the original paper.
 *
 * @see "https://web.stanford.edu/~boyd/papers/pdf/osqp.pdf"
 * @see "https://osqp.org/"
 */
final class AlternatingDirectionSolver extends ConvexSolver implements UpdatableSolver {

    static final class Composer<N extends Comparable<N>> {

        private final ColumnsSupplier<N> myA;
        private transient PhysicalStore<N> myFullP = null;
        private final PhysicalStore<N> myL;
        private final ColumnsSupplier<N> myP;
        private final PhysicalStore<N> myQ;
        private final Structure myStructure;
        private final PhysicalStore<N> myU;

        Composer(final PhysicalStore.Factory<N, ?> factory, final int m, final int n, final boolean mapped) {

            super();

            myP = factory.makeColumnsSupplier(n);
            myP.addColumns(n);
            myQ = factory.make(n, 1);

            myA = factory.makeColumnsSupplier(m);
            myA.addColumns(n);
            myL = factory.make(m, 1);
            myU = factory.make(m, 1);

            myStructure = new Structure(m, n, mapped);
        }

        MatrixStore<N> getA() {
            return myA;
        }

        MatrixStore<N> getL() {
            return myL;
        }

        MatrixStore<N> getP() {

            if (myFullP == null) {

                myFullP = myP.physical().make(myP);

                for (int j = 0, n = myP.getColDim(); j < n; j++) {
                    for (NonzeroView<N> nz : myP.getColumn(j).nonzeros()) {
                        long i = nz.index();
                        N value = nz.get();
                        myFullP.set(i, j, value);
                        if (i != j) {
                            myFullP.set(j, i, value);
                        }
                    }
                }
            }

            return myFullP;
        }

        MatrixStore<N> getQ() {
            return myQ;
        }

        Structure getStructure() {
            return myStructure;
        }

        MatrixStore<N> getU() {
            return myU;
        }

        void setConstraint(final int index, final BigDecimal lower, final ModelEntity<?> entity, final BigDecimal upper, final ConstraintType type,
                final boolean adjusted) {
            myL.set(index, lower);
            myU.set(index, upper);
            myStructure.setConstraintEntry(index, entity, type, adjusted);
        }

        void setInA(final int row, final int col, final BigDecimal value) {
            myA.set(row, col, value);
        }

        void setInP(final int row, final int col, final BigDecimal value) {
            if (row <= col) {
                myP.add(row, col, value);
            }
            if (col <= row) {
                myP.add(col, row, value);
            }
        }

        void setInQ(final int index, final BigDecimal value) {
            myQ.set(index, value);
        }

        void setVariable(final int index, final Variable variable) {
            myStructure.setVariableEntry(index, variable.getIndex().index);
        }

        Problem toProblem() {
            return new Problem(myP, myQ, myA, myL, myU);
        }

    }

    /**
     * Solver settings and algorithm parameters.
     *
     * @see "https://osqp.org/docs/interfaces/solver_settings.html"
     */
    abstract static class Configuration {

        /**
         * Absolute iteration ceiling independent of problem size, see
         * {@link #maxIterations(int, int, Optimisation.Options)}.
         */
        private static final int MAX_ITERATIONS = 20_000;

        /**
         * How often (in iterations) to check termination and consider adapting rho. Higher values reduce
         * overhead but may delay convergence detection.
         */
        private static final int UPDATE_INTERVAL = 25;

        /**
         * Convergence tolerance for optimality: the primal and dual residuals must be below
         * {@code error(magnitude)} – a relative error of 1e-8, or an absolute error of 5e-9 for small
         * magnitudes. The absolute error is what keeps the solutions feasible to ojAlgo's validation
         * standards, and the primal residual (feasibility) is what takes most iterations to get down. The
         * relative error is well below that of validation, but much looser than what a first-order method
         * reaches without very many more iterations.
         */
        static final NumberContext ACCURACY = NumberContext.of(9, 8);

        /**
         * Minimum factor by which a candidate {@code rho} must differ from the current one before a new
         * factorisation is triggered. Increasing this reduces refactorisations but may slow adaptation.
         */
        static final double ADAPTIVE_RHO_TOLERANCE = 5.0;

        /**
         * ADMM relaxation parameter α; must lie in (0, 2). Over-relaxation (α > 1) often improves
         * convergence. OSQP default is 1.6; √2 ≈ 1.414 is more conservative.
         */
        static final double ALPHA = PrimitiveMath.SQRT_TWO;
        /**
         * Relaxed accuracy for near-feasible solutions when strict convergence is not achieved. Problems
         * satisfying this tolerance may be returned as APPROXIMATE rather than failing.
         */
        static final NumberContext APPROXIMATE = NumberContext.of(4);

        /**
         * Tolerance for the infeasibility certificates – stricter than {@link #ACCURACY}, to not conclude
         * infeasibility (or unboundedness) too easily.
         */
        static final NumberContext INFEASIBILITY = NumberContext.of(12, 8);

        static final double INFINITY = 1E+32;

        static final BigDecimal INFINITY2 = BigMath.TEN.pow(64);

        /**
         * The effort that may be spent on polishing during the iterations, see
         * {@link AlternatingDirectionSolver#polish(double)}, relative to that of the iterations so far. The
         * effort is counted in solves – an iteration is about one – with a factorisation estimated by
         * {@link FactorKKT#estimateFactorisationCost()}. Limits how much slower polishing can make the solver
         * when it does not succeed.
         */
        static final double POLISH_EFFORT = 2.0;

        /**
         * The number of inverse iterations to find how to shift the multipliers when polishing, see
         * {@link AlternatingDirectionSolver#shiftMultipliers(byte[], double[], double[], double)}.
         */
        static final int POLISH_INVERSE_ITERATIONS = 4;

        /**
         * Polishing, see {@link AlternatingDirectionSolver#polish(double)}, is attempted during the
         * iterations once the convergence ratio, see {@link Work#cachedConvergenceRatio}, is below this, and
         * then again each time it has decreased by another factor {@link #POLISH_RATIO_STEP} – as long as
         * there is {@link #POLISH_EFFORT} left.
         */
        static final double POLISH_RATIO = 1E+6;

        /**
         * See {@link #POLISH_RATIO}.
         */
        static final double POLISH_RATIO_STEP = 10.0;

        /**
         * Iterative refinement, when polishing, continues as long as each step reduces at least one of the
         * residuals by this factor, see
         * {@link AlternatingDirectionSolver#refinePolished(byte[], double[], double[], double[], double[])}.
         * With the smaller {@link #POLISH_WEIGHTS} it converges slowly.
         */
        static final double POLISH_REFINEMENT_RATE = 0.9;

        /**
         * The maximum number of iterative refinement steps when polishing, see
         * {@link AlternatingDirectionSolver#refinePolished(byte[], double[], double[], double[], double[])}.
         */
        static final int POLISH_REFINEMENTS = 30;

        /**
         * The number of times, per guess, the constraints with wrong-signed multipliers are released and the
         * polishing attempt repeated, see {@link AlternatingDirectionSolver#polish(double)}.
         */
        static final int POLISH_RELEASES = 2;

        /**
         * The relative slacks for which constraints are guessed to be active when polishing, see
         * {@link AlternatingDirectionSolver#polish(double)}, one guess each. 0 means only those the dual
         * variables point to (and those violated), as in OSQP. The dual variables converge slower than the
         * primal, and are often not good enough.
         */
        static final double[] POLISH_SLACKS = { 0.0, 1E-6, 1E-4, 1E-3 };

        /**
         * The dual weight, ρ, of the inactive constraints when polishing, see
         * {@link AlternatingDirectionSolver#polish(double)}. With {@link #RHO_MIN}, as for constraints
         * without bounds, the KKT matrix gets -1/{@link #RHO_MIN} on the diagonal, and a variable without a
         * quadratic term then gets a pivot of about {@link #SIGMA} – too small, relative to the others, for
         * the factorisation. Iterative refinement removes the effect of the weight.
         */
        static final double POLISH_WEIGHT_INACTIVE = 1E-2;

        /**
         * The dual weights, ρ, of the active constraints when polishing, see
         * {@link AlternatingDirectionSolver#polish(double)}, tried in order until the factorisation succeeds.
         * The first is the largest the iterations use, for equality constraints. OSQP uses 1/σ, but then
         * iterative refinement converges slowly when the active constraints are (nearly) linearly dependent.
         * An active constraint eliminated before its variables gets the pivot -1/ρ, and with large weights
         * that may be too small, relative to the others, for the factorisation.
         */
        static final double[] POLISH_WEIGHTS = { Configuration.RHO_EQ_OVER_RHO_INEQ * Configuration.RHO_MAX, 1E+8, Configuration.RHO_MAX, 1E+4 };

        /**
         * Base penalty parameter multiplying the constraint residuals. This acts as an immutable initial
         * setting; the runtime value is tracked separately in {@link Work#baseRho}. This value absolutely
         * must lie within {@code [RHO_MIN, RHO_MAX]}.
         */
        static final double RHO = 0.1;
        /**
         * Multiplier applied to base rho for equality constraints. Equality constraints benefit from a much
         * higher penalty to enforce them tightly.
         */
        static final double RHO_EQ_OVER_RHO_INEQ = 1E+4;

        static final double RHO_MAX = 1E+6;

        static final double RHO_MIN = 1E-6;

        /**
         * Tolerance for classifying two bounds as an equality constraint.
         */
        static final double RHO_TOL = 1E-4;

        /**
         * Number of internal Ruiz scaling iterations to apply, when
         * {@link Optimisation.Options#equilibration} is not set.
         */
        static final int SCALING_ITERATIONS = 5;

        /**
         * Primal regularisation parameter used on the KKT block for {@code x}.
         */
        static final double SIGMA = 1E-06;

        static final double SMALL = 1e-10;

        /**
         * The iterations are not stopped early when they seem to have stalled. Convergence often stalls for
         * long before picking up again (typically after rho has been adapted), and no rule tried to tell
         * those apart from the runs that never converge saved much time without losing solutions.
         *
         * @return A size-dependent iteration limit: 800 × √(m + n) iterations, capped by the user's
         *         {@link Options#iterations_abort} and the absolute ceiling {@link #MAX_ITERATIONS}.
         */
        static int maxIterations(final int m, final int n, final Optimisation.Options options) {

            int max = options.iterations_abort;
            if (max == Integer.MAX_VALUE) {
                max = MAX_ITERATIONS;
            }

            int candidate = (int) (800.0 * Math.sqrt(m + n));
            return Math.min(candidate, max);
        }

        static int updateInterval(final int maxIterations, final Optimisation.Options options) {
            // return (int) Math.sqrt(maxIterations);
            return UPDATE_INTERVAL;
        }

    }

    static final class Integration extends ExpressionsBasedModel.Integration<ConvexSolver> {

        Integration() {
            super();
        }

        @Override
        public ConvexSolver build(final ExpressionsBasedModel model) {

            if (model.options.convex().isExtendedPrecision()) {
                Composer<Quadruple> composer = AlternatingDirectionSolver.build(model, GenericStore.R128);
                return new IterativeRefinementForAlternatingDirectionSolver(model.options, composer);
            } else {
                Composer<Double> composer = AlternatingDirectionSolver.build(model, R064Store.FACTORY);
                return new AlternatingDirectionSolver(composer.toProblem(), model.options, composer.getStructure());
            }
        }

        @Override
        public boolean isCapable(final ExpressionsBasedModel model) {
            return !model.isAnyVariableInteger() && model.isAnyObjectiveQuadratic() && !model.isAnyConstraintQuadratic();
        }

        /**
         * An approximate solution - not converged, but the relaxed tolerances are met - is accepted as
         * optimal if it validates against the model. When not even the relaxed tolerances are met the
         * solution is all NaN - that would pass the validation, but stays APPROXIMATE. No infeasibility
         * certificate: an INFEASIBLE result has neither dual values nor a reduced gradient.
         */
        @Override
        public Result toModelState(final Result solverState, final ExpressionsBasedModel model) {

            Result modelDuals = solverState.getState() == State.INFEASIBLE ? new Result(State.INFEASIBLE, solverState)
                    : ExpressionsBasedModel.Integration.toModelDuals(solverState, model, this.getSolverSense());

            Result modelState;
            if (model.options.convex().isExtendedPrecision()) {
                modelState = ExpressionsBasedModel.Integration.expandFreeToFull(modelDuals, model, ArrayR256.FACTORY, modelDuals.getReducedGradient(),
                        this.getSolverSense());
            } else {
                modelState = ExpressionsBasedModel.Integration.expandFreeToFull(modelDuals, model, ArrayR064.FACTORY, modelDuals.getReducedGradient(),
                        this.getSolverSense());
            }

            if (modelState.getState() == State.APPROXIMATE && ConvexSolver.isFinite(modelState) && model.validate(modelState)) {
                modelState = modelState.withState(State.OPTIMAL);
            }

            return modelState;
        }

        @Override
        public Result toSolverState(final Result modelState, final ExpressionsBasedModel model) {
            return ExpressionsBasedModel.Integration.reduceFullToFree(modelState, model, ArrayR064.FACTORY);
        }

        @Override
        protected Optimisation.Sense getSolverSense() {
            return Optimisation.Sense.MIN;
        }

    }

    /**
     * Immutable problem data: P, q, A, l, u as described in the OSQP formulation.
     */
    static final class Problem implements Structure2D {

        /**
         * Linear constraint matrix A (dimension m × n).
         */
        final R064CSC A;
        /**
         * Lower bounds l on the constraints (length m).
         */
        final double[] l;
        /**
         * Upper-triangular part of the quadratic cost matrix P in CSC format (dimension n × n).
         */
        final R064CSC P;
        /**
         * Linear cost vector q (length n).
         */
        final double[] q;
        /**
         * Upper bounds u on the constraints (length m).
         */
        final double[] u;

        Problem(final ColumnsSupplier<?> P, final PhysicalStore<?> q, final ColumnsSupplier<?> A, final PhysicalStore<?> l, final PhysicalStore<?> u) {

            super();

            this.P = P.toCSC();
            this.q = q.toRawCopy1D();

            this.A = A.toCSC();
            this.l = l.toRawCopy1D();
            this.u = u.toRawCopy1D();
        }

        Problem(final Problem src) {

            super();

            P = src.P.copyCSC();
            q = src.q.clone();

            A = src.A.copyCSC();
            l = src.l.clone();
            u = src.u.clone();
        }

        Problem(final R064CSC P, final double[] q, final R064CSC A, final double[] l, final double[] u) {

            super();

            this.P = P.copyCSC();
            this.q = q.clone();

            this.A = A.copyCSC();
            this.l = l.clone();
            this.u = u.clone();
        }

        Problem(final R064CSC.Builder P, final double[] q, final R064CSC.Builder A, final double[] l, final double[] u) {

            super();

            this.P = P.build();
            this.q = q;

            this.A = A.build();
            this.l = l;
            this.u = u;
        }

        @Override
        public int getColDim() {
            return A.getColDim();
        }

        @Override
        public int getRowDim() {
            return A.getRowDim();
        }
    }

    /**
     * Primal–dual solution pair (x, y).
     */
    static final class Solution {

        /** Primal variables x. */
        final double[] x;
        /** Dual variables y associated with {@code l ≤ A x ≤ u}. */
        final double[] y;

        Solution(final int m, final int n) {
            super();
            x = new double[n];
            y = new double[m];
        }

        Solution(final Structure2D dimensions) {
            this(dimensions.getRowDim(), dimensions.getColDim());
        }

        /**
         * @param approximate Not converged, but the relaxed tolerances are met - the dual variables are kept,
         *                    as well as the primal.
         */
        Optimisation.Result compose(final double value, final Optimisation.State state, final boolean approximate) {

            Optimisation.Result result = Optimisation.Result.of(value, state, x);

            if ((state.isFeasible() || approximate) && ConvexSolver.isDualMeaningful(state) && y != null && y.length > 0) {
                result = result.withDualSolution(() -> ArrayR064.wrap(y));
            }

            return result;
        }

    }

    /**
     * Maps solver indices to model entities.
     */
    static final class Structure implements EntityMap {

        /**
         * For each solver variable, the row of its bound constraint, or -1 if it has none.
         */
        private final int[] myBoundRows;
        /**
         * For each solver variable with a bound row, the coefficient of that row: the variable's adjustment
         * factor if the bounds are adjusted, or else 1.
         */
        private final double[] myBoundScales;
        /**
         * Replaced, not modified, when a bound row's type changes – results already returned refer to it.
         */
        private ConstraintsMetaData myConstraintsMetaData;
        private final int[] myModelIndices;
        /**
         * Number of constraints.
         */
        final int m;

        /**
         * Number of variables.
         */
        final int n;

        Structure(final int m, final int n, final boolean mapped) {

            super();

            this.m = m;
            this.n = n;
            myBoundRows = new int[n];
            Arrays.fill(myBoundRows, -1);
            myBoundScales = new double[n];
            myConstraintsMetaData = ConstraintsMetaData.newInstance(m, mapped);
            myConstraintsMetaData.setSignedRows(true);
            myModelIndices = new int[n];
        }

        Structure(final Structure2D dimensions, final boolean mapped) {
            this(dimensions.getRowDim(), dimensions.getColDim(), mapped);
        }

        @Override
        public int countAdditionalConstraints() {
            return 0;
        }

        @Override
        public int countEqualityConstraints() {
            return 0;
        }

        @Override
        public int countInequalityConstraints() {
            return m;
        }

        @Override
        public int countModelVariables() {
            return n;
        }

        @Override
        public int countSlackVariables() {
            return 0;
        }

        @Override
        public int countVariables() {
            return n;
        }

        @Override
        public EntryPair<ModelEntity<?>, ConstraintType> getConstraint(final int idc) {
            return myConstraintsMetaData.getEntry(idc);
        }

        @Override
        public EntryPair<ModelEntity<?>, ConstraintType> getSlack(final int ids) {
            return null;
        }

        @Override
        public int indexOf(final int solverIndex) {
            return myModelIndices[solverIndex];
        }

        @Override
        public boolean isNegated(final int solverIndex) {
            return false;
        }

        int getBoundRow(final int j) {
            return myBoundRows[j];
        }

        double getBoundScale(final int j) {
            return myBoundScales[j];
        }

        ConstraintsMetaData getConstraintsMetaData() {
            return myConstraintsMetaData;
        }

        /**
         * The objective's adjustment factor (10^exponent), the scaling applied to the objective when the
         * problem was built from a model. 1.0 means no scaling.
         */
        double getObjectiveAdjustmentFactor() {
            return myConstraintsMetaData.getMultiplierScale();
        }

        boolean isEntityMap() {
            return myConstraintsMetaData.isEntityMap();
        }

        void setBoundRow(final int j, final int row, final double scale) {
            myBoundRows[j] = row;
            myBoundScales[j] = scale;
        }

        void setConstraintEntry(final int i, final ModelEntity<?> entity, final ConstraintType type, final boolean adjusted) {
            myConstraintsMetaData.setEntry(i, entity, type, false, adjusted);
        }

        void setObjectiveAdjustmentFactor(final double factor) {
            myConstraintsMetaData.setMultiplierScale(factor);
        }

        void setVariableEntry(final int j, final int index) {
            myModelIndices[j] = index;
        }

        void updateBoundLimits(final int j, final double lower, final double upper) {
            myConstraintsMetaData = myConstraintsMetaData.withLimits(myBoundRows[j], lower, upper);
        }

    }

    /**
     * Mutable workspace for ADMM iterates and intermediate vectors.
     */
    static final class Work {

        /**
         * A · x, used when forming primal residuals.
         */
        final double[] Ax;

        /**
         * A · Δx, used in dual- and infeasibility checks.
         */
        final double[] Axd;

        /**
         * Current base penalty parameter ρ used to build {@link #rho}. This is the runtime counterpart of
         * {@link Configuration#RHO} and may be adapted during the solve.
         */
        double baseRho;

        /**
         * Cached ratio between the residuals and their tolerances, the larger of the primal and dual ones,
         * from the last (non-approximate) checkTermination call. Converged when this is below 1.
         */
        double cachedConvergenceRatio = Double.NaN;

        /**
         * Cached dual magnitude (max of norm(q), norm(yA), norm(Px)) from last checkTermination call.
         */
        double cachedDualMagnitude = Double.NaN;

        /**
         * Cached dual residual norm from last checkTermination call.
         */
        double cachedDualResidual = Double.NaN;

        /**
         * Cached primal magnitude (max of norm(z), norm(Ax)) from last checkTermination call.
         */
        double cachedPrimalMagnitude = Double.NaN;

        /**
         * Cached primal residual norm from last checkTermination call.
         */
        double cachedPrimalResidual = Double.NaN;

        /**
         * Classification of each constraint:
         * <ul>
         * <li>equality (1) l[i] == u[i]
         * <li>inequality (0) at least one of l[i], u[i] is finite
         * <li>loose (-1) both bounds are infinite (effectively disabled)
         * </ul>
         */
        final byte[] constraintType;

        /**
         * P · x, used when forming dual residuals.
         */
        final double[] Px;

        /**
         * P · Δx, used when checking dual infeasibility.
         */
        final double[] Pxd;

        /**
         * Vector of current penalty parameters ρ, one per constraint.
         */
        final ReciprocalPair rho;

        /**
         * Current primal iterate x.
         */
        double[] x;

        /**
         * Previous primal iterate x. After ADMM updates, holds the dual residual vector for use by
         * {@link #estimateRho()}.
         */
        double[] x0;

        /**
         * Difference between consecutive primal iterates.
         */
        final double[] xd;

        /**
         * Stacked intermediate iterate [x̃; z̃] appearing in the KKT solve.
         */
        final double[] xz;

        /**
         * Current dual iterate y.
         */
        final double[] y;

        /**
         * A' · y, used when forming dual residuals.
         */
        final double[] yA;

        /**
         * Difference between consecutive dual iterates.
         */
        final double[] yd;

        /**
         * A' · Δy, used in primal infeasibility checks.
         */
        final double[] ydA;

        /**
         * Current auxiliary iterate z enforcing the constraints.
         */
        double[] z;

        /**
         * Previous auxiliary iterate z. After ADMM updates, holds the primal residual vector for use by
         * {@link #estimateRho()}.
         */
        double[] z0;

        Work(final int m, final int n) {

            super();

            baseRho = Configuration.RHO;
            rho = new ReciprocalPair(m);

            constraintType = new byte[m];
            x = new double[n];
            z = new double[m];
            xz = new double[n + m];
            x0 = new double[n];
            z0 = new double[m];
            y = new double[m];
            Ax = new double[m];
            Px = new double[n];
            yA = new double[n];
            yd = new double[m];
            ydA = new double[n];
            xd = new double[n];
            Pxd = new double[n];
            Axd = new double[m];
        }

        Work(final Structure2D dimensions) {
            this(dimensions.getRowDim(), dimensions.getColDim());
        }

        /**
         * Resets working iterates x, z, y to zero (cold-start).
         */
        void resetSolution() {
            Arrays.fill(x, 0);
            Arrays.fill(z, 0);
            Arrays.fill(y, 0);
        }
    }

    /**
     * Should variable lower/upper bounds be read in their numerically-adjusted form? Bounds are modelled as
     * rows in {@code A} with a single coefficient, the variable's adjustment factor if adjusted or else 1,
     * and the bounds as {@code l} and {@code u}. Unit rows keep the bounds in model units.
     */
    private static final boolean ADJUSTED_BOUNDS = false;
    /**
     * Should constraint coefficients and limits be read in their numerically-adjusted form?
     */
    private static final boolean ADJUSTED_CONSTRAINTS = true;
    /**
     * Should the objective's linear and quadratic coefficients be read in their numerically-adjusted form?
     */
    private static final boolean ADJUSTED_OBJECTIVE = true;
    private static final double SCALED_INFINITY = Configuration.INFINITY * Equilibrator.MIN;

    static final Integration INTEGRATION = new Integration();

    static <N extends Comparable<N>> Composer<N> build(final ExpressionsBasedModel model, final PhysicalStore.Factory<N, ?> factory) {

        List<Variable> freeVariables = model.getFreeVariables();
        Set<IntIndex> fixedVariables = model.getFixedVariables();

        Expression objective = model.objective().compensate(fixedVariables);

        Expression[] constraints = model.constraints().map(constr -> constr.compensate(fixedVariables)).filter(Expression::isAnyLinearFactorNonZero)
                .toArray(Expression[]::new);

        Variable[] bounds = freeVariables.stream().filter(Variable::isConstraint).toArray(Variable[]::new);

        int n = freeVariables.size();
        int m = constraints.length + bounds.length;

        Composer<N> retVal = new Composer<>(factory, m, n, true);

        for (int j = 0; j < n; j++) {
            retVal.setVariable(j, freeVariables.get(j));
        }

        boolean max = model.getOptimisationSense() == Optimisation.Sense.MAX;

        retVal.getStructure().setObjectiveAdjustmentFactor(ADJUSTED_OBJECTIVE ? objective.getAdjustmentFactor() : PrimitiveMath.ONE);

        for (IntIndex key : objective.getLinearKeySet()) {
            int index = model.indexOfFreeVariable(key.index);
            if (index >= 0 && index < n) {
                BigDecimal val = objective.get(key, ADJUSTED_OBJECTIVE);
                // q[index] = max ? -val : val;
                retVal.setInQ(index, max ? val.negate() : val);
            }
        }

        for (IntRowColumn key : objective.getQuadraticKeySet()) {
            int row = model.indexOfFreeVariable(key.row);
            int col = model.indexOfFreeVariable(key.column);
            if (row >= 0 && row < n && col >= 0 && col < n) {
                BigDecimal val = objective.get(key, ADJUSTED_OBJECTIVE);
                retVal.setInP(row, col, max ? val.negate() : val);
            }
        }

        // R064CSC.Builder aBuilder = R064CSC.newBuilder(m, n);
        // double[] l = new double[m];
        // double[] u = new double[m];

        int row = 0;
        for (Expression constraint : constraints) {

            for (IntIndex key : constraint.getLinearKeySet()) {
                int modelCol = key.index;
                int solverCol = model.indexOfFreeVariable(modelCol);
                if (solverCol >= 0 && solverCol < n) {
                    BigDecimal value = constraint.get(key, ADJUSTED_CONSTRAINTS);
                    retVal.setInA(row, solverCol, value);
                    // aBuilder.set(row, solverCol, value);
                }
            }

            BigDecimal lower = constraint.getLowerLimit(ADJUSTED_CONSTRAINTS, Configuration.INFINITY2.negate());
            BigDecimal upper = constraint.getUpperLimit(ADJUSTED_CONSTRAINTS, Configuration.INFINITY2);
            retVal.setConstraint(row, lower, constraint, upper, constraint.getConstraintType(), ADJUSTED_CONSTRAINTS);
            row++;
        }

        for (Variable bound : bounds) {

            int index = model.indexOfFreeVariable(bound);

            BigDecimal coefficient = ADJUSTED_BOUNDS ? bound.adjust(BigMath.ONE) : BigMath.ONE;
            retVal.setInA(row, index, coefficient);

            BigDecimal lower = bound.getLowerLimit(ADJUSTED_BOUNDS, Configuration.INFINITY2.negate());
            BigDecimal upper = bound.getUpperLimit(ADJUSTED_BOUNDS, Configuration.INFINITY2);
            retVal.setConstraint(row, lower, bound, upper, bound.getConstraintType(), ADJUSTED_BOUNDS);
            retVal.getStructure().setBoundRow(index, row, coefficient.doubleValue());
            row++;
        }

        // Problem data = new Problem(pBuilder, q, aBuilder, l, u);

        // return new AlternatingDirectionSolver(data, model.options, structure);

        return retVal;
    }

    private transient double[] myCachedReducedGradient = null;

    /** Problem data */
    private final Problem myData;

    /**
     * The estimated cost of a KKT refactorisation, relative to that of a solve, see
     * {@link FactorKKT#estimateFactorisationCost()}.
     */
    private final double myFactorisationCost;

    /** KKT System body */
    private final FactorKKT myKKT;

    /**
     * The KKT system is factorised with the dual weights of polishing, see {@link #polish(double)}, and needs
     * to be refactorised with ρ before it is used for iterations again.
     */
    private transient boolean myKKTPolished = false;

    /**
     * The effort spent on polishing, see {@link #polish(double)}, counted in solves – see
     * {@link Configuration#POLISH_EFFORT}. Reset for each solve.
     */
    private transient double myPolishEffort = 0.0;

    /**
     * The latest guess of which constraints are active, when polishing, see {@link #polish(double)} – the
     * same guess would give the same solution. Reset for each solve, and when polishing runs out of budget.
     */
    private transient byte[] myPolishGuess = null;

    /**
     * Index of the first of the {@link Configuration#POLISH_WEIGHTS} to try, when polishing, see
     * {@link #polish(double)} – those before it failed to factorise. Reset for each solve, and left unchanged
     * when none of them factorise, as they may for another guess.
     */
    private transient int myPolishWeight = 0;

    /** scaling vectors */
    private final RuizScaling myScaling;

    /** problem solution */
    private final Solution mySolution;

    private final Structure myStructure;

    /** Working arrays for the solver */
    private final Work myWork;

    AlternatingDirectionSolver(final Problem data, final Optimisation.Options options) {
        this(data, options, new Structure(data, false));
    }

    AlternatingDirectionSolver(final Problem data, final Optimisation.Options options, final Structure structure) {

        super(options);

        // options.debug(AlternatingDirectionSolver.class);

        myData = data;
        myStructure = structure;
        myScaling = new RuizScaling(options.getEquilibration(Configuration.SCALING_ITERATIONS), data);
        myWork = new Work(data);
        mySolution = new Solution(data);

        myScaling.update(myData);

        this.updateRho(true, false);

        myKKT = FactorKKT.of(data.P, data.A, Configuration.SIGMA, myWork.rho);
        myFactorisationCost = myKKT.estimateFactorisationCost();

        state = State.UNEXPLORED;
    }

    @Override
    public boolean fixVariable(final int index, final double value) {
        return this.updateRange(index, value, value);
    }

    @Override
    public double getDualMultiplier(final int index) {
        return mySolution.y[index];
    }

    @Override
    public Optional<ExpressionsBasedModel.EntityMap> getEntityMap() {
        return myStructure != null ? Optional.of(myStructure) : Optional.empty();
    }

    @Override
    public double getReducedGradient(final int index) {
        if (myCachedReducedGradient == null) {
            myCachedReducedGradient = this.computeReducedGradient();
        }
        return myCachedReducedGradient[index];
    }

    @Override
    public boolean updateRange(final int index, final double lower, final double upper) {

        int row = myStructure.getBoundRow(index);
        if (row < 0) {
            return false;
        }

        myCachedReducedGradient = null;

        double scalar = myStructure.getBoundScale(index) * myScaling.dual.values[row];

        myData.l[row] = lower * scalar;
        myData.u[row] = upper * scalar;

        myStructure.updateBoundLimits(index, lower, upper);

        state = State.UNEXPLORED;

        return this.updateRho(true, true);
    }

    /**
     * Iterative refinement update
     */
    public boolean updateRefined(final MatrixStore<Quadruple> q, final MatrixStore<Quadruple> l, final MatrixStore<Quadruple> u) {

        myWork.resetSolution();

        q.supplyTo(myData.q);
        MULTIPLY.invoke(myData.q, myScaling.primal.values);
        MULTIPLY.invoke(myData.q, myScaling.cost);

        l.supplyTo(myData.l);
        MULTIPLY.invoke(myData.l, myScaling.dual.values);

        u.supplyTo(myData.u);
        MULTIPLY.invoke(myData.u, myScaling.dual.values);

        state = State.UNEXPLORED;

        return this.updateRho(true, true);
    }

    /**
     * Adapts the penalty parameter ρ based on current primal/dual residuals.
     * <p>
     * If {@link #estimateRho()} differs from the current {@link Work#baseRho} by more than
     * {@link Configuration#ADAPTIVE_RHO_TOLERANCE}, updates ρ and refactorises the KKT system.
     *
     * @return {@code true} if successful or no update needed; {@code false} if refactorisation failed
     */
    private boolean adaptRho() {

        double candidateRho = this.estimateRho();

        boolean exitflag = true;

        if ((candidateRho > myWork.baseRho * Configuration.ADAPTIVE_RHO_TOLERANCE) || (candidateRho < myWork.baseRho / Configuration.ADAPTIVE_RHO_TOLERANCE)) {
            myWork.baseRho = candidateRho;
            exitflag = this.updateRho(false, true);
        }

        return exitflag;
    }

    /**
     * Computes the dual residual {@code ‖P x + q + A' y‖∞} and stores the residual vector in {@link Work#x0}
     * for {@link #estimateRho()}.
     */
    private double calculateDualResidual() {

        System.arraycopy(myData.q, 0, myWork.x0, 0, myData.getColDim());

        R064CSC.multiplySymmetric(myWork.Px, myData.P, myWork.x);

        AXPY.invoke(myWork.x0, PrimitiveMath.ONE, myWork.Px, myWork.x0);

        R064CSC.multiply(myWork.yA, myWork.y, myData.A);
        AXPY.invoke(myWork.x0, 1, myWork.yA, myWork.x0);

        return NRMINF.invoke(myWork.x0);
    }

    /**
     * Computes the primal residual {@code ‖A x - z‖∞} and stores the residual vector in {@link Work#z0} for
     * {@link #estimateRho()}.
     */
    private double calculatePrimalResidual() {

        R064CSC.multiply(myWork.Ax, myData.A, myWork.x);
        AXPY.invoke(myWork.z0, PrimitiveMath.NEG, myWork.z, myWork.Ax);

        return NRMINF.invoke(myWork.z0);
    }

    /**
     * Evaluates termination criteria based on primal/dual residuals and infeasibility certificates.
     *
     * @param approximate if {@code true}, relaxes tolerances for near-feasible iterates
     * @return {@code true} if a terminal condition is detected; {@code false} otherwise
     */
    private boolean checkTermination(final boolean approximate) {

        boolean exitflag = false;
        boolean iterationPrimalFeasible = false, iterationDualFeasible = false, problemPrimalInfeasible = false, problemDualInfeasible = false;

        NumberContext accuracy = approximate ? Configuration.APPROXIMATE : Configuration.ACCURACY;

        double primalResidual = this.calculatePrimalResidual();
        double dualResidual = this.calculateDualResidual();

        myWork.cachedPrimalResidual = primalResidual;
        myWork.cachedDualResidual = dualResidual;

        if (primalResidual > Configuration.INFINITY || dualResidual > Configuration.INFINITY) {
            state = State.INVALID;
            return true;
        }

        double primMagnitude = Math.max(NRMINF.invoke(myWork.z), NRMINF.invoke(myWork.Ax));
        myWork.cachedPrimalMagnitude = primMagnitude;
        double primRatio = primalResidual / accuracy.error(primMagnitude);

        if (primRatio < PrimitiveMath.ONE) {
            iterationPrimalFeasible = true;
        } else {
            problemPrimalInfeasible = this.isPrimalInfeasible(approximate ? Configuration.APPROXIMATE : Configuration.INFEASIBILITY);
        }

        double dualMagnitude = MissingMath.max(NRMINF.invoke(myData.q), NRMINF.invoke(myWork.yA), NRMINF.invoke(myWork.Px));
        myWork.cachedDualMagnitude = dualMagnitude;
        double dualTolerance = accuracy.error(dualMagnitude);

        if (dualResidual < dualTolerance) {
            iterationDualFeasible = true;
        } else {
            problemDualInfeasible = this.isDualInfeasible(approximate ? Configuration.APPROXIMATE : Configuration.INFEASIBILITY);
        }

        if (iterationPrimalFeasible && iterationDualFeasible && !approximate) {

            double[] x = myWork.x.clone();
            double[] Ax = new double[myData.getRowDim()];

            double clampedRatio = this.clampToBounds(x, Ax) / accuracy.error(primMagnitude);

            if (clampedRatio < PrimitiveMath.ONE) {
                System.arraycopy(x, 0, myWork.x, 0, x.length);
                System.arraycopy(Ax, 0, myWork.Ax, 0, Ax.length);
                for (int i = 0; i < Ax.length; i++) {
                    myWork.z[i] = Math.min(Math.max(myData.l[i], Ax[i]), myData.u[i]);
                }
            } else {
                iterationPrimalFeasible = false;
                primRatio = clampedRatio;
            }
        }

        if (!approximate) {
            myWork.cachedConvergenceRatio = Math.max(primRatio, dualResidual / dualTolerance);
        }

        if (iterationPrimalFeasible && iterationDualFeasible) {
            state = State.OPTIMAL;
            exitflag = true;
        } else if (problemPrimalInfeasible) {
            state = State.INFEASIBLE;
            exitflag = true;
        } else if (problemDualInfeasible) {
            // Dual infeasibility certifies that the (primal) problem is unbounded
            state = State.UNBOUNDED;
            exitflag = true;
        } else {
            state = State.APPROXIMATE;
        }

        return exitflag;
    }

    /**
     * Moves each variable with a bound row onto its bounds, as the model will when the solution is written
     * back to it (variable values are clamped to their limits), and then calculates {@code A x} at that
     * point. The bound rows hold the variable bounds to within the same global tolerance as any other row, so
     * a variable near zero may be outside its bound by an amount that is small relative to the problem but
     * not to the rows it is part of – clamping moves it and those rows absorb the difference.
     *
     * @param x  The (scaled) primal solution, clamped in place
     * @param Ax Output, {@code A x} at the clamped point
     * @return The largest violation of any row at the clamped point, {@code ‖A x - Π(A x)‖∞} where {@code Π}
     *         projects onto {@code [l, u]}
     */
    private double clampToBounds(final double[] x, final double[] Ax) {

        double[] l = myData.l;
        double[] u = myData.u;

        for (int j = 0; j < x.length; j++) {
            int row = myStructure.getBoundRow(j);
            if (row >= 0) {
                double coefficient = myStructure.getBoundScale(j) * myScaling.dual.values[row] * myScaling.primal.values[j];
                double value = coefficient * x[j];
                if (value < l[row]) {
                    x[j] = l[row] / coefficient;
                } else if (value > u[row]) {
                    x[j] = u[row] / coefficient;
                }
            }
        }

        R064CSC.multiply(Ax, myData.A, x);

        double retVal = PrimitiveMath.ZERO;
        for (int i = 0; i < Ax.length; i++) {
            double projected = Math.min(Math.max(l[i], Ax[i]), u[i]);
            retVal = Math.max(retVal, Math.abs(Ax[i] - projected));
        }
        return retVal;
    }

    /**
     * Computes the reduced gradient, in the bounded-variable sense, in original (unscaled) coordinates: the
     * gradient of the Lagrangian without the variable-bound rows, so that at an optimum it is non-zero only
     * for variables at an active bound. (The bound multipliers are also reported as dual values, with the
     * variables.)
     * <p>
     * Evaluates {@code P_s x_s + q_s + A_s' y_s}, with the bound rows' multipliers left out, using scaled
     * data and work arrays, then unscales each component by {@code primal.inverse[j] / cost}, and by the
     * objective's adjustment factor to get model units.
     */
    private double[] computeReducedGradient() {
        int n = myData.getColDim();
        double[] gradient = new double[n];
        double[] Px = new double[n];
        double[] yA = new double[n];
        double[] rowMultipliers = Arrays.copyOf(myWork.y, myWork.y.length);
        for (int j = 0; j < n; j++) {
            int boundRow = myStructure.getBoundRow(j);
            if (boundRow >= 0) {
                rowMultipliers[boundRow] = PrimitiveMath.ZERO;
            }
        }
        R064CSC.multiplySymmetric(Px, myData.P, myWork.x);
        R064CSC.multiply(yA, rowMultipliers, myData.A);
        double invCost = PrimitiveMath.ONE / (myScaling.cost * myStructure.getObjectiveAdjustmentFactor());
        for (int j = 0; j < n; j++) {
            gradient[j] = (Px[j] + myData.q[j] + yA[j]) * myScaling.primal.inverse[j] * invCost;
        }
        return gradient;
    }

    /**
     * Estimates a primal–dual balanced penalty parameter ρ.
     * <p>
     * Uses the current primal residual {@code ‖z0‖∞} and dual residual {@code ‖x0‖∞}, normalised by typical
     * problem magnitudes ({@code z}, {@code A x}, {@code q}, {@code yA}, {@code P x}), to form a
     * scale-invariant ratio of primal to dual error. The resulting estimate is then clamped to
     * [{@link Configuration#RHO_MIN}, {@link Configuration#RHO_MAX}].
     *
     * @return a penalty parameter ρ adapted to the current primal/dual residual balance
     */
    private double estimateRho() {

        double primalResidual = NRMINF.invoke(myWork.z0);
        double primScale = Double.isNaN(myWork.cachedPrimalMagnitude) ? Math.max(NRMINF.invoke(myWork.z), NRMINF.invoke(myWork.Ax))
                : myWork.cachedPrimalMagnitude;
        primalResidual /= (primScale + Configuration.SMALL);

        double dualResidual = NRMINF.invoke(myWork.x0);
        double dualScale = Double.isNaN(myWork.cachedDualMagnitude)
                ? MissingMath.max(NRMINF.invoke(myData.q), NRMINF.invoke(myWork.yA), NRMINF.invoke(myWork.Px))
                : myWork.cachedDualMagnitude;
        dualResidual /= (dualScale + Configuration.SMALL);

        double estimate = myWork.baseRho * Math.sqrt(primalResidual / (dualResidual + Configuration.SMALL));
        return Math.min(Math.max(Configuration.RHO_MIN, estimate), Configuration.RHO_MAX);
    }

    /**
     * Guesses which constraints are active, when polishing, see {@link #polish(double)}: those whose dual
     * variable points to a bound, that are violated, or whose slack is (relatively) at most {@code slack} –
     * at the nearer bound if both would do. Equality constraints are always active.
     *
     * @param slack The relative slack
     * @param Ax    A·x
     * @param side  Set to -1 for a constraint active at its lower bound, 1 at its upper, 2 for an equality
     *              constraint and 0 for an inactive one
     * @param bound Set to the bound of each active constraint
     * @return The number of active constraints
     */
    private int guessActive(final double slack, final double[] Ax, final byte[] side, final double[] bound) {

        double[] l = myData.l;
        double[] u = myData.u;
        double[] y = myWork.y;
        double[] z = myWork.z;

        int retVal = 0;

        for (int i = 0, m = myData.getRowDim(); i < m; i++) {

            side[i] = 0;

            if (myWork.constraintType[i] < 0) {
                continue;
            }

            boolean finiteL = l[i] > -SCALED_INFINITY;
            boolean finiteU = u[i] < SCALED_INFINITY;

            if (finiteL && finiteU && l[i] == u[i]) {
                side[i] = 2;
                bound[i] = l[i];
                retVal++;
                continue;
            }

            double slackL = finiteL ? Ax[i] - l[i] : PrimitiveMath.POSITIVE_INFINITY;
            double slackU = finiteU ? u[i] - Ax[i] : PrimitiveMath.POSITIVE_INFINITY;

            boolean atL = finiteL && (z[i] - l[i] < -y[i] || slackL <= slack * (PrimitiveMath.ONE + Math.abs(l[i])));
            boolean atU = finiteU && (u[i] - z[i] < y[i] || slackU <= slack * (PrimitiveMath.ONE + Math.abs(u[i])));

            if (atL && atU || myWork.constraintType[i] == 1 && !atL && !atU) {
                atL = slackL <= slackU;
                atU = !atL;
            }

            if (atL) {
                side[i] = -1;
                bound[i] = l[i];
                retVal++;
            } else if (atU) {
                side[i] = 1;
                bound[i] = u[i];
                retVal++;
            }
        }

        return retVal;
    }

    private void initialiseDual(final Access1D<?> y) {

        y.supplyTo(myWork.y);

        MULTIPLY.invoke(myWork.y, myScaling.dual.inverse);
        MULTIPLY.invoke(myWork.y, myScaling.cost);
    }

    private void initialisePrimal(final Access1D<?> x) {

        x.supplyTo(myWork.x);

        MULTIPLY.invoke(myWork.x, myScaling.primal.inverse);

        R064CSC.multiply(myWork.z, myData.A, myWork.x);
    }

    /**
     * Tests dual infeasibility by checking if Δx certifies an unbounded ray: q'Δx < 0 with P Δx ≈ 0 and A Δx
     * respecting bound structure. The tests are relative to the size of Δx – they are the same for Δx scaled
     * to unit length.
     *
     * @param tolerance infeasibility tolerance
     * @return {@code true} if the problem is certified dual infeasible
     */
    private boolean isDualInfeasible(final NumberContext tolerance) {

        double normDeltaX = NRMINF.invoke(myWork.xd);

        if (!tolerance.isZero(normDeltaX)) {

            double error = tolerance.error(PrimitiveMath.ONE) * normDeltaX;

            if (DOT.invoke(myData.q, myWork.xd) < -error) {

                R064CSC.multiplySymmetric(myWork.Pxd, myData.P, myWork.xd);

                if (NRMINF.invoke(myWork.Pxd) < error) {
                    R064CSC.multiply(myWork.Axd, myData.A, myWork.xd);

                    for (int i = 0, m = myData.getRowDim(); i < m; i++) {
                        if (((myData.u[i] < SCALED_INFINITY) && (myWork.Axd[i] > error)) || ((myData.l[i] > -SCALED_INFINITY) && (myWork.Axd[i] < -error))) {
                            return false;
                        }
                    }

                    return true;
                }
            }
        }

        return false;
    }

    /**
     * Tests primal infeasibility by checking if Δy certifies an infeasible constraint system: u'Δy⁺ + l'Δy⁻ <
     * 0 with A'Δy ≈ 0.
     *
     * @param tolerance infeasibility tolerance
     * @return {@code true} if the problem is certified primal infeasible
     */
    private boolean isPrimalInfeasible(final NumberContext tolerance) {

        for (int i = 0, m = myData.getRowDim(); i < m; i++) {
            if (myData.u[i] > SCALED_INFINITY) {
                if (myData.l[i] < -SCALED_INFINITY) {
                    myWork.yd[i] = 0.0;
                } else {
                    myWork.yd[i] = Math.min(myWork.yd[i], 0.0);
                }
            } else if (myData.l[i] < -SCALED_INFINITY) {
                myWork.yd[i] = Math.max(myWork.yd[i], 0.0);
            }
        }

        double normDeltaY = NRMINF.invoke(myWork.yd);

        double error = tolerance.error(normDeltaY);

        if (!tolerance.isZero(normDeltaY)) {

            double lhs = 0.0;
            for (int i = 0, m = myData.getRowDim(); i < m; i++) {
                if (myWork.yd[i] > 0.0) {
                    lhs += myData.u[i] * myWork.yd[i];
                } else if (myWork.yd[i] < 0.0) {
                    lhs += myData.l[i] * myWork.yd[i];
                }
            }

            if (lhs < -error) {
                R064CSC.multiply(myWork.ydA, myWork.yd, myData.A);

                return NRMINF.invoke(myWork.ydA) < error;
            }
        }

        return false;
    }

    /**
     * Performs one ADMM iteration: forms the KKT system right-hand side from current iterates, solves for the
     * intermediate iterate [x̃; z̃], applies relaxation, updates the auxiliary variable z by projection, and
     * updates the dual variable y by gradient ascent.
     */
    private void performIteration() {

        double[] temp = myWork.x0;
        myWork.x0 = myWork.x;
        myWork.x = temp;

        temp = myWork.z0;
        myWork.z0 = myWork.z;
        myWork.z = temp;

        int m = myData.getRowDim();
        int n = myData.getColDim();

        // 1. Solve KKT-like system
        for (int j = 0; j < n; j++) {
            myWork.xz[j] = Configuration.SIGMA * myWork.x0[j] - myData.q[j];
        }
        for (int i = 0; i < m; i++) {
            myWork.xz[n + i] = myWork.z0[i] - myWork.rho.inverse[i] * myWork.y[i];
        }
        myKKT.ftran(myWork.xz);

        double tmp;

        // Apply relaxation and compute the step difference
        for (int j = 0; j < n; j++) {
            tmp = myWork.xz[j] - myWork.x0[j];
            myWork.xd[j] = Configuration.ALPHA * tmp;
            myWork.x[j] = myWork.x0[j] + myWork.xd[j];
        }

        // 2. Project onto box
        for (int i = 0; i < m; i++) {
            tmp = Configuration.ALPHA * myWork.xz[i + n] + (PrimitiveMath.ONE - Configuration.ALPHA) * myWork.z0[i] + myWork.rho.inverse[i] * myWork.y[i];
            myWork.z[i] = Math.min(Math.max(myData.l[i], tmp), myData.u[i]);
        }

        // 3. Dual update
        for (int i = 0; i < m; i++) {
            myWork.yd[i] = myWork.rho.values[i]
                    * (Configuration.ALPHA * myWork.xz[i + n] + (PrimitiveMath.ONE - Configuration.ALPHA) * myWork.z0[i] - myWork.z[i]);
            myWork.y[i] += myWork.yd[i];
        }
    }

    /**
     * Solution polishing, as in OSQP, for when the iterations end without converging – and, within a budget,
     * during the iterations, see {@link Configuration#POLISH_RATIO} and {@link Configuration#POLISH_EFFORT}.
     * Guesses which constraints are active at the optimum, see
     * {@link #guessActive(double, double[], byte[], double[])}, and solves the equality constrained QP they
     * define. That is done with the KKT factorisation of the iterations, only with other dual weights: one of
     * the {@link Configuration#POLISH_WEIGHTS} for the active constraints and
     * {@link Configuration#POLISH_WEIGHT_INACTIVE} for the others. That needs only a numerical
     * refactorisation, as when ρ is adapted. The right-hand side is that of an iteration from the current x
     * and y, and the effect of the weights is then removed by iterative refinement, see
     * {@link #refinePolished(byte[], double[], double[], double[], double[])}. If the active constraints are
     * linearly dependent, the multipliers are not unique, and may need to be shifted to get the right signs,
     * see {@link #shiftMultipliers(byte[], double[], double[], double)}.
     * <p>
     * Multipliers that still have the wrong sign are set to 0, and if they were wrong by more than the
     * tolerance those constraints are released – the attempt is repeated without them, at most
     * {@link Configuration#POLISH_RELEASES} times. Then a new guess is made, for the next of the
     * {@link Configuration#POLISH_SLACKS}. A guess the same as the previous one is skipped. A solution is
     * accepted if it is primal and dual feasible, and the duality gap is closed, to the accuracy required for
     * convergence – then it is optimal. The KKT system is left factorised with the polishing weights, see
     * {@link #myKKTPolished}.
     *
     * @param budget The most {@link #myPolishEffort} may grow to – no factorisation is started that would
     *               exceed it
     * @return true if a polished solution was accepted – then it replaces x, z and y
     */
    private boolean polish(final double budget) {

        int m = myData.getRowDim();
        int n = myData.getColDim();

        double[] q = myData.q;
        double[] l = myData.l;
        double[] u = myData.u;

        double[] iterateAx = new double[m];
        double[] Ax = new double[m];
        double[] Px = new double[n];
        double[] yA = new double[n];
        double[] x = new double[n];
        double[] nu = new double[m];
        double[] rhs = new double[n + m];

        byte[] side = new byte[m];
        double[] bound = new double[m];
        ReciprocalPair weights = new ReciprocalPair(m);

        R064CSC.multiply(iterateAx, myData.A, myWork.x);

        boolean accepted = false;

        attempts: for (double slack : Configuration.POLISH_SLACKS) {

            int nbActive = this.guessActive(slack, iterateAx, side, bound);

            if (myPolishGuess == null) {
                myPolishGuess = new byte[m];
            } else if (Arrays.equals(side, myPolishGuess)) {
                continue;
            }
            System.arraycopy(side, 0, myPolishGuess, 0, m);

            for (int release = 0; release <= Configuration.POLISH_RELEASES; release++) {

                double weight = PrimitiveMath.NaN;
                int first = myPolishWeight;
                for (; myPolishWeight < Configuration.POLISH_WEIGHTS.length; myPolishWeight++) {
                    if (myPolishEffort + myFactorisationCost > budget) {
                        if (this.isLogDebug()) {
                            this.log("Polish with slack {}: {} active, out of budget", slack, nbActive);
                        }
                        myPolishGuess = null;
                        break attempts;
                    }
                    double candidate = Configuration.POLISH_WEIGHTS[myPolishWeight];
                    for (int i = 0; i < m; i++) {
                        weights.values[i] = side[i] != 0 ? candidate : Configuration.POLISH_WEIGHT_INACTIVE;
                    }
                    weights.invert();
                    if (this.updatePolishWeights(weights)) {
                        weight = candidate;
                        break;
                    }
                }

                if (Double.isNaN(weight)) {
                    if (this.isLogDebug()) {
                        this.log("Polish with slack {}: {} active, factorisation failed", slack, nbActive);
                    }
                    myPolishWeight = first;
                    break attempts;
                }

                for (int j = 0; j < n; j++) {
                    rhs[j] = Configuration.SIGMA * myWork.x[j] - q[j];
                }
                for (int i = 0; i < m; i++) {
                    rhs[n + i] = side[i] != 0 ? bound[i] - weights.inverse[i] * myWork.y[i] : PrimitiveMath.ZERO;
                }
                this.solvePolished(rhs);
                System.arraycopy(rhs, 0, x, 0, n);
                for (int i = 0; i < m; i++) {
                    nu[i] = side[i] != 0 ? rhs[n + i] : PrimitiveMath.ZERO;
                }

                this.refinePolished(side, bound, x, nu, rhs);

                R064CSC.multiplySymmetric(Px, myData.P, x);
                R064CSC.multiply(yA, nu, myData.A);
                double dualTolerance = Configuration.ACCURACY.error(MissingMath.max(NRMINF.invoke(q), NRMINF.invoke(yA), NRMINF.invoke(Px)));

                if (this.shiftMultipliers(side, nu, rhs, dualTolerance)) {
                    this.refinePolished(side, bound, x, nu, rhs);
                    R064CSC.multiplySymmetric(Px, myData.P, x);
                }

                int nbReleased = 0;
                for (int i = 0; i < m; i++) {
                    if (side[i] == -1 && nu[i] > PrimitiveMath.ZERO || side[i] == 1 && nu[i] < PrimitiveMath.ZERO) {
                        if (Math.abs(nu[i]) > dualTolerance) {
                            side[i] = 0;
                            nbReleased++;
                        }
                        nu[i] = PrimitiveMath.ZERO;
                    }
                }

                this.clampToBounds(x, Ax);
                R064CSC.multiplySymmetric(Px, myData.P, x);
                R064CSC.multiply(yA, nu, myData.A);

                double primalResidual = PrimitiveMath.ZERO;
                double primalMagnitude = PrimitiveMath.ZERO;
                double support = PrimitiveMath.ZERO;
                for (int i = 0; i < m; i++) {
                    double projected = Math.min(Math.max(l[i], Ax[i]), u[i]);
                    primalResidual = Math.max(primalResidual, Math.abs(Ax[i] - projected));
                    primalMagnitude = MissingMath.max(primalMagnitude, Math.abs(projected), Math.abs(Ax[i]));
                    if (nu[i] > PrimitiveMath.ZERO) {
                        support += nu[i] * u[i];
                    } else if (nu[i] < PrimitiveMath.ZERO) {
                        support += nu[i] * l[i];
                    }
                }

                double dualResidual = PrimitiveMath.ZERO;
                double xPx = PrimitiveMath.ZERO;
                double qx = PrimitiveMath.ZERO;
                for (int j = 0; j < n; j++) {
                    dualResidual = Math.max(dualResidual, Math.abs(Px[j] + q[j] + yA[j]));
                    xPx += x[j] * Px[j];
                    qx += q[j] * x[j];
                }

                double primalObjective = PrimitiveMath.HALF * xPx + qx;
                double dualObjective = -PrimitiveMath.HALF * xPx - support;
                double gap = Math.abs(primalObjective - dualObjective);

                accepted = primalResidual < Configuration.ACCURACY.error(primalMagnitude) && dualResidual < dualTolerance
                        && gap < Configuration.ACCURACY.error(Math.max(Math.abs(primalObjective), Math.abs(dualObjective)));

                if (this.isLogDebug()) {
                    this.log("Polish with slack {}: {} active, weight {}, primal residual {}, dual residual {}, gap {}, {} released, accepted {}", slack,
                            nbActive, weight, primalResidual, dualResidual, gap, nbReleased, accepted);
                }

                if (accepted) {

                    System.arraycopy(x, 0, myWork.x, 0, n);
                    System.arraycopy(nu, 0, myWork.y, 0, m);
                    System.arraycopy(Ax, 0, myWork.Ax, 0, m);
                    for (int i = 0; i < m; i++) {
                        myWork.z[i] = Math.min(Math.max(l[i], Ax[i]), u[i]);
                    }
                    myWork.cachedPrimalResidual = primalResidual;
                    myWork.cachedDualResidual = dualResidual;

                    break attempts;
                }

                if (nbReleased == 0) {
                    break;
                }
                nbActive -= nbReleased;
            }
        }

        return accepted;
    }

    private void printHeader() {
        this.log();
        this.printf("%s\t%12s\t%12s\t%12s\t%12s\t%12s\t%12s", "Iter", "Objective", "PrimResidual", "DualResidual", "rho", "Time (ms)", "State");
        this.log("----\t------------\t------------\t------------\t------------\t------------\t------------");
    }

    private void printRow(final Work work) {

        double primalRes = Double.isNaN(work.cachedPrimalResidual) ? this.calculatePrimalResidual() : work.cachedPrimalResidual;
        double dualRes = Double.isNaN(work.cachedDualResidual) ? this.calculateDualResidual() : work.cachedDualResidual;

        this.printf("%d\t%12.5e\t%12.5e\t%12.5e\t%12.5e\t%12.3f\t%12s", this.countIterations(), this.calculateObjectiveValue(), primalRes, dualRes,
                work.baseRho, this.getDuration(CalendarDateUnit.MILLIS).measure, state);
    }

    /**
     * Iterative refinement of a polished solution, see {@link #polish(double)}, against the unregularised KKT
     * system of the active constraints – with the multipliers of the inactive constraints 0. Stops when a
     * step no longer reduces either of the residuals by {@link Configuration#POLISH_REFINEMENT_RATE}, or
     * after {@link Configuration#POLISH_REFINEMENTS} steps. A step does not change the part of the
     * multipliers that is not unique, see {@link #shiftMultipliers(byte[], double[], double[], double)}.
     *
     * @param side  As set by {@link #guessActive(double, double[], byte[], double[])}
     * @param bound As set by {@link #guessActive(double, double[], byte[], double[])}
     * @param x     The primal solution, refined in place
     * @param nu    The multipliers, refined in place
     * @param rhs   Work array, of length n + m
     */
    private void refinePolished(final byte[] side, final double[] bound, final double[] x, final double[] nu, final double[] rhs) {

        int m = myData.getRowDim();
        int n = myData.getColDim();

        double[] q = myData.q;

        double[] Ax = new double[m];
        double[] Px = new double[n];
        double[] yA = new double[n];

        double previousDual = PrimitiveMath.POSITIVE_INFINITY;
        double previousPrimal = PrimitiveMath.POSITIVE_INFINITY;

        for (int k = 0; k < Configuration.POLISH_REFINEMENTS; k++) {

            R064CSC.multiplySymmetric(Px, myData.P, x);
            R064CSC.multiply(yA, nu, myData.A);
            R064CSC.multiply(Ax, myData.A, x);

            double dual = PrimitiveMath.ZERO;
            for (int j = 0; j < n; j++) {
                rhs[j] = -q[j] - Px[j] - yA[j];
                dual = Math.max(dual, Math.abs(rhs[j]));
            }
            double primal = PrimitiveMath.ZERO;
            for (int i = 0; i < m; i++) {
                rhs[n + i] = side[i] != 0 ? bound[i] - Ax[i] : PrimitiveMath.ZERO;
                primal = Math.max(primal, Math.abs(rhs[n + i]));
            }

            if (dual == PrimitiveMath.ZERO && primal == PrimitiveMath.ZERO
                    || dual > Configuration.POLISH_REFINEMENT_RATE * previousDual && primal > Configuration.POLISH_REFINEMENT_RATE * previousPrimal) {
                break;
            }
            previousDual = dual;
            previousPrimal = primal;

            this.solvePolished(rhs);

            for (int j = 0; j < n; j++) {
                x[j] += rhs[j];
            }
            for (int i = 0; i < m; i++) {
                if (side[i] != 0) {
                    nu[i] += rhs[n + i];
                }
            }
        }
    }

    /**
     * Refactorises the KKT system with ρ, if it is factorised with the dual weights of polishing, see
     * {@link #myKKTPolished}, and adds the cost to {@link #myPolishEffort}.
     *
     * @return {@code true} if the KKT system is factorised for the iterations
     */
    private boolean restoreKKT() {
        if (myKKTPolished) {
            myKKTPolished = false;
            myPolishEffort += myFactorisationCost;
            return myKKT.updateDualWeights(myWork.rho);
        }
        return true;
    }

    /**
     * When the active constraints, of a polished solution, see {@link #polish(double)}, are linearly
     * dependent, the multipliers are not unique: any w with A'w = 0, and 0 for the inactive constraints, can
     * be added. Those from the KKT solve may then have the wrong signs, while others do not. Inverse
     * iteration, with the factorisation of the polishing system, finds such a w – the regularisation of the
     * active constraints is then all that is left. It starts from the wrong-signed parts of the multipliers.
     * The multiples of w that give all multipliers the right signs, by at least the tolerance where w is not
     * negligible, form an interval. If there is one, the multiple with the smallest magnitude is added.
     *
     * @param side      As set by {@link #guessActive(double, double[], byte[], double[])}
     * @param nu        The multipliers, shifted in place
     * @param rhs       Work array, of length n + m
     * @param tolerance How far from 0 a multiplier may be on the wrong side
     * @return true if the multipliers were shifted
     */
    private boolean shiftMultipliers(final byte[] side, final double[] nu, final double[] rhs, final double tolerance) {

        int m = myData.getRowDim();
        int n = myData.getColDim();

        double[] w = new double[m];
        boolean wrong = false;
        for (int i = 0; i < m; i++) {
            if (side[i] == -1 && nu[i] > tolerance || side[i] == 1 && nu[i] < -tolerance) {
                w[i] = nu[i];
                wrong = true;
            }
        }
        if (!wrong) {
            return false;
        }

        double norm = NRMINF.invoke(w);

        for (int k = 0; k < Configuration.POLISH_INVERSE_ITERATIONS; k++) {

            Arrays.fill(rhs, 0, n, PrimitiveMath.ZERO);
            for (int i = 0; i < m; i++) {
                rhs[n + i] = side[i] != 0 ? w[i] / norm : PrimitiveMath.ZERO;
            }

            this.solvePolished(rhs);

            for (int i = 0; i < m; i++) {
                w[i] = side[i] != 0 ? rhs[n + i] : PrimitiveMath.ZERO;
            }

            norm = NRMINF.invoke(w);
            if ((norm <= PrimitiveMath.ZERO) || !Double.isFinite(norm)) {
                return false;
            }
        }

        double lower = PrimitiveMath.NEGATIVE_INFINITY;
        double upper = PrimitiveMath.POSITIVE_INFINITY;

        for (int i = 0; i < m; i++) {
            if ((side[i] == -1 || side[i] == 1) && !Configuration.ACCURACY.isZero(w[i] / norm)) {
                double limit = (side[i] * tolerance - nu[i]) / w[i];
                if (side[i] == -1 == w[i] > PrimitiveMath.ZERO) {
                    upper = Math.min(upper, limit);
                } else {
                    lower = Math.max(lower, limit);
                }
            }
        }

        double shift = lower > PrimitiveMath.ZERO ? lower : upper < PrimitiveMath.ZERO ? upper : PrimitiveMath.ZERO;
        if ((lower > upper) || shift == PrimitiveMath.ZERO || !Double.isFinite(shift)) {
            return false;
        }

        for (int i = 0; i < m; i++) {
            nu[i] += shift * w[i];
        }

        return true;
    }

    /**
     * Solves with the KKT system factorised for polishing, see {@link #polish(double)}, and adds the cost to
     * {@link #myPolishEffort}.
     */
    private void solvePolished(final double[] rhs) {
        myPolishEffort += PrimitiveMath.ONE;
        myKKT.solve(rhs);
    }

    /**
     * Finalises and stores the solution; unscales if feasible, resets otherwise.
     *
     * @param approximate Not converged, but the relaxed tolerances are met - the iterate is kept (unscaled),
     *                    as an approximate solution.
     */
    private void storeSolution(final boolean approximate) {

        if (state.isFeasible() || approximate) {

            System.arraycopy(myWork.x, 0, mySolution.x, 0, myData.getColDim());
            System.arraycopy(myWork.y, 0, mySolution.y, 0, myData.getRowDim());

            myScaling.unscale(mySolution);

        } else {

            Arrays.fill(mySolution.x, 0, myData.getColDim(), Double.NaN);
            Arrays.fill(mySolution.y, 0, myData.getRowDim(), Double.NaN);

            if (state == State.INFEASIBLE) {
                MULTIPLY.invoke(myWork.yd, PrimitiveMath.ONE / NRMINF.invoke(myWork.yd));
                MULTIPLY.invoke(myWork.xd, PrimitiveMath.ONE / NRMINF.invoke(myWork.xd));
            }

            myWork.resetSolution();
        }
    }

    /**
     * Refactorises the KKT system with the dual weights of polishing, see {@link #polish(double)}, and adds
     * the cost to {@link #myPolishEffort}.
     *
     * @return {@code true} if the numerical factorisation succeeds
     */
    private boolean updatePolishWeights(final ReciprocalPair weights) {
        myKKTPolished = true;
        myPolishEffort += myFactorisationCost;
        return myKKT.updateDualWeights(weights);
    }

    /**
     * Maintains the per-constraint penalty vector ρ and its reciprocals.
     *
     * @param recomputeConstraintTypes if {@code true}, reclassify constraints from current bounds
     * @param notifyKKT                if {@code true}, trigger KKT refactorisation when ρ changes
     * @return {@code true} if successful; {@code false} if KKT update failed
     */
    private boolean updateRho(final boolean recomputeConstraintTypes, final boolean notifyKKT) {

        boolean penaltyChanged = false;
        boolean constrTypeChanged = false;

        for (int i = 0, m = myData.getRowDim(); i < m; i++) {

            byte oldType = myWork.constraintType[i];
            byte newType = oldType;

            if (recomputeConstraintTypes) {
                if ((myData.l[i] < -Configuration.INFINITY * Equilibrator.MIN) && (myData.u[i] > SCALED_INFINITY)) {
                    newType = -1;
                } else if (myData.u[i] - myData.l[i] < Configuration.RHO_TOL) {
                    newType = 1;
                } else {
                    newType = 0;
                }
            }

            double newRho;
            if (newType == -1) {
                newRho = Configuration.RHO_MIN;
            } else if (newType == 1) {
                newRho = Configuration.RHO_EQ_OVER_RHO_INEQ * myWork.baseRho;
            } else {
                newRho = myWork.baseRho;
            }

            if (newType != oldType) {
                myWork.constraintType[i] = newType;
                constrTypeChanged = true;
            }

            if (myWork.rho.values[i] != newRho) {
                myWork.rho.values[i] = newRho;
                penaltyChanged = true;
            }
        }

        if (penaltyChanged) {
            myWork.rho.invert();
        }

        if (notifyKKT && (penaltyChanged || constrTypeChanged)) {
            myKKTPolished = false;
            return myKKT.updateDualWeights(myWork.rho);
        }

        return true;
    }

    @Override
    protected Result doSolve(final Result kickStarter) {

        myCachedReducedGradient = null;
        myPolishGuess = null;
        myPolishWeight = 0;

        this.restoreKKT();
        myPolishEffort = PrimitiveMath.ZERO;

        if (kickStarter != null && kickStarter.getState().isFeasible()) {
            this.initialisePrimal(kickStarter);
            kickStarter.getDualSolution().map(Supplier::get).ifPresent(this::initialiseDual);
        }

        double value = PrimitiveMath.NaN;
        state = Optimisation.State.UNEXPLORED;
        boolean approximate = false;

        if (!myKKT.isFactorised()) {
            state = Optimisation.State.FAILED;
            return mySolution.compose(value, state, approximate);
        }

        if (!myKKT.hasCorrectInertia()) {
            state = Optimisation.State.INVALID;
            return mySolution.compose(value, state, approximate);
        }

        try {

            boolean checkTermination = false;
            boolean debug = this.isLogDebug();

            if (debug) {
                this.printHeader();
                this.printRow(myWork);
            }

            int maxIterations = Configuration.maxIterations(myData.getRowDim(), myData.getColDim(), options);
            int updateInterval = Configuration.updateInterval(maxIterations, options);

            double polishRatio = Configuration.POLISH_RATIO;

            for (int iter = 1; iter <= maxIterations; iter++) {
                this.incrementIterationsCount();

                this.performIteration();

                checkTermination = (iter == 1 || (iter % updateInterval == 0));
                if (checkTermination) {

                    if (this.checkTermination(false) || !this.isIterationAllowed()) {
                        break;
                    }

                    double budget = Configuration.POLISH_EFFORT * iter - myFactorisationCost;
                    if (myWork.cachedConvergenceRatio <= polishRatio && myPolishEffort + myFactorisationCost <= budget) {
                        polishRatio = myWork.cachedConvergenceRatio / Configuration.POLISH_RATIO_STEP;
                        if (this.polish(budget)) {
                            state = State.OPTIMAL;
                            break;
                        }
                        if (!this.restoreKKT()) {
                            state = State.FAILED;
                            break;
                        }
                    }

                    if (debug && iter % updateInterval == 0) {
                        this.printRow(myWork);
                    }
                }

                if ((iter % updateInterval == 0) && !this.adaptRho()) {
                    state = State.FAILED;
                    break;
                }
            }

            if (!checkTermination) {
                this.checkTermination(false);
            }

            if (state == State.APPROXIMATE && this.polish(PrimitiveMath.POSITIVE_INFINITY)) {
                state = State.OPTIMAL;
            }

            if (!state.isFeasible()) {
                boolean terminal = this.checkTermination(true);
                approximate = terminal && state.isOptimal();
                if (!terminal || approximate) {
                    state = State.APPROXIMATE;
                }
            }

            this.storeSolution(approximate);

            if (debug) {
                this.printRow(myWork);
            }

            value = this.calculateObjectiveValue();

        } catch (Exception cause) {
            BasicLogger.error(cause, "OSQP solve failed!");
            value = PrimitiveMath.NaN;
            state = Optimisation.State.FAILED;
        }

        Optimisation.Result retVal = mySolution.compose(value, state, approximate);

        if (ConvexSolver.isDualMeaningful(state)) {
            retVal = retVal.withReducedGradient(() -> ArrayR064.wrap(this.computeReducedGradient()));
        }

        if (myStructure.isEntityMap() && retVal.getDualSolution().isPresent()) {
            retVal = retVal.withDualValues(myStructure.getConstraintsMetaData(), retVal.getDualSolution().get());
        }

        return retVal;
    }

    /**
     * Computes {@code ½ x' P x + q' x} in model units: unscaled by the cost scaling as well as by the
     * objective's adjustment factor.
     */
    double calculateObjectiveValue() {

        double retVal = PrimitiveMath.ZERO;

        int[] pointers = myData.P.pointers;
        int[] indices = myData.P.indices;
        double[] values = myData.P.values;

        double[] x = myWork.x;

        for (int j = 0, n = myData.getColDim(); j < n; j++) {
            for (int ptr = pointers[j], lim = pointers[j + 1]; ptr < lim; ptr++) {
                int i = indices[ptr];

                if (i == j) {
                    retVal += PrimitiveMath.HALF * values[ptr] * x[i] * x[j];
                } else if (i < j) {
                    retVal += values[ptr] * x[i] * x[j];
                }
            }
        }

        retVal += DOT.invoke(myData.q, x);

        retVal /= myScaling.cost * myStructure.getObjectiveAdjustmentFactor();

        return retVal;
    }

}
