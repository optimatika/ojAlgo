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
import static org.ojalgo.function.constant.PrimitiveMath.NEG;
import static org.ojalgo.function.constant.PrimitiveMath.ONE;
import static org.ojalgo.function.constant.PrimitiveMath.ZERO;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;

import org.ojalgo.ProgrammingError;
import org.ojalgo.array.operation.ArrayOperation;
import org.ojalgo.array.operation.NativeLibrary;
import org.ojalgo.array.operation.SCAL;
import org.ojalgo.concurrent.DivideAndConquer;
import org.ojalgo.concurrent.Parallelism;

/**
 * BLAS level 3 {@code ?trsm}: solves op(A)*X = alpha*B or X*op(A) = alpha*B for X, where A is triangular,
 * op(A) is A or A<sup>T</sup>, and X and B are m-by-n. X overwrites B.
 *
 * @see NativeLibrary
 */
public abstract class TRSM implements BLAS3 {

    /**
     * The pure Java implementation. Everything it calls is pure Java as well – the {@code JVM}
     * implementations of other operations, never their dispatching {@code invoke} methods (that may call
     * native code).
     * <p>
     * Left: blocked, with {@link TRSM#BLOCK_SIZE} rows of B per block. Each block is solved for with the
     * triangular block on the diagonal of A, and the rest of B is updated by {@link GEMM}. The blocks on the
     * diagonal are solved for in parallel when that is large, splitting the columns of B, see
     * {@link TRSM#THRESHOLD}.
     * <p>
     * Right: recursive, and in parallel when that is large, splitting the rows of B, see
     * {@link TRSM#THRESHOLD}.
     */
    static final class JVM {

        private static final DivideAndConquer.Divider DIVIDER = Parallelism.CORES.newDivider();

        /**
         * Solves op(A)*X = B for X, overwriting B: one block on the diagonal at a time, then the rows of B
         * that remain are updated with that block's solution.
         */
        private static void invokeLeft(final boolean upper, final boolean transposeA, final boolean unitDiagonal, final int m, final int n, final double[] a,
                final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb) {

            if (upper == transposeA) {
                // op(A) is lower triangular – forward, from the first row
                for (int k = 0; k < m; k += BLOCK_SIZE) {
                    int kb = Math.min(BLOCK_SIZE, m - k);
                    JVM.solveDiagonalLeft(upper, transposeA, unitDiagonal, kb, n, a, offsetA + k + k * lda, lda, b, offsetB + k, ldb);
                    int below = m - k - kb;
                    if (below > 0) {
                        int offsetOpA = transposeA ? offsetA + k + (k + kb) * lda : offsetA + k + kb + k * lda;
                        GEMM.JVM.invoke(transposeA, false, below, n, kb, -ONE, a, offsetOpA, lda, b, offsetB + k, ldb, ONE, b, offsetB + k + kb, ldb);
                    }
                }
            } else {
                // op(A) is upper triangular – backward, from the last row
                for (int k = (m - 1) / BLOCK_SIZE * BLOCK_SIZE; k >= 0; k -= BLOCK_SIZE) {
                    int kb = Math.min(BLOCK_SIZE, m - k);
                    JVM.solveDiagonalLeft(upper, transposeA, unitDiagonal, kb, n, a, offsetA + k + k * lda, lda, b, offsetB + k, ldb);
                    if (k > 0) {
                        int offsetOpA = transposeA ? offsetA + k : offsetA + k * lda;
                        GEMM.JVM.invoke(transposeA, false, k, n, kb, -ONE, a, offsetOpA, lda, b, offsetB + k, ldb, ONE, b, offsetB, ldb);
                    }
                }
            }
        }

        /**
         * Solves X*op(A) = B for X, overwriting B, split over several threads by the rows of B.
         */
        private static void invokeRight(final boolean upper, final boolean transposeA, final boolean unitDiagonal, final int m, final int n, final double[] a,
                final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb) {

            // Half of n*n multiply-adds per row, counted as a quarter: sets of rows need to be larger parts than
            // sets of columns (left)
            int chunk = MatrixOperation.chunk(THRESHOLD, n * (n / 8.0));

            if (m > chunk) {
                DIVIDER.threshold(chunk).divide(0, m,
                        (first, limit) -> JVM.solveRows(upper, transposeA, unitDiagonal, limit - first, n, a, offsetA, lda, b, offsetB + first, ldb));
            } else {
                JVM.solveRows(upper, transposeA, unitDiagonal, m, n, a, offsetA, lda, b, offsetB, ldb);
            }
        }

        /**
         * Solves op(A)*X = B, with the m-by-m A on the diagonal, for the m-by-n block X of B. A transposed A
         * is first copied, so that the kernels always read columns of the triangle.
         */
        private static void solveDiagonalLeft(final boolean upper, final boolean transposeA, final boolean unitDiagonal, final int m, final int n,
                final double[] a, final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb) {

            if (transposeA) {

                double[] opA = new double[m * m];
                for (int j = 0; j < m; j++) {
                    int first = upper ? j : 0;
                    int limit = upper ? m : j + 1;
                    for (int i = first; i < limit; i++) {
                        opA[i + j * m] = a[offsetA + j + i * lda];
                    }
                }

                JVM.solveDiagonalLeft(!upper, false, unitDiagonal, m, n, opA, 0, m, b, offsetB, ldb);

            } else {

                // Half of m*m multiply-adds per column
                int chunk = MatrixOperation.chunk(THRESHOLD, m * m / 2.0);

                if (n <= chunk) {
                    if (upper) {
                        JVM.solveUpperColumns(unitDiagonal, m, 0, n, a, offsetA, lda, b, offsetB, ldb);
                    } else {
                        JVM.solveLowerColumns(unitDiagonal, m, 0, n, a, offsetA, lda, b, offsetB, ldb);
                    }
                } else if (upper) {
                    DIVIDER.threshold(chunk).divide(0, n,
                            (first, limit) -> JVM.solveUpperColumns(unitDiagonal, m, first, limit, a, offsetA, lda, b, offsetB, ldb));
                } else {
                    DIVIDER.threshold(chunk).divide(0, n,
                            (first, limit) -> JVM.solveLowerColumns(unitDiagonal, m, first, limit, a, offsetA, lda, b, offsetB, ldb));
                }
            }
        }

        /**
         * Solves X*op(A) = B, A n-by-n and X m-by-n. Recursive: half of the columns of X are solved for, the
         * other columns of B updated with them by {@link GEMM}, and then those are solved for. Ends with 4
         * columns.
         */
        private static void solveRows(final boolean upper, final boolean transposeA, final boolean unitDiagonal, final int m, final int n, final double[] a,
                final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb) {

            // op(A) is upper triangular – from the first column of X to the last
            boolean forward = upper != transposeA;

            // op(A)(k,j) is a[offsetA + k * incK + j * incJ]
            int incK = transposeA ? lda : 1;
            int incJ = transposeA ? 1 : lda;

            if (n > 4) {

                int k = Math.max(1, n / 8) * 4;
                int diagonalA = offsetA + k + k * lda;
                int rightB = offsetB + k * ldb;

                if (forward) {
                    JVM.solveRows(upper, transposeA, unitDiagonal, m, k, a, offsetA, lda, b, offsetB, ldb);
                    GEMM.JVM.invokeColumns(false, transposeA, m, 0, n - k, k, NEG, b, offsetB, ldb, a, offsetA + k * incJ, lda, ONE, b, rightB, ldb);
                    JVM.solveRows(upper, transposeA, unitDiagonal, m, n - k, a, diagonalA, lda, b, rightB, ldb);
                } else {
                    JVM.solveRows(upper, transposeA, unitDiagonal, m, n - k, a, diagonalA, lda, b, rightB, ldb);
                    GEMM.JVM.invokeColumns(false, transposeA, m, 0, k, n - k, NEG, b, rightB, ldb, a, offsetA + k * incK, lda, ONE, b, offsetB, ldb);
                    JVM.solveRows(upper, transposeA, unitDiagonal, m, k, a, offsetA, lda, b, offsetB, ldb);
                }

            } else if (n == 4) {

                // Numbered in the order they are solved for
                int first = forward ? 0 : 3;
                int step = forward ? 1 : -1;

                int diagonalA = offsetA + first + first * lda;
                int stepK = step * incK;
                int stepJ = step * incJ;

                double a01 = a[diagonalA + stepJ], a02 = a[diagonalA + 2 * stepJ], a03 = a[diagonalA + 3 * stepJ];
                double a12 = a[diagonalA + stepK + 2 * stepJ], a13 = a[diagonalA + stepK + 3 * stepJ];
                double a23 = a[diagonalA + 2 * stepK + 3 * stepJ];

                double inv0 = ONE, inv1 = ONE, inv2 = ONE, inv3 = ONE;
                if (!unitDiagonal) {
                    inv0 = ONE / a[diagonalA];
                    inv1 = ONE / a[diagonalA + stepK + stepJ];
                    inv2 = ONE / a[diagonalA + 2 * (stepK + stepJ)];
                    inv3 = ONE / a[diagonalA + 3 * (stepK + stepJ)];
                }

                int colB0 = offsetB + first * ldb;
                int colB1 = colB0 + step * ldb;
                int colB2 = colB1 + step * ldb;
                int colB3 = colB2 + step * ldb;

                for (int i = 0; i < m; i++) {
                    double x0 = b[colB0 + i] * inv0;
                    double x1 = GEMM.JVM.fma(-x0, a01, b[colB1 + i]) * inv1;
                    double x2 = GEMM.JVM.fma(-x1, a12, GEMM.JVM.fma(-x0, a02, b[colB2 + i])) * inv2;
                    double x3 = GEMM.JVM.fma(-x2, a23, GEMM.JVM.fma(-x1, a13, GEMM.JVM.fma(-x0, a03, b[colB3 + i]))) * inv3;
                    b[colB0 + i] = x0;
                    b[colB1 + i] = x1;
                    b[colB2 + i] = x2;
                    b[colB3 + i] = x3;
                }

            } else {

                for (int solved = 0; solved < n; solved++) {

                    int j = forward ? solved : n - 1 - solved;
                    int colB = offsetB + j * ldb;

                    for (int k = forward ? 0 : j + 1, limit = forward ? j : n; k < limit; k++) {
                        int colX = offsetB + k * ldb;
                        double akj = a[offsetA + k * incK + j * incJ];
                        for (int i = 0; i < m; i++) {
                            b[colB + i] = GEMM.JVM.fma(-akj, b[colX + i], b[colB + i]);
                        }
                    }

                    if (!unitDiagonal) {
                        SCAL.scale(b, colB, colB + m, ONE / a[offsetA + j + j * lda]);
                    }
                }
            }
        }

        /**
         * Solves A*X = B, A m-by-m upper triangular and not transposed, for the columns {@code first} to
         * {@code limit - 1} of X. Four columns at a time, so that each column of A is read once for all four.
         */
        private static void solveUpperColumns(final boolean unitDiagonal, final int m, final int first, final int limit, final double[] a, final int offsetA,
                final int lda, final double[] b, final int offsetB, final int ldb) {

            int j = first;

            for (; j + 3 < limit; j += 4) {

                int colB0 = offsetB + j * ldb;
                int colB1 = colB0 + ldb;
                int colB2 = colB1 + ldb;
                int colB3 = colB2 + ldb;

                for (int k = m - 1; k >= 0; k--) {

                    int colA = offsetA + k * lda;

                    double x0 = b[colB0 + k], x1 = b[colB1 + k], x2 = b[colB2 + k], x3 = b[colB3 + k];
                    if (!unitDiagonal) {
                        double diagonal = a[colA + k];
                        b[colB0 + k] = x0 /= diagonal;
                        b[colB1 + k] = x1 /= diagonal;
                        b[colB2 + k] = x2 /= diagonal;
                        b[colB3 + k] = x3 /= diagonal;
                    }

                    for (int i = 0; i < k; i++) {
                        double aik = a[colA + i];
                        b[colB0 + i] = GEMM.JVM.fma(-x0, aik, b[colB0 + i]);
                        b[colB1 + i] = GEMM.JVM.fma(-x1, aik, b[colB1 + i]);
                        b[colB2 + i] = GEMM.JVM.fma(-x2, aik, b[colB2 + i]);
                        b[colB3 + i] = GEMM.JVM.fma(-x3, aik, b[colB3 + i]);
                    }
                }
            }

            for (; j < limit; j++) {

                int colB = offsetB + j * ldb;

                for (int k = m - 1; k >= 0; k--) {

                    int colA = offsetA + k * lda;

                    double x = b[colB + k];
                    if (!unitDiagonal) {
                        b[colB + k] = x /= a[colA + k];
                    }

                    for (int i = 0; i < k; i++) {
                        b[colB + i] = GEMM.JVM.fma(-x, a[colA + i], b[colB + i]);
                    }
                }
            }

        }

        /**
         * The pure Java implementation of {@link TRSM#invoke}, without argument checks, for m, n > 0.
         */
        static void invoke(final boolean left, final boolean upper, final boolean transposeA, final boolean unitDiagonal, final int m, final int n,
                final double alpha, final double[] a, final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb) {

            if (alpha != ONE) {
                for (int j = 0; j < n; j++) {
                    int colB = offsetB + j * ldb;
                    SCAL.scale(b, colB, colB + m, alpha);
                }
                if (alpha == ZERO) {
                    return;
                }
            }

            if (left) {
                JVM.invokeLeft(upper, transposeA, unitDiagonal, m, n, a, offsetA, lda, b, offsetB, ldb);
            } else {
                JVM.invokeRight(upper, transposeA, unitDiagonal, m, n, a, offsetA, lda, b, offsetB, ldb);
            }
        }

        /**
         * Solves A*X = B, A m-by-m lower triangular and not transposed, for the columns {@code first} to
         * {@code limit - 1} of X. Recursive: the first half of the rows of X are solved for, the other rows
         * of B updated with them by {@link GEMM}, and then those are solved for. Ends with 4 rows.
         */
        static void solveLowerColumns(final boolean unitDiagonal, final int m, final int first, final int limit, final double[] a, final int offsetA,
                final int lda, final double[] b, final int offsetB, final int ldb) {

            if (m > 4) {

                int k = Math.max(1, m / 8) * 4;

                JVM.solveLowerColumns(unitDiagonal, k, first, limit, a, offsetA, lda, b, offsetB, ldb);
                GEMM.JVM.invokeNN(m - k, first, limit, k, NEG, a, offsetA + k, lda, b, offsetB, ldb, ONE, b, offsetB + k, ldb);
                JVM.solveLowerColumns(unitDiagonal, m - k, first, limit, a, offsetA + k + k * lda, lda, b, offsetB + k, ldb);

            } else if (m == 4) {

                int colA1 = offsetA + lda;
                int colA2 = colA1 + lda;
                int colA3 = colA2 + lda;

                double a10 = a[offsetA + 1], a20 = a[offsetA + 2], a30 = a[offsetA + 3];
                double a21 = a[colA1 + 2], a31 = a[colA1 + 3], a32 = a[colA2 + 3];

                for (int j = first; j < limit; j++) {

                    int colB = offsetB + j * ldb;

                    double x0 = b[colB];
                    if (!unitDiagonal) {
                        b[colB] = x0 /= a[offsetA];
                    }
                    double x1 = GEMM.JVM.fma(-a10, x0, b[colB + 1]);
                    if (!unitDiagonal) {
                        x1 /= a[colA1 + 1];
                    }
                    double x2 = GEMM.JVM.fma(-a21, x1, GEMM.JVM.fma(-a20, x0, b[colB + 2]));
                    if (!unitDiagonal) {
                        x2 /= a[colA2 + 2];
                    }
                    double x3 = GEMM.JVM.fma(-a32, x2, GEMM.JVM.fma(-a31, x1, GEMM.JVM.fma(-a30, x0, b[colB + 3])));
                    if (!unitDiagonal) {
                        x3 /= a[colA3 + 3];
                    }

                    b[colB + 1] = x1;
                    b[colB + 2] = x2;
                    b[colB + 3] = x3;
                }

            } else {

                for (int j = first; j < limit; j++) {

                    int colB = offsetB + j * ldb;

                    for (int k = 0; k < m; k++) {

                        int colA = offsetA + k * lda;

                        double x = b[colB + k];
                        if (!unitDiagonal) {
                            b[colB + k] = x /= a[colA + k];
                        }

                        for (int i = k + 1; i < m; i++) {
                            b[colB + i] = GEMM.JVM.fma(-x, a[colA + i], b[colB + i]);
                        }
                    }
                }
            }
        }

        /**
         * Solves A<sup>T</sup>*X = B, A m-by-m lower triangular and its diagonal not unit, for the columns
         * {@code first} to {@code limit - 1} of X. Recursive, as
         * {@link #solveLowerColumns(boolean, int, int, int, double[], int, int, double[], int, int)}, but
         * from the last rows of X.
         */
        static void solveLowerTransposedColumns(final int m, final int first, final int limit, final double[] a, final int offsetA, final int lda,
                final double[] b, final int offsetB, final int ldb) {

            if (m > 4) {

                int k = Math.max(1, m / 8) * 4;

                JVM.solveLowerTransposedColumns(m - k, first, limit, a, offsetA + k + k * lda, lda, b, offsetB + k, ldb);
                GEMM.JVM.invokeTN(k, first, limit, m - k, NEG, a, offsetA + k, lda, b, offsetB + k, ldb, ONE, b, offsetB, ldb);
                JVM.solveLowerTransposedColumns(k, first, limit, a, offsetA, lda, b, offsetB, ldb);

            } else {

                for (int j = first; j < limit; j++) {

                    int colB = offsetB + j * ldb;

                    for (int i = m - 1; i >= 0; i--) {

                        int colA = offsetA + i * lda;

                        double x = b[colB + i];
                        for (int k = i + 1; k < m; k++) {
                            x = GEMM.JVM.fma(-a[colA + k], b[colB + k], x);
                        }
                        b[colB + i] = x / a[colA + i];
                    }
                }
            }
        }

    }

    /**
     * Native {@code cblas_dtrsm}, initialised only when {@link NativeLibrary#isAvailable()}.
     */
    static final class Native {

        private static final FunctionDescriptor DESCRIPTOR = FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT,
                JAVA_DOUBLE, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT);

        /**
         * Linked as a critical function, so it is passed the Java arrays in place, without copying. The JVM
         * can't reach a safepoint (and so can't collect garbage) until the call returns.
         */
        static final MethodHandle DTRSM_CRITICAL = NativeLibrary.downcall("cblas_dtrsm", DESCRIPTOR, true);
        /**
         * The same function, not linked as critical. It must be passed native memory, but the JVM can reach
         * safepoints during the call.
         */
        static final MethodHandle DTRSM_OFF_HEAP = NativeLibrary.downcall("cblas_dtrsm", DESCRIPTOR, false);

        private static void invokeCritical(final boolean left, final boolean upper, final boolean transposeA, final boolean unitDiagonal, final int m,
                final int n, final double alpha, final double[] a, final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb) {

            int dimA = left ? m : n;

            MemorySegment segmentA = CBLAS.ofMatrix(a, offsetA, dimA, dimA, lda);
            MemorySegment segmentB = CBLAS.ofMatrix(b, offsetB, m, n, ldb);

            try {
                DTRSM_CRITICAL.invokeExact(CBLAS.COLUMN_MAJOR, CBLAS.side(left), CBLAS.triangle(upper), CBLAS.transpose(transposeA),
                        CBLAS.diagonal(unitDiagonal), m, n, alpha, segmentA, lda, segmentB, ldb);
            } catch (Throwable cause) {
                throw new ProgrammingError(cause);
            }
        }

        /**
         * Copies the matrices to native memory, calls {@link #DTRSM_OFF_HEAP} and copies B back. Requires m,
         * n > 0.
         */
        private static void invokeOffHeap(final boolean left, final boolean upper, final boolean transposeA, final boolean unitDiagonal, final int m,
                final int n, final double alpha, final double[] a, final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb) {

            int dimA = left ? m : n;

            try (Arena arena = Arena.ofConfined()) {

                int copyLDA = CBLAS.leadingDimensionOfCopy(dimA);
                int copyLDB = CBLAS.leadingDimensionOfCopy(m);

                MemorySegment segmentA = CBLAS.copyOfMatrix(arena, a, offsetA, dimA, dimA, lda, copyLDA);
                MemorySegment segmentB = CBLAS.copyOfMatrix(arena, b, offsetB, m, n, ldb, copyLDB);

                DTRSM_OFF_HEAP.invokeExact(CBLAS.COLUMN_MAJOR, CBLAS.side(left), CBLAS.triangle(upper), CBLAS.transpose(transposeA),
                        CBLAS.diagonal(unitDiagonal), m, n, alpha, segmentA, copyLDA, segmentB, copyLDB);

                CBLAS.copyBackMatrix(segmentB, copyLDB, b, offsetB, m, n, ldb);

            } catch (RuntimeException | Error cause) {
                throw cause;
            } catch (Throwable cause) {
                throw new ProgrammingError(cause);
            }
        }

        /**
         * Critical, with the Java arrays in place, or off-heap, with copies in native memory, when
         * {@link TRSM#isOffHeap(double, double, double)}. A must be within its array also when alpha is 0.
         */
        static void invoke(final boolean left, final boolean upper, final boolean transposeA, final boolean unitDiagonal, final int m, final int n,
                final double alpha, final double[] a, final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb) {
            if (TRSM.isOffHeap(m, n, left ? m : n)) {
                Native.invokeOffHeap(left, upper, transposeA, unitDiagonal, m, n, alpha, a, offsetA, lda, b, offsetB, ldb);
            } else {
                Native.invokeCritical(left, upper, transposeA, unitDiagonal, m, n, alpha, a, offsetA, lda, b, offsetB, ldb);
            }
        }

    }

    /**
     * The native implementation is used, if there is one, when m*n*m (left) or m*n*n (right), twice the
     * number of multiply-adds, is larger than this.
     */
    private static final double NATIVE_THRESHOLD = 512;

    /**
     * The number of rows of B in each block of the Java implementation, with op(A) on the left.
     */
    static int BLOCK_SIZE = 256;

    static final boolean NATIVE = NativeLibrary.isAvailable() && Native.DTRSM_CRITICAL != null;
    /**
     * The native implementation is linked as a critical function, and passed the Java arrays in place. A
     * critical call blocks safepoints: garbage collection, in the whole JVM, waits until it returns. Long and
     * compute-intensive calls – the number of multiply-adds larger than {@link #OFF_HEAP_THRESHOLD} and the
     * smaller of m and n larger than this – are instead passed copies of the matrices in native memory, and
     * the function is called without blocking safepoints. The copies then cost little compared to the call.
     * Not measured yet – the values are GEMM's.
     */
    static double OFF_HEAP_DIMENSION = 300;
    static double OFF_HEAP_THRESHOLD = 3E9;

    /**
     * The Java implementation is multi-threaded, splitting the columns (left) or rows (right) of B, when the
     * number of multiply-adds – for each block on the diagonal (left), or all of them (right) – is larger
     * than this cubed. Each part then gets more than half of that.
     */
    static int THRESHOLD = 48;

    /**
     * {@code dtrsm}: solves op(A)*X = alpha*B (left) or X*op(A) = alpha*B (right), X overwrites B
     * <p>
     * All matrices are column-major, stored in their arrays from an offset with a leading dimension. Only the
     * upper or lower triangle of A is read, and not its diagonal if unit. No test for singularity is done.
     * When alpha is 0, A is not read and B need not be set on entry.
     *
     * @param left         op(A) is on the left (m-by-m) if true, otherwise on the right (n-by-n)
     * @param upper        A is upper triangular if true, otherwise lower
     * @param transposeA   op(A) = A<sup>T</sup> if true, otherwise A
     * @param unitDiagonal A has a unit diagonal (assumed, not read) if true
     * @param m            The number of rows of B
     * @param n            The number of columns of B
     */
    public static void invoke(final boolean left, final boolean upper, final boolean transposeA, final boolean unitDiagonal, final int m, final int n,
            final double alpha, final double[] a, final int offsetA, final int lda, final double[] b, final int offsetB, final int ldb) {

        ArrayOperation.checkArgument("TRSM", "m", m >= 0);
        ArrayOperation.checkArgument("TRSM", "n", n >= 0);
        ArrayOperation.checkArgument("TRSM", "lda", lda >= Math.max(1, left ? m : n));
        ArrayOperation.checkArgument("TRSM", "ldb", ldb >= Math.max(1, m));

        if (m == 0 || n == 0) {
            return;
        }

        // With alpha 0, A is not read and the Java implementation does what remains
        if (alpha != ZERO && TRSM.isNative(m, n, left ? m : n)) {
            Native.invoke(left, upper, transposeA, unitDiagonal, m, n, alpha, a, offsetA, lda, b, offsetB, ldb);
        } else {
            JVM.invoke(left, upper, transposeA, unitDiagonal, m, n, alpha, a, offsetA, lda, b, offsetB, ldb);
        }
    }

    /**
     * Whether to use the native implementation: there is one, and m*n*m (left) or m*n*n (right) is larger
     * than {@link #NATIVE_THRESHOLD}.
     */
    static boolean isNative(final double m, final double n, final double k) {
        return NATIVE && m * n * k > NATIVE_THRESHOLD;
    }

    /**
     * Whether to call the native implementation with copies of the matrices in native memory, rather than
     * critically with the Java arrays in place, see {@link #OFF_HEAP_DIMENSION}.
     */
    static boolean isOffHeap(final double m, final double n, final double k) {
        return m * n * k > OFF_HEAP_THRESHOLD && Math.min(m, Math.min(n, k)) > OFF_HEAP_DIMENSION;
    }

}
