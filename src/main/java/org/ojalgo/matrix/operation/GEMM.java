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

import static java.lang.foreign.ValueLayout.*;
import static org.ojalgo.function.constant.PrimitiveMath.HALF;
import static org.ojalgo.function.constant.PrimitiveMath.ONE;
import static org.ojalgo.function.constant.PrimitiveMath.ZERO;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.management.ManagementFactory;

import org.ojalgo.ProgrammingError;
import org.ojalgo.array.operation.ArrayOperation;
import org.ojalgo.array.operation.DOT;
import org.ojalgo.array.operation.NativeLibrary;
import org.ojalgo.array.operation.SCAL;
import org.ojalgo.concurrent.DivideAndConquer;
import org.ojalgo.concurrent.Parallelism;
import org.ojalgo.machine.Hardware;

import com.sun.management.HotSpotDiagnosticMXBean;

/**
 * BLAS level 3 {@code ?gemm}: C := alpha*op(A)*op(B) + beta*C, where op(X) is X or X<sup>T</sup>, op(A) is
 * m-by-k, op(B) is k-by-n and C is m-by-n.
 *
 * @see NativeLibrary
 */
public abstract class GEMM implements BLAS3 {

    /**
     * The pure Java implementation. Everything it calls is pure Java as well – the {@code JVM}
     * implementations of other operations, never their dispatching {@code invoke} methods (that may call
     * native code).
     */
    static final class JVM {

        private static final DivideAndConquer.Divider DIVIDER = Parallelism.CORES.newDivider();
        /**
         * Whether {@link Math#fma(double, double, double)} is a hardware instruction. Without it, it is
         * computed in software and is very slow.
         */
        private static final boolean FMA = JVM.isFmaAvailable();

        /**
         * C(i,j) := alpha*product + beta*C(i,j), where beta 0 means C(i,j) is not read.
         */
        private static void assign(final double[] c, final int index, final double alpha, final double product, final double beta) {
            c[index] = beta == ZERO ? alpha * product : alpha * product + beta * c[index];
        }

        /**
         * The column that has the fraction {@code index / n} of the area of an n-by-n upper triangle to its
         * left: n when index is n, otherwise rounded to a multiple of 4.
         */
        static int column(final int index, final int n) {
            return index == n ? n : Math.min(n, 4 * (int) Math.round(Math.sqrt((double) index * n) / 4.0));
        }

        /**
         * C := alpha*op(A)*op(B) + beta*C with cache blocking: op(A) is split into blocks of
         * {@link GEMM#BLOCK_SIZE} rows and columns, and all columns of C are swept through each block before
         * the next, so the block is reused from cache instead of being read from memory again for each group
         * of columns. The columns are split over threads within each block. With {@code upper} true, only the
         * blocks of C that are on or above the diagonal are updated. Requires alpha != 0 and k > 0.
         */
        private static void invokeBlocked(final boolean upper, final boolean transposeA, final boolean transposeB, final int m, final int n, final int k,
                final double alpha, final double[] a, final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb, final double beta,
                final double[] c, final int offsetC, final int ldc) {

            int strideL = transposeB ? ldb : 1;
            int blockSize = BLOCK_SIZE;

            for (int l0 = 0; l0 < k; l0 += blockSize) {

                int blockK = Math.min(blockSize, k - l0);
                double blockBeta = l0 == 0 ? beta : ONE;
                int blockOffsetB = offsetB + l0 * strideL;

                for (int i0 = 0; i0 < m; i0 += blockSize) {

                    int blockM = Math.min(blockSize, m - i0);
                    int blockOffsetA = transposeA ? offsetA + l0 + i0 * lda : offsetA + i0 + l0 * lda;
                    int blockOffsetC = offsetC + i0;
                    int firstColumn = upper ? i0 : 0;

                    int chunk = MatrixOperation.chunk(THRESHOLD, blockM, blockK);

                    if (n - firstColumn > chunk) {
                        DIVIDER.threshold(chunk).divide(firstColumn, n, (first, limit) -> JVM.invokeColumns(transposeA, transposeB, blockM, first, limit,
                                blockK, alpha, a, blockOffsetA, lda, b, blockOffsetB, ldb, blockBeta, c, blockOffsetC, ldc));
                    } else {
                        JVM.invokeColumns(transposeA, transposeB, blockM, firstColumn, n, blockK, alpha, a, blockOffsetA, lda, b, blockOffsetB, ldb, blockBeta,
                                c, blockOffsetC, ldc);
                    }
                }
            }
        }

        /**
         * C := alpha*A*op(B) + beta*C for the columns {@code firstColumn} to {@code columnLimit - 1} of C,
         * where element (l, j) of op(B) is {@code b[offsetB + l * strideL + j * strideJ]}: (1, ldb) for B and
         * (ldb, 1) for B<sup>T</sup>. Requires alpha != 0 and k > 0.
         * <p>
         * Builds the columns of C by AXPY, 4 columns of C from 4 columns of A in each pass over the rows.
         */
        private static void invokeN(final int m, final int firstColumn, final int columnLimit, final int k, final double alpha, final double[] a,
                final int offsetA, final int lda, final double[] b, final int offsetB, final int strideL, final int strideJ, final double beta,
                final double[] c, final int offsetC, final int ldc) {

            int k4 = k - k % 4;
            int strideL2 = strideL + strideL;
            int strideL3 = strideL2 + strideL;

            int j = firstColumn;
            for (; j + 3 < columnLimit; j += 4) {

                int colB0 = offsetB + j * strideJ;
                int colB1 = colB0 + strideJ;
                int colB2 = colB1 + strideJ;
                int colB3 = colB2 + strideJ;

                int colC0 = offsetC + j * ldc;
                int colC1 = colC0 + ldc;
                int colC2 = colC1 + ldc;
                int colC3 = colC2 + ldc;

                SCAL.scale(c, colC0, colC0 + m, beta);
                SCAL.scale(c, colC1, colC1 + m, beta);
                SCAL.scale(c, colC2, colC2 + m, beta);
                SCAL.scale(c, colC3, colC3 + m, beta);

                int l = 0;
                for (; l < k4; l += 4) {

                    int rowB = l * strideL;
                    double b00 = alpha * b[colB0 + rowB], b10 = alpha * b[colB0 + rowB + strideL];
                    double b20 = alpha * b[colB0 + rowB + strideL2], b30 = alpha * b[colB0 + rowB + strideL3];
                    double b01 = alpha * b[colB1 + rowB], b11 = alpha * b[colB1 + rowB + strideL];
                    double b21 = alpha * b[colB1 + rowB + strideL2], b31 = alpha * b[colB1 + rowB + strideL3];
                    double b02 = alpha * b[colB2 + rowB], b12 = alpha * b[colB2 + rowB + strideL];
                    double b22 = alpha * b[colB2 + rowB + strideL2], b32 = alpha * b[colB2 + rowB + strideL3];
                    double b03 = alpha * b[colB3 + rowB], b13 = alpha * b[colB3 + rowB + strideL];
                    double b23 = alpha * b[colB3 + rowB + strideL2], b33 = alpha * b[colB3 + rowB + strideL3];

                    int colA0 = offsetA + l * lda;
                    int colA1 = colA0 + lda;
                    int colA2 = colA1 + lda;
                    int colA3 = colA2 + lda;

                    for (int i = 0; i < m; i++) {
                        double a0 = a[colA0 + i];
                        double a1 = a[colA1 + i];
                        double a2 = a[colA2 + i];
                        double a3 = a[colA3 + i];
                        c[colC0 + i] = JVM.fma(b30, a3, JVM.fma(b20, a2, JVM.fma(b10, a1, JVM.fma(b00, a0, c[colC0 + i]))));
                        c[colC1 + i] = JVM.fma(b31, a3, JVM.fma(b21, a2, JVM.fma(b11, a1, JVM.fma(b01, a0, c[colC1 + i]))));
                        c[colC2 + i] = JVM.fma(b32, a3, JVM.fma(b22, a2, JVM.fma(b12, a1, JVM.fma(b02, a0, c[colC2 + i]))));
                        c[colC3 + i] = JVM.fma(b33, a3, JVM.fma(b23, a2, JVM.fma(b13, a1, JVM.fma(b03, a0, c[colC3 + i]))));
                    }
                }

                // The 1 to 3 columns of A that remain, in a single pass over the rows
                int rowB = k4 * strideL;
                int colA0 = offsetA + k4 * lda;
                int colA1 = colA0 + lda;
                int colA2 = colA1 + lda;

                switch (k - k4) {
                    case 3  -> {
                        double b00 = alpha * b[colB0 + rowB], b10 = alpha * b[colB0 + rowB + strideL], b20 = alpha * b[colB0 + rowB + strideL2];
                        double b01 = alpha * b[colB1 + rowB], b11 = alpha * b[colB1 + rowB + strideL], b21 = alpha * b[colB1 + rowB + strideL2];
                        double b02 = alpha * b[colB2 + rowB], b12 = alpha * b[colB2 + rowB + strideL], b22 = alpha * b[colB2 + rowB + strideL2];
                        double b03 = alpha * b[colB3 + rowB], b13 = alpha * b[colB3 + rowB + strideL], b23 = alpha * b[colB3 + rowB + strideL2];
                        for (int i = 0; i < m; i++) {
                            double a0 = a[colA0 + i];
                            double a1 = a[colA1 + i];
                            double a2 = a[colA2 + i];
                            c[colC0 + i] = JVM.fma(b20, a2, JVM.fma(b10, a1, JVM.fma(b00, a0, c[colC0 + i])));
                            c[colC1 + i] = JVM.fma(b21, a2, JVM.fma(b11, a1, JVM.fma(b01, a0, c[colC1 + i])));
                            c[colC2 + i] = JVM.fma(b22, a2, JVM.fma(b12, a1, JVM.fma(b02, a0, c[colC2 + i])));
                            c[colC3 + i] = JVM.fma(b23, a2, JVM.fma(b13, a1, JVM.fma(b03, a0, c[colC3 + i])));
                        }
                    }
                    case 2  -> {
                        double b00 = alpha * b[colB0 + rowB], b10 = alpha * b[colB0 + rowB + strideL];
                        double b01 = alpha * b[colB1 + rowB], b11 = alpha * b[colB1 + rowB + strideL];
                        double b02 = alpha * b[colB2 + rowB], b12 = alpha * b[colB2 + rowB + strideL];
                        double b03 = alpha * b[colB3 + rowB], b13 = alpha * b[colB3 + rowB + strideL];
                        for (int i = 0; i < m; i++) {
                            double a0 = a[colA0 + i];
                            double a1 = a[colA1 + i];
                            c[colC0 + i] = JVM.fma(b10, a1, JVM.fma(b00, a0, c[colC0 + i]));
                            c[colC1 + i] = JVM.fma(b11, a1, JVM.fma(b01, a0, c[colC1 + i]));
                            c[colC2 + i] = JVM.fma(b12, a1, JVM.fma(b02, a0, c[colC2 + i]));
                            c[colC3 + i] = JVM.fma(b13, a1, JVM.fma(b03, a0, c[colC3 + i]));
                        }
                    }
                    case 1  -> {
                        double b0 = alpha * b[colB0 + rowB];
                        double b1 = alpha * b[colB1 + rowB];
                        double b2 = alpha * b[colB2 + rowB];
                        double b3 = alpha * b[colB3 + rowB];
                        for (int i = 0; i < m; i++) {
                            double a0 = a[colA0 + i];
                            c[colC0 + i] = JVM.fma(b0, a0, c[colC0 + i]);
                            c[colC1 + i] = JVM.fma(b1, a0, c[colC1 + i]);
                            c[colC2 + i] = JVM.fma(b2, a0, c[colC2 + i]);
                            c[colC3 + i] = JVM.fma(b3, a0, c[colC3 + i]);
                        }
                    }
                    default -> {
                        // k is a multiple of 4
                    }
                }
            }

            for (; j < columnLimit; j++) {

                int colB = offsetB + j * strideJ;
                int colC = offsetC + j * ldc;

                SCAL.scale(c, colC, colC + m, beta);

                int l = 0;
                for (; l < k4; l += 4) {

                    int rowB = l * strideL;
                    double b0 = alpha * b[colB + rowB];
                    double b1 = alpha * b[colB + rowB + strideL];
                    double b2 = alpha * b[colB + rowB + strideL2];
                    double b3 = alpha * b[colB + rowB + strideL3];

                    int colA0 = offsetA + l * lda;
                    int colA1 = colA0 + lda;
                    int colA2 = colA1 + lda;
                    int colA3 = colA2 + lda;

                    for (int i = 0; i < m; i++) {
                        c[colC + i] = JVM.fma(b3, a[colA3 + i], JVM.fma(b2, a[colA2 + i], JVM.fma(b1, a[colA1 + i], JVM.fma(b0, a[colA0 + i], c[colC + i]))));
                    }
                }

                int rowB = k4 * strideL;
                int colA0 = offsetA + k4 * lda;
                int colA1 = colA0 + lda;
                int colA2 = colA1 + lda;

                switch (k - k4) {
                    case 3  -> {
                        double b0 = alpha * b[colB + rowB];
                        double b1 = alpha * b[colB + rowB + strideL];
                        double b2 = alpha * b[colB + rowB + strideL2];
                        for (int i = 0; i < m; i++) {
                            c[colC + i] = JVM.fma(b2, a[colA2 + i], JVM.fma(b1, a[colA1 + i], JVM.fma(b0, a[colA0 + i], c[colC + i])));
                        }
                    }
                    case 2  -> {
                        double b0 = alpha * b[colB + rowB];
                        double b1 = alpha * b[colB + rowB + strideL];
                        for (int i = 0; i < m; i++) {
                            c[colC + i] = JVM.fma(b1, a[colA1 + i], JVM.fma(b0, a[colA0 + i], c[colC + i]));
                        }
                    }
                    case 1  -> {
                        double b0 = alpha * b[colB + rowB];
                        for (int i = 0; i < m; i++) {
                            c[colC + i] = JVM.fma(b0, a[colA0 + i], c[colC + i]);
                        }
                    }
                    default -> {
                        // k is a multiple of 4
                    }
                }
            }
        }

        /**
         * Asks HotSpot whether it uses FMA instructions. If it can't be asked, FMA is assumed on ARM64 and
         * x86-64.
         */
        private static boolean isFmaAvailable() {
            try {
                HotSpotDiagnosticMXBean diagnostics = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
                if (diagnostics != null) {
                    return Boolean.parseBoolean(diagnostics.getVMOption("UseFMA").getValue());
                }
            } catch (RuntimeException | LinkageError ignore) {
                // Not HotSpot, or no such option
            }
            Hardware.Architecture architecture = Hardware.getArchitecture();
            return architecture == Hardware.Architecture.AARCH64 || architecture == Hardware.Architecture.X86_64;
        }

        /**
         * x*y + z: {@link Math#fma(double, double, double)} when that is a hardware instruction, otherwise a
         * multiplication and an addition. {@link #FMA} is constant, so the choice is made once by the
         * compiler.
         */
        static double fma(final double x, final double y, final double z) {
            return FMA ? Math.fma(x, y, z) : z + x * y;
        }

        /**
         * The pure Java implementation of {@link GEMM#invoke}, without argument checks. Multi-threaded,
         * splitting the columns of C, when m*n*k is larger than {@link GEMM#THRESHOLD} cubed. Cache blocked
         * when A is large, see {@link GEMM#BLOCK_THRESHOLD}. When C is a vector (m or n is 1) this is
         * {@link GEMV}, and when k is 1 it is {@link GER}. Only one triangle of A<sup>T</sup>*A and
         * A*A<sup>T</sup> is computed.
         */
        static void invoke(final boolean transposeA, final boolean transposeB, final int m, final int n, final int k, final double alpha, final double[] a,
                final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb, final double beta, final double[] c, final int offsetC,
                final int ldc) {

            if (alpha != ZERO && k > 0 && (m == 1 || n == 1 || k == 1)) {
                JVM.invokeDegenerate(transposeA, transposeB, m, n, k, alpha, a, offsetA, lda, b, offsetB, ldb, beta, c, offsetC, ldc);
            } else if (alpha != ZERO && k > 0 && GEMM.isRankK(transposeA, transposeB, m, n, a, offsetA, lda, b, offsetB, ldb, beta)) {
                JVM.invokeRankK(transposeA, n, k, alpha, a, offsetA, lda, c, offsetC, ldc);
            } else if (alpha != ZERO && m > BLOCK_THRESHOLD && k > BLOCK_THRESHOLD) {
                JVM.invokeBlocked(false, transposeA, transposeB, m, n, k, alpha, a, offsetA, lda, b, offsetB, ldb, beta, c, offsetC, ldc);
            } else {
                int threshold = MatrixOperation.chunk(THRESHOLD, m, k);
                if (n > threshold) {
                    DIVIDER.threshold(threshold).divide(0, n, (first, limit) -> JVM.invokeColumns(transposeA, transposeB, m, first, limit, k, alpha, a, offsetA,
                            lda, b, offsetB, ldb, beta, c, offsetC, ldc));
                } else {
                    JVM.invokeColumns(transposeA, transposeB, m, 0, n, k, alpha, a, offsetA, lda, b, offsetB, ldb, beta, c, offsetC, ldc);
                }
            }
        }

        /**
         * The columns {@code firstColumn} to {@code columnLimit - 1} of C, picking the kernel for the
         * transpose combination.
         */
        static void invokeColumns(final boolean transposeA, final boolean transposeB, final int m, final int firstColumn, final int columnLimit, final int k,
                final double alpha, final double[] a, final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb, final double beta,
                final double[] c, final int offsetC, final int ldc) {

            if (alpha == ZERO || k == 0) {
                for (int j = firstColumn; j < columnLimit; j++) {
                    int colC = offsetC + j * ldc;
                    SCAL.scale(c, colC, colC + m, beta);
                }
            } else if (!transposeA) {
                if (!transposeB) {
                    JVM.invokeNN(m, firstColumn, columnLimit, k, alpha, a, offsetA, lda, b, offsetB, ldb, beta, c, offsetC, ldc);
                } else {
                    JVM.invokeNT(m, firstColumn, columnLimit, k, alpha, a, offsetA, lda, b, offsetB, ldb, beta, c, offsetC, ldc);
                }
            } else {
                if (!transposeB) {
                    JVM.invokeTN(m, firstColumn, columnLimit, k, alpha, a, offsetA, lda, b, offsetB, ldb, beta, c, offsetC, ldc);
                } else {
                    JVM.invokeTT(m, firstColumn, columnLimit, k, alpha, a, offsetA, lda, b, offsetB, ldb, beta, c, offsetC, ldc);
                }
            }
        }

        /**
         * The shapes that are level 2 operations, for alpha != 0 and k > 0. When n is 1, C is y =
         * alpha*op(A)*x + beta*y with x the column of op(B). When m is 1, C<sup>T</sup> is y =
         * alpha*op(B)<sup>T</sup>*x + beta*y with x the row of op(A). When k is 1, C is scaled by beta and
         * then gets the rank-1 update alpha*x*y<sup>T</sup> with x the column of op(A) and y the row of
         * op(B).
         */
        static void invokeDegenerate(final boolean transposeA, final boolean transposeB, final int m, final int n, final int k, final double alpha,
                final double[] a, final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb, final double beta, final double[] c,
                final int offsetC, final int ldc) {

            if (n == 1) {

                int incX = transposeB ? ldb : 1;

                if (transposeA) {
                    GEMV.JVM.invoke(true, k, m, alpha, a, offsetA, lda, b, offsetB, incX, beta, c, offsetC, 1);
                } else {
                    GEMV.JVM.invoke(false, m, k, alpha, a, offsetA, lda, b, offsetB, incX, beta, c, offsetC, 1);
                }

            } else if (m == 1) {

                int incX = transposeA ? 1 : lda;

                if (transposeB) {
                    GEMV.JVM.invoke(false, n, k, alpha, b, offsetB, ldb, a, offsetA, incX, beta, c, offsetC, ldc);
                } else {
                    GEMV.JVM.invoke(true, k, n, alpha, b, offsetB, ldb, a, offsetA, incX, beta, c, offsetC, ldc);
                }

            } else {

                for (int j = 0; j < n; j++) {
                    int colC = offsetC + j * ldc;
                    SCAL.scale(c, colC, colC + m, beta);
                }

                GER.JVM.invoke(m, n, alpha, a, offsetA, transposeA ? lda : 1, b, offsetB, transposeB ? 1 : ldb, c, offsetC, ldc);
            }
        }

        /**
         * C := alpha*A*B + beta*C for the columns {@code firstColumn} to {@code columnLimit - 1} of C.
         * Requires alpha != 0 and k > 0.
         */
        static void invokeNN(final int m, final int firstColumn, final int columnLimit, final int k, final double alpha, final double[] a, final int offsetA,
                final int lda, final double[] b, final int offsetB, final int ldb, final double beta, final double[] c, final int offsetC, final int ldc) {
            JVM.invokeN(m, firstColumn, columnLimit, k, alpha, a, offsetA, lda, b, offsetB, 1, ldb, beta, c, offsetC, ldc);
        }

        /**
         * C := alpha*A*B<sup>T</sup> + beta*C for the columns {@code firstColumn} to {@code columnLimit - 1}
         * of C. Requires alpha != 0 and k > 0.
         */
        static void invokeNT(final int m, final int firstColumn, final int columnLimit, final int k, final double alpha, final double[] a, final int offsetA,
                final int lda, final double[] b, final int offsetB, final int ldb, final double beta, final double[] c, final int offsetC, final int ldc) {
            JVM.invokeN(m, firstColumn, columnLimit, k, alpha, a, offsetA, lda, b, offsetB, ldb, 1, beta, c, offsetC, ldc);
        }

        /**
         * C := alpha*A<sup>T</sup>*A (transpose) or C := alpha*A*A<sup>T</sup> (no transpose), where C is
         * n-by-n. Computes the upper triangle, and fills the lower from it. The columns of C are split over
         * threads in parts of equal area, see {@link #column(int, int)}. Requires alpha != 0 and k > 0.
         */
        static void invokeRankK(final boolean transpose, final int n, final int k, final double alpha, final double[] a, final int offsetA, final int lda,
                final double[] c, final int offsetC, final int ldc) {

            if (n > BLOCK_THRESHOLD && k > BLOCK_THRESHOLD) {
                JVM.invokeBlocked(true, transpose, !transpose, n, n, k, alpha, a, offsetA, lda, a, offsetA, lda, ZERO, c, offsetC, ldc);
            } else {
                int chunk = MatrixOperation.chunk(THRESHOLD, HALF * n, k);
                if (n > chunk) {
                    DIVIDER.threshold(chunk).divide(0, n, (first, limit) -> JVM.invokeRankKColumns(transpose, JVM.column(first, n), JVM.column(limit, n), k,
                            alpha, a, offsetA, lda, c, offsetC, ldc));
                } else {
                    JVM.invokeRankKColumns(transpose, 0, n, k, alpha, a, offsetA, lda, c, offsetC, ldc);
                }
            }

            GEMM.fillLowerFromUpper(n, c, offsetC, ldc);
        }

        /**
         * The upper triangle of the columns {@code firstColumn} (a multiple of 4) to {@code columnLimit - 1}
         * of C, and also the elements just below the diagonal that are in the same 4x4 block. Requires alpha
         * != 0 and k > 0. With A<sup>T</sup>*A, 1 to 3 leftover columns use {@link GEMV}.
         */
        static void invokeRankKColumns(final boolean transpose, final int firstColumn, final int columnLimit, final int k, final double alpha, final double[] a,
                final int offsetA, final int lda, final double[] c, final int offsetC, final int ldc) {

            int j = firstColumn;
            for (; j + 3 < columnLimit; j += 4) {
                JVM.invokeColumns(transpose, !transpose, j + 4, j, j + 4, k, alpha, a, offsetA, lda, a, offsetA, lda, ZERO, c, offsetC, ldc);
            }

            if (transpose) {
                for (; j < columnLimit; j++) {
                    GEMV.JVM.invokeT(k, columnLimit, alpha, a, offsetA, lda, a, offsetA + j * lda, 1, ZERO, c, offsetC + j * ldc, 1);
                }
            } else if (j < columnLimit) {
                JVM.invokeColumns(false, true, columnLimit, j, columnLimit, k, alpha, a, offsetA, lda, a, offsetA, lda, ZERO, c, offsetC, ldc);
            }
        }

        /**
         * C := alpha*A<sup>T</sup>*B + beta*C for the columns {@code firstColumn} to {@code columnLimit - 1}
         * of C. Requires alpha != 0 and k > 0. Each 4x4 block of C is accumulated in registers, reading 4
         * columns of A and 4 columns of B along k. Leftover rows and columns use {@link DOT}.
         */
        static void invokeTN(final int m, final int firstColumn, final int columnLimit, final int k, final double alpha, final double[] a, final int offsetA,
                final int lda, final double[] b, final int offsetB, final int ldb, final double beta, final double[] c, final int offsetC, final int ldc) {

            int m4 = m - m % 4;

            int j = firstColumn;
            for (; j + 3 < columnLimit; j += 4) {

                int colB0 = offsetB + j * ldb;
                int colB1 = colB0 + ldb;
                int colB2 = colB1 + ldb;
                int colB3 = colB2 + ldb;

                int colC0 = offsetC + j * ldc;
                int colC1 = colC0 + ldc;
                int colC2 = colC1 + ldc;
                int colC3 = colC2 + ldc;

                for (int i = 0; i < m4; i += 4) {

                    int colA0 = offsetA + i * lda;
                    int colA1 = colA0 + lda;
                    int colA2 = colA1 + lda;
                    int colA3 = colA2 + lda;

                    double c00 = ZERO, c10 = ZERO, c20 = ZERO, c30 = ZERO;
                    double c01 = ZERO, c11 = ZERO, c21 = ZERO, c31 = ZERO;
                    double c02 = ZERO, c12 = ZERO, c22 = ZERO, c32 = ZERO;
                    double c03 = ZERO, c13 = ZERO, c23 = ZERO, c33 = ZERO;

                    for (int l = 0; l < k; l++) {
                        double a0 = a[colA0 + l], a1 = a[colA1 + l], a2 = a[colA2 + l], a3 = a[colA3 + l];
                        double b0 = b[colB0 + l], b1 = b[colB1 + l], b2 = b[colB2 + l], b3 = b[colB3 + l];
                        c00 = JVM.fma(a0, b0, c00);
                        c10 = JVM.fma(a1, b0, c10);
                        c20 = JVM.fma(a2, b0, c20);
                        c30 = JVM.fma(a3, b0, c30);
                        c01 = JVM.fma(a0, b1, c01);
                        c11 = JVM.fma(a1, b1, c11);
                        c21 = JVM.fma(a2, b1, c21);
                        c31 = JVM.fma(a3, b1, c31);
                        c02 = JVM.fma(a0, b2, c02);
                        c12 = JVM.fma(a1, b2, c12);
                        c22 = JVM.fma(a2, b2, c22);
                        c32 = JVM.fma(a3, b2, c32);
                        c03 = JVM.fma(a0, b3, c03);
                        c13 = JVM.fma(a1, b3, c13);
                        c23 = JVM.fma(a2, b3, c23);
                        c33 = JVM.fma(a3, b3, c33);
                    }

                    JVM.assign(c, colC0 + i, alpha, c00, beta);
                    JVM.assign(c, colC0 + i + 1, alpha, c10, beta);
                    JVM.assign(c, colC0 + i + 2, alpha, c20, beta);
                    JVM.assign(c, colC0 + i + 3, alpha, c30, beta);
                    JVM.assign(c, colC1 + i, alpha, c01, beta);
                    JVM.assign(c, colC1 + i + 1, alpha, c11, beta);
                    JVM.assign(c, colC1 + i + 2, alpha, c21, beta);
                    JVM.assign(c, colC1 + i + 3, alpha, c31, beta);
                    JVM.assign(c, colC2 + i, alpha, c02, beta);
                    JVM.assign(c, colC2 + i + 1, alpha, c12, beta);
                    JVM.assign(c, colC2 + i + 2, alpha, c22, beta);
                    JVM.assign(c, colC2 + i + 3, alpha, c32, beta);
                    JVM.assign(c, colC3 + i, alpha, c03, beta);
                    JVM.assign(c, colC3 + i + 1, alpha, c13, beta);
                    JVM.assign(c, colC3 + i + 2, alpha, c23, beta);
                    JVM.assign(c, colC3 + i + 3, alpha, c33, beta);
                }

                for (int i = m4; i < m; i++) {
                    int colA = offsetA + i * lda;
                    JVM.assign(c, colC0 + i, alpha, DOT.JVM.invoke(k, a, colA, 1, b, colB0, 1), beta);
                    JVM.assign(c, colC1 + i, alpha, DOT.JVM.invoke(k, a, colA, 1, b, colB1, 1), beta);
                    JVM.assign(c, colC2 + i, alpha, DOT.JVM.invoke(k, a, colA, 1, b, colB2, 1), beta);
                    JVM.assign(c, colC3 + i, alpha, DOT.JVM.invoke(k, a, colA, 1, b, colB3, 1), beta);
                }
            }

            for (; j < columnLimit; j++) {
                int colB = offsetB + j * ldb;
                int colC = offsetC + j * ldc;
                for (int i = 0; i < m; i++) {
                    JVM.assign(c, colC + i, alpha, DOT.JVM.invoke(k, a, offsetA + i * lda, 1, b, colB, 1), beta);
                }
            }
        }

        /**
         * C := alpha*A<sup>T</sup>*B<sup>T</sup> + beta*C for the columns {@code firstColumn} to
         * {@code columnLimit - 1} of C. Requires alpha != 0 and k > 0. Each 4x4 block of C is accumulated in
         * registers, reading 4 columns of A along k and, for each k, 4 consecutive elements in a column of B.
         * Leftover rows and columns use {@link DOT}.
         */
        static void invokeTT(final int m, final int firstColumn, final int columnLimit, final int k, final double alpha, final double[] a, final int offsetA,
                final int lda, final double[] b, final int offsetB, final int ldb, final double beta, final double[] c, final int offsetC, final int ldc) {

            int m4 = m - m % 4;

            int j = firstColumn;
            for (; j + 3 < columnLimit; j += 4) {

                int colC0 = offsetC + j * ldc;
                int colC1 = colC0 + ldc;
                int colC2 = colC1 + ldc;
                int colC3 = colC2 + ldc;

                for (int i = 0; i < m4; i += 4) {

                    int colA0 = offsetA + i * lda;
                    int colA1 = colA0 + lda;
                    int colA2 = colA1 + lda;
                    int colA3 = colA2 + lda;

                    double c00 = ZERO, c10 = ZERO, c20 = ZERO, c30 = ZERO;
                    double c01 = ZERO, c11 = ZERO, c21 = ZERO, c31 = ZERO;
                    double c02 = ZERO, c12 = ZERO, c22 = ZERO, c32 = ZERO;
                    double c03 = ZERO, c13 = ZERO, c23 = ZERO, c33 = ZERO;

                    for (int l = 0, rowB = offsetB + j; l < k; l++, rowB += ldb) {
                        double a0 = a[colA0 + l], a1 = a[colA1 + l], a2 = a[colA2 + l], a3 = a[colA3 + l];
                        double b0 = b[rowB], b1 = b[rowB + 1], b2 = b[rowB + 2], b3 = b[rowB + 3];
                        c00 = JVM.fma(a0, b0, c00);
                        c10 = JVM.fma(a1, b0, c10);
                        c20 = JVM.fma(a2, b0, c20);
                        c30 = JVM.fma(a3, b0, c30);
                        c01 = JVM.fma(a0, b1, c01);
                        c11 = JVM.fma(a1, b1, c11);
                        c21 = JVM.fma(a2, b1, c21);
                        c31 = JVM.fma(a3, b1, c31);
                        c02 = JVM.fma(a0, b2, c02);
                        c12 = JVM.fma(a1, b2, c12);
                        c22 = JVM.fma(a2, b2, c22);
                        c32 = JVM.fma(a3, b2, c32);
                        c03 = JVM.fma(a0, b3, c03);
                        c13 = JVM.fma(a1, b3, c13);
                        c23 = JVM.fma(a2, b3, c23);
                        c33 = JVM.fma(a3, b3, c33);
                    }

                    JVM.assign(c, colC0 + i, alpha, c00, beta);
                    JVM.assign(c, colC0 + i + 1, alpha, c10, beta);
                    JVM.assign(c, colC0 + i + 2, alpha, c20, beta);
                    JVM.assign(c, colC0 + i + 3, alpha, c30, beta);
                    JVM.assign(c, colC1 + i, alpha, c01, beta);
                    JVM.assign(c, colC1 + i + 1, alpha, c11, beta);
                    JVM.assign(c, colC1 + i + 2, alpha, c21, beta);
                    JVM.assign(c, colC1 + i + 3, alpha, c31, beta);
                    JVM.assign(c, colC2 + i, alpha, c02, beta);
                    JVM.assign(c, colC2 + i + 1, alpha, c12, beta);
                    JVM.assign(c, colC2 + i + 2, alpha, c22, beta);
                    JVM.assign(c, colC2 + i + 3, alpha, c32, beta);
                    JVM.assign(c, colC3 + i, alpha, c03, beta);
                    JVM.assign(c, colC3 + i + 1, alpha, c13, beta);
                    JVM.assign(c, colC3 + i + 2, alpha, c23, beta);
                    JVM.assign(c, colC3 + i + 3, alpha, c33, beta);
                }

                for (int i = m4; i < m; i++) {
                    int colA = offsetA + i * lda;
                    JVM.assign(c, colC0 + i, alpha, DOT.JVM.invoke(k, a, colA, 1, b, offsetB + j, ldb), beta);
                    JVM.assign(c, colC1 + i, alpha, DOT.JVM.invoke(k, a, colA, 1, b, offsetB + j + 1, ldb), beta);
                    JVM.assign(c, colC2 + i, alpha, DOT.JVM.invoke(k, a, colA, 1, b, offsetB + j + 2, ldb), beta);
                    JVM.assign(c, colC3 + i, alpha, DOT.JVM.invoke(k, a, colA, 1, b, offsetB + j + 3, ldb), beta);
                }
            }

            for (; j < columnLimit; j++) {
                int colC = offsetC + j * ldc;
                for (int i = 0; i < m; i++) {
                    JVM.assign(c, colC + i, alpha, DOT.JVM.invoke(k, a, offsetA + i * lda, 1, b, offsetB + j, ldb), beta);
                }
            }
        }

    }

    /**
     * Native {@code cblas_dgemm}, initialised only when {@link NativeLibrary#isAvailable()}.
     */
    static final class Native {

        private static final FunctionDescriptor DESCRIPTOR = FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_DOUBLE,
                ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, JAVA_DOUBLE, ADDRESS, JAVA_INT);

        /**
         * Linked as a critical function, so it is passed the Java arrays in place, without copying. The JVM
         * can't reach a safepoint (and so can't collect garbage) until the call returns.
         */
        static final MethodHandle DGEMM_CRITICAL = NativeLibrary.downcall("cblas_dgemm", DESCRIPTOR, true);
        /**
         * The same function, not linked as critical. It must be passed native memory, but the JVM can reach
         * safepoints during the call.
         */
        static final MethodHandle DGEMM_OFF_HEAP = NativeLibrary.downcall("cblas_dgemm", DESCRIPTOR, false);

        private static void invokeCritical(final boolean transposeA, final boolean transposeB, final int m, final int n, final int k, final double alpha,
                final double[] a, final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb, final double beta, final double[] c,
                final int offsetC, final int ldc) {

            MemorySegment segmentA = transposeA ? CBLAS.ofMatrix(a, offsetA, k, m, lda) : CBLAS.ofMatrix(a, offsetA, m, k, lda);
            MemorySegment segmentB = transposeB ? CBLAS.ofMatrix(b, offsetB, n, k, ldb) : CBLAS.ofMatrix(b, offsetB, k, n, ldb);
            MemorySegment segmentC = CBLAS.ofMatrix(c, offsetC, m, n, ldc);

            try {
                DGEMM_CRITICAL.invokeExact(CBLAS.COLUMN_MAJOR, CBLAS.transpose(transposeA), CBLAS.transpose(transposeB), m, n, k, alpha, segmentA, lda,
                        segmentB, ldb, beta, segmentC, ldc);
            } catch (Throwable cause) {
                throw new ProgrammingError(cause);
            }
        }

        /**
         * Copies the matrices to native memory, calls {@link #DGEMM_OFF_HEAP} and copies C back. When beta is
         * 0, C is not copied to native memory. When A and B are the same matrix (A<sup>T</sup>*A,
         * A*A<sup>T</sup>…) it is copied once, and passed as both: Accelerate's dgemm recognises
         * A<sup>T</sup>*A and A*A<sup>T</sup> only when A and B are the same memory, and then computes them
         * about twice as fast. Requires m, n, k > 0.
         */
        private static void invokeOffHeap(final boolean transposeA, final boolean transposeB, final int m, final int n, final int k, final double alpha,
                final double[] a, final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb, final double beta, final double[] c,
                final int offsetC, final int ldc) {

            try (Arena arena = Arena.ofConfined()) {

                int rowsA = transposeA ? k : m;
                int columnsA = transposeA ? m : k;
                int rowsB = transposeB ? n : k;
                int columnsB = transposeB ? k : n;

                int copyLDA = CBLAS.leadingDimensionOfCopy(rowsA);
                int copyLDB = CBLAS.leadingDimensionOfCopy(rowsB);
                int copyLDC = CBLAS.leadingDimensionOfCopy(m);

                boolean same = b == a && offsetB == offsetA && ldb == lda && rowsB == rowsA && columnsB == columnsA;

                MemorySegment segmentA = CBLAS.copyOfMatrix(arena, a, offsetA, rowsA, columnsA, lda, copyLDA);
                MemorySegment segmentB = same ? segmentA : CBLAS.copyOfMatrix(arena, b, offsetB, rowsB, columnsB, ldb, copyLDB);
                MemorySegment segmentC = beta == ZERO ? CBLAS.allocateMatrix(arena, m, n, copyLDC) : CBLAS.copyOfMatrix(arena, c, offsetC, m, n, ldc, copyLDC);

                DGEMM_OFF_HEAP.invokeExact(CBLAS.COLUMN_MAJOR, CBLAS.transpose(transposeA), CBLAS.transpose(transposeB), m, n, k, alpha, segmentA, copyLDA,
                        segmentB, copyLDB, beta, segmentC, copyLDC);

                CBLAS.copyBackMatrix(segmentC, copyLDC, c, offsetC, m, n, ldc);

            } catch (RuntimeException | Error cause) {
                throw cause;
            } catch (Throwable cause) {
                throw new ProgrammingError(cause);
            }
        }

        /**
         * Critical, with the Java arrays in place, or off-heap, with copies in native memory, when
         * {@link GEMM#isOffHeap(double, double, double)}. A and B must be within their arrays also when alpha
         * is 0.
         */
        static void invoke(final boolean transposeA, final boolean transposeB, final int m, final int n, final int k, final double alpha, final double[] a,
                final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb, final double beta, final double[] c, final int offsetC,
                final int ldc) {
            if (GEMM.isOffHeap(m, n, k)) {
                Native.invokeOffHeap(transposeA, transposeB, m, n, k, alpha, a, offsetA, lda, b, offsetB, ldb, beta, c, offsetC, ldc);
            } else {
                Native.invokeCritical(transposeA, transposeB, m, n, k, alpha, a, offsetA, lda, b, offsetB, ldb, beta, c, offsetC, ldc);
            }
        }

    }

    static final boolean NATIVE = NativeLibrary.isAvailable() && Native.DGEMM_CRITICAL != null;
    /**
     * The native implementation is used, if there is one, when m*n*k (the number of multiply-adds) is larger
     * than this.
     */
    private static final double NATIVE_THRESHOLD = 2_500;
    /**
     * A<sup>T</sup>*A and A*A<sup>T</sup> are computed with SYRK when ldc is a multiple of this, see
     * {@link #isSymmetricRankK(boolean, boolean, int, int, int, double[], int, int, double[], int, int, double, int)}.
     */
    private static final int RANK_K_ALIGNMENT = 128;
    /**
     * A<sup>T</sup>*A and A*A<sup>T</sup> are computed with SYRK only when n and k are at least this, see
     * {@link #isSymmetricRankK(boolean, boolean, int, int, int, double[], int, int, double[], int, int, double, int)}.
     */
    private static final int RANK_K_DIMENSION = 256;
    /**
     * The native implementation is used for A<sup>T</sup>*A, with beta 0, only when n*n*k is larger than
     * this. The Java implementation then computes only one triangle.
     */
    private static final double RANK_K_NATIVE_THRESHOLD = 32_000;
    /**
     * The tile size (rows and columns) used to fill the lower triangle of C from the upper.
     */
    private static final int RANK_K_TILE = 16;
    /**
     * The block size (rows and columns of A) used when the Java implementation is cache blocked.
     */
    static int BLOCK_SIZE = 512;

    /**
     * The Java implementation is cache blocked when both m and k are larger than this.
     */
    static int BLOCK_THRESHOLD = 3_000;
    /**
     * The native implementation is linked as a critical function, and passed the Java arrays in place. A
     * critical call blocks safepoints: garbage collection, in the whole JVM, waits until it returns. Long and
     * compute-intensive calls – m*n*k larger than {@link #OFF_HEAP_THRESHOLD} and the smallest of m, n and k
     * larger than this – are instead passed copies of the matrices in native memory, and the function is
     * called without blocking safepoints. The copies then cost little compared to the call.
     */
    static double OFF_HEAP_DIMENSION = 300;
    static double OFF_HEAP_THRESHOLD = 3E9;

    /**
     * The Java implementation is multi-threaded, splitting the columns of C, when m*n*k is larger than this
     * cubed. Each part then gets more than half of that.
     */
    static int THRESHOLD = 70;

    /**
     * Fills the strict lower triangle of the n-by-n matrix C from its upper triangle, in tiles, since the
     * upper triangle is read along its rows.
     */
    private static void fillLowerFromUpper(final int n, final double[] c, final int offsetC, final int ldc) {
        for (int firstJ = 0; firstJ < n; firstJ += RANK_K_TILE) {
            int limitJ = Math.min(firstJ + RANK_K_TILE, n);
            for (int firstI = firstJ; firstI < n; firstI += RANK_K_TILE) {
                int limitI = Math.min(firstI + RANK_K_TILE, n);
                for (int j = firstJ; j < limitJ; j++) {
                    for (int i = Math.max(firstI, j + 1); i < limitI; i++) {
                        c[offsetC + i + j * ldc] = c[offsetC + j + i * ldc];
                    }
                }
            }
        }
    }

    /**
     * {@code dgemm}: C := alpha*op(A)*op(B) + beta*C
     * <p>
     * All matrices are column-major, stored in their arrays from an offset with a leading dimension (the
     * distance between columns). When beta is 0, C need not be set on entry; when alpha is 0, A and B are not
     * read.
     *
     * @param transposeA op(A) = A<sup>T</sup> if true, otherwise A
     * @param transposeB op(B) = B<sup>T</sup> if true, otherwise B
     * @param m          The number of rows of op(A) and C
     * @param n          The number of columns of op(B) and C
     * @param k          The number of columns of op(A) and rows of op(B)
     */
    public static void invoke(final boolean transposeA, final boolean transposeB, final int m, final int n, final int k, final double alpha, final double[] a,
            final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb, final double beta, final double[] c, final int offsetC,
            final int ldc) {

        ArrayOperation.checkArgument("GEMM", "m", m >= 0);
        ArrayOperation.checkArgument("GEMM", "n", n >= 0);
        ArrayOperation.checkArgument("GEMM", "k", k >= 0);
        ArrayOperation.checkArgument("GEMM", "lda", lda >= Math.max(1, transposeA ? k : m));
        ArrayOperation.checkArgument("GEMM", "ldb", ldb >= Math.max(1, transposeB ? n : k));
        ArrayOperation.checkArgument("GEMM", "ldc", ldc >= Math.max(1, m));

        if (m == 0 || n == 0 || (alpha == ZERO || k == 0) && beta == ONE) {
            return;
        }

        boolean smallRankK = transposeA && (double) n * n * k <= RANK_K_NATIVE_THRESHOLD
                && GEMM.isRankK(transposeA, transposeB, m, n, a, offsetA, lda, b, offsetB, ldb, beta);

        // With alpha 0, A and B are not read and the Java implementation does what remains
        if (alpha != ZERO && !smallRankK && GEMM.isNative(m, n, k)) {
            if (GEMM.isSymmetricRankK(transposeA, transposeB, m, n, k, a, offsetA, lda, b, offsetB, ldb, beta, ldc)) {
                // C := alpha*A^T*A (transposeA) or alpha*A*A^T – the upper triangle, then the lower from it
                SYRK.invoke(true, transposeA, n, k, alpha, a, offsetA, lda, ZERO, c, offsetC, ldc);
                GEMM.fillLowerFromUpper(n, c, offsetC, ldc);
            } else {
                Native.invoke(transposeA, transposeB, m, n, k, alpha, a, offsetA, lda, b, offsetB, ldb, beta, c, offsetC, ldc);
            }
        } else {
            JVM.invoke(transposeA, transposeB, m, n, k, alpha, a, offsetA, lda, b, offsetB, ldb, beta, c, offsetC, ldc);
        }
    }

    /**
     * Whether to use the native implementation: there is one, and m*n*k is larger than
     * {@link #NATIVE_THRESHOLD}.
     */
    static boolean isNative(final double m, final double n, final double k) {
        return NATIVE && (m * n * k) > NATIVE_THRESHOLD;
    }

    /**
     * Whether to call the native implementation with copies of the matrices in native memory, rather than
     * critically with the Java arrays in place, see {@link #OFF_HEAP_DIMENSION}.
     */
    static boolean isOffHeap(final double m, final double n, final double k) {
        return m * n * k > OFF_HEAP_THRESHOLD && Math.min(m, Math.min(n, k)) > OFF_HEAP_DIMENSION;
    }

    /**
     * Whether this is C := alpha*A<sup>T</sup>*A or C := alpha*A*A<sup>T</sup>: B is the same matrix as A, in
     * the same array, and beta is 0.
     */
    static boolean isRankK(final boolean transposeA, final boolean transposeB, final int m, final int n, final double[] a, final int offsetA, final int lda,
            final double[] b, final int offsetB, final int ldb, final double beta) {
        return transposeA != transposeB && b == a && offsetB == offsetA && ldb == lda && m == n && beta == ZERO;
    }

    /**
     * Whether to compute C := alpha*A<sup>T</sup>*A or C := alpha*A*A<sup>T</sup> natively with SYRK, and
     * fill the lower triangle of C from the upper, rather than with dgemm: B is the same matrix as A, in the
     * same array, beta is 0, the call would be critical (not {@link SYRK#isOffHeap(double, double, double)}),
     * n and k are at least {@link #RANK_K_DIMENSION}, and ldc is a multiple of {@link #RANK_K_ALIGNMENT}.
     * <p>
     * Accelerate's dgemm recognises A<sup>T</sup>*A and A*A<sup>T</sup> when it is passed the same memory as
     * A and B, and then computes them about twice as fast – but only half as fast when ldc is a multiple of
     * 128, from 256. There dsyrk, the lower triangle filled included, is 1.2-1.6 times faster than dgemm;
     * elsewhere dgemm is a few percent faster (measured n = k = 64-1536). Off-heap calls are passed a copy of
     * C with a leading dimension that avoids this, see {@link CBLAS#leadingDimensionOfCopy(int)}.
     */
    static boolean isSymmetricRankK(final boolean transposeA, final boolean transposeB, final int m, final int n, final int k, final double[] a,
            final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb, final double beta, final int ldc) {
        return GEMM.isRankK(transposeA, transposeB, m, n, a, offsetA, lda, b, offsetB, ldb, beta) && ldc % RANK_K_ALIGNMENT == 0
                && Math.min(n, k) >= RANK_K_DIMENSION && SYRK.isNative(n, n, k) && !SYRK.isOffHeap(n, n, k);
    }

}
