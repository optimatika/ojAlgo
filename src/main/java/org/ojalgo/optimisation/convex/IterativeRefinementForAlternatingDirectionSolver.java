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

import java.util.Optional;
import java.util.function.Supplier;

import org.ojalgo.array.ArrayR064;
import org.ojalgo.array.SparseArray.NonzeroView;
import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.matrix.store.ColumnsSupplier;
import org.ojalgo.matrix.store.GenericStore;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.scalar.Quadruple;
import org.ojalgo.structure.Access1D;
import org.ojalgo.type.context.NumberContext;

/**
 * Iterative refinement, with {@link AlternatingDirectionSolver} solving the correction problems. The
 * solutions of the {@link AlternatingDirectionSolver} are accurate relative to the largest values of the
 * problem, and a constraint with a small limit may be off by much more than relative to its own size.
 * <p>
 * The problem is first solved as is. The constraint values {@code Ax} of that solution are calculated in
 * extended precision, and as long as a constraint is violated by more than
 * {@link Optimisation.Options#feasibility} allows (when the solution is validated) a correction problem is
 * solved: the problem itself, shifted to the current solution and multiplied by a zoom factor – the
 * reciprocal of the largest violation. Its linear term is the gradient {@code Px + q} and its limits the
 * distances from {@code Ax} to the constraint limits, all multiplied by the zoom factor, and its solution is
 * the remaining correction, multiplied by the zoom factor. The correction, divided by the zoom factor, is
 * added to the solution, and the multipliers, divided by the zoom factor, replace those of the solution. At
 * most {@link #MAX_CORRECTIONS} corrections are made. A correction problem is solved from scratch – started
 * from the solution and its multipliers, the penalty parameter of the {@link AlternatingDirectionSolver}
 * changes abruptly, and fewer corrections converge.
 * <p>
 * Only the primal solution is refined. The paper refines the dual solution too, with the dual residual
 * {@code Px + q + A'y} as the linear term of the correction problems. The multipliers of those correction
 * problems must then keep the sign of the sums, not of the corrections themselves, and that cannot be
 * expressed to the {@link AlternatingDirectionSolver} – with the sign of the corrections instead, the
 * correction problems are different problems, and often do not converge.
 * <p>
 * A correction that does not converge, or that does not reduce the violations, is not used, and ends the
 * refinement. The state is that of the first solve – the corrections only make the solution more precise. A
 * first solve that does not end optimal is returned as it is.
 * <p>
 * Algorithm from: Solving quadratic programs to high precision using scaled iterative refinement
 * <p>
 * Mathematical Programming Computation (2019) 11:421–455 https://doi.org/10.1007/s12532-019-00154-6
 */
final class IterativeRefinementForAlternatingDirectionSolver extends ConvexSolver {

    /**
     * The residuals of a primal solution, see
     * {@link IterativeRefinementForAlternatingDirectionSolver#calculateResiduals(Quadruple[])}.
     */
    static final class Residuals {

        /** {@code Ax} */
        final Quadruple[] constraints;
        /** {@code Px + q} */
        final Quadruple[] gradient;
        /** The largest constraint violation */
        final double largest;
        /**
         * The largest ratio of a constraint violation to its tolerance – the constraints are all satisfied
         * when this is less than 1.
         */
        final double ratio;

        Residuals(final Quadruple[] constraints, final Quadruple[] gradient, final double largest, final double ratio) {
            super();
            this.constraints = constraints;
            this.gradient = gradient;
            this.largest = largest;
            this.ratio = ratio;
        }

    }

    /**
     * The maximum number of correction problems solved. Each correction that converges reduces the violations
     * by about as much as the {@link AlternatingDirectionSolver} reduces them when solving the problem.
     */
    static final int MAX_CORRECTIONS = 3;

    private static boolean isInfinite(final Quadruple limit) {
        return Math.abs(limit.doubleValue()) >= AlternatingDirectionSolver.Configuration.INFINITY;
    }

    /**
     * As when a solution is validated, see {@link NumberContext#isSmall(double, double)}: relative to the
     * limit, unless the limit is itself within the absolute error.
     */
    private static double tolerance(final NumberContext accuracy, final double limit) {
        double magnitude = Math.abs(limit);
        double absolute = accuracy.getAbsoluteError();
        return magnitude < absolute ? absolute : magnitude * accuracy.getRelativeError();
    }

    private static Quadruple[] toQuadruple(final Access1D<?> values, final int length) {
        Quadruple[] retVal = new Quadruple[length];
        for (int i = 0; i < length; i++) {
            retVal[i] = Quadruple.valueOf(values.doubleValue(i));
        }
        return retVal;
    }

    private final AlternatingDirectionSolver.Composer<Quadruple> myData;

    IterativeRefinementForAlternatingDirectionSolver(final Optimisation.Options optimisationOptions,
            final AlternatingDirectionSolver.Composer<Quadruple> alternatingDirectionSolverComposer) {

        super(optimisationOptions);

        myData = alternatingDirectionSolverComposer;
    }

    /**
     * The constraint values {@code Ax}, the gradient {@code Px + q}, and how the constraint violations
     * compare to {@link Optimisation.Options#feasibility} of the limits they violate. Only the upper
     * triangle, and the diagonal, of P is stored.
     */
    private Residuals calculateResiduals(final Quadruple[] x) {

        ColumnsSupplier<Quadruple> mtrxA = myData.getA();
        ColumnsSupplier<Quadruple> mtrxP = myData.getP();
        MatrixStore<Quadruple> vctrQ = myData.getQ();
        MatrixStore<Quadruple> vctrL = myData.getL();
        MatrixStore<Quadruple> vctrU = myData.getU();

        int m = mtrxA.getRowDim();
        int n = mtrxA.getColDim();

        Quadruple[] constraints = new Quadruple[m];
        for (int i = 0; i < m; i++) {
            constraints[i] = Quadruple.ZERO;
        }

        Quadruple[] gradient = new Quadruple[n];
        for (int j = 0; j < n; j++) {
            gradient[j] = vctrQ.get(j);
        }

        for (int j = 0; j < n; j++) {

            for (NonzeroView<Quadruple> nz : mtrxA.getColumn(j).nonzeros()) {
                int i = Math.toIntExact(nz.index());
                constraints[i] = constraints[i].add(nz.get().multiply(x[j]));
            }

            for (NonzeroView<Quadruple> nz : mtrxP.getColumn(j).nonzeros()) {
                int i = Math.toIntExact(nz.index());
                Quadruple p = nz.get();
                gradient[i] = gradient[i].add(p.multiply(x[j]));
                if (i != j) {
                    gradient[j] = gradient[j].add(p.multiply(x[i]));
                }
            }
        }

        NumberContext accuracy = options.feasibility;

        double largest = PrimitiveMath.ZERO;
        double ratio = PrimitiveMath.ZERO;

        for (int i = 0; i < m; i++) {

            Quadruple lower = vctrL.get(i);
            if (!IterativeRefinementForAlternatingDirectionSolver.isInfinite(lower)) {
                double violation = lower.subtract(constraints[i]).doubleValue();
                if (violation > PrimitiveMath.ZERO) {
                    largest = Math.max(largest, violation);
                    ratio = Math.max(ratio, violation / IterativeRefinementForAlternatingDirectionSolver.tolerance(accuracy, lower.doubleValue()));
                }
            }

            Quadruple upper = vctrU.get(i);
            if (!IterativeRefinementForAlternatingDirectionSolver.isInfinite(upper)) {
                double violation = constraints[i].subtract(upper).doubleValue();
                if (violation > PrimitiveMath.ZERO) {
                    largest = Math.max(largest, violation);
                    ratio = Math.max(ratio, violation / IterativeRefinementForAlternatingDirectionSolver.tolerance(accuracy, upper.doubleValue()));
                }
            }
        }

        return new Residuals(constraints, gradient, largest, ratio);
    }

    /**
     * {@code ½ x'Px + q'x}
     */
    private Quadruple calculateValue(final Quadruple[] x) {

        ColumnsSupplier<Quadruple> mtrxP = myData.getP();
        MatrixStore<Quadruple> vctrQ = myData.getQ();

        Quadruple retVal = Quadruple.ZERO;

        for (int j = 0, n = x.length; j < n; j++) {
            for (NonzeroView<Quadruple> nz : mtrxP.getColumn(j).nonzeros()) {
                int i = Math.toIntExact(nz.index());
                Quadruple pxx = nz.get().multiply(x[i]).multiply(x[j]);
                retVal = retVal.add(i == j ? pxx.divide(2.0) : pxx);
            }
            retVal = retVal.add(vctrQ.get(j).multiply(x[j]));
        }

        return retVal;
    }

    /**
     * The state is {@link Optimisation.State#FEASIBLE} while refining – with an optimal state
     * {@link #isIterationAllowed()} would end the refinement. The reduced gradient is {@code Px + q + A'y}
     * without the multipliers of the variable bound rows.
     */
    @Override
    protected Result doSolve(final Result kickStarter) {

        AlternatingDirectionSolver solver = new AlternatingDirectionSolver(myData.toProblem(), options, myData.getStructure());

        Result first = solver.solve(kickStarter);

        Optimisation.State firstState = first.getState();

        Optional<Access1D<?>> firstDual = first.getDualSolution().map(Supplier::get);

        if (!firstState.isOptimal() || firstDual.isEmpty()) {
            state = firstState;
            return first;
        }

        MatrixStore<Quadruple> vctrL = myData.getL();
        MatrixStore<Quadruple> vctrU = myData.getU();

        int m = vctrL.size();
        int n = myData.getQ().size();

        Quadruple[] x = IterativeRefinementForAlternatingDirectionSolver.toQuadruple(first, n);
        Quadruple[] y = IterativeRefinementForAlternatingDirectionSolver.toQuadruple(firstDual.get(), m);

        Residuals residuals = this.calculateResiduals(x);

        state = Optimisation.State.FEASIBLE;

        while (residuals.ratio >= PrimitiveMath.ONE && this.countIterations() < MAX_CORRECTIONS && this.isIterationAllowed()) {

            this.incrementIterationsCount();

            double zoom = PrimitiveMath.ONE / residuals.largest;

            PhysicalStore<Quadruple> corrQ = GenericStore.R128.make(n, 1);
            for (int j = 0; j < n; j++) {
                corrQ.set(j, residuals.gradient[j].multiply(zoom));
            }

            PhysicalStore<Quadruple> corrL = GenericStore.R128.make(m, 1);
            PhysicalStore<Quadruple> corrU = GenericStore.R128.make(m, 1);
            for (int i = 0; i < m; i++) {
                Quadruple lower = vctrL.get(i);
                Quadruple upper = vctrU.get(i);
                corrL.set(i,
                        IterativeRefinementForAlternatingDirectionSolver.isInfinite(lower) ? lower : lower.subtract(residuals.constraints[i]).multiply(zoom));
                corrU.set(i,
                        IterativeRefinementForAlternatingDirectionSolver.isInfinite(upper) ? upper : upper.subtract(residuals.constraints[i]).multiply(zoom));
            }

            if (!solver.updateRefined(corrQ, corrL, corrU)) {
                break;
            }

            Result correction = solver.solve();

            Optional<Access1D<?>> correctionDual = correction.getDualSolution().map(Supplier::get);

            if (!correction.getState().isOptimal() || correctionDual.isEmpty()) {
                break;
            }

            Quadruple[] nextX = new Quadruple[n];
            for (int j = 0; j < n; j++) {
                nextX[j] = x[j].add(correction.doubleValue(j) / zoom);
            }

            Residuals next = this.calculateResiduals(nextX);

            if (next.ratio >= residuals.ratio) {
                break;
            }

            x = nextX;
            y = IterativeRefinementForAlternatingDirectionSolver.toQuadruple(correctionDual.get(), m);
            for (int i = 0; i < m; i++) {
                y[i] = y[i].divide(zoom);
            }
            residuals = next;
        }

        state = firstState;

        AlternatingDirectionSolver.Structure structure = myData.getStructure();
        double objectiveScale = structure.getObjectiveAdjustmentFactor();

        PhysicalStore<Quadruple> retX = GenericStore.R128.column(x);
        PhysicalStore<Quadruple> retY = GenericStore.R128.column(y);

        double retValue = this.calculateValue(x).doubleValue() / objectiveScale;

        Optimisation.Result retVal = new Optimisation.Result(state, retValue, retX);

        if (ConvexSolver.isDualMeaningful(state)) {
            retVal = retVal.withDualSolution(() -> retY);
        }

        if (state.isFeasible() && state.isSuccess()) {

            ColumnsSupplier<Quadruple> mtrxA = myData.getA();

            double[] reducedGradient = new double[n];
            for (int j = 0; j < n; j++) {
                Quadruple gradient = residuals.gradient[j];
                int boundRow = structure.getBoundRow(j);
                for (NonzeroView<Quadruple> nz : mtrxA.getColumn(j).nonzeros()) {
                    int i = Math.toIntExact(nz.index());
                    if (i != boundRow) {
                        gradient = gradient.add(nz.get().multiply(y[i]));
                    }
                }
                reducedGradient[j] = gradient.doubleValue() / objectiveScale;
            }

            retVal = retVal.withReducedGradient(() -> ArrayR064.wrap(reducedGradient));

            if (structure.isEntityMap()) {
                retVal = retVal.withDualValues(structure.getConstraintsMetaData(), () -> retY);
            }
        }

        return retVal;
    }

}
