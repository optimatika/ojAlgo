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
package org.ojalgo.matrix.operation;

import static org.ojalgo.function.constant.PrimitiveMath.HALF;
import static org.ojalgo.function.constant.PrimitiveMath.NEG;
import static org.ojalgo.function.constant.PrimitiveMath.ONE;
import static org.ojalgo.function.constant.PrimitiveMath.ZERO;

import java.util.Objects;

import org.ojalgo.array.PlainArray;
import org.ojalgo.array.operation.AXPY;
import org.ojalgo.array.operation.ArrayOperation;
import org.ojalgo.array.operation.NativeLibrary;
import org.ojalgo.concurrent.DivideAndConquer;
import org.ojalgo.concurrent.Parallelism;
import org.ojalgo.scalar.Scalar;

/**
 * LAPACK {@code ?getrf}: LU factorisation of a general m-by-n matrix A, using partial pivoting with row
 * interchanges:
 *
 * <pre>{@code
 * A = P * L * U
 * }</pre>
 *
 * P is a permutation matrix, L is lower triangular with unit diagonal elements (lower trapezoidal if m > n)
 * and U is upper triangular (upper trapezoidal if m < n). The factors overwrite A: L below the diagonal (its
 * unit diagonal is not stored) and U on and above it.
 * <p>
 * Recursive, as LAPACK's {@code ?getrf2}: the left half of the columns is factorised, its row interchanges
 * are applied to the right half, the top rows of that are solved for with {@link TRSM} and the rows below
 * updated with {@link GEMM}, and then those rows of the right half are factorised. The native implementation
 * is the same, with native {@code dtrsm} and {@code dgemm}.
 *
 * @see NativeLibrary
 */
public abstract class GETRF implements LAPACK {

    /**
     * The pure Java implementation. Everything it calls is pure Java as well – the {@code JVM}
     * implementations of other operations, never their dispatching {@code invoke} methods (that may call
     * native code).
     * <p>
     * The pivot of each column is the element of largest magnitude on or below the diagonal (the first one if
     * there are several). Everything that is done to the right half of the columns, before it is factorised,
     * is done by one task for each set of columns: over several threads when that is large, see
     * {@link GEMM#THRESHOLD}.
     * <p>
     * Without pivoting, and for other number types, it is not recursive but unblocked and right-looking: for
     * each column the elements below the diagonal are divided by the pivot, and the columns to the right are
     * updated with that column (a rank 1 update), split over several threads when that is large, see
     * {@link GETRF#THRESHOLD}.
     */
    static final class JVM {

        private static final DivideAndConquer.Divider DIVIDER = Parallelism.CORES.newDivider();

        /**
         * Divides the elements below the diagonal in column j by the diagonal element, and updates the
         * columns to the right with them – unless the diagonal element is exactly zero.
         *
         * @return false if the diagonal element is zero
         */
        private static boolean eliminate(final int m, final int n, final double[] a, final int offsetA, final int lda, final double[] multipliers,
                final int j) {

            int column = offsetA + j * lda;
            double diagonal = a[column + j];

            if (diagonal == ZERO) {
                return false;
            }

            for (int i = j + 1; i < m; i++) {
                multipliers[i] = a[column + i] /= diagonal;
            }

            JVM.update(m, n, a, offsetA, lda, multipliers, j);

            return true;
        }

        /**
         * As {@link #eliminate(int, int, double[], int, int, double[], int)}, for other number types: the
         * elements below the diagonal are divided from the right.
         */
        private static <N extends Scalar<N>> boolean eliminate(final int m, final int n, final N[] a, final int offsetA, final int lda, final N[] multipliers,
                final int j) {

            int column = offsetA + j * lda;
            N diagonal = a[column + j];

            if (diagonal.isZero()) {
                return false;
            }

            for (int i = j + 1; i < m; i++) {
                multipliers[i] = a[column + i] = a[column + i].divide(diagonal).get();
            }

            JVM.update(m, n, a, offsetA, lda, multipliers, j);

            return true;
        }

        /**
         * Interchanges rows i and j, across all n columns.
         */
        private static <N extends Scalar<N>> void interchange(final int n, final N[] a, final int offsetA, final int lda, final int i, final int j) {
            for (int k = 0; k < n; k++) {
                int base = offsetA + k * lda;
                N tmp = a[base + i];
                a[base + i] = a[base + j];
                a[base + j] = tmp;
            }
        }

        private static void interchange(final double[] a, final int i, final int j) {
            double tmp = a[i];
            a[i] = a[j];
            a[j] = tmp;
        }

        /**
         * Applies the row interchanges from (inclusive) to (exclusive), in that order, to the columns first
         * to limit (exclusive).
         */
        private static void interchangeColumns(final int first, final int limit, final double[] a, final int offsetA, final int lda, final int[] ipiv,
                final int offsetIpiv, final int from, final int to) {

            int k = first;

            for (; k + 3 < limit; k += 4) {

                int col0 = offsetA + k * lda;
                int col1 = col0 + lda;
                int col2 = col1 + lda;
                int col3 = col2 + lda;

                for (int i = from; i < to; i++) {
                    int p = ipiv[offsetIpiv + i] - 1;
                    if (p != i) {
                        JVM.interchange(a, col0 + i, col0 + p);
                        JVM.interchange(a, col1 + i, col1 + p);
                        JVM.interchange(a, col2 + i, col2 + p);
                        JVM.interchange(a, col3 + i, col3 + p);
                    }
                }
            }

            for (; k < limit; k++) {
                int column = offsetA + k * lda;
                for (int i = from; i < to; i++) {
                    int p = ipiv[offsetIpiv + i] - 1;
                    if (p != i) {
                        JVM.interchange(a, column + i, column + p);
                    }
                }
            }
        }

        /**
         * With the first k columns factorised: the columns first to limit (exclusive), to the right of them,
         * get the same row interchanges, their first k rows are solved for (rows of U), and the rows below
         * updated.
         */
        private static void rightColumns(final int m, final int k, final int first, final int limit, final double[] a, final int offsetA, final int lda,
                final int[] ipiv, final int offsetIpiv) {

            JVM.interchangeColumns(first, limit, a, offsetA, lda, ipiv, offsetIpiv, 0, k);

            TRSM.JVM.solveLowerColumns(true, k, first, limit, a, offsetA, lda, a, offsetA, lda);

            if (m > k) {
                GEMM.JVM.invokeColumns(false, false, m - k, first, limit, k, NEG, a, offsetA + k, lda, a, offsetA, lda, ONE, a, offsetA + k, lda);
            }
        }

        /**
         * Updates the columns to the right of column j, split over several threads when that is large, see
         * {@link GETRF#THRESHOLD}.
         */
        private static void update(final int m, final int n, final double[] a, final int offsetA, final int lda, final double[] multipliers, final int j) {
            int chunk = MatrixOperation.chunk(THRESHOLD, m - j - 1);

            if (n - j - 1 > chunk) {

                DIVIDER.threshold(chunk).divide(j + 1, n, (first, limit) -> JVM.updateColumns(m, a, offsetA, lda, multipliers, j, first, limit));

            } else {

                JVM.updateColumns(m, a, offsetA, lda, multipliers, j, j + 1, n);
            }
        }

        private static <N extends Scalar<N>> void update(final int m, final int n, final N[] a, final int offsetA, final int lda, final N[] multipliers,
                final int j) {
            int chunk = MatrixOperation.chunk(THRESHOLD, m - j - 1);

            if (n - j - 1 > chunk) {

                DIVIDER.threshold(chunk).divide(j + 1, n, (first, limit) -> JVM.updateColumns(m, a, offsetA, lda, multipliers, j, first, limit));

            } else {

                JVM.updateColumns(m, a, offsetA, lda, multipliers, j, j + 1, n);
            }
        }

        /**
         * Subtracts the multipliers (column j below the diagonal, divided by the pivot) times the row j
         * element from each of the columns first to limit (exclusive), below row j.
         */
        private static void updateColumns(final int m, final double[] a, final int offsetA, final int lda, final double[] multipliers, final int j,
                final int first, final int limit) {
            for (int k = first; k < limit; k++) {
                int column = offsetA + k * lda;
                AXPY.JVM.invoke(m - j - 1, -a[column + j], multipliers, j + 1, 1, a, column + j + 1, 1);
            }
        }

        /**
         * As {@link #updateColumns(int, double[], int, int, double[], int, int, int)}, for other number
         * types: A(i,k) -= m(i)*A(j,k).
         */
        private static <N extends Scalar<N>> void updateColumns(final int m, final N[] a, final int offsetA, final int lda, final N[] multipliers, final int j,
                final int first, final int limit) {
            for (int k = first; k < limit; k++) {
                int column = offsetA + k * lda;
                AXPY.invoke(a, column, a[column + j].negate().get(), multipliers, 0, j + 1, m);
            }
        }

        /**
         * Not recursive, and left-looking: each column gets the previous row interchanges and is updated with
         * the previous columns just before its pivot is chosen. For a few columns.
         */
        static int factoriseColumns(final int m, final int n, final double[] a, final int offsetA, final int lda, final int[] ipiv, final int offsetIpiv) {

            int info = 0;

            for (int j = 0; j < n; j++) {

                int column = offsetA + j * lda;
                int above = Math.min(j, m);

                for (int i = 0; i < above; i++) {
                    JVM.interchange(a, column + i, column + ipiv[offsetIpiv + i] - 1);
                }

                for (int k = 0; k < above; k++) {
                    int columnL = offsetA + k * lda;
                    double negative = -a[column + k];
                    for (int i = k + 1; i < above; i++) {
                        a[column + i] = GEMM.JVM.fma(negative, a[columnL + i], a[column + i]);
                    }
                }

                if (j < m) {

                    if (j > 0) {
                        GEMV.JVM.invoke(false, m - j, j, NEG, a, offsetA + j, lda, a, column, 1, ONE, a, column + j, 1);
                    }

                    int pivot = j;
                    double largest = ZERO;
                    for (int i = j; i < m; i++) {
                        double candidate = Math.abs(a[column + i]);
                        if (candidate > largest) {
                            largest = candidate;
                            pivot = i;
                        }
                    }

                    ipiv[offsetIpiv + j] = pivot + 1;

                    if (pivot != j) {
                        for (int k = 0; k <= j; k++) {
                            JVM.interchange(a, offsetA + j + k * lda, offsetA + pivot + k * lda);
                        }
                    }

                    double diagonal = a[column + j];

                    if (diagonal != ZERO) {
                        for (int i = j + 1; i < m; i++) {
                            a[column + i] /= diagonal;
                        }
                    } else if (info == 0) {
                        info = j + 1;
                    }
                }
            }

            return info;
        }

        /**
         * Applies the row interchanges from (inclusive) to (exclusive), in that order, to all n columns. Over
         * several threads when there are many, see {@link GETRF#INTERCHANGE_THRESHOLD}.
         */
        static void interchange(final int n, final double[] a, final int offsetA, final int lda, final int[] ipiv, final int offsetIpiv, final int from,
                final int to) {

            int chunk = Math.max(1, INTERCHANGE_THRESHOLD / (to - from));

            if (n > chunk) {
                DIVIDER.threshold(chunk).divide(0, n, (first, limit) -> JVM.interchangeColumns(first, limit, a, offsetA, lda, ipiv, offsetIpiv, from, to));
            } else {
                JVM.interchangeColumns(0, n, a, offsetA, lda, ipiv, offsetIpiv, from, to);
            }
        }

        /**
         * The pure Java implementation of {@link GETRF#invoke(int, int, double[], int, int, int[], int)},
         * without argument checks, for m, n > 0.
         */
        static int invoke(final int m, final int n, final double[] a, final int offsetA, final int lda, final int[] ipiv, final int offsetIpiv) {
            return GETRF.factorise(false, m, n, a, offsetA, lda, ipiv, offsetIpiv);
        }

        /**
         * The pure Java implementation of
         * {@link GETRF#invoke(int, int, Scalar[], int, int, int[], int, Scalar.Factory)}, without argument
         * checks, for m, n > 0. The pivot is the element of largest norm.
         */
        static <N extends Scalar<N>> int invoke(final int m, final int n, final N[] a, final int offsetA, final int lda, final int[] ipiv, final int offsetIpiv,
                final Scalar.Factory<N> scalar) {

            int info = 0;
            N[] multipliers = scalar.newArrayInstance(m);

            for (int j = 0, limit = Math.min(m, n); j < limit; j++) {

                int column = offsetA + j * lda;

                int pivot = j;
                double largest = ZERO;
                for (int i = j; i < m; i++) {
                    double candidate = a[column + i].norm();
                    if (candidate > largest) {
                        largest = candidate;
                        pivot = i;
                    }
                }

                ipiv[offsetIpiv + j] = pivot + 1;

                if (pivot != j) {
                    JVM.interchange(n, a, offsetA, lda, pivot, j);
                }

                if (!JVM.eliminate(m, n, a, offsetA, lda, multipliers, j) && info == 0) {
                    info = j + 1;
                }
            }

            return info;
        }

        /**
         * The pure Java implementation of {@link GETRF#invokeWithoutPivoting(int, int, double[], int, int)},
         * without argument checks, for m, n > 0.
         */
        static int invokeWithoutPivoting(final int m, final int n, final double[] a, final int offsetA, final int lda) {

            int info = 0;
            double[] multipliers = new double[m];

            for (int j = 0, limit = Math.min(m, n); j < limit; j++) {
                if (!JVM.eliminate(m, n, a, offsetA, lda, multipliers, j) && info == 0) {
                    info = j + 1;
                }
            }

            return info;
        }

        /**
         * The pure Java implementation of
         * {@link GETRF#invokeWithoutPivoting(int, int, Scalar[], int, int, Scalar.Factory)}, without argument
         * checks, for m, n > 0.
         */
        static <N extends Scalar<N>> int invokeWithoutPivoting(final int m, final int n, final N[] a, final int offsetA, final int lda,
                final Scalar.Factory<N> scalar) {

            int info = 0;
            N[] multipliers = scalar.newArrayInstance(m);

            for (int j = 0, limit = Math.min(m, n); j < limit; j++) {
                if (!JVM.eliminate(m, n, a, offsetA, lda, multipliers, j) && info == 0) {
                    info = j + 1;
                }
            }

            return info;
        }

        /**
         * With the first k columns factorised: everything that is done to the other n-k columns before they
         * are factorised, see {@link #rightColumns(int, int, int, int, double[], int, int, int[], int)}.
         */
        static void right(final int m, final int n, final int k, final double[] a, final int offsetA, final int lda, final int[] ipiv, final int offsetIpiv) {

            int chunk = MatrixOperation.chunk(GEMM.THRESHOLD, k, m - HALF * k);

            if (n - k > chunk) {
                DIVIDER.threshold(chunk).divide(k, n, (first, limit) -> JVM.rightColumns(m, k, first, limit, a, offsetA, lda, ipiv, offsetIpiv));
            } else {
                JVM.rightColumns(m, k, k, n, a, offsetA, lda, ipiv, offsetIpiv);
            }
        }

    }

    /**
     * The same recursion as the pure Java implementation, with {@link TRSM} and {@link GEMM} that call native
     * {@code dtrsm} and {@code dgemm}, except for the parts that are too small for that. The row interchanges
     * and the last columns of the recursion are pure Java.
     */
    static final class Native {

        /**
         * Requires m, n > 0. The factorisation is done in a copy of A if the leading dimension is one that
         * makes the elements of a row compete for the same cache lines, see
         * {@link CBLAS#leadingDimensionOfCopy(int)}.
         */
        static int invoke(final int m, final int n, final double[] a, final int offsetA, final int lda, final int[] ipiv, final int offsetIpiv) {

            Objects.checkFromIndexSize(offsetIpiv, Math.min(m, n), ipiv.length);
            Objects.checkFromIndexSize(offsetA, (n - 1L) * lda + m, a.length);

            int copyLDA = CBLAS.leadingDimensionOfCopy(m);

            if (CBLAS.leadingDimensionOfCopy(lda) == lda || (long) copyLDA * n > PlainArray.MAX_SIZE) {
                return GETRF.factorise(true, m, n, a, offsetA, lda, ipiv, offsetIpiv);
            }

            double[] copy = new double[copyLDA * n];
            for (int j = 0; j < n; j++) {
                System.arraycopy(a, offsetA + j * lda, copy, j * copyLDA, m);
            }

            int info = GETRF.factorise(true, m, n, copy, 0, copyLDA, ipiv, offsetIpiv);

            for (int j = 0; j < n; j++) {
                System.arraycopy(copy, j * copyLDA, a, offsetA + j * lda, m);
            }

            return info;
        }

        /**
         * As {@link JVM#right(int, int, int, double[], int, int, int[], int)}.
         */
        static void right(final int m, final int n, final int k, final double[] a, final int offsetA, final int lda, final int[] ipiv, final int offsetIpiv) {

            int offsetB = offsetA + k * lda;

            JVM.interchange(n - k, a, offsetB, lda, ipiv, offsetIpiv, 0, k);

            TRSM.invoke(true, false, false, true, k, n - k, ONE, a, offsetA, lda, a, offsetB, lda);

            if (m > k) {
                GEMM.invoke(false, false, m - k, n - k, k, NEG, a, offsetA + k, lda, a, offsetB, lda, ONE, a, offsetB + k, lda);
            }
        }

    }

    /**
     * The recursion ends with this many columns (or up to twice as many, if there are no more rows).
     */
    private static final int BLOCK_SIZE = 8;

    /**
     * Row interchanges are split over several threads, by columns, when they are more than this: the number
     * of interchanges times the number of columns.
     */
    private static final int INTERCHANGE_THRESHOLD = 16_384;

    /**
     * The native implementation is used, if there is one, when m*n*min(m,n) is larger than this. That is
     * about 3 times the number of multiply-adds for a square matrix.
     */
    private static final double NATIVE_THRESHOLD = 350_000;

    static final boolean NATIVE = GEMM.NATIVE && TRSM.NATIVE;

    /**
     * The implementations that are not recursive – without pivoting, and for other number types – split the
     * update of the columns to the right of the pivot over several threads when it is larger than this cubed
     * (in multiply-adds). Each part then gets more than half of that.
     */
    static int THRESHOLD = 56;

    /**
     * Recursive, see {@link GETRF}: with ipiv relative to this A, for m, n > 0.
     *
     * @param nativeCode Whether to use {@link Native} or {@link JVM} for the right half of the columns
     */
    private static int factorise(final boolean nativeCode, final int m, final int n, final double[] a, final int offsetA, final int lda, final int[] ipiv,
            final int offsetIpiv) {

        int minDim = Math.min(m, n);

        if (minDim <= BLOCK_SIZE && n <= 2 * BLOCK_SIZE) {
            return JVM.factoriseColumns(m, n, a, offsetA, lda, ipiv, offsetIpiv);
        }

        // A multiple of the block size, unless the left part is all there is to factorise
        int k = minDim <= BLOCK_SIZE ? minDim : Math.max(1, minDim / 2 / BLOCK_SIZE) * BLOCK_SIZE;

        int info = GETRF.factorise(nativeCode, m, k, a, offsetA, lda, ipiv, offsetIpiv);

        if (nativeCode) {
            Native.right(m, n, k, a, offsetA, lda, ipiv, offsetIpiv);
        } else {
            JVM.right(m, n, k, a, offsetA, lda, ipiv, offsetIpiv);
        }

        if (m > k) {

            int infoBelow = GETRF.factorise(nativeCode, m - k, n - k, a, offsetA + k + k * lda, lda, ipiv, offsetIpiv + k);
            if (info == 0 && infoBelow > 0) {
                info = infoBelow + k;
            }

            for (int i = k; i < minDim; i++) {
                ipiv[offsetIpiv + i] += k;
            }
            JVM.interchange(k, a, offsetA, lda, ipiv, offsetIpiv, k, minDim);
        }

        return info;
    }

    /**
     * LAPACK {@code dgetrf}: A = P*L*U, the factors overwrite A
     * <p>
     * A is column-major, stored in its array from an offset with a leading dimension. P is returned as a
     * sequence of row interchanges, with 1-based row numbers as in LAPACK: for i = 1, ..., min(m,n), row i
     * was interchanged with row ipiv(i), stored in {@code ipiv[offsetIpiv + i - 1]}. Applied in that order to
     * the rows of A, the interchanges give L*U.
     *
     * @param m The number of rows of A
     * @param n The number of columns of A
     * @return 0, or i > 0 if U(i,i) is exactly zero (1-based). The factorisation is then completed, but U is
     *         singular, and solving with it divides by zero.
     */
    public static int invoke(final int m, final int n, final double[] a, final int offsetA, final int lda, final int[] ipiv, final int offsetIpiv) {

        ArrayOperation.checkArgument("GETRF", "m", m >= 0);
        ArrayOperation.checkArgument("GETRF", "n", n >= 0);
        ArrayOperation.checkArgument("GETRF", "lda", lda >= Math.max(1, m));

        if (m == 0 || n == 0) {
            return 0;
        }

        if (GETRF.isNative(m, n)) {
            return Native.invoke(m, n, a, offsetA, lda, ipiv, offsetIpiv);
        } else {
            return JVM.invoke(m, n, a, offsetA, lda, ipiv, offsetIpiv);
        }
    }

    /**
     * As {@link #invoke(int, int, double[], int, int, int[], int)}, for other number types: the pivot is the
     * element of largest norm, and L is applied from the left – A = P*L*U holds also when multiplication is
     * not commutative. There is only a pure Java implementation.
     */
    public static <N extends Scalar<N>> int invoke(final int m, final int n, final N[] a, final int offsetA, final int lda, final int[] ipiv,
            final int offsetIpiv, final Scalar.Factory<N> scalar) {

        ArrayOperation.checkArgument("GETRF", "m", m >= 0);
        ArrayOperation.checkArgument("GETRF", "n", n >= 0);
        ArrayOperation.checkArgument("GETRF", "lda", lda >= Math.max(1, m));

        if (m == 0 || n == 0) {
            return 0;
        }

        return JVM.invoke(m, n, a, offsetA, lda, ipiv, offsetIpiv, scalar);
    }

    /**
     * As {@link #invoke(int, int, double[], int, int, int[], int)}, but without row interchanges: A = L*U.
     * Where U(i,i) is exactly zero, the elements below it are left as they are. There is only a pure Java
     * implementation.
     *
     * @return 0, or i > 0 if U(i,i) is exactly zero (1-based) – the first such i
     */
    public static int invokeWithoutPivoting(final int m, final int n, final double[] a, final int offsetA, final int lda) {

        ArrayOperation.checkArgument("GETRF", "m", m >= 0);
        ArrayOperation.checkArgument("GETRF", "n", n >= 0);
        ArrayOperation.checkArgument("GETRF", "lda", lda >= Math.max(1, m));

        if (m == 0 || n == 0) {
            return 0;
        }

        return JVM.invokeWithoutPivoting(m, n, a, offsetA, lda);
    }

    /**
     * As {@link #invokeWithoutPivoting(int, int, double[], int, int)}, for other number types.
     */
    public static <N extends Scalar<N>> int invokeWithoutPivoting(final int m, final int n, final N[] a, final int offsetA, final int lda,
            final Scalar.Factory<N> scalar) {

        ArrayOperation.checkArgument("GETRF", "m", m >= 0);
        ArrayOperation.checkArgument("GETRF", "n", n >= 0);
        ArrayOperation.checkArgument("GETRF", "lda", lda >= Math.max(1, m));

        if (m == 0 || n == 0) {
            return 0;
        }

        return JVM.invokeWithoutPivoting(m, n, a, offsetA, lda, scalar);
    }

    /**
     * Whether to use the native implementation: there is one, and m*n*min(m,n) is larger than
     * {@link #NATIVE_THRESHOLD}.
     */
    public static boolean isNative(final double m, final double n) {
        return NATIVE && m * n * Math.min(m, n) > NATIVE_THRESHOLD;
    }

}
