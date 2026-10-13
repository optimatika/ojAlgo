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

import static org.ojalgo.function.constant.PrimitiveMath.*;

import java.util.Arrays;
import java.util.List;

import org.ojalgo.array.ArrayR064;
import org.ojalgo.array.BasicArray;
import org.ojalgo.array.SparseArray;
import org.ojalgo.array.SparseArray.SparseFactory;
import org.ojalgo.equation.Equation;
import org.ojalgo.matrix.store.ElementsSupplier;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.matrix.task.iterative.MutableSolver;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.scalar.PrimitiveScalar;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Access2D;
import org.ojalgo.type.ObjectPool;

/**
 * Solves optimisation problems of the form:
 * <p>
 * min 1/2 [X]<sup>T</sup>[Q][X] - [C]<sup>T</sup>[X]<br>
 * when [AE][X] == [BE]<br>
 * and [AI][X] <= [BI] Where [AE] and [BE] are optinal.
 *
 * @author apete
 */
final class IterativeASS extends ActiveSetSolver {

    /**
     * The equation system body is the (negated) Schur complement (of the Q-matrix in the full KKT-system).
     *
     * @author apete
     */
    final class SchurComplementSolver extends MutableSolver {

        private final int myCountE = IterativeASS.this.countEqualityConstraints();
        private final SparseArrayPool myEquationBodyPool;
        private final int myFullDim = myCountE + IterativeASS.this.countInequalityConstraints();
        private final Equation[] myIterationRows;
        private double[] myScale; // d[i]
        private final boolean disableScaling;

        SchurComplementSolver() {

            super(options.convex().newIterativeSolver(2 * (IterativeASS.this.countEqualityConstraints() + IterativeASS.this.countInequalityConstraints())),
                    IterativeASS.this.countEqualityConstraints() + IterativeASS.this.countInequalityConstraints());

            myEquationBodyPool = new SparseArrayPool(myFullDim);
            myIterationRows = new Equation[myFullDim];
            myScale = new double[myFullDim];
            Arrays.fill(myScale, ONE);
            disableScaling = true; // force scaling off
        }

        void setScaling(final double[] scale) {
            System.arraycopy(scale, 0, myScale, 0, Math.min(scale.length, myScale.length));
        }

        double[] getScaling() {
            return myScale;
        }

        void applyScalingBackTo(final R064Store solL) {
            for (int i = 0; i < solL.countRows() && i < myScale.length; i++) {
                solL.set(i, solL.doubleValue(i) * myScale[i]);
            }
        }

        @Override
        public double resolve(final PhysicalStore<Double> solution) {
            this.limitIterations(IterativeASS.this.countIterationConstraints());
            return super.resolve(solution);
        }

        /**
         * See {@link IterativeASS#CG_ITERATIONS_FACTOR}. In exact arithmetic CG converges in (at most) as
         * many iterations as there are rows.
         */
        private void limitIterations(final int nbRows) {
            this.getDelegate().configurator().iterations(CG_ITERATIONS_OFFSET + CG_ITERATIONS_FACTOR * nbRows);
        }

        void add(final int j, final Access1D<Double> column, final double rhs) {

            int[] incl = IterativeASS.this.getIncluded();

            Equation tmpNewRow = Equation.wrap(myEquationBodyPool.borrow(), j, rhs); // no scaling
            myIterationRows[j] = tmpNewRow;
            this.add(tmpNewRow);

            if (myCountE > 0) {
                for (int i = 0; i < myCountE; i++) {
                    double tmpVal = IterativeASS.this.getMatrixAE(i).dot(column);
                    if ((i == j) || !PrimitiveScalar.isSmall(ONE, tmpVal)) {
                        Equation tmpRowE = myIterationRows[i];
                        if (tmpRowE != null) {
                            tmpRowE.set(j, tmpVal);
                        }
                        tmpNewRow.set(i, tmpVal);
                    }
                }
            }

            if (incl.length > 0) {
                for (int _i = 0; _i < incl.length; _i++) {
                    double tmpVal = IterativeASS.this.getMatrixAI(incl[_i]).dot(column);
                    int i = myCountE + incl[_i];
                    if ((i == j) || !PrimitiveScalar.isSmall(ONE, tmpVal)) {
                        Equation tmpRowI = myIterationRows[i];
                        if (tmpRowI != null) {
                            tmpRowI.set(j, tmpVal);
                        }
                        tmpNewRow.set(i, tmpVal);
                    }
                }
            }

            tmpNewRow.initialise(IterativeASS.this.getSolutionL());
        }

        double[] getRHS() {
            return this.equations().mapToDouble(Equation::getRHS).toArray();
        }

        /**
         * Solves the system for another RHS, from a zero initial guess. The system's own RHS is restored.
         *
         * @param rhs      Indexed as the solution (the full dimension), only the active rows are used
         * @param solution Preallocated, the solution
         * @return The relative error
         */
        double resolveFor(final Access1D<Double> rhs, final PhysicalStore<Double> solution) {

            List<Equation> rows = this.equations().toList();
            int nbRows = rows.size();

            double[] original = new double[nbRows];
            R064Store replacement = R064Store.FACTORY.make(nbRows, 1);
            for (int k = 0; k < nbRows; k++) {
                Equation row = rows.get(k);
                original[k] = row.getRHS();
                replacement.set(k, rhs.doubleValue(row.index));
            }

            solution.fillAll(ZERO);
            this.limitIterations(nbRows);
            double relativeError = this.resolve(solution, replacement);

            for (int k = 0; k < nbRows; k++) {
                rows.get(k).setRHS(original[k]);
            }

            return relativeError;
        }

        void remove(final int i) {

            Equation rowI = myIterationRows[i];
            if (rowI != null) {
                this.remove(rowI);
                myEquationBodyPool.giveBack((BasicArray<Double>) rowI.getBody());
            }
            myIterationRows[i] = null;

            IterativeASS.this.getSolutionL().set(i, ZERO);
        }

    }

    static final class SparseArrayPool extends ObjectPool<BasicArray<Double>> {

        private static final SparseFactory<Double> ARRAY_FACTORY = SparseArray.factory(ArrayR064.FACTORY).initial(3);

        private final int myCount;

        SparseArrayPool(final int count) {
            super();
            myCount = count;
        }

        @Override
        protected BasicArray<Double> newObject() {
            return ARRAY_FACTORY.make(myCount);
        }

        @Override
        protected void reset(final BasicArray<Double> object) {
            object.reset();
        }

    }

    /**
     * Limits the number of iterations of the iterative (Schur complement) solver to this factor times the
     * number of rows (active constraints), plus {@link #CG_ITERATIONS_OFFSET}. If it has not converged by
     * then it is not going to, and the full KKT system is solved instead.
     */
    private static final int CG_ITERATIONS_FACTOR = 2;
    private static final int CG_ITERATIONS_OFFSET = 10;

    private final PhysicalStore<Double> myColumnInvQAt;
    /**
     * Work vectors for {@link #refine(PhysicalStore)}: of the full (Schur complement) dimension, and of the
     * number of variables.
     */
    private final PhysicalStore<Double> myRefinementL;
    private final PhysicalStore<Double> myRefinementResidual;
    private final PhysicalStore<Double> myRefinementX;
    private final PhysicalStore<Double> myRefinementY;
    /**
     * Equation system solver corresponding to the (negated) Schur complement. Used to solve for the Lagrange
     * multipliers.
     */
    private final SchurComplementSolver myS;

    IterativeASS(final ConvexData<Double> convexData, final Optimisation.Options optimisationOptions) {

        super(convexData, optimisationOptions);

        myS = new SchurComplementSolver();
        myColumnInvQAt = MATRIX_FACTORY.make(this.countVariables(), 1);

        int fullDim = this.countEqualityConstraints() + this.countInequalityConstraints();
        myRefinementL = MATRIX_FACTORY.make(fullDim, 1);
        myRefinementResidual = MATRIX_FACTORY.make(fullDim, 1);
        myRefinementX = MATRIX_FACTORY.make(this.countVariables(), 1);
        myRefinementY = MATRIX_FACTORY.make(this.countVariables(), 1);
    }

    @Override
    protected void exclude(final int toExclude) {
        super.exclude(toExclude);
        myS.remove(this.countEqualityConstraints() + toExclude);
    }

    @Override
    protected void performIteration() {

        if (this.isLogProgress()) {
            this.log();
            this.log("PerformIteration {}", 1 + this.countIterations());
            this.log(this.toActivatorString());
        }

        int toInclude = this.getConstraintToInclude();
        this.setConstraintToInclude(-1);
        int[] incl = this.getIncluded();
        int[] excl = this.getExcluded();

        boolean solved = false;

        if (toInclude >= 0) {

            int constrIndex = this.countEqualityConstraints() + toInclude;
            SparseArray<Double> constrBody = this.getMatrixAI(toInclude);
            double constrRHS = this.getMatrixBI(toInclude);

            this.addConstraint(constrIndex, constrBody, constrRHS);
        }

        R064Store iterX = this.getIterationX();

        if (this.countIterationConstraints() <= this.countVariables() && (solved = this.isSolvableQ())) {
            // Q is SPD

            MatrixStore<Double> invQC = this.getInvQC();

            if (this.countIterationConstraints() == 0L) {
                // Unconstrained - can happen when there are no equality constraints and all inequalities are inactive

                iterX.fillMatching(invQC);

            } else {
                // Actual/normal optimisation problem

                double relativeError = myS.resolve(this.getSolutionL());

                if (this.isLogDebug()) {
                    this.log("RHS={}", myS.getRHS());
                    this.log("Relative error {} in solution for L={}", relativeError, Arrays.toString(this.getIterationL(incl).toRawCopy1D()));
                }

                if (solved = options.convex().iterative().isZero(relativeError)) {

                    ElementsSupplier<Double> rhsX = this.getIterationL(incl).premultiply(this.getIterationA().transpose()).onMatching(this.getIterationC(),
                            SUBTRACT);
                    this.getSolutionQ(rhsX, iterX);

                    this.refine(iterX);
                }
            }
        }

        if (!solved) {
            // The above failed, try solving the full KKT system instaed

            R064Store tmpXL = MATRIX_FACTORY.make(this.countVariables() + this.countIterationConstraints(), 1L);

            if (solved = this.solveFullKKT(tmpXL)) {

                iterX.fillMatching(tmpXL.limits(this.countVariables(), 1));

                for (int i = 0; i < this.countEqualityConstraints(); i++) {
                    this.getSolutionL().set(i, tmpXL.doubleValue(this.countVariables() + i));
                }
                int tmpLengthIncluded = incl.length;
                for (int i = 0; i < tmpLengthIncluded; i++) {
                    this.getSolutionL().set(this.countEqualityConstraints() + incl[i],
                            tmpXL.doubleValue(this.countVariables() + this.countEqualityConstraints() + i));
                }
            }
        }

        this.handleIterationResults(solved, iterX, incl, excl);
    }

    /**
     * The residual, [A][X] - [B], of the working set (equality and included inequality) constraints.
     *
     * @param solution The variables, [X]
     * @param residual Indexed as the Schur complement (the full dimension), only the active rows are set
     * @return The largest absolute residual
     */
    private double calculateResidual(final Access1D<Double> solution, final PhysicalStore<Double> residual) {

        int nbEqus = this.countEqualityConstraints();
        int[] incl = this.getIncluded();

        double largest = ZERO;

        for (int k = 0, limit = nbEqus + incl.length; k < limit; k++) {
            int key = k < nbEqus ? k : nbEqus + incl[k - nbEqus];
            double value = this.getRow(key).dot(solution) - this.getB(key);
            residual.set(key, value);
            largest = Math.max(largest, Math.abs(value));
        }

        return largest;
    }

    /**
     * One step of iterative refinement of the working set solution. The multipliers, [L], solve the Schur
     * complement system to (almost) full precision, but [X] = [Q]<sup>-1</sup>([C] - [A]<sup>T</sup>[L]) is
     * calculated from them by subtracting terms much larger than the result. [X] can miss the working set
     * constraints by many orders of magnitude more than the precision of [L] would suggest. Then the
     * constraints that are linear combinations of the working set don't keep their slack along the step, they
     * block it and are included, until the working set is full of dependent constraints. With [R] = [A][X] -
     * [B] the correction is [D] = [S]<sup>-1</sup>[R], [L] += [D] and [X] -=
     * [Q]<sup>-1</sup>[A]<sup>T</sup>[D] – calculated from the (small) residual, so without the large terms.
     * [D] need not be precise: the corrected residual is the relative error of the solve times [R], so any
     * relative error less than 1 is an improvement.
     * <p>
     * It is only done when the numerical noise in the step (the largest change of an active constraint)
     * exceeds the cap the ratio test puts on it, see {@link ActiveSetSolver#noiseCap(Access1D)}. Smaller
     * noise is filtered by the ratio test.
     */
    private void refine(final PhysicalStore<Double> solution) {

        myRefinementY.fillMatching(solution);
        myRefinementY.modifyMatching(SUBTRACT, this.getSolutionX());
        if (!(this.estimateNoise(myRefinementY) > ActiveSetSolver.noiseCap(myRefinementY))) {
            return;
        }

        double before = this.calculateResidual(solution, myRefinementResidual);
        if (before == ZERO) {
            return;
        }

        double relativeError = myS.resolveFor(myRefinementResidual, myRefinementL);
        if (!(relativeError < ONE)) {
            if (this.isLogProgress()) {
                this.log("Refinement not converged {} for residual {}", relativeError, before);
            }
            return;
        }

        int nbEqus = this.countEqualityConstraints();
        int[] incl = this.getIncluded();
        PhysicalStore<Double> mtrxL = this.getSolutionL();

        myRefinementX.fillAll(ZERO);
        for (int k = 0, limit = nbEqus + incl.length; k < limit; k++) {
            int key = k < nbEqus ? k : nbEqus + incl[k - nbEqus];
            double correction = myRefinementL.doubleValue(key);
            this.getRow(key).axpy(correction, myRefinementX);
            mtrxL.add(key, correction);
        }

        solution.modifyMatching(SUBTRACT, this.getSolutionQ(myRefinementX, myRefinementY));

        if (this.isLogProgress()) {
            this.log("Refinement residual {} -> {}", before, this.calculateResidual(solution, myRefinementResidual));
        }
    }

    void addConstraint(final int constrIndex, final SparseArray<Double> constrBody, final double constrRHS) {

        MatrixStore<Double> body = this.getSolutionQ(Access2D.newPrimitiveColumnCollectable(constrBody), myColumnInvQAt);

        double rhs = constrBody.dot(this.getInvQC()) - constrRHS;

        myS.add(constrIndex, body, rhs);
    }

    /**
     * None. The iterative Schur complement solver converges also when the active constraints are linearly
     * dependent – the system is singular but consistent – so dependent constraints are not rejected when
     * included, as they are by {@link DirectASS}, where the Cholesky decomposition fails. At a degenerate
     * initial solution, such as an LP vertex, many of the zero slack constraints are dependent. Included all
     * at once they fill the working set with redundant rows, until a necessary constraint can't be included
     * without exceeding the number of variables. Included one at a time, when they block a step, a constraint
     * dependent on the working set is not included – its slack does not change.
     */
    @Override
    int countInitiallyIncluded() {
        return 0;
    }

    @Override
    void resetActivator() {

        super.resetActivator();

        int nbEqus = this.countEqualityConstraints();
        int nbVars = this.countVariables();

        myS.clear();
        int[] incl = this.getIncluded();

        // With [Q] zero there is no Schur complement, and no iterations - the multipliers are the LP's
        if (!this.isZeroQ() && nbEqus + incl.length > 0) {

            MatrixStore<Double> iterA = this.getIterationA();
            MatrixStore<Double> iterB = this.getIterationB();

            MatrixStore<Double> tmpCols = this.getSolutionQ(iterA.transpose());
            MatrixStore<Double> tmpRHS = this.getInvQC().premultiply(iterA).onMatching(SUBTRACT, iterB).collect(MATRIX_FACTORY);

            // scaling disabled, directly add rows
            for (int j = 0; j < nbEqus; j++) {
                myS.add(j, tmpCols.sliceColumn(j), tmpRHS.doubleValue(j));
            }
            for (int j = 0; j < incl.length; j++) {
                myS.add(nbEqus + incl[j], tmpCols.sliceColumn(nbEqus + j), tmpRHS.doubleValue(nbEqus + j));
            }
        }

    }

}