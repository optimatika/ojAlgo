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

/**
 * LAPACK {@code ?lasq1}: the singular values of an upper bidiagonal n-by-n matrix B, by the differential
 * quotient difference algorithm with shifts (dqds). The singular vectors can't be computed this way – use
 * {@link BDSQR} if they are needed. There is only a pure Java implementation.
 */
public abstract class LASQ1 implements LAPACK {

    /**
     * The pure Java implementation.
     * <p>
     * Works with the squares of the elements of B, scaled: q(i) = d(i)<sup>2</sup> and e(i) =
     * e(i)<sup>2</sup>. They define a unit lower bidiagonal L, with e below the diagonal, and an upper
     * bidiagonal U, with q on the diagonal and ones above it, such that L*U is similar to B<sup>T</sup>*B.
     * Each transform makes L'*U' = U*L - shift*I, without square roots, from one pair of arrays to another.
     * <p>
     * The diagonal elements of U' are its pivots. If none is negative the shift was not larger than the
     * smallest eigenvalue; otherwise the transform is redone with a smaller shift. The last e converges to 0,
     * and the last q plus the sum of the shifts to the smallest eigenvalue of B<sup>T</sup>*B. That is then
     * removed. The matrix is also split where an e is negligible.
     */
    static final class JVM {

        /**
         * What is known about the pivots of a transform. The last one is called 0, the last but one 1...
         */
        private static final class Pivots {

            /**
             * The smallest of the pivots up to and including 0, 1 or 2. Negative if not known.
             */
            double min0 = NEG;
            double min1 = NEG;
            double min2 = NEG;
            /**
             * The smallest of the new e.
             */
            double minE = ZERO;
            double pivot0 = ZERO;
            double pivot1 = ZERO;
            double pivot2 = ZERO;

            Pivots() {
                super();
            }

            void removeLast() {
                min0 = min1;
                min1 = min2;
                min2 = NEG;
                pivot0 = pivot1;
                pivot1 = pivot2;
            }

        }

        /**
         * Relative to the squares of the elements of B, and their sums.
         */
        private static final double NEGLIGIBLE = MACHINE_EPSILON * MACHINE_EPSILON;
        /**
         * The exponent of the largest element of B, as scaled. The square of the sum of a few squares of such
         * elements does not overflow.
         */
        private static final int SCALED_EXPONENT = 240;
        /**
         * Smaller than any significant q, as scaled, and large enough to divide any q by.
         */
        private static final double TINY = Math.scalb(ONE, -500);
        /**
         * The largest number of transforms per singular value, on average. About 3 is normal.
         */
        private static final int TRANSFORMS = 40;

        /**
         * All the singular values, in no particular order, squared and scaled, from q and e.
         *
         * @return null if there were too many transforms
         */
        private static double[] iterate(final double[] initialQ, final double[] initialE) {

            int n = initialQ.length;

            double[] values = new double[n];

            double[] otherQ = new double[n];
            double[] otherE = new double[n];

            // The parts split off, to do later, by the index of their last element
            int[] partFirst = new int[n];
            double[] partSum = new double[n];
            boolean[] partOther = new boolean[n];

            int remaining = TRANSFORMS * n;

            int last = n - 1;
            while (last >= 0) {

                int first = partFirst[last];
                double sum = partSum[last];
                double compensation = ZERO;

                double[] q = partOther[last] ? otherQ : initialQ;
                double[] e = partOther[last] ? otherE : initialE;
                double[] nextQ = partOther[last] ? initialQ : otherQ;
                double[] nextE = partOther[last] ? initialE : otherE;

                Pivots pivots = new Pivots();

                // To be added to the last diagonal element of U*L
                double extra = ZERO;

                while (last >= first) {

                    if (last == first) {
                        values[last] = q[last] + extra + sum;
                        last--;
                        continue;
                    }

                    if (extra == ZERO) {

                        if (JVM.isNegligible(q, e, last - 1, sum)) {
                            values[last] = q[last] + sum;
                            last--;
                            pivots.removeLast();
                            continue;
                        }

                        if (q[last] <= MACHINE_EPSILON * sum && q[last] * e[last - 1] <= NEGLIGIBLE * sum * sum) {
                            // The last off-diagonal element of U*L is negligible, but not e's part of the diagonal
                            values[last] = q[last] + sum;
                            extra = e[last - 1];
                            last--;
                            pivots.removeLast();
                            continue;
                        }

                        if (last == first + 1 || JVM.isNegligible(q, e, last - 2, sum)) {
                            JVM.solve2x2(q, e, last - 1, sum, values);
                            last -= 2;
                            pivots.removeLast();
                            pivots.removeLast();
                            continue;
                        }
                    }

                    if (pivots.minE <= NEGLIGIBLE * (sum + q[first])) {
                        int split = last - 3;
                        while (split >= first && !JVM.isNegligible(q, e, split, sum)) {
                            split--;
                        }
                        if (split >= first) {
                            partFirst[split] = first;
                            partSum[split] = sum;
                            partOther[split] = q == otherQ;
                            first = split + 1;
                        }
                    }

                    if (extra == ZERO && pivots.min0 <= ZERO && 1.5 * q[first] < q[last]) {
                        // The small ones should be last
                        JVM.reverse(q, e, first, last);
                    }

                    double shift = JVM.shift(q, e, first, last, pivots);

                    int failures = 0;
                    while (!JVM.transform(q, e, nextQ, nextE, first, last, shift, extra, pivots)) {
                        failures++;
                        if (shift == ZERO || failures >= remaining) {
                            return null;
                        }
                        shift = failures > 3 ? ZERO : JVM.smallerShift(shift, pivots, failures);
                    }

                    remaining -= failures + 1;
                    if (remaining <= 0) {
                        return null;
                    }

                    extra = ZERO;

                    double newSum = sum + shift;
                    if (shift < sum) {
                        compensation += shift;
                        newSum = sum + compensation;
                        compensation -= newSum - sum;
                    } else {
                        compensation += sum - (newSum - shift);
                    }
                    sum = newSum;

                    double[] tmpQ = q;
                    q = nextQ;
                    nextQ = tmpQ;

                    double[] tmpE = e;
                    e = nextE;
                    nextE = tmpE;
                }
            }

            return values;
        }

        private static boolean isNegligible(final double[] q, final double[] e, final int i, final double sum) {
            return e[i] <= NEGLIGIBLE * (sum + Math.max(q[i], q[i + 1]));
        }

        /**
         * Reverses the order of the elements: the result is the q and e of B<sup>T</sup> with the order of
         * its rows and columns reversed.
         */
        private static void reverse(final double[] q, final double[] e, final int first, final int last) {
            for (int i = first, j = last; i < j; i++, j--) {
                double tmp = q[i];
                q[i] = q[j];
                q[j] = tmp;
            }
            for (int i = first, j = last - 1; i < j; i++, j--) {
                double tmp = e[i];
                e[i] = e[j];
                e[j] = tmp;
            }
        }

        /**
         * An estimate of the smallest eigenvalue of L*U – it may be too large. Generally half of the smallest
         * pivot, and 0 if there are no pivots yet.
         * <p>
         * When the last pivot is the smallest: with the vector z that has z(last) = 1, and B*z = 0 except for
         * its last element, the Rayleigh quotient is q(last) / z<sup>T</sup>*z, and the norm of its residual
         * is that times the square root of a = z<sup>T</sup>*z - 1. The eigenvalue is smaller than the
         * quotient by at most that norm, and by about its square divided by the distance to the next
         * eigenvalue.
         */
        private static double shift(final double[] q, final double[] e, final int first, final int last, final Pivots pivots) {

            if (pivots.min0 <= ZERO) {
                return ZERO;
            }

            if (pivots.min0 != pivots.pivot0) {
                return HALF * pivots.min0;
            }

            double a = ZERO;
            double term = ONE;
            for (int i = last - 1; i >= first && term >= HUNDREDTH * a; i--) {
                term *= e[i] / q[i];
                a += term;
                if (a >= ONE || Double.isNaN(a)) {
                    return HALF * pivots.min0;
                }
            }

            // For the terms left out, and to have it rather too small than too large
            a *= 1.02;

            double quotient = pivots.pivot0 / (ONE + a);
            double residual = quotient * Math.sqrt(a);
            // The quotient for the matrix without its last row and column, somewhat reduced, as the next eigenvalue
            double distance = 0.8 * q[last - 1] / Math.max(ONE, a * q[last - 1] / e[last - 1]) - quotient;

            double reduction = distance > residual ? residual / distance * residual : residual;

            return Math.max(quotient - reduction, QUARTER * pivots.min0);
        }

        /**
         * The shift to try after one that was too large.
         */
        private static double smallerShift(final double shift, final Pivots pivots, final int failures) {

            // When only the last pivot is negative, adding that gives a lower bound
            double largestReduction = pivots.min1 > ZERO ? shift : HALF * shift;

            if (failures < 3 && pivots.min0 > -largestReduction) {
                return (shift + pivots.min0) * (ONE - TWO * MACHINE_EPSILON);
            }

            return QUARTER * shift;
        }

        /**
         * The eigenvalues of the 2-by-2 L*U with the elements i and i+1.
         */
        private static void solve2x2(final double[] q, final double[] e, final int i, final double sum, final double[] values) {

            double larger = Math.max(q[i], q[i + 1]);
            double smaller = Math.min(q[i], q[i + 1]);

            double half = HALF * (larger - smaller + e[i]);
            double first = smaller + half + Math.sqrt(half * half + smaller * e[i]);

            values[i] = first + sum;
            values[i + 1] = (first > ZERO ? smaller * (larger / first) : ZERO) + sum;
        }

        /**
         * L'*U' = U*L - shift*I, for the elements first to last (first < last).
         *
         * @param extra Added to the last pivot
         * @return true if no pivot is negative (or NaN)
         */
        private static boolean transform(final double[] q, final double[] e, final double[] nextQ, final double[] nextE, final int first, final int last,
                final double shift, final double extra, final Pivots pivots) {

            double pivot = q[first] - shift;
            double min = pivot;
            double minE = Double.MAX_VALUE;

            pivots.min2 = NEG;

            for (int i = first; i < last; i++) {

                if (i == last - 2) {
                    pivots.min2 = min;
                    pivots.pivot2 = pivot;
                } else if (i == last - 1) {
                    pivots.min1 = min;
                    pivots.pivot1 = pivot;
                }

                double qi = pivot + e[i];
                double ei = ZERO;

                if (qi > TINY) {
                    double ratio = q[i + 1] / qi;
                    ei = e[i] * ratio;
                    pivot = GEMM.JVM.fma(pivot, ratio, -shift);
                } else {
                    pivot = q[i + 1] - shift;
                }

                nextQ[i] = qi;
                nextE[i] = ei;

                if (i == last - 1) {
                    pivot += extra;
                }

                min = Math.min(min, pivot);
                minE = Math.min(minE, ei);
            }

            nextQ[last] = pivot;

            pivots.min0 = min;
            pivots.pivot0 = pivot;
            pivots.minE = minE;

            return min >= ZERO;
        }

        /**
         * The largest absolute value in B, NaN if any of them is NaN.
         */
        static double largest(final double[] d, final double[] e) {
            int n = d.length;
            double retVal = ZERO;
            for (int i = 0; i < n; i++) {
                retVal = Math.max(retVal, Math.abs(d[i]));
                if (i + 1 < n) {
                    retVal = Math.max(retVal, Math.abs(e[i]));
                }
            }
            return retVal;
        }

        /**
         * The pure Java implementation of {@link LASQ1#invoke(double[], double[])}, without argument checks.
         */
        static void invoke(final double[] d, final double[] e) {

            int n = d.length;

            double largest = JVM.largest(d, e);

            if (n <= 1 || largest == ZERO) {
                Arrays.fill(d, largest);
                return;
            }

            if (!Double.isFinite(largest)) {
                Arrays.fill(d, NaN);
                return;
            }

            int exponent = Math.min(SCALED_EXPONENT - Math.getExponent(largest), 1000);
            double scale = Math.scalb(ONE, exponent);
            double inverse = Math.scalb(ONE, -exponent);

            double[] squaredD = new double[n];
            double[] squaredE = new double[n];
            for (int i = 0; i < n; i++) {
                double scaled = scale * d[i];
                squaredD[i] = scaled * scaled;
                if (i + 1 < n) {
                    scaled = scale * e[i];
                    squaredE[i] = scaled * scaled;
                }
            }

            double[] values = JVM.iterate(squaredD, squaredE);

            if (values == null) {
                BDSQR.JVM.invoke(d, e, RotateColumns.NULL, RotateColumns.NULL, ExchangeColumns.NULL, ExchangeColumns.NULL, NegateColumn.NULL);
                return;
            }

            Arrays.sort(values);
            for (int i = 0; i < n; i++) {
                d[i] = inverse * Math.sqrt(values[n - 1 - i]);
            }
        }

    }

    /**
     * The singular values of B, in descending order, overwrite d. The contents of e may be changed. If B has
     * elements that are not finite, then all the singular values are NaN.
     *
     * @param d The diagonal of B, length n
     * @param e The superdiagonal of B: e[i] = B(i,i+1) for i = 0, ..., n-2, and e[n-1] = 0
     */
    public static void invoke(final double[] d, final double[] e) {

        ArrayOperation.checkArgument("LASQ1", "e", e.length >= d.length);

        JVM.invoke(d, e);
    }

}
