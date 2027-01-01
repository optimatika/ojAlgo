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

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.ojalgo.ProgrammingError;
import org.ojalgo.RecoverableCondition;
import org.ojalgo.array.Array1D;
import org.ojalgo.array.ArrayC128;
import org.ojalgo.array.ArrayR064;
import org.ojalgo.array.operation.AXPY;
import org.ojalgo.array.operation.DOT;
import org.ojalgo.array.operation.FillMatchingSingle;
import org.ojalgo.function.BinaryFunction;
import org.ojalgo.function.UnaryFunction;
import org.ojalgo.function.aggregator.AggregatorFunction;
import org.ojalgo.function.aggregator.ComplexAggregator;
import org.ojalgo.matrix.operation.RotateColumns;
import org.ojalgo.matrix.operation.STEQR;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.matrix.store.RawStore;
import org.ojalgo.matrix.store.TransformableRegion;
import org.ojalgo.matrix.transformation.InvertibleFactor;
import org.ojalgo.scalar.ComplexNumber;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Access2D;
import org.ojalgo.structure.Access2D.Collectable;
import org.ojalgo.type.SortOrder;
import org.ojalgo.type.context.NumberContext;

/**
 * Eigenvalues and eigenvectors of a real matrix.
 * <P>
 * If A is symmetric, then A = V*D*V' where the eigenvalue matrix D is diagonal and the eigenvector matrix V
 * is orthogonal. I.e. A = V.times(D.times(V.transpose())) and V.times(V.transpose()) equals the identity
 * matrix.
 * <P>
 * If A is not symmetric, then the eigenvalue matrix D is block diagonal with the real eigenvalues in 1-by-1
 * blocks and any complex eigenvalues, lambda + i*mu, in 2-by-2 blocks, [lambda, mu; -mu, lambda]. The columns
 * of V represent the eigenvectors in the sense that A*V = V*D, i.e. A.times(V) equals V.times(D). The matrix
 * V may be badly conditioned, or even singular, so the validity of the equation A = V*D*inverse(V) depends
 * upon V.cond().
 **/
abstract class RawEigenvalue extends RawDecomposition implements Eigenvalue<Double> {

    static final class Dynamic extends RawEigenvalue {

        private transient Boolean mySymmetric = null;

        Dynamic() {
            super();
        }

        @Override
        public SortOrder getOrder() {
            return SortOrder.UNSORTED;
        }

        @Override
        public boolean isHermitian() {
            if (mySymmetric == null) {
                mySymmetric = Boolean.valueOf(this.checkSymmetry());
            }
            return mySymmetric.booleanValue();
        }

        @Override
        public void reset() {
            super.reset();
            mySymmetric = null;
        }

        @Override
        protected boolean doDecompose(final double[][] data, final boolean valuesOnly) {

            if (this.isHermitian()) {
                this.doSymmetric(data, valuesOnly);
            } else {
                this.doGeneral(data, valuesOnly);
            }

            return this.computed(true);
        }

    }

    static final class General extends RawEigenvalue {

        General() {
            super();
        }

        @Override
        public SortOrder getOrder() {
            return SortOrder.UNSORTED;
        }

        @Override
        public boolean isHermitian() {
            return false;
        }

        @Override
        protected boolean doDecompose(final double[][] data, final boolean valuesOnly) {

            this.doGeneral(data, valuesOnly);

            return this.computed(true);
        }

    }

    static final class Symmetric extends RawEigenvalue implements Eigenvalue.Spectral<Double> {

        private transient MatrixStore<Double> myInverse = null;
        private transient MatrixStore<Double> myS = null;
        private transient MatrixStore<Double> myU = null;

        Symmetric() {
            super();
        }

        @Override
        public void btran(final double[] arg) {
            this.ftran(arg);
        }

        @Override
        public void btran(final PhysicalStore<Double> arg) {
            InvertibleFactor.doPrimitive(arg, this);
        }

        @Override
        public int countSignificant(final double threshold) {

            double[] d = this.getRealParts();

            int significant = 0;
            for (int i = 0; i < d.length; i++) {
                if (Math.abs(d[i]) > threshold) {
                    significant++;
                }
            }
            return significant;
        }

        @Override
        public void ftran(final double[] arg) {

            double[] eigenvalues = this.getRealParts();
            double[][] vt = this.getTransposedV();
            int[] significant = this.getSignificant();
            int dim = arg.length;

            double[] work = new double[significant.length];
            for (int k = 0; k < significant.length; k++) {
                int i = significant[k];
                work[k] = DOT.invoke(vt[i], 0, arg, 0, 0, dim) / eigenvalues[i];
            }

            Arrays.fill(arg, ZERO);
            for (int k = 0; k < significant.length; k++) {
                AXPY.invoke(arg, 0, work[k], vt[significant[k]], 0, 0, dim);
            }
        }

        @Override
        public void ftran(final PhysicalStore<Double> arg) {
            InvertibleFactor.doPrimitive(this, arg);
        }

        @Override
        public double getCondition() {
            Array1D<Double> values = this.getSingularValues();
            return values.doubleValue(0) / values.doubleValue(values.size() - 1);
        }

        @Override
        public MatrixStore<Double> getCovariance() {

            int[] significant = this.getSignificant();

            MatrixStore<Double> v = this.getV().columns(significant);
            Access1D<Double> values = this.getD().rows(significant).columns(significant).sliceDiagonal();

            BinaryFunction<Double> divide = this.function().divide();

            MatrixStore<Double> tmp = v.onColumns(divide, values).collect(v.physical());

            return tmp.multiply(tmp.transpose());
        }

        /**
         * The eigenvalues are real, and sorted as doubles: in the order of
         * {@link Eigenvalue#DESCENDING_NORM}, but without making {@link ComplexNumber} instances to compare.
         */
        @Override
        public void getEigenvalues(final double[] realParts, final Optional<double[]> imaginaryParts) {

            ProgrammingError.throwIfNull(realParts, imaginaryParts);

            double[] sorted = this.getRealParts().clone();
            Arrays.sort(sorted);

            // The largest magnitude is at either end: merge from both ends, the positive first on a tie
            int length = realParts.length;
            for (int i = 0, low = 0, high = sorted.length - 1; i < length; i++) {
                if (Math.abs(sorted[low]) > Math.abs(sorted[high])) {
                    realParts[i] = sorted[low++];
                } else {
                    realParts[i] = sorted[high--];
                }
            }

            if (imaginaryParts.isPresent()) {
                Arrays.fill(imaginaryParts.get(), 0, length, ZERO);
            }
        }

        @Override
        public List<InvertibleFactor<Double>> getFactors() {
            double[][] vt = this.getTransposedV();
            if (vt == null) {
                return List.of(this);
            }
            double[] eigenvalues = this.getRealParts();
            int[] significant = this.getSignificant();
            int rank = significant.length;
            int dim = eigenvalues.length;
            if (rank < dim) {
                double[][] rows = new double[rank][];
                double[] values = new double[rank];
                for (int k = 0; k < rank; k++) {
                    rows[k] = vt[significant[k]];
                    values[k] = eigenvalues[significant[k]];
                }
                vt = rows;
                eigenvalues = values;
            }
            return List.of(new RawSingularValue.FactorUT(vt, rank, dim), new RawSingularValue.FactorSinv(eigenvalues, rank, dim),
                    new RawSingularValue.FactorV(vt, rank, dim));
        }

        @Override
        public double getFrobeniusNorm() {

            double[] d = this.getRealParts();

            double retVal = ZERO;

            double tmpVal;
            for (int i = d.length - 1; i >= 0; i--) {
                tmpVal = d[i];
                retVal += tmpVal * tmpVal;
            }

            return SQRT.invoke(retVal);
        }

        @Override
        public MatrixStore<Double> getInverse() {

            if (myInverse == null) {
                int dim = this.getRowDim();
                PhysicalStore<Double> preallocated = this.preallocate(dim, dim, dim);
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

            Array1D<Double> values = this.getSingularValues();

            double retVal = ZERO;

            for (int i = Math.min(values.size(), k) - 1; i >= 0; i--) {
                retVal += values.doubleValue(i);
            }

            return retVal;
        }

        @Override
        public double getOperatorNorm() {

            double[] d = this.getRealParts();

            double retVal = ZERO;
            for (int i = 0; i < d.length; i++) {
                retVal = Math.max(retVal, Math.abs(d[i]));
            }
            return retVal;
        }

        @Override
        public SortOrder getOrder() {
            return SortOrder.UNSORTED;
        }

        @Override
        public double getRankThreshold() {
            return Math.max(MACHINE_SMALLEST, this.getOperatorNorm()) * this.getDimensionalEpsilon();
        }

        @Override
        public MatrixStore<Double> getS() {

            if (this.isComputed() && myS == null) {

                double[] d = this.getRealParts();
                boolean negative = false;
                for (int i = 0; i < d.length && !negative; i++) {
                    negative = d[i] < ZERO;
                }

                if (negative) {
                    if (myS == null) {
                        double[] abs = new double[d.length];
                        for (int i = 0; i < d.length; i++) {
                            abs[i] = Math.abs(d[i]);
                        }
                        myS = this.makeDiagonal(ArrayR064.wrap(abs)).get();
                    }
                } else {
                    myS = this.getD();
                }
            }

            return myS;
        }

        @Override
        public Array1D<Double> getSingularValues() {
            double[] d = this.getRealParts();
            int last = d.length - 1;
            double[] abs = new double[d.length];
            for (int i = 0; i < d.length; i++) {
                abs[i] = Math.abs(d[i]);
            }
            Arrays.sort(abs);
            for (int i = 0, j = last; i < j; i++, j--) {
                double tmp = abs[i];
                abs[i] = abs[j];
                abs[j] = tmp;
            }
            return Array1D.R064.wrap(ArrayR064.wrap(abs));
        }

        @Override
        public MatrixStore<Double> getSolution(final Collectable<Double, ? super PhysicalStore<Double>> rhs, final PhysicalStore<Double> preallocated) {

            MatrixStore<Double> mRHS = this.collect(rhs);

            if (myInverse != null) {
                preallocated.fillByMultiplying(myInverse, mRHS);
                return preallocated;
            }

            if (this.isComputed() && !this.isValuesOnly()) {

                return SingularValue.solve(this, mRHS, preallocated);

            } else {

                throw new IllegalStateException();
            }
        }

        @Override
        public double getTraceNorm() {
            double[] d = this.getRealParts();
            return this.getKyFanNorm(d.length);
        }

        @Override
        public MatrixStore<Double> getU() {

            if (this.isComputed() && myU == null) {

                double[] d = this.getRealParts();
                boolean negative = false;
                for (int i = 0; i < d.length && !negative; i++) {
                    negative = d[i] < ZERO;
                }

                MatrixStore<Double> v = this.getV();

                if (negative) {
                    PhysicalStore<Double> u = v.copy();
                    UnaryFunction<Double> negate = this.function().negate();
                    for (int j = 0; j < d.length; j++) {
                        if (d[j] < ZERO) {
                            u.modifyColumn(0L, j, negate);
                        }
                    }
                    myU = u;
                } else {
                    myU = v;
                }
            }

            return myU;
        }

        @Override
        public MatrixStore<Double> invert(final Access2D<?> original, final PhysicalStore<Double> preallocated) throws RecoverableCondition {

            double[][] tmpData = this.reset(original, false);

            this.getInternalStore().fillMatching(original);

            this.doDecompose(tmpData, false);

            if (this.isSolvable()) {
                return this.getInverse(preallocated);
            } else {
                throw RecoverableCondition.newMatrixNotInvertible();
            }
        }

        @Override
        public boolean isFullSize() {
            return true;
        }

        @Override
        public boolean isHermitian() {
            return true;
        }

        @Override
        public boolean isSolvable() {
            return super.isSolvable();
        }

        @Override
        public boolean isSPD() {

            double[] d = this.getRealParts();
            for (int i = 0; i < d.length; i++) {
                if (d[i] <= 0) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public PhysicalStore<Double> preallocate(final int nbEquations, final int nbVariables, final int nbSolutions) {
            return this.makeZero(nbEquations, nbSolutions);
        }

        @Override
        public MatrixStore<Double> reconstruct() {
            return super.reconstruct();
        }

        @Override
        public void reset() {
            super.reset();
            myS = null;
            myU = null;
            myInverse = null;
        }

        @Override
        public MatrixStore<Double> solve(final Access2D<?> body, final Access2D<?> rhs, final PhysicalStore<Double> preallocated) throws RecoverableCondition {
            this.decompose(this.wrap(body));
            if (this.isSolvable()) {
                return this.getSolution(rhs.asCollectable2D(), preallocated);
            } else {
                throw RecoverableCondition.newEquationSystemNotSolvable();
            }
        }

        /**
         * The columns of [D] and [V] with the significant eigenvalues, those counted by {@link #getRank()}.
         */
        private int[] getSignificant() {

            double[] d = this.getRealParts();
            double threshold = this.getRankThreshold();

            int[] retVal = new int[this.countSignificant(threshold)];
            for (int i = 0, k = 0; i < d.length; i++) {
                if (Math.abs(d[i]) > threshold) {
                    retVal[k++] = i;
                }
            }
            return retVal;
        }

        @Override
        protected boolean doDecompose(final double[][] data, final boolean valuesOnly) {

            this.doSymmetric(data, valuesOnly);

            return this.computed(true);
        }

        @Override
        protected MatrixStore<Double> makeD(final double[] d, final double[] e) {
            return this.makeDiagonal(ArrayR064.wrap(d)).get();
        }

    }

    /**
     * Arrays for internal storage of eigenvalues.
     *
     * @serial internal storage of eigenvalues.
     */
    private double[] d = null, e = null;
    private transient MatrixStore<Double> myD = null;
    /**
     * Array for internal storage of eigenvectors.
     *
     * @serial internal storage of eigenvectors.
     */
    private double[][] myTransposedV = null;
    private transient MatrixStore<Double> myV = null;

    protected RawEigenvalue() {
        super();
    }

    @Override
    public Double calculateDeterminant(final Access2D<?> matrix) {

        double[][] tmpData = this.reset(matrix, false);

        this.getInternalStore().fillMatching(matrix);

        this.doDecompose(tmpData, true);

        return this.getDeterminant();
    }

    @Override
    public boolean computeValuesOnly(final Access2D.Collectable<Double, ? super TransformableRegion<Double>> matrix) {

        double[][] tmpData = this.reset(matrix, false);

        matrix.supplyTo(this.getInternalStore());

        return this.doDecompose(tmpData, true);
    }

    @Override
    public boolean decompose(final Access2D.Collectable<Double, ? super TransformableRegion<Double>> matrix) {

        double[][] tmpData = this.reset(matrix, false);

        matrix.supplyTo(this.getInternalStore());

        return this.doDecompose(tmpData, false);
    }

    /**
     * Return the block diagonal eigenvalue matrix
     *
     * @return D
     */
    @Override
    public MatrixStore<Double> getD() {
        if (this.isComputed() && myD == null) {
            myD = this.makeD(d, e);
        }
        return myD;
    }

    @Override
    public Double getDeterminant() {

        AggregatorFunction<ComplexNumber> tmpVisitor = ComplexAggregator.getSet().product();

        this.getEigenvalues().visitAll(tmpVisitor);

        return tmpVisitor.get().doubleValue();
    }

    @Override
    public Array1D<ComplexNumber> getEigenvalues() {

        double[] tmpRe = this.getRealParts();
        double[] tmpIm = this.getImaginaryParts();

        ArrayC128 retVal = ArrayC128.make(tmpRe.length);

        for (int i = 0; i < tmpRe.length; i++) {
            retVal.data[i] = ComplexNumber.of(tmpRe[i], tmpIm[i]);
        }
        Arrays.sort(retVal.data, Eigenvalue.DESCENDING_NORM);

        return Array1D.C128.wrap(retVal);
    }

    @Override
    public ComplexNumber getTrace() {

        AggregatorFunction<ComplexNumber> tmpVisitor = ComplexAggregator.getSet().sum();

        this.getEigenvalues().visitAll(tmpVisitor);

        return tmpVisitor.get();
    }

    /**
     * Return the eigenvector matrix
     *
     * @return V
     */
    @Override
    public MatrixStore<Double> getV() {
        if (this.isComputed() && myV == null) {
            myV = RawStore.wrap(myTransposedV).transpose();
        }
        return myV;
    }

    @Override
    public void reset() {
        super.reset();
        myD = null;
        myV = null;
    }

    @Override
    protected boolean checkSolvability() {
        return this.isComputed() && this.isHermitian();
    }

    protected abstract boolean doDecompose(double[][] data, boolean valuesOnly);

    protected MatrixStore<Double> makeD(final double[] d, final double[] e) {
        int n = this.getRowDim();
        RawStore fullD = RawDecomposition.newRawStore(n, n);
        double[][] D = fullD.data;
        for (int i = 0; i < n; i++) {
            D[i][i] = d[i];
            if (e[i] > 0) {
                D[i][i + 1] = e[i];
            } else if (e[i] < 0) {
                D[i][i - 1] = e[i];
            }
        }
        return fullD.tridiagonal();
    }

    void doGeneral(final double[][] data, final boolean valuesOnly) {

        int n = data.length;

        if (d == null || n != d.length) {
            d = new double[n];
            e = new double[n];
        }

        // After a symmetric matrix it is the same array as data
        if (valuesOnly) {
            myTransposedV = null;
        } else if (myTransposedV == null || myTransposedV == data || n != myTransposedV.length) {
            myTransposedV = new double[n][n];
        }

        // Reduce to Hessenberg form.
        EvD2D.orthes(data, myTransposedV, d);

        // Reduce Hessenberg to real Schur form.
        EvD2D.hqr2(data, d, e, myTransposedV);

    }

    void doSymmetric(final double[][] data, final boolean valuesOnly) {

        int size = data.length;
        int last = size - 1;

        if (d == null || size != d.length) {
            d = new double[size]; // householder > main diagonal
            e = new double[size]; // work > off diagonal
        }
        myTransposedV = valuesOnly ? null : data;
        // Stores the columns of V in the rows of 'data'

        // > Tridiagonalize (Householder reduction)

        double scale;
        double h;
        double f;
        double g;
        double val;
        double[] row;

        // Copy the last column (same as the last row) of z to d
        // The last row/column is the first to be worked on in the main loop

        FillMatchingSingle.invoke(data[last], 0, d, 0, 0, size);

        for (int m = last; m > 0; m--) { // row index of target householder point
            // col index of target householder point

            // Calculate the norm of the row/col to zero out - to avoid under/overflow.
            scale = ZERO;
            for (int k = 0; k < m; k++) {
                scale = MAX.invoke(scale, ABS.invoke(d[k]));
            }

            h = ZERO;

            if (NumberContext.compare(scale, ZERO) == 0) {
                // Skip generation, already zero

                e[m] = d[m - 1];
                for (int j = 0; j < m; j++) {
                    d[j] = data[j][m - 1]; // Copy "next" row/column to work on
                    // data[j][m] = ZERO; // Are both needed? - neither needed?
                    // data[m][j] = ZERO; // Could cause cache-misses - it was already zero!
                }

            } else {
                // Generate Householder vector.

                for (int k = 0; k < m; k++) {
                    val = d[k] /= scale;
                    h += val * val; // d[k] * d[k]
                }
                f = d[m - 1];
                g = SQRT.invoke(h);
                if (f > 0) {
                    g = -g;
                }
                e[m] = scale * g;
                h = h - f * g;
                d[m - 1] = f - g;

                Arrays.fill(e, 0, m, ZERO);

                // Apply similarity transformation to rows and columns to left and above 'm'
                // Only update elements below the diagonal
                for (int i = 0; i < m; i++) {
                    row = data[i];
                    f = d[i];
                    data[m][i] = f;
                    g = e[i] + row[i] * f;
                    for (int j = i + 1; j < m; j++) {
                        val = row[j];
                        g += val * d[j];
                        e[j] += val * f;
                    }
                    e[i] = g;
                }
                f = ZERO;
                for (int j = 0; j < m; j++) {
                    e[j] /= h;
                    f += e[j] * d[j];
                }
                val = f / (h + h);
                AXPY.invoke(e, 0, -val, d, 0, 0, m);
                for (int i = 0; i < m; i++) {
                    row = data[i];
                    f = d[i];
                    g = e[i];
                    for (int j = i; j < m; j++) { // rank-2 update
                        row[j] -= f * e[j] + g * d[j];
                    }
                    d[i] = row[m - 1]; // Copy "next" row/column to work on
                    row[m] = ZERO;
                }
            }
            d[m] = h;
        }

        // Accumulate transformations - turn data into V
        if (valuesOnly) {
            for (int m = 0; m < size; m++) {
                d[m] = data[m][m];
            }
        } else {
            for (int m = 0; m < last; m++) {
                row = data[m + 1];
                data[m][last] = data[m][m];
                data[m][m] = ONE;
                h = d[m + 1];
                if (NumberContext.compare(h, ZERO) != 0) {
                    for (int j = 0; j <= m; j++) {
                        d[j] = row[j] / h;
                    }
                    for (int i = 0; i <= m; i++) {
                        val = DOT.invoke(row, 0, data[i], 0, 0, m + 1);
                        AXPY.invoke(data[i], 0, -val, d, 0, 0, m + 1);
                    }
                }
                Arrays.fill(row, 0, m + 1, ZERO);
            }
            for (int i = 0; i < last; i++) {
                d[i] = data[i][last];
                data[i][last] = ZERO;
            }
            d[last] = data[last][last];
            data[last][last] = ONE;
        }

        for (int k = 1; k < size; k++) {
            e[k - 1] = e[k];
        }
        e[last] = ZERO;

        // Tridiagonalize > Diagonalize

        RotateColumns tmpRotateColumns = valuesOnly ? RotateColumns.NULL : (low, high, cos, sin) -> {
            double[] tmpVi0 = data[low];
            double tmpVi0k;
            double[] tmpVi1 = data[high];
            double tmpVi1k;

            for (int k = 0; k < size; k++) {

                tmpVi0k = tmpVi0[k];
                tmpVi1k = tmpVi1[k];

                tmpVi0[k] = cos * tmpVi0k - sin * tmpVi1k;
                tmpVi1[k] = sin * tmpVi0k + cos * tmpVi1k;
            }

        };
        STEQR.invoke(d, e, tmpRotateColumns);
    }

    /**
     * Return the imaginary parts of the eigenvalues
     *
     * @return imag(diag(D))
     */
    double[] getImaginaryParts() {
        return e;
    }

    /**
     * Return the real parts of the eigenvalues
     *
     * @return real(diag(D))
     */
    double[] getRealParts() {
        return d;
    }

    double[][] getTransposedV() {
        return myTransposedV;
    }

    boolean isValuesOnly() {
        return myTransposedV == null;
    }

    // public MatrixStore<Double> getExponential() {
    //
    // MatrixStore<Double> mtrxV = this.getV();
    //
    // PhysicalStore<Double> tmpD = this.getD().copy();
    // tmpD.modifyDiagonal(mtrxV.physical().function().exp());
    // MatrixStore<Double> mtrxD = tmpD.diagonal();
    //
    // return mtrxV.multiply(mtrxD).multiply(mtrxV.conjugate());
    // }
    //
    // public MatrixStore<Double> getPower( int exponent) {
    //
    // MatrixStore<Double> mtrxV = this.getV();
    // MatrixStore<Double> mtrxD = this.getD();
    //
    // MatrixStore<Double> retVal = mtrxV;
    // for (int e = 0; e < exponent; e++) {
    // retVal = retVal.multiply(mtrxD);
    // }
    // retVal = retVal.multiply(mtrxV.conjugate());
    //
    // return retVal;
    // }

}