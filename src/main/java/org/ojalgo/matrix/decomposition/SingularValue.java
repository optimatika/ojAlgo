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

import java.util.Arrays;

import org.ojalgo.ProgrammingError;
import org.ojalgo.array.Array1D;
import org.ojalgo.array.PlainArray;
import org.ojalgo.function.BinaryFunction;
import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.matrix.Provider2D;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.scalar.ComplexNumber;
import org.ojalgo.scalar.Quadruple;
import org.ojalgo.scalar.Quaternion;
import org.ojalgo.scalar.RationalNumber;
import org.ojalgo.scalar.Scalar;
import org.ojalgo.structure.Structure2D;
import org.ojalgo.type.SortOrder;
import org.ojalgo.type.context.NumberContext;

/**
 * Singular Value: [A] = [U][S][V]<sup>T</sup> Decomposes [this] into [U], [S] and [V] where:
 * <ul>
 * <li>[U] is an orthogonal matrix. The columns are the left, orthonormal, singular vectors of [this]. Its
 * columns are the eigenvectors of [A][A]<sup>T</sup>, and therefore has the same number of rows as [this].
 * <li>[S] is a diagonal matrix. The elements on the diagonal are the singular values of [this]. It is either
 * square or has the same dimensions as [this]. The singular values of [this] are the square roots of the
 * nonzero eigenvalues of [A][A]<sup>T</sup> and [A]<sup>T</sup>[A] (they are the same)
 * <li>[V] is an orthogonal matrix. The columns are the right, orthonormal, singular vectors of [this]. Its
 * columns are the eigenvectors of [A][A]<sup>T</sup>, and therefore has the same number of rows as [this] has
 * columns.
 * <li>[this] = [U][S][V]<sup>T</sup>
 * </ul>
 * A singular values decomposition always exists.
 * {@snippet class = org.ojalgo.matrix.decomposition.MatrixDecompositionSnippets region = svd}
 *
 * @author apete
 */
public interface SingularValue<N extends Comparable<N>> extends MatrixDecomposition.Solver<N>, MatrixDecomposition.EconomySize<N>,
        MatrixDecomposition.RankRevealing<N>, MatrixDecomposition.Values<N>, Provider2D.Condition, Provider2D.SingularValues {

    interface Factory<N extends Comparable<N>> extends MatrixDecomposition.Factory<SingularValue<N>> {

        default SingularValue<N> make(final boolean fullSize) {
            return this.make(TYPICAL, fullSize);
        }

        @Override
        default SingularValue<N> make(final Structure2D typical) {
            return this.make(typical, false);
        }

        SingularValue<N> make(Structure2D typical, boolean fullSize);

        /**
         * As {@link #makeValuesOnly(Structure2D)}, with nbRows-by-nbCols as the typical size. The same
         * guarantees, and limitations, apply.
         */
        default SingularValue<N> makeValuesOnly(final int nbRows, final int nbCols) {
            return this.makeValuesOnly(new Structure2D() {

                @Override
                public int getColDim() {
                    return nbCols;
                }

                @Override
                public int getRowDim() {
                    return nbRows;
                }

            });
        }

        /**
         * As {@link #make(Structure2D)}, but for computing the singular values only. You declare that you
         * will not need the singular vectors, or anything else that requires the full decomposition. That
         * allows the factory to return an implementation that computes singular values but cannot produce
         * singular vectors at all, such as the dqds algorithm (LAPACK's {@code ?lasq1}). If you need more
         * than listed as guaranteed below, use {@link #make(Structure2D)} instead – that instance can also
         * compute the singular values only.
         * <p>
         * {@code typical} indicates the sizes you expect, and may influence the choice of implementation. It
         * is not a limit – matrices of any size and shape are handled.
         * <p>
         * Guaranteed to work:
         * <ul>
         * <li>{@link MatrixDecomposition.Values#computeValuesOnly(org.ojalgo.structure.Access2D.Collectable)}
         * – as many times as you like, with matrices of different sizes and shapes.
         * <li>After it returned {@code true}: {@link SingularValue#getSingularValues()},
         * {@link SingularValue#getSingularValues(double[])}, {@link SingularValue#getCondition()},
         * {@link MatrixDecomposition.RankRevealing#getRank()},
         * {@link MatrixDecomposition.RankRevealing#isFullRank()},
         * {@link MatrixDecomposition.RankRevealing#countSignificant(double)},
         * {@link MatrixDecomposition.RankRevealing#getRankThreshold()},
         * {@link SingularValue#getOperatorNorm()}, {@link SingularValue#getFrobeniusNorm()},
         * {@link SingularValue#getTraceNorm()} and {@link SingularValue#getKyFanNorm(int)}. The singular
         * values are in descending order, as from a full decomposition, and the same to within numerical
         * accuracy – not necessarily bit for bit, as a different algorithm may be used.
         * <li>{@link MatrixDecomposition#isComputed()} and {@link MatrixDecomposition#reset()}.
         * </ul>
         * Not guaranteed – do not use these, as they may throw an exception or return incorrect results:
         * <ul>
         * <li>{@code decompose(...)}, {@code compute(...)}, and everything that needs a full decomposition:
         * {@link SingularValue#getU()}, {@link SingularValue#getV()}, {@link SingularValue#getS()},
         * {@link SingularValue#getCovariance()}, solving, inverting and {@code reconstruct()}.
         * <li>Any other method not listed as guaranteed above.
         * <li>The class of the returned instance. It may differ from what {@link #make(Structure2D)} returns,
         * and between versions of ojAlgo, so do not cast it.
         * </ul>
         */
        default SingularValue<N> makeValuesOnly(final Structure2D typical) {
            return this.make(typical, false);
        }

    }

    Factory<ComplexNumber> C128 = (typical, fullSize) -> new DenseSingularValue.C128(fullSize);

    Factory<Quaternion> H256 = (typical, fullSize) -> new DenseSingularValue.H256(fullSize);

    Factory<RationalNumber> Q128 = (typical, fullSize) -> new DenseSingularValue.Q128(fullSize);

    Factory<Double> R064 = (typical, fullSize) -> {
        if (fullSize || typical.count() <= PlainArray.MAX_SIZE) {
            return new DenseSingularValue.R064(fullSize);
        } else {
            return new RawSingularValue();
        }
    };

    Factory<Quadruple> R128 = (typical, fullSize) -> new DenseSingularValue.R128(fullSize);

    /**
     * The columns of [U], [S] and [V] with the k largest singular values, in descending order.
     */
    private static int[] getColumns(final SingularValue<?> decomposition, final int k) {

        int[] retVal = new int[k];

        SortOrder order = decomposition.getOrder();

        if (order == SortOrder.DESCENDING) {

            Arrays.setAll(retVal, j -> j);

        } else {

            MatrixStore<?> mtrxS = decomposition.getS();
            int size = Math.toIntExact(Math.min(mtrxS.countRows(), mtrxS.countColumns()));

            if (order == SortOrder.ASCENDING) {

                Arrays.setAll(retVal, j -> size - 1 - j);

            } else {

                Integer[] columns = new Integer[size];
                Arrays.setAll(columns, j -> j);
                Arrays.sort(columns, (j1, j2) -> Double.compare(mtrxS.doubleValue(j2, j2), mtrxS.doubleValue(j1, j1)));

                for (int j = 0; j < k; j++) {
                    retVal[j] = columns[j];
                }
            }
        }

        return retVal;
    }

    /**
     * The inverse of a diagonal element, calculated in the number type if that is more accurate than double.
     */
    private static <N extends Comparable<N>> N invert(final MatrixStore<N> diagonal, final int index, final PhysicalStore.Factory<N, ?> factory) {
        Scalar.Factory<N> scalar = factory.scalar();
        if (scalar.epsilon() < PrimitiveMath.MACHINE_EPSILON) {
            return factory.function().invert().invoke(diagonal.get(index, index));
        } else {
            return scalar.cast(1.0 / diagonal.doubleValue(index, index));
        }
    }

    static <N extends Comparable<N>> boolean equals(final MatrixStore<N> matrix, final SingularValue<N> decomposition, final NumberContext context) {

        int nbRows = matrix.getRowDim();
        int nbCols = matrix.getColDim();

        MatrixStore<N> tmpU = decomposition.getU();
        MatrixStore<N> tmpD = decomposition.getS();
        MatrixStore<N> tmpV = decomposition.getV();

        MatrixStore<N> tmpThis;
        MatrixStore<N> tmpThat;

        boolean retVal = nbRows == tmpU.countRows() && tmpV.countRows() == nbCols;

        // Check that [A][V] == [U][S]
        if (retVal) {

            tmpThis = matrix.multiply(tmpV);
            tmpThat = tmpU.multiply(tmpD);

            retVal &= tmpThis.equals(tmpThat, context);
        }

        // If Q1 is square, then check if it is orthogonal/unitary.
        if (retVal && tmpU.countRows() == tmpU.countColumns()) {

            tmpThis = tmpU.physical().makeEye(nbRows, nbRows);
            tmpThat = tmpU.conjugate().multiply(tmpU);

            retVal &= tmpThis.equals(tmpThat, context);
        }

        // If Q2 is square, then check if it is orthogonal/unitary.
        if (retVal && tmpV.countRows() == tmpV.countColumns()) {

            tmpThis = tmpV.physical().makeEye(nbCols, nbCols);
            tmpThat = tmpV.multiply(tmpV.conjugate());

            retVal &= tmpThis.equals(tmpThat, context);
        }

        // Check the pseudoinverse.
        if (retVal) {
            MatrixStore<N> inverse = decomposition.getInverse();
            MatrixStore<N> multiplied = matrix.multiply(inverse.multiply(matrix));
            retVal &= matrix.equals(multiplied, context);
        }

        // Check that the singular values are sorted in descending order
        if (retVal) {
            Array1D<Double> tmpSV = decomposition.getSingularValues();
            for (int i = 1; retVal && i < tmpSV.size(); i++) {
                retVal &= tmpSV.doubleValue(i - 1) >= tmpSV.doubleValue(i);
            }
            SortOrder order = decomposition.getOrder();
            if (retVal && order == SortOrder.DESCENDING) {
                for (int ij = 1; retVal && ij < tmpD.countRows(); ij++) {
                    retVal &= tmpD.doubleValue(ij - 1, ij - 1) >= tmpD.doubleValue(ij, ij);
                }
            } else if (retVal && order == SortOrder.ASCENDING) {
                for (int ij = 1; retVal && ij < tmpD.countRows(); ij++) {
                    retVal &= tmpD.doubleValue(ij - 1, ij - 1) <= tmpD.doubleValue(ij, ij);
                }
            }
        }

        return retVal;
    }

    static <N extends Comparable<N>> MatrixStore<N> invert(final SingularValue<N> decomposition, final PhysicalStore<N> preallocated) {

        PhysicalStore.Factory<N, ?> factory = preallocated.physical();
        Scalar.Factory<N> scalar = factory.scalar();

        int rank = decomposition.getRank();

        if (rank == 0) {

            // 0, or NaN if the singular values are NaN
            preallocated.fillAll(scalar.cast(0.0 * decomposition.getOperatorNorm()));

        } else {

            int[] columns = SingularValue.getColumns(decomposition, rank);
            MatrixStore<N> mtrxS = decomposition.getS();

            PhysicalStore<N> work = decomposition.getV().columns(columns).collect(factory);

            BinaryFunction<N> multiply = factory.function().multiply();

            for (int j = 0; j < rank; j++) {
                N factor = SingularValue.invert(mtrxS, columns[j], factory);
                work.modifyColumn(0, j, multiply.by(factor));
            }

            // Both factors are physical stores (or the transpose of one) – otherwise the multiplication can't use GEMM
            PhysicalStore<N> mtrxU = decomposition.getU().columns(columns).collect(factory);

            preallocated.fillByMultiplying(work, mtrxU.conjugate());
        }

        return preallocated;
    }

    static <N extends Comparable<N>> MatrixStore<N> reconstruct(final SingularValue<N> decomposition) {
        MatrixStore<N> mtrxQ1 = decomposition.getU();
        MatrixStore<N> mtrxD = decomposition.getS();
        MatrixStore<N> mtrxQ2 = decomposition.getV();
        return mtrxQ1.multiply(mtrxD).multiply(mtrxQ2.conjugate());
    }

    static <N extends Comparable<N>> MatrixStore<N> solve(final SingularValue<N> decomposition, final MatrixStore<N> rhs, final PhysicalStore<N> preallocated) {

        PhysicalStore.Factory<N, ?> factory = preallocated.physical();
        Scalar.Factory<N> scalar = factory.scalar();

        int rank = decomposition.getRank();

        if (rank == 0) {

            // 0, or NaN if the singular values are NaN
            preallocated.fillAll(scalar.cast(0.0 * decomposition.getOperatorNorm()));

        } else {

            int[] columns = SingularValue.getColumns(decomposition, rank);
            MatrixStore<N> mtrxS = decomposition.getS();

            // All factors are physical stores (or the transpose of one) – otherwise the multiplications can't use GEMM
            PhysicalStore<N> mtrxU = decomposition.getU().columns(columns).collect(factory);
            PhysicalStore<N> mtrxV = decomposition.getV().columns(columns).collect(factory);

            PhysicalStore<N> work = factory.make(rank, rhs.getColDim());
            work.fillByMultiplying(mtrxU.conjugate(), rhs);

            BinaryFunction<N> multiply = factory.function().multiply();

            for (int i = 0; i < rank; i++) {
                N factor = SingularValue.invert(mtrxS, columns[i], factory);
                work.modifyRow(i, 0, multiply.by(factor));
            }

            preallocated.fillByMultiplying(mtrxV, work);
        }

        return preallocated;
    }

    @Override
    default void ftran(final PhysicalStore<N> arg) {
        this.getSolution(arg.copy(), arg);
    }

    /**
     * The condition number.
     *
     * @return The largest singular value divided by the smallest singular value.
     */
    @Override
    double getCondition();

    /**
     * @return [[A]<sup>T</sup>[A]]<sup>-1</sup> Where [A] is the original matrix.
     */
    MatrixStore<N> getCovariance();

    /**
     * @return The diagonal matrix of singular values.
     * @deprecated Use {@link #getS()} instead
     */
    @Deprecated
    MatrixStore<N> getD();

    /**
     * Sometimes also called the Schatten 2-norm or Hilbert-Schmidt norm.
     *
     * @return The square root of the sum of squares of the singular values.
     */
    double getFrobeniusNorm();

    /**
     * Ky Fan k-norm.
     * <p>
     * The first Ky Fan k-norm is the operator norm (the largest singular value), and the last is called the
     * trace norm (the sum of all singular values).
     *
     * @param k The number of singular values to add up.
     * @return The sum of the k largest singular values.
     */
    double getKyFanNorm(int k);

    /**
     * @return 2-norm
     */
    double getOperatorNorm();

    /**
     * @return The diagonal matrix of singular values.
     */
    MatrixStore<N> getS();

    /**
     * The singular values are in descending order, regardless of {@link #getOrder()}. They are not
     * necessarily in the same order as the diagonal of [S] and the columns of [U] and [V].
     *
     * @return The singular values.
     */
    @Override
    Array1D<Double> getSingularValues();

    /**
     * The singular values in the order of {@link #getSingularValues()}.
     *
     * @param values An array that will receive the singular values
     */
    default void getSingularValues(final double[] values) {

        ProgrammingError.throwIfNull(values);

        Array1D<Double> singulars = this.getSingularValues();

        int length = values.length;
        for (int i = 0; i < length; i++) {
            values[i] = singulars.doubleValue(i);
        }
    }

    double getTraceNorm();

    /**
     * If [A] is m-by-n and its rank is r, then:
     * <ul>
     * <li>The r columns of [U] with nonzero singular values span the column space, range or image of [A].
     * <li>The other m-r columns of [U] span the left nullspace or cokernel of [A].
     * </ul>
     * Calculating the QR decomposition of [A] is a faster alternative.
     */
    MatrixStore<N> getU();

    /**
     * If [A] is m-by-n and its rank is r, then:
     * <ul>
     * <li>The r columns of [V] with nonzero singular values span the row space or coimage of [A].
     * <li>The other n-r columns of [V] span the nullspace or kernel of [A].
     * </ul>
     * Calculating the QR decomposition of [A]<sup>T</sup> is a faster alternative.
     */
    MatrixStore<N> getV();

    @Override
    default MatrixStore<N> reconstruct() {
        return SingularValue.reconstruct(this);
    }

    default MatrixStore<N> reconstruct(final int k) {

        int limit = Math.min(k, this.getRank());
        int[] columns = SingularValue.getColumns(this, limit);

        MatrixStore<N> mtrxQ1 = this.getU().columns(columns);
        MatrixStore<N> mtrxD = this.getS().rows(columns).columns(columns);
        MatrixStore<N> mtrxQ2 = this.getV().columns(columns);

        return mtrxQ1.multiply(mtrxD).multiply(mtrxQ2.conjugate());
    }

}
