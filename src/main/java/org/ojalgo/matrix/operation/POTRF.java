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
import org.ojalgo.array.operation.AXPY;
import org.ojalgo.array.operation.ArrayOperation;
import org.ojalgo.array.operation.NativeLibrary;
import org.ojalgo.concurrent.DivideAndConquer;
import org.ojalgo.concurrent.Parallelism;
import org.ojalgo.function.FunctionSet;
import org.ojalgo.function.UnaryFunction;
import org.ojalgo.scalar.Scalar;

/**
 * LAPACK {@code ?potrf}: Cholesky factorisation of a symmetric positive definite n-by-n matrix A:
 *
 * <pre>{@code
 * A = L * L^T  or  A = U^T * U
 * }</pre>
 *
 * where L is lower triangular and U upper triangular. Only the lower (or upper) triangle of A is read, and
 * the factor overwrites it. The other triangle is not referenced.
 *
 * @see NativeLibrary
 */
public abstract class POTRF implements LAPACK {

    /**
     * The pure Java implementation. Everything it calls is pure Java as well – the {@code JVM}
     * implementations of other operations, never their dispatching {@code invoke} methods (that may call
     * native code).
     * <p>
     * Recursive, as LAPACK's {@code ?potrf2}: the leading half of the triangle is factorised, the block below
     * it (L) or to its right (U) is solved for with {@link TRSM}, the trailing triangle is updated with
     * {@link SYRK}, and then factorised.
     * <p>
     * For other number types it is not recursive but unblocked and right-looking: for each column (of L, or
     * row of U), the square root of the diagonal element is taken, the elements below it (to the right of it)
     * are divided by that, and the trailing triangle is updated (a symmetric rank 1 update), split over
     * several threads when that is large, see {@link POTRF#THRESHOLD}.
     */
    static final class JVM {

        private static final DivideAndConquer.Divider DIVIDER = Parallelism.CORES.newDivider();

        /**
         * Not recursive, for n from 1 to 4: L(i,j), the same element as U(j,i), is stored in
         * {@code a[offsetA + i * incI + j * incJ]}.
         */
        private static int factorise(final int n, final double[] a, final int offsetA, final int incI, final int incJ) {

            double pivot = a[offsetA];
            if (pivot <= ZERO || Double.isNaN(pivot)) {
                return 1;
            }
            double root0 = Math.sqrt(pivot);
            a[offsetA] = root0;
            if (n == 1) {
                return 0;
            }

            int row1 = offsetA + incI;
            double l10 = a[row1] / root0;
            a[row1] = l10;
            pivot = a[row1 + incJ] - l10 * l10;
            if (pivot <= ZERO || Double.isNaN(pivot)) {
                return 2;
            }
            double root1 = Math.sqrt(pivot);
            a[row1 + incJ] = root1;
            if (n == 2) {
                return 0;
            }

            int row2 = row1 + incI;
            double l20 = a[row2] / root0;
            double l21 = (a[row2 + incJ] - l20 * l10) / root1;
            a[row2] = l20;
            a[row2 + incJ] = l21;
            pivot = a[row2 + 2 * incJ] - l20 * l20 - l21 * l21;
            if (pivot <= ZERO || Double.isNaN(pivot)) {
                return 3;
            }
            double root2 = Math.sqrt(pivot);
            a[row2 + 2 * incJ] = root2;
            if (n == 3) {
                return 0;
            }

            int row3 = row2 + incI;
            double l30 = a[row3] / root0;
            double l31 = (a[row3 + incJ] - l30 * l10) / root1;
            double l32 = (a[row3 + 2 * incJ] - l30 * l20 - l31 * l21) / root2;
            a[row3] = l30;
            a[row3 + incJ] = l31;
            a[row3 + 2 * incJ] = l32;
            pivot = a[row3 + 3 * incJ] - l30 * l30 - l31 * l31 - l32 * l32;
            if (pivot <= ZERO || Double.isNaN(pivot)) {
                return 4;
            }
            a[row3 + 3 * incJ] = Math.sqrt(pivot);

            return 0;
        }

        /**
         * Updates the trailing triangle with the multipliers of column (or row) j, split over several threads
         * when that is large, see {@link POTRF#THRESHOLD}.
         */
        private static <N extends Scalar<N>> void update(final boolean upper, final int n, final N[] a, final int offsetA, final int lda, final N[] multipliers,
                final int j) {
            int chunk = MatrixOperation.chunk(THRESHOLD, (n - j - 1) / 2.0);

            if (n - j - 1 > chunk) {

                DIVIDER.threshold(chunk).divide(j + 1, n, (first, limit) -> JVM.updateColumns(upper, n, a, offsetA, lda, multipliers, j, first, limit));

            } else {

                JVM.updateColumns(upper, n, a, offsetA, lda, multipliers, j, j + 1, n);
            }
        }

        /**
         * Updates the trailing triangle, columns first to limit (exclusive), with the multipliers of column
         * (or row) j. Lower, rows k to n-1 of column k: A(i,k) -= m(i)*conj(m(k)). Upper, rows j+1 to k of
         * column k: A(i,k) -= conj(m(i))*m(k).
         */
        private static <N extends Scalar<N>> void updateColumns(final boolean upper, final int n, final N[] a, final int offsetA, final int lda,
                final N[] multipliers, final int j, final int first, final int limit) {
            for (int k = first; k < limit; k++) {
                int column = offsetA + k * lda;
                if (upper) {
                    N factor = multipliers[k];
                    for (int i = j + 1; i <= k; i++) {
                        a[column + i] = a[column + i].subtract(multipliers[i].conjugate().multiply(factor)).get();
                    }
                } else {
                    AXPY.invoke(a, column, multipliers[k].conjugate().negate().get(), multipliers, 0, k, n);
                }
            }
        }

        /**
         * The pure Java implementation of {@link POTRF#invoke(boolean, int, double[], int, int)}, without
         * argument checks, for n > 0.
         */
        static int invoke(final boolean upper, final int n, final double[] a, final int offsetA, final int lda) {

            if (n <= 4) {
                return JVM.factorise(n, a, offsetA, upper ? lda : 1, upper ? 1 : lda);
            }

            int k = Math.max(1, n / 8) * 4;
            int remaining = n - k;
            int diagonal = offsetA + k + k * lda;

            int info = JVM.invoke(upper, k, a, offsetA, lda);
            if (info != 0) {
                return info;
            }

            if (upper) {
                TRSM.JVM.invoke(true, true, true, false, k, remaining, ONE, a, offsetA, lda, a, offsetA + k * lda, lda);
                SYRK.JVM.invoke(true, true, remaining, k, NEG, a, offsetA + k * lda, lda, ONE, a, diagonal, lda);
            } else {
                TRSM.JVM.invoke(false, false, true, false, remaining, k, ONE, a, offsetA, lda, a, offsetA + k, lda);
                SYRK.JVM.invoke(false, false, remaining, k, NEG, a, offsetA + k, lda, ONE, a, diagonal, lda);
            }

            info = JVM.invoke(upper, remaining, a, diagonal, lda);
            return info == 0 ? 0 : k + info;
        }

        /**
         * The pure Java implementation of
         * {@link POTRF#invoke(boolean, int, Scalar[], int, int, Scalar.Factory, FunctionSet)}, without
         * argument checks, for n > 0.
         */
        static <N extends Scalar<N>> int invoke(final boolean upper, final int n, final N[] a, final int offsetA, final int lda, final Scalar.Factory<N> scalar,
                final FunctionSet<N> function) {

            N[] multipliers = scalar.newArrayInstance(n);
            UnaryFunction<N> sqrt = function.sqrt();

            for (int j = 0; j < n; j++) {

                int diagonal = offsetA + j + j * lda;

                double pivot = a[diagonal].doubleValue();
                if (pivot <= ZERO || Double.isNaN(pivot)) {
                    return j + 1;
                }

                N root = sqrt.invoke(a[diagonal]);
                a[diagonal] = root;

                if (upper) {
                    for (int k = j + 1, index = diagonal + lda; k < n; k++, index += lda) {
                        multipliers[k] = a[index] = a[index].divide(root).get();
                    }
                } else {
                    for (int i = j + 1, index = diagonal + 1; i < n; i++, index++) {
                        multipliers[i] = a[index] = a[index].divide(root).get();
                    }
                }

                JVM.update(upper, n, a, offsetA, lda, multipliers, j);
            }

            return 0;
        }

    }

    /**
     * Native {@code dpotrf}, initialised only when {@link NativeLibrary#isAvailable()}. All arguments are
     * passed by reference, as to any Fortran routine, followed by the length of the character argument.
     */
    static final class Native {

        private static final FunctionDescriptor DESCRIPTOR = FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, JAVA_LONG);

        /**
         * Linked as a critical function, so it is passed the Java array in place, without copying. The JVM
         * can't reach a safepoint (and so can't collect garbage) until the call returns.
         */
        static final MethodHandle DPOTRF_CRITICAL = NativeLibrary.downcall("dpotrf_", DESCRIPTOR, true);
        /**
         * The same function, not linked as critical. It must be passed native memory, but the JVM can reach
         * safepoints during the call.
         */
        static final MethodHandle DPOTRF_OFF_HEAP = NativeLibrary.downcall("dpotrf_", DESCRIPTOR, false);

        private static int invokeCritical(final boolean upper, final int n, final double[] a, final int offsetA, final int lda) {

            MemorySegment segmentA = CBLAS.ofMatrix(a, offsetA, n, n, lda);
            int[] info = new int[1];

            try {
                DPOTRF_CRITICAL.invokeExact(MemorySegment.ofArray(new byte[] { Native.uplo(upper) }), MemorySegment.ofArray(new int[] { n }), segmentA,
                        MemorySegment.ofArray(new int[] { lda }), MemorySegment.ofArray(info), 1L);
            } catch (Throwable cause) {
                throw new ProgrammingError(cause);
            }

            return info[0];
        }

        /**
         * Copies A to native memory, calls {@link #DPOTRF_OFF_HEAP} and copies the factor back. Requires n >
         * 0.
         */
        private static int invokeOffHeap(final boolean upper, final int n, final double[] a, final int offsetA, final int lda) {

            try (Arena arena = Arena.ofConfined()) {

                int copyLDA = CBLAS.leadingDimensionOfCopy(n);

                MemorySegment segmentA = CBLAS.copyOfMatrix(arena, a, offsetA, n, n, lda, copyLDA);
                MemorySegment segmentInfo = arena.allocate(JAVA_INT);
                MemorySegment segmentN = arena.allocateFrom(JAVA_INT, n);
                MemorySegment segmentLDA = arena.allocateFrom(JAVA_INT, copyLDA);

                DPOTRF_OFF_HEAP.invokeExact(arena.allocateFrom(JAVA_BYTE, Native.uplo(upper)), segmentN, segmentA, segmentLDA, segmentInfo, 1L);

                CBLAS.copyBackTriangle(segmentA, copyLDA, a, offsetA, n, lda, upper);

                return segmentInfo.get(JAVA_INT, 0L);

            } catch (RuntimeException | Error cause) {
                throw cause;
            } catch (Throwable cause) {
                throw new ProgrammingError(cause);
            }
        }

        private static byte uplo(final boolean upper) {
            return (byte) (upper ? 'U' : 'L');
        }

        /**
         * Critical, with the Java array in place, or off-heap, with a copy in native memory, when
         * {@link POTRF#isOffHeap(double)}. Requires n > 0.
         */
        static int invoke(final boolean upper, final int n, final double[] a, final int offsetA, final int lda) {
            if (POTRF.isOffHeap(n)) {
                return Native.invokeOffHeap(upper, n, a, offsetA, lda);
            } else {
                return Native.invokeCritical(upper, n, a, offsetA, lda);
            }
        }

    }

    /**
     * The native implementation is used, if there is one, when n*n*n is larger than this. That is about 6
     * times the number of multiply-adds.
     */
    private static final double NATIVE_THRESHOLD = 150_000;

    static final boolean NATIVE = NativeLibrary.isAvailable() && Native.DPOTRF_CRITICAL != null;
    /**
     * The native implementation is linked as a critical function, and passed the Java array in place. A
     * critical call blocks safepoints: garbage collection, in the whole JVM, waits until it returns. Long
     * calls – n*n*n larger than this – are instead passed a copy of the matrix in native memory, and the
     * function is called without blocking safepoints. The copy then costs little compared to the call.
     */
    static double OFF_HEAP_THRESHOLD = 3E9;

    /**
     * The implementation for other number types splits the update of the trailing triangle over several
     * threads when it is larger than this cubed (in multiply-adds). Each part then gets more than half of
     * that.
     */
    static int THRESHOLD = 56;

    /**
     * {@code dpotrf}: A = L*L<sup>T</sup> or A = U<sup>T</sup>*U, the factor overwrites the triangle of A
     * <p>
     * A is column-major, stored in its array from an offset with a leading dimension.
     *
     * @param upper A = U<sup>T</sup>*U, and only the upper triangle is referenced, if true; otherwise A =
     *              L*L<sup>T</sup> and the lower triangle
     * @param n     The order of A
     * @return 0, or k > 0 if the leading minor of order k is not positive definite. The factorisation is then
     *         not completed.
     */
    public static int invoke(final boolean upper, final int n, final double[] a, final int offsetA, final int lda) {

        ArrayOperation.checkArgument("POTRF", "n", n >= 0);
        ArrayOperation.checkArgument("POTRF", "lda", lda >= Math.max(1, n));

        if (n == 0) {
            return 0;
        }

        if (POTRF.isNative(n)) {
            return Native.invoke(upper, n, a, offsetA, lda);
        } else {
            return JVM.invoke(upper, n, a, offsetA, lda);
        }
    }

    /**
     * As {@link #invoke(boolean, int, double[], int, int)}, for other number types: A is Hermitian, and A =
     * L*L<sup>H</sup> or A = U<sup>H</sup>*U. The real parts of the diagonal elements decide whether A is
     * positive definite. There is only a pure Java implementation.
     *
     * @param function Provides the square root
     */
    public static <N extends Scalar<N>> int invoke(final boolean upper, final int n, final N[] a, final int offsetA, final int lda,
            final Scalar.Factory<N> scalar, final FunctionSet<N> function) {

        ArrayOperation.checkArgument("POTRF", "n", n >= 0);
        ArrayOperation.checkArgument("POTRF", "lda", lda >= Math.max(1, n));

        if (n == 0) {
            return 0;
        }

        return JVM.invoke(upper, n, a, offsetA, lda, scalar, function);
    }

    /**
     * Whether to use the native implementation: there is one, and n*n*n is larger than
     * {@link #NATIVE_THRESHOLD}.
     */
    static boolean isNative(final double n) {
        return NATIVE && n * n * n > NATIVE_THRESHOLD;
    }

    /**
     * Whether to call the native implementation with a copy of the matrix in native memory, rather than
     * critically with the Java array in place, see {@link #OFF_HEAP_THRESHOLD}.
     */
    static boolean isOffHeap(final double n) {
        return n * n * n > OFF_HEAP_THRESHOLD;
    }

}
