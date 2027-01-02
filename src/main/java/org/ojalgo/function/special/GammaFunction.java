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
package org.ojalgo.function.special;

import static org.ojalgo.function.constant.PrimitiveMath.*;

import org.ojalgo.function.constant.ComplexMath;
import org.ojalgo.scalar.ComplexNumber;

public abstract class GammaFunction {

    public static abstract class Incomplete extends GammaFunction {

        /**
         * The finite sums of the integer variants are multiplied by {@code Math.exp(-limit)}, which loses
         * precision when the limit is larger than about 708, and is 0 from about 745. With limits larger than
         * this, and n not larger than {@link #LARGE_ARGUMENT}, the lower function equals {@code gamma(n)} to
         * double precision.
         */
        private static final double LARGE_LIMIT = 700.0;

        public static ComplexNumber lower(final ComplexNumber z, final double limit) {
            // TODO Implement it!
            return ComplexNumber.NaN;
        }

        public static double lower(final double x, final double limit) {

            if (limit < ZERO) {
                return Incomplete.lowerNegativeLimit(x, limit);
            }

            if (limit > Math.abs(x) + ONE) {
                if (x > LARGE_ARGUMENT) {
                    return Math.exp(Logarithmic.gamma(x) + Math.log(Regularized.lower(x, limit)));
                }
                return GammaFunction.gamma(x) - Incomplete.upper(x, limit);
            }

            double exponent = (x * Math.log(limit)) - limit;

            if (x > LARGE_ARGUMENT) {
                if (exponent - Math.log(x) > LARGE_EXPONENT) {
                    return POSITIVE_INFINITY;
                }
                return Math.exp(exponent + Math.log(Incomplete.series(x, limit)));
            }

            return Math.exp(exponent) * Incomplete.series(x, limit);
        }

        public static double lower(final int n, final double limit) {

            if (n > LARGE_ARGUMENT) {
                return Incomplete.lower((double) n, limit);
            }

            if (limit > LARGE_LIMIT) {
                return MissingMath.factorial(n - 1);
            }

            double incr = ONE, sum = ONE;
            for (int k = 1; k < n; k++) {
                incr *= (limit / k);
                sum += incr;
            }

            return (ONE - (sum * Math.exp(-limit))) * MissingMath.factorial(n - 1);
        }

        public static ComplexNumber upper(final ComplexNumber z, final double limit) {
            // TODO Implement it!
            return ComplexNumber.NaN;
        }

        public static double upper(final double x, final double limit) {

            if (limit <= Math.abs(x) + ONE || Double.isNaN(limit) || Double.isNaN(x)) {
                if (x > LARGE_ARGUMENT && limit >= ZERO) {
                    return Math.exp(Logarithmic.gamma(x) + Math.log(Regularized.upper(x, limit)));
                }
                return GammaFunction.gamma(x) - Incomplete.lower(x, limit);
            }

            if (Double.isInfinite(limit)) {
                return ZERO;
            }

            double exponent = (x * Math.log(limit)) - limit;

            if (x > LARGE_ARGUMENT) {
                return Math.exp(exponent - Math.log(Incomplete.fraction(x, limit)));
            }

            return Math.exp(exponent) / Incomplete.fraction(x, limit);
        }

        public static double upper(final int n, final double limit) {

            if (n > LARGE_ARGUMENT || limit > LARGE_LIMIT) {
                return Incomplete.upper((double) n, limit);
            }

            double incr = ONE, sum = ONE;
            for (int k = 1; k < n; k++) {
                incr *= (limit / k);
                sum += incr;
            }

            return sum * Math.exp(-limit) * MissingMath.factorial(n - 1);
        }

        /**
         * The continued fraction for the upper function, for limits larger than x + 1. The number of terms
         * needed grows with the square root of x.
         *
         * @see "https://dlmf.nist.gov/8.9#E2"
         */
        private static double fraction(final double x, final double limit) {

            int terms = (int) Math.max(HUNDRED, FOUR * Math.sqrt(Math.min(Math.abs(x), HUGE_ARGUMENT)));

            double retVal = limit + ((2 * terms) + 1) - x;
            for (int i = terms; i > 0; i--) {
                retVal = (limit + (2 * i) - ONE - x) - ((i * (i - x)) / retVal);
            }

            return retVal;
        }

        /**
         * With a negative limit the result is real only if x is an integer, otherwise this returns NaN. For
         * positive x all terms of this series are positive, so there is no cancellation.
         *
         * @see "https://dlmf.nist.gov/8.7#E1"
         */
        private static double lowerNegativeLimit(final double x, final double limit) {

            double power = ONE;
            double term = ONE / x;

            double sum = term;
            for (int i = 1; Math.abs(term) > Math.abs(sum) * MACHINE_EPSILON; i++) {
                power *= -limit / i;
                term = power / (x + i);
                sum += term;
            }

            return Math.pow(limit, x) * sum;
        }

        /**
         * The series for the lower function, for limits up to x + 1.
         *
         * @see "https://dlmf.nist.gov/8.7#E1"
         */
        private static double series(final double x, final double limit) {

            double term = ONE / x;

            double retVal = term;
            for (int i = 1; Math.abs(term) > Math.abs(retVal) * MACHINE_EPSILON; i++) {
                term *= limit / (x + i);
                retVal += term;
            }

            return retVal;
        }

    }

    public static abstract class Logarithmic extends GammaFunction {

        public static ComplexNumber gamma(final ComplexNumber z) {
            return GammaFunction.LanczosApproximation.logarithmic(z);
        }

        public static double gamma(final double x) {
            return GammaFunction.LanczosApproximation.logarithmic(x);
        }

        public static double gamma(final int n) {
            if (n > 171) {
                // (n-1)! overflows double
                return GammaFunction.LanczosApproximation.logarithmic(n);
            }
            return Math.log(GammaFunction.gamma(n));
        }

    }

    public static abstract class Regularized extends GammaFunction {

        public static ComplexNumber lower(final ComplexNumber z, final double limit) {
            return GammaFunction.Incomplete.lower(z, limit).divide(GammaFunction.gamma(z));
        }

        public static double lower(final double x, final double limit) {

            if (x > HUGE_ARGUMENT) {
                return (ONE + Regularized.normal(x, limit)) / TWO;
            }

            if (x > LARGE_ARGUMENT && limit >= ZERO) {
                if (limit > x + ONE) {
                    return ONE - Regularized.upper(x, limit);
                }
                return Regularized.factor(x, limit) * Incomplete.series(x, limit);
            }

            return GammaFunction.Incomplete.lower(x, limit) / GammaFunction.gamma(x);
        }

        public static double lower(final int n, final double limit) {
            if (n > LARGE_ARGUMENT) {
                return Regularized.lower((double) n, limit);
            }
            return GammaFunction.Incomplete.lower(n, limit) / GammaFunction.gamma(n);
        }

        public static ComplexNumber upper(final ComplexNumber z, final double limit) {
            return GammaFunction.Incomplete.upper(z, limit).divide(GammaFunction.gamma(z));
        }

        public static double upper(final double x, final double limit) {

            if (x > HUGE_ARGUMENT) {
                return (ONE - Regularized.normal(x, limit)) / TWO;
            }

            if (x > LARGE_ARGUMENT && limit >= ZERO) {
                if (limit > x + ONE) {
                    return Regularized.factor(x, limit) / Incomplete.fraction(x, limit);
                }
                return ONE - Regularized.lower(x, limit);
            }

            return GammaFunction.Incomplete.upper(x, limit) / GammaFunction.gamma(x);
        }

        public static double upper(final int n, final double limit) {
            if (n > LARGE_ARGUMENT) {
                return Regularized.upper((double) n, limit);
            }
            return GammaFunction.Incomplete.upper(n, limit) / GammaFunction.gamma(n);
        }

        /**
         * {@code limit^x * exp(-limit) / gamma(x)} for large x, using Stirling's series for the gamma
         * function, arranged so that nothing overflows, and so that there is no cancellation when the limit
         * is close to x.
         *
         * @see "https://dlmf.nist.gov/5.11#E1"
         */
        private static double factor(final double x, final double limit) {

            if (Double.isInfinite(limit)) {
                return ZERO;
            }

            double difference = (limit - x) / x;
            double squared = x * x;
            double correction = ((((ONE / (1260 * squared)) - (ONE / 360)) / squared) + (ONE / TWELVE)) / x;

            return Math.sqrt(x / TWO_PI) * Math.exp((x * (Math.log1p(difference) - difference)) - correction);
        }

        /**
         * The normal approximation, scaled to the range [-1,1]. The error is at most 1.4E-7 when x is larger
         * than {@link #HUGE_ARGUMENT}.
         */
        private static double normal(final double x, final double limit) {
            return ErrorFunction.erf((limit - x) / Math.sqrt(TWO * x));
        }

    }

    /**
     * Lanczos approximation. The abritray constant is 7, and there are 9 coefficients used.
     *
     * <pre>{@code
     * http://en.wikipedia.org/wiki/Lanczos_approximation
     * http://mathworld.wolfram.com/LanczosApproximation.html
     * https://mrob.com/pub/ries/lanczos-gamma.html
     * }</pre>
     */
    static abstract class LanczosApproximation {

        /**
         * Arbitrary constant
         */
        private static final double A = SEVEN;
        /**
         * Coefficients
         */
        private static final double[] C = { 0.99999999999980993227684700473478, 676.520368121885098567009190444019, -1259.13921672240287047156078755283,
                771.3234287776530788486528258894, -176.61502916214059906584551354, 12.507343278686904814458936853, -0.13857109526572011689554707,
                9.984369578019570859563e-6, 1.50563273514931155834e-7 };
        private static final double LOG_SQRT_TWO_PI = LOG.invoke(SQRT_TWO_PI);

        static ComplexNumber gamma(final ComplexNumber z) {

            double zr = z.getReal();

            if ((zr <= ZERO) && (ABS.invoke(zr % ONE) < MACHINE_EPSILON)) {

                return ComplexNumber.NaN;

            } else {

                if (zr < HALF) {

                    return ComplexMath.SIN.invoke(z.multiply(PI)).multiply(GammaFunction.gamma(ComplexNumber.ONE.subtract(z))).invert().multiply(PI);

                } else {

                    final ComplexNumber z1 = z.subtract(ONE);
                    final ComplexNumber za = z1.add(A + HALF);

                    ComplexNumber zs = ComplexNumber.valueOf(C[0]);
                    for (int i = C.length - 1; i > 0; i--) {
                        zs = zs.add(z1.add(i).invert().multiply(C[i]));
                    }

                    return ComplexMath.POW.invoke(za, z1.add(HALF)).multiply(SQRT_TWO_PI).multiply(ComplexMath.EXP.invoke(za.negate())).multiply(zs);
                }
            }
        }

        static double gamma(final double x) {

            if ((x <= ZERO) && (ABS.invoke(x % ONE) < MACHINE_EPSILON)) {

                return NaN;

            } else {

                if (x < HALF) {

                    return PI / (SIN.invoke(PI * x) * GammaFunction.gamma(ONE - x));

                } else {

                    final double x1 = x - ONE;
                    final double xa = x1 + (A + HALF);

                    double xs = C[0];
                    for (int i = C.length - 1; i > 0; i--) {
                        xs += C[i] / (x1 + i);
                    }

                    double power = POW.invoke(xa, x1 + HALF);

                    if (Double.isInfinite(power)) {
                        // The power overflows from x ≈ 142.4, the result not until x ≈ 171.6
                        double half = POW.invoke(xa, (x1 + HALF) / TWO);
                        return half * SQRT_TWO_PI * EXP.invoke(-xa) * xs * half;
                    }

                    return power * SQRT_TWO_PI * EXP.invoke(-xa) * xs;
                }
            }
        }

        static ComplexNumber logarithmic(final ComplexNumber z) {

            final ComplexNumber z1 = z.subtract(ONE);
            final ComplexNumber za = z1.add(A + HALF);

            ComplexNumber zs = ComplexNumber.valueOf(C[0]);
            for (int i = C.length - 1; i > 0; i--) {
                zs = zs.add(z1.add(i).invert().multiply(C[i]));
            }

            return z1.add(HALF).multiply(ComplexMath.LOG.invoke(za)).add(LOG_SQRT_TWO_PI).subtract(za).add(ComplexMath.LOG.invoke(zs));
        }

        static double logarithmic(final double x) {

            final double x1 = x - ONE;
            final double xa = x1 + (A + HALF);

            double xs = C[0];
            for (int i = C.length - 1; i > 0; i--) {
                xs += C[i] / (x1 + i);
            }

            return ((((x1 + HALF) * LOG.invoke(xa)) + LOG_SQRT_TWO_PI) - xa) + LOG.invoke(xs);
        }

    }

    /**
     * The number of terms needed by the incomplete functions grows with the square root of x. With x larger
     * than this the regularized functions use the normal approximation instead.
     */
    private static final double HUGE_ARGUMENT = 1E12;
    /**
     * The largest integer for which the gamma function fits in a double
     */
    private static final double LARGE_ARGUMENT = 171.0;
    /**
     * The exponential function of anything larger than this does not fit in a double
     */
    private static final double LARGE_EXPONENT = 710.0;

    public static ComplexNumber gamma(final ComplexNumber z) {
        return GammaFunction.LanczosApproximation.gamma(z);
    }

    public static double gamma(final double x) {
        return GammaFunction.LanczosApproximation.gamma(x);
    }

    public static double gamma(final int n) {
        if (n < 1) {
            throw new IllegalArgumentException();
        }
        return MissingMath.factorial(n - 1);
    }

}
