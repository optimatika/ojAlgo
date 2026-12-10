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
import java.util.function.Supplier;

import org.ojalgo.array.ArrayR064;
import org.ojalgo.array.SparseArray;
import org.ojalgo.function.aggregator.Aggregator;
import org.ojalgo.matrix.decomposition.QR;
import org.ojalgo.matrix.store.ElementsSupplier;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.scalar.PrimitiveScalar;
import org.ojalgo.structure.Access1D;
import org.ojalgo.type.context.NumberContext;

/**
 * Null-Space Projection for Convex Optimisation Problems with Equality Constraints.
 * <p>
 * This class provides methods to reduce a convex optimisation problem with equality constraints to an
 * equivalent problem without equality constraints, and fewer variables, by projecting onto the null-space of
 * the equality constraint matrix. It uses QR decomposition to find a basis for the null-space and constructs
 * the reduced problem accordingly.
 * <p>
 * There is of course some overhead in performing the reduction and in mapping solutions back and forth
 * between the full and reduced problems, so this approach is most beneficial when the number of equality
 * constraints is significant compared to the number of variables. In addition, the reduced problem may be
 * denser than the original, which can impact solver performance.
 */
class NullSpaceProjection {

    private static final NumberContext FEASIBILITY = NumberContext.of(12, 8);
    /**
     * An inequality constraint is implied by the equality constraints when its row is (numerically) in their
     * row space: the norm of its projection onto the null space, [a]<sup>T</sup>[Z], is at most this factor
     * times the norm of the row. Then it is the constant [a]<sup>T</sup>[x0] ≤ b, and with rounding errors a
     * row of noise in the reduced problem - always active, blocking every step, and making the KKT system
     * singular when included.
     */
    private static final double IMPLIED = 1E-12;

    /**
     * Reduces the given convex optimisation problem by eliminating equality constraints using null-space
     * projection.
     */
    static NullSpaceProjection reduce(final ConvexData<Double> fullModel) {

        int nbVars = fullModel.countVariables();
        int nbEqus = fullModel.countEqualityConstraints();

        if (nbVars <= 0) {
            throw new IllegalArgumentException("Model has no variables!");
        }

        if (nbEqus <= 0 || nbEqus >= nbVars) {
            throw new IllegalArgumentException("Model has no equality constraints or too many equality constraints!");
        }

        ElementsSupplier<Double> mAEt = fullModel.getSupplierAE().transpose();
        QR<Double> decomposition = QR.R064.make(mAEt, true);
        decomposition.decompose(mAEt);

        int rank = decomposition.getRank();

        MatrixStore<Double> Z = decomposition.getQ().offsets(0, rank);

        R064Store x0 = R064Store.FACTORY.make(nbVars, 1);
        x0.fillMatching(fullModel.getBE());
        decomposition.btran(x0);

        return new NullSpaceProjection(fullModel, decomposition, Z, x0);
    }

    private final QR<Double> myDecomposition;
    private transient boolean myImpliedViolated = false;
    /**
     * The inequality constraints of the original problem that are kept in the reduced problem, in order.
     * Those implied by the equality constraints are left out.
     */
    private transient int[] myKept = null;
    private final ConvexData<Double> myOriginal;
    private transient ConvexData<Double> myReduced = null;
    private final MatrixStore<Double> myX0;
    private final MatrixStore<Double> myZ;

    NullSpaceProjection(final ConvexData<Double> original, final QR<Double> decomposition, final MatrixStore<Double> Z, final MatrixStore<Double> x0) {

        super();

        myOriginal = original;
        myDecomposition = decomposition;
        myZ = Z;
        myX0 = x0;
    }

    /**
     * Constructs and returns the reduced convex optimisation problem without equality constraints.
     */
    ConvexData<Double> getReduced() {

        if (myReduced == null) {

            int nbOrgVars = myOriginal.countVariables();
            int nbOrgEqus = myOriginal.countEqualityConstraints();
            int nbOrgInes = myOriginal.countInequalityConstraints();

            int rank = myDecomposition.getRank();

            int nbRedVars = nbOrgVars - rank;
            int nbRedEqus = 0;

            ConvexObjectiveFunction<Double> orgObj = myOriginal.getObjective();
            PhysicalStore<Double> orgQ = orgObj.quadratic();
            MatrixStore<Double> orgC = orgObj.linear();

            MatrixStore<Double> tmpZt = myZ.transpose();

            MatrixStore<Double> tmpQ = tmpZt.multiply(orgQ).multiply(myZ);
            MatrixStore<Double> redQ = tmpQ.add(tmpQ.transpose()).multiply(HALF);
            MatrixStore<Double> redC = tmpZt.multiply(orgC.subtract(orgQ.multiply(myX0)));

            double[][] redRows = new double[nbOrgInes][];
            double[] redRHS = new double[nbOrgInes];
            int[] kept = new int[nbOrgInes];
            int nbRedInes = 0;

            for (int i = 0; i < nbOrgInes; i++) {

                SparseArray<Double> row = myOriginal.getAI(i);
                double rhs = myOriginal.getBI(i);
                double slack = rhs - row.dot(myX0);

                double[] redRow = new double[nbRedVars];
                double redNorm2 = ZERO;
                for (int j = 0; j < nbRedVars; j++) {
                    redRow[j] = row.dot(myZ.sliceColumn(j));
                    redNorm2 += redRow[j] * redRow[j];
                }

                if (redNorm2 <= IMPLIED * IMPLIED * row.dot(row)) {
                    if (slack < -FEASIBILITY.error(rhs)) {
                        myImpliedViolated = true;
                    }
                } else {
                    redRows[nbRedInes] = redRow;
                    redRHS[nbRedInes] = slack;
                    kept[nbRedInes] = i;
                    nbRedInes++;
                }
            }

            myKept = Arrays.copyOf(kept, nbRedInes);

            myReduced = new ConvexData<>(false, R064Store.FACTORY, nbRedVars, nbRedEqus, nbRedInes);

            ConvexObjectiveFunction<Double> redObj = myReduced.getObjective();
            redObj.quadratic().fillMatching(redQ);
            redObj.linear().fillMatching(redC);

            for (int k = 0; k < nbRedInes; k++) {
                myReduced.setBI(k, redRHS[k]);
                for (int j = 0; j < nbRedVars; j++) {
                    double value = redRows[k][j];
                    if (!PrimitiveScalar.isSmall(ONE, value)) {
                        myReduced.setAI(k, j, value);
                    }
                }
            }
        }

        return myReduced;
    }

    /**
     * Do the equality constraints have full row rank? The QR decomposition of [AE]<sup>T</sup> is without
     * column pivoting – if not, [Z] is not a basis for the null space of [AE].
     */
    boolean isFullRowRank() {
        return myDecomposition.getRank() == myOriginal.countEqualityConstraints();
    }

    /**
     * Is any of the inequality constraints implied by the equality constraints (left out of the reduced
     * problem) violated? Then the problem is infeasible, or the projection inaccurate.
     */
    boolean isImpliedViolated() {
        this.getReduced();
        return myImpliedViolated;
    }

    /**
     * Is the reduced Hessian, [Z]<sup>T</sup>[Q][Z], negligible compared to the original [Q]? Then the
     * reduced problem is effectively an LP - [Q] is zero in the null space of the equality constraints. With
     * rounding errors the reduced Hessian may still be (numerically) positive definite, but tiny, and would
     * then give huge meaningless solutions.
     */
    boolean isReducedHessianNegligible(final double relativeTolerance) {

        double largestOriginal = myOriginal.getObjective().quadratic().aggregateAll(Aggregator.LARGEST).doubleValue();
        double largestReduced = this.getReduced().getObjective().quadratic().aggregateAll(Aggregator.LARGEST).doubleValue();

        return largestReduced <= relativeTolerance * largestOriginal;
    }

    /**
     * Maps a solution of the reduced problem back to a solution of the original full problem, with dual
     * values and a reduced gradient only if the state has them, see
     * {@link ConvexSolver#isDualMeaningful(Optimisation.State)}.
     */
    Optimisation.Result toFullModelState(final Optimisation.Result reducedlState) {

        int nbOrgVars = myOriginal.countVariables();
        int nbOrgEqus = myOriginal.countEqualityConstraints();
        int nbOrgInes = myOriginal.countInequalityConstraints();

        int nbRedVars = reducedlState.size();

        PhysicalStore<Double> orgQ = myOriginal.getObjective().quadratic();
        MatrixStore<Double> orgC = myOriginal.getObjective().linear();

        // Map back to x = x0 + Z y
        PhysicalStore<Double> ystar = R064Store.FACTORY.make(nbRedVars, 1);
        for (int i = 0; i < nbRedVars; i++) {
            ystar.set(i, reducedlState.doubleValue(i));
        }

        PhysicalStore<Double> x = R064Store.FACTORY.make(nbOrgVars, 1);
        x.fillMatching(myX0);
        myZ.multiply(ystar).axpy(ONE, x);

        MatrixStore<Double> orgQx = orgQ.multiply(x);

        double objectiveScale = myOriginal.getObjectiveAdjustmentFactor();

        double value = (x.dot(orgQx) / TWO - x.dot(orgC)) / objectiveScale;

        Optimisation.Result retVal = new Optimisation.Result(reducedlState.getState(), value, x);

        if (!ConvexSolver.isDualMeaningful(reducedlState.getState())) {
            return retVal;
        }

        // Recover multipliers using stationarity: Qx - C + AE^T λE + AI^T λI = 0
        // Build rhsStation = C - Qx - AI^T λI in a few dense/sparse ops for clarity
        PhysicalStore<Double> rhsStation = R064Store.FACTORY.make(nbOrgVars, 1);
        rhsStation.fillMatching(orgC);
        rhsStation.modifyMatching(SUBTRACT, orgQx);

        PhysicalStore<Double> lambdaI = null;
        if (nbOrgInes > 0 && reducedlState.getDualSolution().map(Supplier::get).isPresent()) {
            Access1D<?> yI = reducedlState.getDualSolution().map(Supplier::get).get();
            int copyLen = Math.min(myKept.length, yI.size());
            lambdaI = R064Store.FACTORY.make(nbOrgInes, 1);
            for (int k = 0; k < copyLen; k++) {
                lambdaI.set(myKept[k], yI.doubleValue(k));
            }
            // Subtract AI^T * lambdaI
            MatrixStore<Double> aitLambda = myOriginal.getAI().transpose().multiply(lambdaI);
            rhsStation.modifyMatching(SUBTRACT, aitLambda);
        }

        // Solve AE^T * lambdaE = rhsStation using the same QR(AE^T)
        MatrixStore<Double> lambdaE = myDecomposition.getSolution(rhsStation);

        // Assemble combined multipliers [lambdaE; lambdaI]
        PhysicalStore<Double> multipliers = R064Store.FACTORY.make(nbOrgEqus + nbOrgInes, 1);
        if (lambdaE != null) {
            multipliers.regionByLimits(nbOrgEqus, 1).fillMatching(lambdaE);
        }
        if (lambdaI != null) {
            multipliers.regionByOffsets(nbOrgEqus, 0).fillMatching(lambdaI);
        }

        double[] reducedGradient = new double[nbOrgVars];
        for (int j = 0; j < nbOrgVars; j++) {
            reducedGradient[j] = orgQx.doubleValue(j) - orgC.doubleValue(j);
        }
        myOriginal.addMultiplierTerms(reducedGradient, multipliers);
        for (int j = 0; j < nbOrgVars; j++) {
            reducedGradient[j] /= objectiveScale;
        }

        return retVal.withDualValues(myOriginal.getConstraintsMetaData(), () -> multipliers).withReducedGradient(() -> ArrayR064.wrap(reducedGradient));
    }

    /**
     * Maps a solution of the full problem to a solution of the reduced problem. If the full problem solution
     * is null or infeasible, null is returned.
     */
    Optimisation.Result toReducedState(final Optimisation.Result fullModelState) {

        if (fullModelState != null && fullModelState.getState().isFeasible()) {

            // Compute d = x - x0
            PhysicalStore<Double> d = R064Store.FACTORY.column(fullModelState);
            d.modifyMatching(SUBTRACT, myX0);

            // y = Z^T * d
            R064Store y = d.premultiply(myZ.transpose()).collect(R064Store.FACTORY);

            return fullModelState.withSolution(y);

        } else {

            return null;
        }
    }

}