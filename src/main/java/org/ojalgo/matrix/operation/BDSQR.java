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

import static org.ojalgo.function.constant.PrimitiveMath.*;

import java.util.Arrays;

import org.ojalgo.array.operation.ArrayOperation;
import org.ojalgo.scalar.Scalar;
import org.ojalgo.type.context.NumberContext;

/**
 * LAPACK {@code ?bdsqr}: the singular values, and the plane rotations that make the singular vectors, of an
 * upper bidiagonal n-by-n matrix B, by the implicit QR method with shifts:
 *
 * <pre>{@code
 * B = G * diag(s) * H ^ T
 * }</pre>
 *
 * G and H are products of plane rotations, each reported to a {@link RotateColumns} as it is made. Applied
 * from the right to U and V, they make U * G and V * H; when B = Q^T * A * P, starting with U = Q and V = P
 * gives the singular vectors of A. The singular values are made non-negative, negating the corresponding
 * columns of V, and sorted in descending order, exchanging the corresponding columns of U and V. There is
 * only a pure Java implementation.
 */
public abstract class BDSQR implements LAPACK {

    /**
     * The pure Java implementation.
     */
    static final class JVM {

        /**
         * ≈ 1.6E-291
         */
        private static final double TINY = Math.pow(2.0, -966.0);

        private static void doCase1(final double[] s, final double[] e, final int p, final int k, final RotateColumns q2RotR) {

            double f = e[p - 2];
            e[p - 2] = ZERO;

            double tmp, cos, sin;

            for (int j = p - 2; j > k; j--) {

                tmp = STEQR.JVM.hypot(s[j], f);
                cos = s[j] / tmp;
                sin = f / tmp;
                s[j] = tmp;

                q2RotR.rotateColumns(p - 1, j, cos, sin);

                tmp = e[j - 1];
                f = -sin * tmp;
                e[j - 1] = cos * tmp;
            }

            tmp = STEQR.JVM.hypot(s[k], f);
            cos = s[k] / tmp;
            sin = f / tmp;
            s[k] = tmp;

            q2RotR.rotateColumns(p - 1, k, cos, sin);
        }

        private static <N extends Scalar<N>> void doCase1(final N[] s, final N[] e, final int p, final int k, final RotateColumns.Generic<N> q2RotR,
                final N zero) {

            N f = e[p - 2];
            e[p - 2] = zero;

            for (int j = p - 2; j >= k; j--) {

                N tmp = STEQR.JVM.hypot(s[j], f);
                N cos = s[j].divide(tmp).get();
                N sin = f.divide(tmp).get();
                s[j] = tmp;

                q2RotR.rotateColumns(p - 1, j, cos, sin);

                if (j > k) {
                    tmp = e[j - 1];
                    f = sin.negate().multiply(tmp).get();
                    e[j - 1] = cos.multiply(tmp).get();
                }
            }
        }

        private static void doCase2(final double[] s, final double[] e, final int p, final int k, final RotateColumns mtrxQ1) {

            double f = e[k - 1];
            e[k - 1] = ZERO;

            double tmp, cos, sin;

            for (int j = k; j < p; j++) {

                tmp = STEQR.JVM.hypot(s[j], f);
                cos = s[j] / tmp;
                sin = f / tmp;
                s[j] = tmp;

                mtrxQ1.rotateColumns(k - 1, j, cos, sin);

                tmp = e[j];
                f = -sin * tmp;
                e[j] = cos * tmp;
            }
        }

        private static <N extends Scalar<N>> void doCase2(final N[] s, final N[] e, final int p, final int k, final RotateColumns.Generic<N> q1RotR,
                final N zero) {

            N f = e[k - 1];
            e[k - 1] = zero;

            for (int j = k; j < p; j++) {

                N tmp = STEQR.JVM.hypot(s[j], f);
                N cos = s[j].divide(tmp).get();
                N sin = f.divide(tmp).get();
                s[j] = tmp;

                q1RotR.rotateColumns(k - 1, j, cos, sin);

                tmp = e[j];
                f = sin.negate().multiply(tmp).get();
                e[j] = cos.multiply(tmp).get();
            }
        }

        private static void doCase3(final double[] s, final double[] e, final int p, final int k, final RotateColumns q1RotR, final RotateColumns q2RotR) {

            // Calculate the shift.
            final double scale = MAX.invoke(
                    MAX.invoke(MAX.invoke(MAX.invoke(ABS.invoke(s[p - 1]), ABS.invoke(s[p - 2])), ABS.invoke(e[p - 2])), ABS.invoke(s[k])), ABS.invoke(e[k]));

            final double s_p1 = s[p - 1] / scale;
            final double s_p2 = s[p - 2] / scale;
            final double e_p2 = e[p - 2] / scale;

            final double s_k = s[k] / scale;
            final double e_k = e[k] / scale;

            final double b = ((s_p2 + s_p1) * (s_p2 - s_p1) + e_p2 * e_p2) / TWO;
            final double c = s_p1 * e_p2 * (s_p1 * e_p2);

            double shift = ZERO;
            if (NumberContext.compare(b, ZERO) != 0 || NumberContext.compare(c, ZERO) != 0) {
                shift = SQRT.invoke(b * b + c);
                if (b < ZERO) {
                    shift = -shift;
                }
                shift = c / (b + shift);
            }

            double f = (s_k + s_p1) * (s_k - s_p1) + shift;
            double g = s_k * e_k;

            double tmp, cos, sin;

            // Chase zeros.
            for (int j = k; j < p - 1; j++) {

                tmp = STEQR.JVM.hypot(f, g);
                cos = f / tmp;
                sin = g / tmp;

                if (j != k) {
                    e[j - 1] = tmp;
                }

                f = cos * s[j] + sin * e[j];
                e[j] = cos * e[j] - sin * s[j];
                g = sin * s[j + 1];
                s[j + 1] = cos * s[j + 1];

                q2RotR.rotateColumns(j + 1, j, cos, sin);

                tmp = STEQR.JVM.hypot(f, g);
                cos = f / tmp;
                sin = g / tmp;
                s[j] = tmp;

                f = cos * e[j] + sin * s[j + 1];
                s[j + 1] = -sin * e[j] + cos * s[j + 1];
                g = sin * e[j + 1];
                e[j + 1] = cos * e[j + 1];

                q1RotR.rotateColumns(j + 1, j, cos, sin);
            }

            e[p - 2] = f;
        }

        private static <N extends Scalar<N>> void doCase3(final N[] s, final N[] e, final int p, final int k, final RotateColumns.Generic<N> q1RotR,
                final RotateColumns.Generic<N> q2RotR) {

            // Calculate the shift.
            double scale = Math.max(Math.max(Math.max(Math.max(s[p - 1].norm(), s[p - 2].norm()), e[p - 2].norm()), s[k].norm()), e[k].norm());

            Scalar<N> s_p1 = s[p - 1].divide(scale);
            Scalar<N> s_p2 = s[p - 2].divide(scale);
            Scalar<N> e_p2 = e[p - 2].divide(scale);

            Scalar<N> s_k = s[k].divide(scale);
            Scalar<N> e_k = e[k].divide(scale);

            Scalar<N> b = s_p2.add(s_p1).multiply(s_p2.subtract(s_p1)).add(e_p2.multiply(e_p2)).divide(TWO);
            Scalar<N> c = s_p1.multiply(e_p2);
            c = c.multiply(c);

            N f = s_k.add(s_p1).multiply(s_k.subtract(s_p1)).get();
            N g = s_k.multiply(e_k).get();

            if (b.norm() > ZERO || c.norm() > ZERO) {
                Scalar<N> root = STEQR.JVM.sqrt(b.multiply(b).add(c));
                f = f.add(c.divide(b.doubleValue() < ZERO ? b.subtract(root) : b.add(root))).get();
            }

            // Chase zeros.
            for (int j = k; j < p - 1; j++) {

                N tmp = STEQR.JVM.hypot(f, g);
                N cos = f.divide(tmp).get();
                N sin = g.divide(tmp).get();

                if (j != k) {
                    e[j - 1] = tmp;
                }

                f = cos.multiply(s[j]).add(sin.multiply(e[j])).get();
                e[j] = cos.multiply(e[j]).subtract(sin.multiply(s[j])).get();
                g = sin.multiply(s[j + 1]).get();
                s[j + 1] = cos.multiply(s[j + 1]).get();

                q2RotR.rotateColumns(j + 1, j, cos, sin);

                tmp = STEQR.JVM.hypot(f, g);
                cos = f.divide(tmp).get();
                sin = g.divide(tmp).get();
                s[j] = tmp;

                f = cos.multiply(e[j]).add(sin.multiply(s[j + 1])).get();
                s[j + 1] = cos.multiply(s[j + 1]).subtract(sin.multiply(e[j])).get();
                g = sin.multiply(e[j + 1]).get();
                e[j + 1] = cos.multiply(e[j + 1]).get();

                q1RotR.rotateColumns(j + 1, j, cos, sin);
            }

            e[p - 2] = f;
        }

        private static void doCase4(final double[] s, final int k, final NegateColumn q2NegCol, final ExchangeColumns q1XchgCols,
                final ExchangeColumns q2XchgCols) {

            // Make the singular values positive.
            if (s[k] <= ZERO) {
                s[k] = s[k] < ZERO ? -s[k] : ZERO;
                q2NegCol.negateColumn(k);
            }

            final int size = s.length;
            double tmp;

            // Order the singular values.
            for (int iter = k, next = iter + 1; next < size && s[iter] < s[next]; iter++, next++) {

                tmp = s[iter];
                s[iter] = s[next];
                s[next] = tmp;

                q1XchgCols.exchangeColumns(iter, next);
                q2XchgCols.exchangeColumns(iter, next);
            }
        }

        private static <N extends Scalar<N>> void doCase4(final N[] s, final int k, final NegateColumn q2NegCol, final ExchangeColumns q1XchgCols,
                final ExchangeColumns q2XchgCols) {

            // Make the singular values positive.
            if (s[k].doubleValue() < ZERO) {
                s[k] = s[k].negate().get();
                q2NegCol.negateColumn(k);
            }

            // Order the singular values.
            for (int iter = k, next = iter + 1; next < s.length && s[iter].subtract(s[next]).doubleValue() < ZERO; iter++, next++) {

                N tmp = s[iter];
                s[iter] = s[next];
                s[next] = tmp;

                q1XchgCols.exchangeColumns(iter, next);
                q2XchgCols.exchangeColumns(iter, next);
            }
        }

        /**
         * The pure Java implementation of
         * {@link BDSQR#invoke(double[], double[], RotateColumns, RotateColumns, ExchangeColumns, ExchangeColumns, NegateColumn)},
         * without argument checks.
         */
        static void invoke(final double[] s, final double[] e, final RotateColumns q1RotR, final RotateColumns q2RotR, final ExchangeColumns q1XchgCols,
                final ExchangeColumns q2XchgCols, final NegateColumn q2NegCol) {

            if (!Double.isFinite(LASQ1.JVM.largest(s, e))) {
                // The iteration would not converge
                Arrays.fill(s, NaN);
                return;
            }

            int p = s.length;
            while (p > 0) {
                int k, kase;

                // This section of the program inspects for negligible elements in the s and e arrays.
                // On completion the variables kase and k are set as follows:
                //
                // kase = 1 if s[p] and e[k-1] are negligible and k<p => deflate negligible s[p]
                // kase = 2 if s[k] is negligible and k<p => split at negligible s[k]
                // kase = 3 if e[k-1] is negligible, k<p, and s(k)...s(p) are not negligible => perform QR-step
                // kase = 4 if e[p-1] is negligible => convergence

                for (k = p - 2; k >= 0; k--) {
                    if (ABS.invoke(e[k]) <= TINY + MACHINE_EPSILON * (ABS.invoke(s[k]) + ABS.invoke(s[k + 1]))) {
                        e[k] = ZERO;
                        break;
                    }
                }
                if (k == p - 2) {
                    kase = 4;
                } else {
                    int ks;
                    for (ks = p - 1; ks > k; ks--) {
                        final double t = ABS.invoke(e[ks]) + (ks != k + 1 ? ABS.invoke(e[ks - 1]) : ZERO);
                        if (ABS.invoke(s[ks]) <= TINY + MACHINE_EPSILON * t) {
                            s[ks] = ZERO;
                            break;
                        }
                    }
                    if (ks == k) {
                        kase = 3;
                    } else if (ks == p - 1) {
                        kase = 1;
                    } else {
                        kase = 2;
                        k = ks;
                    }
                }
                k++;

                switch (kase) { // Perform the task indicated by kase.

                    // s[p] and e[k-1] are negligible and k<p
                    case 1: // Deflate negligible s[p]

                        JVM.doCase1(s, e, p, k, q2RotR);
                        break;

                    // s[k] is negligible and k<p
                    case 2: // Split at negligible s[k]

                        JVM.doCase2(s, e, p, k, q1RotR);
                        break;

                    // e[k-1] is negligible, k<p, and s(k)...s(p) are not negligible
                    case 3: // Perform QR-step.

                        JVM.doCase3(s, e, p, k, q1RotR, q2RotR);
                        break;

                    // e[p-1] is negligible
                    case 4: // Convergence

                        JVM.doCase4(s, k, q2NegCol, q1XchgCols, q2XchgCols);
                        p--;
                        break;

                    // Should never happen
                    default:

                        throw new IllegalStateException();

                } // switch
            } // while
        }

        /**
         * The pure Java implementation of
         * {@link BDSQR#invoke(Scalar[], Scalar[], RotateColumns.Generic, RotateColumns.Generic, ExchangeColumns, ExchangeColumns, NegateColumn, Scalar.Factory)},
         * without argument checks.
         */
        static <N extends Scalar<N>> void invoke(final N[] s, final N[] e, final RotateColumns.Generic<N> q1RotR, final RotateColumns.Generic<N> q2RotR,
                final ExchangeColumns q1XchgCols, final ExchangeColumns q2XchgCols, final NegateColumn q2NegCol, final Scalar.Factory<N> scalar) {

            double largest = ZERO;
            for (int i = 0; i < s.length; i++) {
                largest = Math.max(largest, Math.max(s[i].norm(), e[i].norm()));
            }
            if (!Double.isFinite(largest)) {
                // The iteration would not converge
                Arrays.fill(s, scalar.cast(NaN));
                return;
            }

            N zero = scalar.zero().get();
            double epsilon = scalar.epsilon();

            int p = s.length;
            while (p > 0) {

                // The block k, ..., p-1, with no negligible superdiagonal element, is the one to work on
                int k = p - 1;
                while (k > 0 && e[k - 1].norm() > TINY + epsilon * (s[k - 1].norm() + s[k].norm())) {
                    k--;
                }
                if (k > 0) {
                    e[k - 1] = zero;
                }

                if (k == p - 1) { // Convergence

                    JVM.doCase4(s, k, q2NegCol, q1XchgCols, q2XchgCols);
                    p--;

                } else {

                    int ks = p - 1;
                    while (ks >= k && s[ks].norm() > TINY + epsilon * (e[ks].norm() + (ks > k ? e[ks - 1].norm() : ZERO))) {
                        ks--;
                    }
                    if (ks >= k) {
                        s[ks] = zero;
                    }

                    if (ks < k) { // Perform QR-step

                        JVM.doCase3(s, e, p, k, q1RotR, q2RotR);

                    } else if (ks == p - 1) { // Deflate negligible s[p-1]

                        JVM.doCase1(s, e, p, k, q2RotR, zero);

                    } else { // Split at negligible s[ks]

                        JVM.doCase2(s, e, p, ks + 1, q1RotR, zero);
                    }
                }
            }
        }

    }

    /**
     * The singular values of B overwrite d, and e is overwritten. Each plane rotation, combining the columns
     * low and high of U or V, is reported to the {@link RotateColumns} of that matrix:
     *
     * <pre>{@code
     * z(low) := cos * z(low) - sin * z(high)
     * z(high) := sin * z(low) + cos * z(high)
     * }</pre>
     *
     * The singular vectors for d[j] are column j of U and of V.
     * <p>
     * If B has elements that are not finite, then all the singular values are NaN, and nothing is reported.
     *
     * @param d          The diagonal of B, length n
     * @param e          The superdiagonal of B: e[i] = B(i,i+1) for i = 0, ..., n-2, and e[n-1] = 0
     * @param rotationsU Receives the plane rotations of U, {@link RotateColumns#NULL} if not needed
     * @param rotationsV Receives the plane rotations of V, {@link RotateColumns#NULL} if not needed
     * @param exchangeU  Exchanges two columns of U, {@link ExchangeColumns#NULL} if not needed
     * @param exchangeV  Exchanges two columns of V, {@link ExchangeColumns#NULL} if not needed
     * @param negateV    Negates a column of V, {@link NegateColumn#NULL} if not needed
     */
    public static void invoke(final double[] d, final double[] e, final RotateColumns rotationsU, final RotateColumns rotationsV,
            final ExchangeColumns exchangeU, final ExchangeColumns exchangeV, final NegateColumn negateV) {

        ArrayOperation.checkArgument("BDSQR", "e", e.length >= d.length);

        JVM.invoke(d, e, rotationsU, rotationsV, exchangeU, exchangeV, negateV);
    }

    /**
     * As
     * {@link #invoke(double[], double[], RotateColumns, RotateColumns, ExchangeColumns, ExchangeColumns, NegateColumn)},
     * calculated in some other number type, to the precision given by its {@link Scalar.Factory#epsilon()}.
     * The elements of B must be real.
     */
    public static <N extends Scalar<N>> void invoke(final N[] d, final N[] e, final RotateColumns.Generic<N> rotationsU,
            final RotateColumns.Generic<N> rotationsV, final ExchangeColumns exchangeU, final ExchangeColumns exchangeV, final NegateColumn negateV,
            final Scalar.Factory<N> scalar) {

        ArrayOperation.checkArgument("BDSQR", "e", e.length >= d.length);

        JVM.invoke(d, e, rotationsU, rotationsV, exchangeU, exchangeV, negateV, scalar);
    }

}
