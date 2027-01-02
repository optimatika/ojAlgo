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
import static org.ojalgo.function.constant.PrimitiveMath.ONE;
import static org.ojalgo.function.constant.PrimitiveMath.ZERO;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.util.Arrays;
import java.util.Objects;

import org.ojalgo.ProgrammingError;
import org.ojalgo.array.operation.ArrayOperation;
import org.ojalgo.array.operation.NativeLibrary;
import org.ojalgo.scalar.Scalar;

/**
 * LAPACK {@code ?syevd}, for the lower triangle: all eigenvalues, and optionally the eigenvectors, of a
 * symmetric n-by-n matrix A:
 *
 * <pre>{@code
 * A = Z * diag(w) * Z ^ T
 * }</pre>
 *
 * Z is orthogonal, and the eigenvalues w are in ascending order. Only the lower triangle of A is read. The
 * native implementation is divide and conquer. The pure Java implementation reduces A to tridiagonal form
 * ({@link SYTRD}), forms Q ({@link ORGTR}) and diagonalises the tridiagonal matrix by the implicit QL method
 * ({@link STEQR}), with the plane rotations collected and applied many at a time to Q. For other number types
 * A is Hermitian and Z unitary; there is only a pure Java implementation for those.
 *
 * @see NativeLibrary
 */
public abstract class SYEVD implements LAPACK {

    /**
     * The pure Java implementations. Everything they call is pure Java as well – the {@code JVM}
     * implementations of other operations, never their dispatching {@code invoke} methods (that may call
     * native code).
     */
    static final class JVM {

        /**
         * Exchanges columns i and j of the n-by-n matrix A.
         */
        private static void exchange(final int n, final double[] a, final int offsetA, final int lda, final int i, final int j) {
            int colI = offsetA + i * lda;
            int colJ = offsetA + j * lda;
            for (int r = 0; r < n; r++) {
                double tmp = a[colI + r];
                a[colI + r] = a[colJ + r];
                a[colJ + r] = tmp;
            }
        }

        private static <N extends Scalar<N>> void exchange(final int n, final N[] a, final int offsetA, final int lda, final int i, final int j) {
            int colI = offsetA + i * lda;
            int colJ = offsetA + j * lda;
            for (int r = 0; r < n; r++) {
                N tmp = a[colI + r];
                a[colI + r] = a[colJ + r];
                a[colJ + r] = tmp;
            }
        }

        /**
         * Applies the plane rotation of columns low and high, as reported by {@link STEQR}, to the n-by-n
         * matrix A.
         */
        private static void rotate(final int n, final double[] a, final int offsetA, final int lda, final int low, final int high, final double cos,
                final double sin) {
            int colL = offsetA + low * lda;
            int colH = offsetA + high * lda;
            for (int r = 0; r < n; r++) {
                double oldL = a[colL + r];
                double oldH = a[colH + r];
                a[colL + r] = cos * oldL - sin * oldH;
                a[colH + r] = cos * oldH + sin * oldL;
            }
        }

        private static <N extends Scalar<N>> void rotate(final int n, final N[] a, final int offsetA, final int lda, final int low, final int high, final N cos,
                final N sin) {
            int colL = offsetA + low * lda;
            int colH = offsetA + high * lda;
            for (int r = 0; r < n; r++) {
                N oldL = a[colL + r];
                N oldH = a[colH + r];
                a[colL + r] = cos.multiply(oldL).subtract(sin.multiply(oldH)).get();
                a[colH + r] = cos.multiply(oldH).add(sin.multiply(oldL)).get();
            }
        }

        /**
         * Reduces A to a real tridiagonal matrix, its diagonal and subdiagonal, and, with the eigenvectors,
         * overwrites A with the unitary Q of that reduction. A unitary diagonal scaling makes the tridiagonal
         * matrix real; its phases are applied to the columns of Q.
         */
        private static <N extends Scalar<N>> void tridiagonalise(final boolean vectors, final int n, final N[] a, final int offsetA, final int lda,
                final N[] diagonal, final N[] subdiagonal, final Scalar.Factory<N> scalar) {

            N zero = scalar.zero().get();

            N[] tau = scalar.newArrayInstance(n);
            Arrays.fill(subdiagonal, zero);
            Arrays.fill(tau, zero);

            SYTRD.JVM.invoke(n, a, offsetA, lda, diagonal, 0, subdiagonal, 0, tau, 0, scalar);

            // The phases p(j), p(0) = 1, with conj(p(j+1)) * subdiagonal(j) * p(j) real
            N[] phases = null;
            for (int j = 0; j < n - 1; j++) {
                Scalar<N> phase = subdiagonal[j].normalised();
                if (!phase.subtract(scalar.cast(phase.doubleValue())).isSmall(ONE)) {
                    subdiagonal[j] = subdiagonal[j].divide(phase).get();
                    if (j + 2 < n) {
                        subdiagonal[j + 1] = subdiagonal[j + 1].multiply(phase).get();
                    }
                    if (phases == null) {
                        phases = scalar.newArrayInstance(n);
                    }
                    phases[j + 1] = phase.get();
                }
            }

            if (vectors) {

                ORGTR.JVM.invoke(n, a, offsetA, lda, tau, 0, scalar);

                if (phases != null) {
                    for (int j = 1; j < n; j++) {
                        N phase = phases[j];
                        if (phase != null) {
                            for (int i = 0, index = offsetA + j * lda; i < n; i++, index++) {
                                a[index] = a[index].multiply(phase).get();
                            }
                        }
                    }
                }
            }
        }

        /**
         * The pure Java implementation of
         * {@link SYEVD#invoke(boolean, int, double[], int, int, double[], int)}, without argument checks, for
         * n > 0.
         */
        static int invoke(final boolean vectors, final int n, final double[] a, final int offsetA, final int lda, final double[] w, final int offsetW) {

            double[] e = new double[n];
            double[] tau = new double[n];

            SYTRD.JVM.invoke(n, a, offsetA, lda, w, offsetW, e, 0, tau, 0);

            double[] d = Arrays.copyOfRange(w, offsetW, offsetW + n);

            if (vectors) {
                ORGTR.JVM.invoke(n, a, offsetA, lda, tau, 0);
                if (n > BATCH_THRESHOLD) {
                    RotationBatch rotations = new RotationBatch(n, n, a, offsetA, lda, false);
                    STEQR.JVM.invoke(d, e, rotations);
                    rotations.flush();
                } else {
                    STEQR.JVM.invoke(d, e, (low, high, cos, sin) -> JVM.rotate(n, a, offsetA, lda, low, high, cos, sin));
                }
            } else {
                STEQR.JVM.invoke(d, e, RotateColumns.NULL);
            }

            // Ascending, with the eigenvectors following
            for (int i = 0; i < n - 1; i++) {
                int k = i;
                double min = d[i];
                for (int j = i + 1; j < n; j++) {
                    if (d[j] < min) {
                        k = j;
                        min = d[j];
                    }
                }
                if (k != i) {
                    d[k] = d[i];
                    d[i] = min;
                    if (vectors) {
                        JVM.exchange(n, a, offsetA, lda, i, k);
                    }
                }
            }

            System.arraycopy(d, 0, w, offsetW, n);

            return 0;
        }

        /**
         * The pure Java implementation of
         * {@link SYEVD#invoke(boolean, int, Scalar[], int, int, double[], int, Scalar.Factory)}, without
         * argument checks, for n > 0.
         */
        static <N extends Scalar<N>> int invoke(final boolean vectors, final int n, final N[] a, final int offsetA, final int lda, final double[] w,
                final int offsetW, final Scalar.Factory<N> scalar) {

            N[] diagonal = scalar.newArrayInstance(n);
            N[] subdiagonal = scalar.newArrayInstance(n);

            JVM.tridiagonalise(vectors, n, a, offsetA, lda, diagonal, subdiagonal, scalar);

            double[] d = new double[n];
            double[] e = new double[n];
            for (int j = 0; j < n; j++) {
                d[j] = diagonal[j].doubleValue();
                e[j] = subdiagonal[j].doubleValue();
            }

            STEQR.JVM.invoke(d, e,
                    vectors ? (low, high, cos, sin) -> JVM.rotate(n, a, offsetA, lda, low, high, scalar.cast(cos), scalar.cast(sin)) : RotateColumns.NULL);

            // Ascending, with the eigenvectors following
            for (int i = 0; i < n - 1; i++) {
                int k = i;
                double min = d[i];
                for (int j = i + 1; j < n; j++) {
                    if (d[j] < min) {
                        k = j;
                        min = d[j];
                    }
                }
                if (k != i) {
                    d[k] = d[i];
                    d[i] = min;
                    if (vectors) {
                        JVM.exchange(n, a, offsetA, lda, i, k);
                    }
                }
            }

            System.arraycopy(d, 0, w, offsetW, n);

            return 0;
        }

        /**
         * The pure Java implementation of
         * {@link SYEVD#invoke(boolean, int, Scalar[], int, int, Scalar[], int, Scalar.Factory)}, without
         * argument checks, for n > 0.
         */
        static <N extends Scalar<N>> int invoke(final boolean vectors, final int n, final N[] a, final int offsetA, final int lda, final N[] w,
                final int offsetW, final Scalar.Factory<N> scalar) {

            N[] d = scalar.newArrayInstance(n);
            N[] e = scalar.newArrayInstance(n);

            JVM.tridiagonalise(vectors, n, a, offsetA, lda, d, e, scalar);

            STEQR.JVM.invoke(d, e, vectors ? (low, high, cos, sin) -> JVM.rotate(n, a, offsetA, lda, low, high, cos, sin) : (low, high, cos, sin) -> {},
                    scalar);

            // Ascending, with the eigenvectors following
            for (int i = 0; i < n - 1; i++) {
                int k = i;
                for (int j = i + 1; j < n; j++) {
                    if (d[j].subtract(d[k]).doubleValue() < ZERO) {
                        k = j;
                    }
                }
                if (k != i) {
                    N min = d[k];
                    d[k] = d[i];
                    d[i] = min;
                    if (vectors) {
                        JVM.exchange(n, a, offsetA, lda, i, k);
                    }
                }
            }

            System.arraycopy(d, 0, w, offsetW, n);

            return 0;
        }

    }

    /**
     * Native {@code dsyevd}, initialised only when {@link NativeLibrary#isAvailable()}. All arguments are
     * passed by reference, as to any Fortran routine, followed by the lengths of the character arguments. It
     * is not linked as critical: it is passed a copy of the matrix in native memory, and the JVM can reach
     * safepoints (and collect garbage) during the call.
     */
    static final class Native {

        static final MethodHandle DSYEVD_OFF_HEAP = NativeLibrary.downcall("dsyevd_", FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS,
                ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, JAVA_LONG, JAVA_LONG), false);

        /**
         * Copies A to native memory, asks {@link #DSYEVD_OFF_HEAP} for the optimal workspace sizes, calls it,
         * and copies the eigenvalues, and the eigenvectors if computed, back. Requires n > 0.
         */
        static int invoke(final boolean vectors, final int n, final double[] a, final int offsetA, final int lda, final double[] w, final int offsetW) {
            return Native.invoke(vectors, n, a, offsetA, lda, w, offsetW, a, offsetA, lda);
        }

        /**
         * As {@link #invoke(boolean, int, double[], int, int, double[], int)}, with the eigenvectors, if
         * computed, copied to Z instead of back to A.
         */
        static int invoke(final boolean vectors, final int n, final double[] a, final int offsetA, final int lda, final double[] w, final int offsetW,
                final double[] z, final int offsetZ, final int ldz) {

            Objects.checkFromIndexSize(offsetW, n, w.length);

            try (Arena arena = Arena.ofConfined()) {

                int copyLDA = CBLAS.leadingDimensionOfCopy(n);

                MemorySegment segmentJobz = arena.allocateFrom(JAVA_BYTE, (byte) (vectors ? 'V' : 'N'));
                MemorySegment segmentUplo = arena.allocateFrom(JAVA_BYTE, (byte) 'L');
                MemorySegment segmentN = arena.allocateFrom(JAVA_INT, n);
                MemorySegment segmentA = CBLAS.copyOfMatrix(arena, a, offsetA, n, n, lda, copyLDA);
                MemorySegment segmentLDA = arena.allocateFrom(JAVA_INT, copyLDA);
                MemorySegment segmentW = arena.allocate(JAVA_DOUBLE, n);
                MemorySegment segmentInfo = arena.allocate(JAVA_INT);

                MemorySegment query = arena.allocate(JAVA_DOUBLE);
                MemorySegment queryInt = arena.allocate(JAVA_INT);
                MemorySegment minusOne = arena.allocateFrom(JAVA_INT, -1);
                DSYEVD_OFF_HEAP.invokeExact(segmentJobz, segmentUplo, segmentN, segmentA, segmentLDA, segmentW, query, minusOne, queryInt, minusOne,
                        segmentInfo, 1L, 1L);
                int lwork = Math.max(1, (int) query.get(JAVA_DOUBLE, 0L));
                int liwork = Math.max(1, queryInt.get(JAVA_INT, 0L));

                DSYEVD_OFF_HEAP.invokeExact(segmentJobz, segmentUplo, segmentN, segmentA, segmentLDA, segmentW, arena.allocate(JAVA_DOUBLE, lwork),
                        arena.allocateFrom(JAVA_INT, lwork), arena.allocate(JAVA_INT, liwork), arena.allocateFrom(JAVA_INT, liwork), segmentInfo, 1L, 1L);

                int info = segmentInfo.get(JAVA_INT, 0L);

                if (vectors) {
                    CBLAS.copyBackMatrix(segmentA, copyLDA, z, offsetZ, n, n, ldz);
                }
                MemorySegment.copy(segmentW, JAVA_DOUBLE, 0L, w, offsetW, n);

                return info;

            } catch (RuntimeException | Error cause) {
                throw cause;
            } catch (Throwable cause) {
                throw new ProgrammingError(cause);
            }
        }

    }

    /**
     * The Java implementation collects the plane rotations, and applies many at a time to the eigenvectors,
     * when n is larger than this.
     */
    private static final int BATCH_THRESHOLD = 60;
    /**
     * The native implementation is not used when n is larger than this and the eigenvectors are computed: the
     * pure Java implementation then is faster. Measured with Accelerate.
     */
    private static final int NATIVE_LIMIT = 3_000;
    /**
     * The native implementation is not used when n is larger than this and only the eigenvalues are computed:
     * the pure Java implementation then is faster. Measured with Accelerate.
     */
    private static final int NATIVE_LIMIT_VALUES = 2_000;
    /**
     * The native implementation is used, if there is one, when n*n*n is larger than this and the eigenvectors
     * are computed.
     */
    private static final double NATIVE_THRESHOLD = 750_000;
    /**
     * The native implementation is used, if there is one, when n*n*n is larger than this and only the
     * eigenvalues are computed: from n = 152. Measured with Accelerate, the native implementation then is
     * faster than the pure Java implementation – about 1.8 times as fast at n = 500.
     */
    private static final double NATIVE_THRESHOLD_VALUES = 3_500_000;

    static final boolean NATIVE = NativeLibrary.isAvailable() && Native.DSYEVD_OFF_HEAP != null;

    /**
     * {@code dsyevd} with UPLO = 'L'
     * <p>
     * A is column-major, stored in its array from an offset with a leading dimension; its upper triangle is
     * not referenced. The eigenvalues w(i), i = 1, ..., n, in ascending order, are stored in
     * {@code w[offsetW + i - 1]}. With the eigenvectors, column i of Z, for w(i), overwrites column i of A;
     * otherwise A is destroyed.
     *
     * @param vectors The eigenvectors are computed if true, otherwise the eigenvalues only
     * @param n       The order of A
     * @return 0, or i > 0 if the algorithm failed to converge
     */
    public static int invoke(final boolean vectors, final int n, final double[] a, final int offsetA, final int lda, final double[] w, final int offsetW) {

        ArrayOperation.checkArgument("SYEVD", "n", n >= 0);
        ArrayOperation.checkArgument("SYEVD", "lda", lda >= Math.max(1, n));

        if (n == 0) {
            return 0;
        }

        if (SYEVD.isNative(vectors, n)) {
            return Native.invoke(vectors, n, a, offsetA, lda, w, offsetW);
        } else {
            return JVM.invoke(vectors, n, a, offsetA, lda, w, offsetW);
        }
    }

    /**
     * As {@link #invoke(boolean, int, double[], int, int, double[], int)}, but A is not changed: the
     * eigenvectors, if computed, are written to Z, column-major from an offset with a leading dimension. Z is
     * also workspace; with the eigenvalues only, its contents are unspecified. Z may be A.
     */
    public static int invoke(final boolean vectors, final int n, final double[] a, final int offsetA, final int lda, final double[] w, final int offsetW,
            final double[] z, final int offsetZ, final int ldz) {

        ArrayOperation.checkArgument("SYEVD", "n", n >= 0);
        ArrayOperation.checkArgument("SYEVD", "lda", lda >= Math.max(1, n));
        ArrayOperation.checkArgument("SYEVD", "ldz", ldz >= Math.max(1, n));

        if (n == 0) {
            return 0;
        }

        if (SYEVD.isNative(vectors, n)) {
            return Native.invoke(vectors, n, a, offsetA, lda, w, offsetW, z, offsetZ, ldz);
        }

        if (z != a || offsetZ != offsetA || ldz != lda) {
            for (int j = 0; j < n; j++) {
                System.arraycopy(a, offsetA + j + j * lda, z, offsetZ + j + j * ldz, n - j);
            }
        }

        return JVM.invoke(vectors, n, z, offsetZ, ldz, w, offsetW);
    }

    /**
     * As {@link #invoke(boolean, int, double[], int, int, double[], int)}, for other number types: A is
     * Hermitian, Z unitary, and the eigenvalues are real. There is only a pure Java implementation.
     */
    public static <N extends Scalar<N>> int invoke(final boolean vectors, final int n, final N[] a, final int offsetA, final int lda, final double[] w,
            final int offsetW, final Scalar.Factory<N> scalar) {

        ArrayOperation.checkArgument("SYEVD", "n", n >= 0);
        ArrayOperation.checkArgument("SYEVD", "lda", lda >= Math.max(1, n));

        if (n == 0) {
            return 0;
        }

        return JVM.invoke(vectors, n, a, offsetA, lda, w, offsetW, scalar);
    }

    /**
     * As {@link #invoke(boolean, int, Scalar[], int, int, double[], int, Scalar.Factory)}, with the
     * tridiagonal matrix diagonalised, and the eigenvalues returned, in the number type of A. For number
     * types more accurate than double the eigenvalues and eigenvectors are then that accurate too.
     */
    public static <N extends Scalar<N>> int invoke(final boolean vectors, final int n, final N[] a, final int offsetA, final int lda, final N[] w,
            final int offsetW, final Scalar.Factory<N> scalar) {

        ArrayOperation.checkArgument("SYEVD", "n", n >= 0);
        ArrayOperation.checkArgument("SYEVD", "lda", lda >= Math.max(1, n));

        if (n == 0) {
            return 0;
        }

        return JVM.invoke(vectors, n, a, offsetA, lda, w, offsetW, scalar);
    }

    /**
     * Whether to use the native implementation: there is one, n*n*n is larger than {@link #NATIVE_THRESHOLD},
     * and n not larger than {@link #NATIVE_LIMIT}, when the eigenvectors are computed.
     * {@link #NATIVE_THRESHOLD_VALUES} and {@link #NATIVE_LIMIT_VALUES} when only the eigenvalues are.
     */
    public static boolean isNative(final boolean vectors, final double n) {
        return NATIVE && n * n * n > (vectors ? NATIVE_THRESHOLD : NATIVE_THRESHOLD_VALUES) && n <= (vectors ? NATIVE_LIMIT : NATIVE_LIMIT_VALUES);
    }

}
