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

import static org.ojalgo.function.constant.PrimitiveMath.NEG;
import static org.ojalgo.function.constant.PrimitiveMath.ONE;
import static org.ojalgo.function.constant.PrimitiveMath.ZERO;

import java.util.Objects;

import org.ojalgo.array.PlainArray;
import org.ojalgo.array.operation.ArrayOperation;

/**
 * LAPACK {@code ?potri}: the inverse of a symmetric positive definite n-by-n matrix A, from its Cholesky
 * factorisation A = L*L<sup>T</sup> or A = U<sup>T</sup>*U computed by {@link POTRF}:
 *
 * <pre>{@code
 * A^-1 = L^-T * L^-1  or  A^-1 = U^-1 * U^-T
 * }</pre>
 *
 * Unlike LAPACK's, the inverse is stored in full: it overwrites the factor as well as the other triangle.
 * <p>
 * Recursive. With L and the inverse X split in two, and W = L21*L11<sup>-1</sup>:
 *
 * <pre>{@code
 * X22 = (L22 * L22^T)^-1
 * X21 = -X22 * W
 * X11 = (L11 * L11^T)^-1 - W^T * X21
 * }</pre>
 *
 * W is calculated in the place of L21, and its transpose stored in the upper triangle. U is first copied to
 * the lower triangle, as L = U<sup>T</sup>.
 */
public abstract class POTRI implements LAPACK {

    /**
     * The pure Java implementation. Everything it calls is pure Java as well – the {@code JVM}
     * implementations of other operations, never their dispatching {@code invoke} methods (that may call
     * native code).
     * <p>
     * The recursion ends with at most {@link POTRI#BLOCK_SIZE} rows and columns, that are inverted unblocked
     * as {@code ?trti2} followed by {@code ?lauu2}: the factor is inverted, a column at a time, and then
     * multiplied by its own transpose.
     */
    static final class JVM {

        /**
         * L := L<sup>-1</sup>, from the last column to the first: each column, below the diagonal, is
         * multiplied by the trailing triangle, already inverted, and by minus the inverted diagonal element.
         */
        private static void invertLower(final int n, final double[] a, final int offsetA, final int lda) {
            for (int j = n - 1; j >= 0; j--) {
                int column = offsetA + j * lda;
                double diagonal = ONE / a[column + j];
                a[column + j] = diagonal;
                for (int k = n - 1; k > j; k--) {
                    double element = a[column + k];
                    if (element != ZERO) {
                        int columnK = offsetA + k * lda;
                        for (int i = k + 1; i < n; i++) {
                            a[column + i] += element * a[columnK + i];
                        }
                        a[column + k] = element * a[columnK + k];
                    }
                }
                for (int i = j + 1; i < n; i++) {
                    a[column + i] *= -diagonal;
                }
            }
        }

        /**
         * The same as {@link #invertLower(int, double[], int, int)} followed by
         * {@link #multiplyLower(int, double[], int, int)}, for n = 4.
         */
        private static void invertLower4(final double[] a, final int offsetA, final int lda) {

            int column1 = offsetA + lda;
            int column2 = column1 + lda;
            int column3 = column2 + lda;

            double l10 = a[offsetA + 1], l20 = a[offsetA + 2], l30 = a[offsetA + 3];
            double l21 = a[column1 + 2], l31 = a[column1 + 3], l32 = a[column2 + 3];

            // The inverse of L
            double w00 = ONE / a[offsetA], w11 = ONE / a[column1 + 1], w22 = ONE / a[column2 + 2], w33 = ONE / a[column3 + 3];
            double w10 = -w11 * (l10 * w00);
            double w20 = -w22 * (l20 * w00 + l21 * w10);
            double w30 = -w33 * (l30 * w00 + l31 * w10 + l32 * w20);
            double w21 = -w22 * (l21 * w11);
            double w31 = -w33 * (l31 * w11 + l32 * w21);
            double w32 = -w33 * (l32 * w22);

            a[offsetA] = w00 * w00 + w10 * w10 + w20 * w20 + w30 * w30;
            a[offsetA + 1] = w11 * w10 + w21 * w20 + w31 * w30;
            a[offsetA + 2] = w22 * w20 + w32 * w30;
            a[offsetA + 3] = w33 * w30;
            a[column1 + 1] = w11 * w11 + w21 * w21 + w31 * w31;
            a[column1 + 2] = w22 * w21 + w32 * w31;
            a[column1 + 3] = w33 * w31;
            a[column2 + 2] = w22 * w22 + w32 * w32;
            a[column2 + 3] = w33 * w32;
            a[column3 + 3] = w33 * w33;
        }

        /**
         * L := L<sup>T</sup>*L, in the lower triangle: each element is the dot product of two columns, from
         * its row on. Column by column, and down each column, so that nothing is overwritten before it has
         * been used.
         */
        private static void multiplyLower(final int n, final double[] a, final int offsetA, final int lda) {
            for (int j = 0; j < n; j++) {
                int columnJ = offsetA + j * lda;
                for (int i = j; i < n; i++) {
                    int columnI = offsetA + i * lda;
                    double sum = ZERO;
                    for (int k = i; k < n; k++) {
                        sum += a[columnI + k] * a[columnJ + k];
                    }
                    a[columnJ + i] = sum;
                }
            }
        }

        /**
         * The pure Java implementation of {@link POTRI#invoke(boolean, int, double[], int, int)}, without
         * argument checks, for n > 0.
         */
        static int invoke(final boolean upper, final int n, final double[] a, final int offsetA, final int lda) {
            return POTRI.invert(false, upper, n, a, offsetA, lda);
        }

        /**
         * C := C - A*B, where the n-by-n result is symmetric: the lower triangle, 4 columns at a time, and
         * also the elements just above the diagonal that are in the same 4x4 block. Requires k > 0.
         */
        static void subtractLower(final int n, final int k, final double[] a, final int offsetA, final int lda, final double[] b, final int offsetB,
                final int ldb, final double[] c, final int offsetC, final int ldc) {
            for (int j = 0; j < n; j += 4) {
                GEMM.JVM.invokeNN(n - j, 0, Math.min(4, n - j), k, NEG, a, offsetA + j, lda, b, offsetB + j * ldb, ldb, ONE, c, offsetC + j + j * ldc, ldc);
            }
        }

        /**
         * The inverse of L*L<sup>T</sup>, for n up to {@link POTRI#BLOCK_SIZE}. Only the lower triangle is
         * referenced.
         */
        static void unblocked(final int n, final double[] a, final int offsetA, final int lda) {
            if (n == 4) {
                JVM.invertLower4(a, offsetA, lda);
            } else {
                JVM.invertLower(n, a, offsetA, lda);
                JVM.multiplyLower(n, a, offsetA, lda);
            }
        }

    }

    /**
     * The same recursion as the pure Java implementation, with {@link TRSM} and {@link GEMM} that call native
     * {@code dtrsm} and {@code dgemm}, down to {@link POTRI#NATIVE_BLOCK_SIZE} rows and columns.
     */
    static final class Native {

        /**
         * Requires n > 0. The inverse is calculated in a copy if the leading dimension is one that makes the
         * elements of a row compete for the same cache lines, see {@link CBLAS#leadingDimensionOfCopy(int)}.
         */
        static int invoke(final boolean upper, final int n, final double[] a, final int offsetA, final int lda) {

            Objects.checkFromIndexSize(offsetA, (n - 1L) * lda + n, a.length);

            int copyLDA = CBLAS.leadingDimensionOfCopy(n);

            if (n < COPY_THRESHOLD || CBLAS.leadingDimensionOfCopy(lda) == lda || (long) copyLDA * n > PlainArray.MAX_SIZE) {
                return POTRI.invert(true, upper, n, a, offsetA, lda);
            }

            double[] copy = new double[copyLDA * n];
            for (int j = 0; j < n; j++) {
                System.arraycopy(a, offsetA + j * lda, copy, j * copyLDA, n);
            }

            int info = POTRI.invert(true, upper, n, copy, 0, copyLDA);

            if (info == 0) {
                for (int j = 0; j < n; j++) {
                    System.arraycopy(copy, j * copyLDA, a, offsetA + j * lda, n);
                }
            }

            return info;
        }

    }

    /**
     * The recursion ends with at most this many rows and columns.
     */
    private static final int BLOCK_SIZE = 7;
    /**
     * The native implementation works in a copy only if n is at least this.
     */
    private static final int COPY_THRESHOLD = 256;
    /**
     * The native implementation is pure Java for at most this many rows and columns.
     */
    private static final int NATIVE_BLOCK_SIZE = 32;
    /**
     * The native implementation is used, if there is one, when n*n*n is larger than this. That is 3 times the
     * number of multiply-adds.
     */
    private static final double NATIVE_THRESHOLD = 125_000;
    /**
     * The tile size (rows and columns) used when copying to a transposed block.
     */
    private static final int TILE_SIZE = 32;

    static final boolean NATIVE = GEMM.NATIVE && TRSM.NATIVE;

    /**
     * Copies the transpose of an m-by-n block of A to another block of A, in square tiles of
     * {@link #TILE_SIZE} rows and columns.
     */
    private static void copyTransposed(final int m, final int n, final double[] a, final int offsetFrom, final int offsetTo, final int lda) {
        for (int jj = 0; jj < n; jj += TILE_SIZE) {
            int jLimit = Math.min(n, jj + TILE_SIZE);
            for (int ii = 0; ii < m; ii += TILE_SIZE) {
                int iLimit = Math.min(m, ii + TILE_SIZE);
                for (int i = ii; i < iLimit; i++) {
                    for (int j = jj; j < jLimit; j++) {
                        a[offsetTo + j + i * lda] = a[offsetFrom + i + j * lda];
                    }
                }
            }
        }
    }

    /**
     * Copies the strictly upper triangle of the n-by-n matrix A to its lower triangle, in square tiles of
     * {@link #TILE_SIZE} rows and columns.
     */
    private static void copyUpperToLower(final int n, final double[] a, final int offsetA, final int lda) {
        for (int jj = 0; jj < n; jj += TILE_SIZE) {
            int jLimit = Math.min(n, jj + TILE_SIZE);
            for (int ii = 0; ii <= jj; ii += TILE_SIZE) {
                int iLimit = Math.min(n, ii + TILE_SIZE);
                for (int j = jj; j < jLimit; j++) {
                    for (int i = ii, limit = Math.min(iLimit, j); i < limit; i++) {
                        a[offsetA + j + i * lda] = a[offsetA + i + j * lda];
                    }
                }
            }
        }
    }

    /**
     * Recursive, see {@link POTRI}: the lower triangle of the inverse of L*L<sup>T</sup>. The upper triangle
     * is used for intermediate results.
     *
     * @param nativeCode Whether to use native {@code dtrsm} and {@code dgemm}
     */
    private static void invert(final boolean nativeCode, final int n, final double[] a, final int offsetA, final int lda) {

        if (n <= BLOCK_SIZE) {
            JVM.unblocked(n, a, offsetA, lda);
            return;
        }

        boolean nativeParts = nativeCode && n > NATIVE_BLOCK_SIZE;

        int k = n / 8 * 4;
        int remaining = n - k;

        int offset21 = offsetA + k;
        int offset12 = offsetA + k * lda;
        int offset22 = offset12 + k;

        if (nativeParts) {
            TRSM.invoke(false, false, false, false, remaining, k, ONE, a, offsetA, lda, a, offset21, lda);
        } else {
            TRSM.JVM.invoke(false, false, false, false, remaining, k, ONE, a, offsetA, lda, a, offset21, lda);
        }
        POTRI.copyTransposed(remaining, k, a, offset21, offset12, lda);

        POTRI.invert(nativeCode, remaining, a, offset22, lda);
        POTRI.copyLowerToUpper(remaining, a, offset22, lda);

        if (nativeParts) {
            GEMM.invoke(false, true, remaining, k, remaining, NEG, a, offset22, lda, a, offset12, lda, ZERO, a, offset21, lda);
        } else {
            GEMM.JVM.invoke(false, true, remaining, k, remaining, NEG, a, offset22, lda, a, offset12, lda, ZERO, a, offset21, lda);
        }

        POTRI.invert(nativeCode, k, a, offsetA, lda);

        if (nativeParts) {
            GEMM.invoke(false, false, k, k, remaining, NEG, a, offset12, lda, a, offset21, lda, ONE, a, offsetA, lda);
        } else {
            JVM.subtractLower(k, remaining, a, offset12, lda, a, offset21, lda, a, offsetA, lda);
        }
    }

    /**
     * @return 0, or k > 0 if the k-th diagonal element of the factor is zero. A is then not changed.
     */
    private static int invert(final boolean nativeCode, final boolean upper, final int n, final double[] a, final int offsetA, final int lda) {

        for (int j = 0; j < n; j++) {
            if (a[offsetA + j + j * lda] == ZERO) {
                return j + 1;
            }
        }

        if (upper) {
            POTRI.copyUpperToLower(n, a, offsetA, lda);
        }

        POTRI.invert(nativeCode, n, a, offsetA, lda);
        POTRI.copyLowerToUpper(n, a, offsetA, lda);

        return 0;
    }

    /**
     * {@code dpotri}: A<sup>-1</sup> overwrites A
     * <p>
     * A is column-major, stored in its array from an offset with a leading dimension, and holds the factor, L
     * or U, as returned by {@link POTRF}. The other triangle need not be set on entry. The inverse is stored
     * in full, and is exactly symmetric.
     *
     * @param upper A = U<sup>T</sup>*U, and the factor is in the upper triangle, if true; otherwise A =
     *              L*L<sup>T</sup> and the lower triangle
     * @param n     The order of A
     * @return 0, or k > 0 if the k-th diagonal element of the factor is zero, and A is singular. A is then
     *         not changed.
     */
    public static int invoke(final boolean upper, final int n, final double[] a, final int offsetA, final int lda) {

        ArrayOperation.checkArgument("POTRI", "n", n >= 0);
        ArrayOperation.checkArgument("POTRI", "lda", lda >= Math.max(1, n));

        if (n == 0) {
            return 0;
        }

        if (POTRI.isNative(n)) {
            return Native.invoke(upper, n, a, offsetA, lda);
        } else {
            return JVM.invoke(upper, n, a, offsetA, lda);
        }
    }

    /**
     * Copies the strictly lower triangle of the n-by-n matrix A to its upper triangle, in square tiles of
     * {@link #TILE_SIZE} rows and columns.
     */
    static void copyLowerToUpper(final int n, final double[] a, final int offsetA, final int lda) {
        for (int jj = 0; jj < n; jj += TILE_SIZE) {
            int jLimit = Math.min(n, jj + TILE_SIZE);
            for (int ii = 0; ii <= jj; ii += TILE_SIZE) {
                int iLimit = Math.min(n, ii + TILE_SIZE);
                for (int j = jj; j < jLimit; j++) {
                    for (int i = ii, limit = Math.min(iLimit, j); i < limit; i++) {
                        a[offsetA + i + j * lda] = a[offsetA + j + i * lda];
                    }
                }
            }
        }
    }

    /**
     * Whether to use the native implementation: there is one, and n*n*n is larger than
     * {@link #NATIVE_THRESHOLD}.
     */
    static boolean isNative(final double n) {
        return NATIVE && n * n * n > NATIVE_THRESHOLD;
    }

}
