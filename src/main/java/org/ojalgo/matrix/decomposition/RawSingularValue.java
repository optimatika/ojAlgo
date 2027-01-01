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
package org.ojalgo.matrix.decomposition;

import static org.ojalgo.function.constant.PrimitiveMath.*;

import java.util.List;

import org.ojalgo.RecoverableCondition;
import org.ojalgo.array.Array1D;
import org.ojalgo.array.operation.AXPY;
import org.ojalgo.array.operation.DOT;
import org.ojalgo.array.operation.NRM2;
import org.ojalgo.array.operation.NRMINF;
import org.ojalgo.matrix.operation.BDSQR;
import org.ojalgo.matrix.operation.ExchangeColumns;
import org.ojalgo.matrix.operation.LASQ1;
import org.ojalgo.matrix.operation.NegateColumn;
import org.ojalgo.matrix.operation.RotateColumns;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.matrix.store.RawStore;
import org.ojalgo.matrix.store.TransformableRegion;
import org.ojalgo.matrix.transformation.InvertibleFactor;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Access2D;
import org.ojalgo.structure.Access2D.Collectable;
import org.ojalgo.type.SortOrder;

/**
 * Singular Value Decomposition.
 * <P>
 * For an m-by-n matrix A with m >= n, the singular value decomposition is an m-by-n orthogonal matrix U, an
 * n-by-n diagonal matrix S, and an n-by-n orthogonal matrix V so that A = U*S*V'.
 * <P>
 * The singular values, sigma[k] = S[k][k], are ordered so that sigma[0] >= sigma[1] >= ... >= sigma[n-1].
 * <P>
 * The singular value decompostion always exists, so the constructor will never fail. The matrix condition
 * number and the effective numerical rank can be computed from this decomposition.
 *
 * @author apete
 */
final class RawSingularValue extends RawDecomposition implements SingularValue<Double> {

    /**
     * [A]=[U][S][V]<sup>T</sup> — scale by [S]<sup>-1</sup> (reciprocal singular values).
     * <p>
     * ftran: y[i] /= s[i] for i < rank
     * <p>
     * btran: same as ftran (diagonal is symmetric)
     */
    static final class FactorSinv extends AbstractDecomposition.PrimitiveFactor {

        private final int myDim;
        private final int myRank;
        private final double[] mySingularValues;

        FactorSinv(final double[] singularValues, final int rank, final int dim) {
            super();
            mySingularValues = singularValues;
            myRank = rank;
            myDim = dim;
        }

        @Override
        public void btran(final double[] arg) {
            this.ftran(arg);
        }

        @Override
        public void ftran(final double[] arg) {
            for (int i = 0; i < myRank; i++) {
                arg[i] /= mySingularValues[i];
            }
        }

        @Override
        public MatrixStore<Double> get() {
            return null;
        }

        @Override
        public int getColDim() {
            return myDim;
        }

        @Override
        public int getRowDim() {
            return myDim;
        }

    }

    /**
     * [A]=[U][S][V]<sup>T</sup> — multiply by [U]<sup>T</sup>.
     * <p>
     * ftran: y = [U]<sup>T</sup> b (project onto left singular vectors)
     * <p>
     * btran: y = [U] b (expand from left singular vector coordinates)
     */
    static final class FactorUT extends AbstractDecomposition.PrimitiveFactor {

        private final int myDim;
        private final int myRank;
        private final double[][] myRows;

        FactorUT(final double[][] rows, final int rank, final int dim) {
            super();
            myRows = rows;
            myRank = rank;
            myDim = dim;
        }

        @Override
        public void btran(final double[] arg) {
            double[] work = new double[myDim];
            for (int i = 0; i < myRank; i++) {
                AXPY.invoke(work, 0, arg[i], myRows[i], 0, 0, myDim);
            }
            System.arraycopy(work, 0, arg, 0, myDim);
        }

        @Override
        public void ftran(final double[] arg) {
            double[] work = new double[myRank];
            for (int i = 0; i < myRank; i++) {
                work[i] = DOT.invoke(myRows[i], 0, arg, 0, 0, myDim);
            }
            System.arraycopy(work, 0, arg, 0, myRank);
            for (int i = myRank; i < myDim; i++) {
                arg[i] = ZERO;
            }
        }

        @Override
        public MatrixStore<Double> get() {
            return RawStore.wrap(myRows);
        }

        @Override
        public int getColDim() {
            return myDim;
        }

        @Override
        public int getRowDim() {
            return myDim;
        }

    }

    /**
     * [A]=[U][S][V]<sup>T</sup> — multiply by [V] (stored as [V]<sup>T</sup> rows).
     * <p>
     * ftran: x = [V] y (expand from right singular vector coordinates)
     * <p>
     * btran: y = [V]<sup>T</sup> x (project onto right singular vectors)
     */
    static final class FactorV extends AbstractDecomposition.PrimitiveFactor {

        private final int myDim;
        private final int myRank;
        private final double[][] myRows;

        FactorV(final double[][] rows, final int rank, final int dim) {
            super();
            myRows = rows;
            myRank = rank;
            myDim = dim;
        }

        @Override
        public void btran(final double[] arg) {
            double[] work = new double[myRank];
            for (int i = 0; i < myRank; i++) {
                work[i] = DOT.invoke(myRows[i], 0, arg, 0, 0, myDim);
            }
            System.arraycopy(work, 0, arg, 0, myRank);
            for (int i = myRank; i < myDim; i++) {
                arg[i] = ZERO;
            }
        }

        @Override
        public void ftran(final double[] arg) {
            double[] work = new double[myDim];
            for (int i = 0; i < myRank; i++) {
                AXPY.invoke(work, 0, arg[i], myRows[i], 0, 0, myDim);
            }
            System.arraycopy(work, 0, arg, 0, myDim);
        }

        @Override
        public MatrixStore<Double> get() {
            return RawStore.wrap(myRows).transpose();
        }

        @Override
        public int getColDim() {
            return myDim;
        }

        @Override
        public int getRowDim() {
            return myDim;
        }

    }

    private static boolean isFinite(final double[][] elements) {
        double largest = ZERO;
        for (double[] row : elements) {
            for (double element : row) {
                // NaN if either is NaN
                largest = Math.max(largest, Math.abs(element));
            }
        }
        return largest <= Double.MAX_VALUE;
    }

    private double[] e;
    /**
     * Calculation row and column dimensions, possibly transposed from the input
     */
    private int m, n;
    private transient MatrixStore<Double> myInverse = null;
    private boolean myTransposed;
    /**
     * Arrays for internal storage of U and V.
     */
    private double[][] myUt;
    private double[][] myVt;
    /**
     * Array for internal storage of singular values.
     */
    private double[] s;
    private double[] w;

    /**
     * Not recommended to use this constructor directly. Consider using the static factory method
     * {@linkplain org.ojalgo.matrix.decomposition.SingularValue#make(Access2D)} instead.
     */
    RawSingularValue() {
        super();
    }

    @Override
    public void btran(final double[] arg) {

        int rank = this.getRank();
        int dim = arg.length;

        double[][] vt = myTransposed ? myUt : myVt;
        double[][] ut = myTransposed ? myVt : myUt;

        double[] work = new double[rank];
        for (int i = 0; i < rank; i++) {
            work[i] = DOT.invoke(vt[i], 0, arg, 0, 0, dim) / s[i];
        }

        // 0, or NaN if the singular values are NaN
        java.util.Arrays.fill(arg, ZERO * s[0]);
        for (int i = 0; i < rank; i++) {
            AXPY.invoke(arg, 0, work[i], ut[i], 0, 0, dim);
        }
    }

    @Override
    public void btran(final PhysicalStore<Double> arg) {
        InvertibleFactor.doPrimitive(arg, this);
    }

    @Override
    public boolean computeValuesOnly(final Access2D.Collectable<Double, ? super TransformableRegion<Double>> matrix) {
        return this.doDecompose(matrix, false);
    }

    @Override
    public int countSignificant(final double threshold) {
        int significant = 0;
        for (int i = 0; i < s.length; i++) {
            if (s[i] > threshold) {
                significant++;
            }
        }
        return significant;
    }

    @Override
    public boolean decompose(final Access2D.Collectable<Double, ? super TransformableRegion<Double>> matrix) {
        return this.doDecompose(matrix, true);
    }

    @Override
    public void ftran(final double[] arg) {

        int rank = this.getRank();
        int dim = arg.length;

        double[][] ut = myTransposed ? myVt : myUt;
        double[][] vt = myTransposed ? myUt : myVt;

        double[] work = new double[rank];
        for (int i = 0; i < rank; i++) {
            work[i] = DOT.invoke(ut[i], 0, arg, 0, 0, dim) / s[i];
        }

        // 0, or NaN if the singular values are NaN
        java.util.Arrays.fill(arg, ZERO * s[0]);
        for (int i = 0; i < rank; i++) {
            AXPY.invoke(arg, 0, work[i], vt[i], 0, 0, dim);
        }
    }

    @Override
    public void ftran(final PhysicalStore<Double> arg) {
        InvertibleFactor.doPrimitive(this, arg);
    }

    @Override
    public double getCondition() {
        return s[0] / s[n - 1];
    }

    @Override
    public MatrixStore<Double> getCovariance() {

        MatrixStore<Double> v = this.getV();
        Access1D<Double> values = this.getSingularValues();

        int rank = this.getRank();

        MatrixStore<Double> tmp = v.limits(-1, rank).onColumns(DIVIDE, values).collect(v.physical());

        return tmp.multiply(tmp.transpose());
    }

    /**
     * @deprecated Use {@link #getS()} instead
     */
    @Deprecated
    @Override
    public MatrixStore<Double> getD() {
        return this.getS();
    }

    @Override
    public List<InvertibleFactor<Double>> getFactors() {
        if (myUt == null || myVt == null || Double.isNaN(s[0])) {
            return List.of(this);
        }
        int rank = this.getRank();
        int dim = n;
        double[][] ut = myTransposed ? myVt : myUt;
        double[][] vt = myTransposed ? myUt : myVt;
        return List.of(new FactorUT(ut, rank, dim), new FactorSinv(s, rank, dim), new FactorV(vt, rank, dim));
    }

    @Override
    public double getFrobeniusNorm() {

        double retVal = ZERO;

        double tmpVal;
        for (int i = n - 1; i >= 0; i--) {
            tmpVal = s[i];
            retVal += tmpVal * tmpVal;
        }

        return SQRT.invoke(retVal);
    }

    @Override
    public MatrixStore<Double> getInverse() {

        if (myInverse == null) {
            int nbRows = this.getRowDim();
            int nbCols = this.getColDim();
            PhysicalStore<Double> preallocated = this.preallocate(nbRows, nbCols, nbRows);
            myInverse = SingularValue.invert(this, preallocated);
        }

        return myInverse;
    }

    @Override
    public MatrixStore<Double> getInverse(final PhysicalStore<Double> preallocated) {

        if (myInverse != null) {
            return myInverse;
        }

        // Not cached – preallocated belongs to the caller, and may be reused for something else
        return SingularValue.invert(this, preallocated);
    }

    @Override
    public double getKyFanNorm(final int k) {

        double retVal = ZERO;

        for (int i = Math.min(s.length, k) - 1; i >= 0; i--) {
            retVal += s[i];
        }

        return retVal;
    }

    /**
     * Two norm
     *
     * @return max(S)
     */
    @Override
    public double getOperatorNorm() {
        return s[0];
    }

    @Override
    public SortOrder getOrder() {
        return SortOrder.DESCENDING;
    }

    @Override
    public double getRankThreshold() {
        return Math.max(MACHINE_SMALLEST, s[0]) * this.getDimensionalEpsilon();
    }

    @Override
    public MatrixStore<Double> getS() {
        return this.makeDiagonal(this.getSingularValues()).get();
    }

    @Override
    public Array1D<Double> getSingularValues() {
        return Array1D.R064.copy(s);
    }

    @Override
    public void getSingularValues(final double[] values) {
        System.arraycopy(s, 0, values, 0, Math.min(s.length, values.length));
    }

    @Override
    public MatrixStore<Double> getSolution(final Collectable<Double, ? super PhysicalStore<Double>> rhs, final PhysicalStore<Double> preallocated) {

        MatrixStore<Double> mRHS = this.collect(rhs);

        if (myInverse != null) {
            preallocated.fillByMultiplying(myInverse, mRHS);
            return preallocated;
        }

        if (this.isComputed() && myUt != null && myVt != null) {

            return SingularValue.solve(this, mRHS, preallocated);

        } else {

            throw new IllegalStateException();
        }
    }

    @Override
    public double getTraceNorm() {
        return this.getKyFanNorm(s.length);
    }

    @Override
    public MatrixStore<Double> getU() {
        return myTransposed ? RawStore.wrap(myVt).transpose() : RawStore.wrap(myUt).transpose();
    }

    @Override
    public MatrixStore<Double> getV() {
        return myTransposed ? RawStore.wrap(myUt).transpose() : RawStore.wrap(myVt).transpose();
    }

    @Override
    public MatrixStore<Double> invert(final Access2D<?> original, final PhysicalStore<Double> preallocated) throws RecoverableCondition {

        this.doDecompose(original.asCollectable2D(), true);

        if (this.isSolvable()) {
            return this.getInverse(preallocated);
        }
        throw RecoverableCondition.newMatrixNotInvertible();
    }

    @Override
    public boolean isFullRank() {
        return s[s.length - 1] > this.getRankThreshold();
    }

    @Override
    public boolean isFullSize() {
        return false;
    }

    @Override
    public boolean isSolvable() {
        return super.isSolvable();
    }

    @Override
    public PhysicalStore<Double> preallocate(final int nbEquations, final int nbVariables, final int nbSolutions) {
        return this.makeZero(nbVariables, nbSolutions);
    }

    @Override
    public void reset() {

        super.reset();

        myInverse = null;
    }

    @Override
    public MatrixStore<Double> solve(final Access2D<?> body, final Access2D<?> rhs, final PhysicalStore<Double> preallocated) throws RecoverableCondition {

        this.doDecompose(body.asCollectable2D(), true);

        if (this.isSolvable()) {
            return this.getSolution(rhs.asCollectable2D(), preallocated);
        }
        throw RecoverableCondition.newEquationSystemNotSolvable();
    }

    @Override
    protected boolean checkSolvability() {
        return true;
    }

    boolean doDecompose(final Access2D.Collectable<Double, ? super PhysicalStore<Double>> matrix, final boolean factors) {

        myTransposed = matrix.countRows() < matrix.countColumns();

        final double[][] input = this.reset(matrix, !myTransposed);

        if (myTransposed) {
            matrix.supplyTo(this.getInternalStore());
        } else {
            this.collect(matrix).transpose().supplyTo(this.getInternalStore());
        }

        m = this.getMaxDim();
        n = this.getMinDim();

        if (s == null || s.length != n) {
            s = new double[n];
            e = new double[n];
        }
        if (w == null || w.length != m) {
            w = new double[m];
        }
        if (factors) {
            myUt = input;
            if (myVt == null || myVt.length != n || myVt[0].length != n) {
                myVt = new double[n][n];
            }
        } else {
            myUt = null;
            myVt = null;
        }

        if (!RawSingularValue.isFinite(input)) {
            java.util.Arrays.fill(s, NaN);
            if (factors) {
                for (int i = 0; i < n; i++) {
                    java.util.Arrays.fill(myUt[i], NaN);
                    java.util.Arrays.fill(myVt[i], NaN);
                }
            }
            return this.computed(true);
        }

        double[] tmpArr;
        double tmpVal;

        double nrm = ZERO;

        // Reduce A to bidiagonal form, storing the diagonal elements
        // in s and the super-diagonal elements in e.

        final int nct = Math.min(m - 1, n); // Number of Column Transformations
        final int nrt = Math.max(0, n - 2); // Number of Row Transformations

        final int limit = Math.max(nct, nrt);
        for (int k = 0; k < limit; k++) {
            tmpArr = input[k];

            if (k < nct) {
                // Compute the transformation for the k-th column and
                // place the k-th diagonal in s[k].

                // Compute 2-norm of k-th column without under/overflow.
                nrm = NRMINF.invoke(tmpArr, k, m);
                if (nrm != ZERO) {
                    nrm = NRM2.invoke(tmpArr, nrm, k, m);
                }

                // Form k-th Householder column-vector.
                if (nrm != ZERO) {
                    if (tmpArr[k] < ZERO) {
                        nrm = -nrm;
                    }
                    for (int i = k; i < m; i++) {
                        tmpArr[i] /= nrm;
                    }
                    tmpArr[k] += ONE;

                    // Apply the transformation to the remaining columns
                    for (int j = k + 1; j < n; j++) {
                        tmpVal = DOT.invoke(tmpArr, 0, input[j], 0, k, m);
                        tmpVal /= tmpArr[k];
                        AXPY.invoke(input[j], 0, -tmpVal, tmpArr, 0, k, m);
                    }
                }
                s[k] = -nrm;
            }

            for (int j = k + 1; j < n; j++) {
                // Place the k-th row of A into e for the
                // subsequent calculation of the row transformation.
                e[j] = input[j][k];
            }

            if (factors && k < nct) {
                // Place the transformation in U for subsequent back multiplication.
                for (int i = k; i < m; i++) {
                    myUt[k][i] = tmpArr[i];
                }
            }

            if (k < nrt) {
                // Compute the k-th row transformation and place the
                // k-th super-diagonal in e[k].

                // Compute 2-norm without under/overflow.
                nrm = NRMINF.invoke(e, k + 1, n);
                if (nrm != ZERO) {
                    nrm = NRM2.invoke(e, nrm, k + 1, n);
                }

                if (nrm != ZERO) {
                    if (e[k + 1] < ZERO) {
                        nrm = -nrm;
                    }
                    for (int i = k + 1; i < n; i++) {
                        e[i] /= nrm;
                    }
                    e[k + 1] += ONE;

                    // Apply the transformation.
                    for (int i = k + 1; i < m; i++) {
                        w[i] = ZERO;
                    }
                    // ... remining columns
                    for (int j = k + 1; j < n; j++) {
                        AXPY.invoke(w, 0, e[j], input[j], 0, k + 1, m);
                    }
                    for (int j = k + 1; j < n; j++) {
                        AXPY.invoke(input[j], 0, -(e[j] / e[k + 1]), w, 0, k + 1, m);
                    }
                }
                e[k] = -nrm;

                if (factors) {
                    // Place the transformation in V for subsequent back multiplication.
                    for (int i = k + 1; i < n; i++) {
                        myVt[k][i] = e[i];
                    }
                }
            }
        }

        // Set up the final bidiagonal matrix or order p. []
        final int p = n;
        if (nct < n) { // Only happens when m == n, then nct == n-1
            s[nct] = input[nct][nct];
        }
        if (nrt + 1 < p) {
            e[nrt] = input[p - 1][nrt];
        }
        e[p - 1] = ZERO;

        // If required, generate U.
        if (factors) {
            for (int j = nct; j < n; j++) {
                tmpArr = myUt[j];
                for (int i = 0; i < m; i++) {
                    tmpArr[i] = ZERO;
                }
                tmpArr[j] = ONE;
            }
            for (int k = nct - 1; k >= 0; k--) {
                tmpArr = myUt[k];
                if (s[k] != ZERO) {
                    for (int j = k + 1; j < n; j++) {
                        tmpVal = DOT.invoke(tmpArr, 0, myUt[j], 0, k, m);
                        tmpVal /= tmpArr[k];
                        AXPY.invoke(myUt[j], 0, -tmpVal, tmpArr, 0, k, m);
                    }
                    for (int i = 0; i < k; i++) {
                        tmpArr[i] = ZERO;
                    }
                    tmpArr[k] = ONE - tmpArr[k];
                    for (int i = k + 1; i < m; i++) {
                        tmpArr[i] = -tmpArr[i];
                    }
                } else {
                    for (int i = 0; i < m; i++) {
                        tmpArr[i] = ZERO;
                    }
                    tmpArr[k] = ONE;
                }
            }
        }

        // If required, generate V.
        if (factors) {
            for (int k = n - 1; k >= 0; k--) {
                tmpArr = myVt[k];
                if (k < nrt && e[k] != ZERO) {
                    for (int j = k + 1; j < n; j++) {
                        tmpVal = DOT.invoke(tmpArr, 0, myVt[j], 0, k + 1, n);
                        tmpVal /= tmpArr[k + 1];
                        AXPY.invoke(myVt[j], 0, -tmpVal, tmpArr, 0, k + 1, n);
                    }
                }
                for (int i = 0; i < n; i++) {
                    tmpArr[i] = ZERO;
                }
                tmpArr[k] = ONE;
            }
        }

        final RotateColumns q1RotR = factors ? (low, high, cos, sin) -> {
            final double[] colLow = myUt[low];
            final double[] colHigh = myUt[high];
            double valLow;
            double valHigh;
            for (int i = 0; i < m; i++) {
                valLow = colLow[i];
                valHigh = colHigh[i];
                colLow[i] = -sin * valHigh + cos * valLow;
                colHigh[i] = cos * valHigh + sin * valLow;
            }
        } : RotateColumns.NULL;

        final RotateColumns q2RotR = factors ? (low, high, cos, sin) -> {
            final double[] colLow = myVt[low];
            final double[] colHigh = myVt[high];
            double valLow;
            double valHigh;
            for (int i = 0; i < n; i++) {
                valLow = colLow[i];
                valHigh = colHigh[i];
                colLow[i] = -sin * valHigh + cos * valLow;
                colHigh[i] = cos * valHigh + sin * valLow;
            }
        } : RotateColumns.NULL;

        final ExchangeColumns q1XchgCols = factors ? (colA, colB) -> {
            final double[] col1 = myUt[colA];
            final double[] col2 = myUt[colB];
            double tmp;
            for (int i = 0; i < m; i++) {
                tmp = col1[i];
                col1[i] = col2[i];
                col2[i] = tmp;
            }
        } : ExchangeColumns.NULL;

        final ExchangeColumns q2XchgCols = factors ? (colA, colB) -> {
            final double[] col1 = myVt[colA];
            final double[] col2 = myVt[colB];
            double tmp;
            for (int i = 0; i < n; i++) {
                tmp = col1[i];
                col1[i] = col2[i];
                col2[i] = tmp;
            }
        } : ExchangeColumns.NULL;

        final NegateColumn q2NegCol = factors ? col -> {
            final double[] column = myVt[col];
            for (int i = 0; i < column.length; i++) {
                column[i] = -column[i];
            }
        } : NegateColumn.NULL;

        if (factors) {
            BDSQR.invoke(s, e, q1RotR, q2RotR, q1XchgCols, q2XchgCols, q2NegCol);
        } else {
            LASQ1.invoke(s, e);
        }

        return this.computed(true);
    }

}
