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

public abstract class ErrorFunction {

    /**
     * Coefficients of the series for the inverse error function. This many are enough for arguments up to
     * {@link #SERIES_LIMIT}.
     */
    private static final double[] C;
    /**
     * From here on the complementary function is calculated directly, rather than as 1 - erf, since the
     * difference has fewer and fewer correct digits.
     */
    private static final double COMPLEMENTARY_LIMIT = 1.5;
    private static final double SERIES_LIMIT = HALF;

    static {

        C = new double[30];

        ErrorFunction.C[0] = ONE;
        for (int k = 1; k < ErrorFunction.C.length; k++) {
            ErrorFunction.C[k] = ZERO;
            for (int m = 0; m <= (k - 1); m++) {
                ErrorFunction.C[k] += (ErrorFunction.C[m] * ErrorFunction.C[k - 1 - m]) / ((m + 1) * ((2 * m) + 1));
            }
        }
    }

    /**
     * Error Function
     *
     * @see "http://en.wikipedia.org/wiki/Error_function"
     * @see "http://mathworld.wolfram.com/Erf.html"
     */
    public static double erf(final double arg) {

        if (arg > COMPLEMENTARY_LIMIT) {
            return ONE - ErrorFunction.upperTail(arg);
        }

        if (arg < -COMPLEMENTARY_LIMIT) {
            return ErrorFunction.upperTail(-arg) - ONE;
        }

        double squared = arg * arg;
        double power = arg;

        double retVal = arg;
        for (int n = 1; Math.abs(power) > Math.abs(retVal) * MACHINE_EPSILON; n++) {
            power *= -squared / n;
            retVal += power / ((2 * n) + 1);
        }

        return (TWO * retVal) / SQRT_PI;
    }

    /**
     * Complementary Error Function, 1 - erf(arg). Accurate also when the result is very small.
     *
     * @see "http://mathworld.wolfram.com/Erfc.html"
     */
    public static double erfc(final double arg) {

        if (arg > COMPLEMENTARY_LIMIT) {
            return ErrorFunction.upperTail(arg);
        }

        return ONE - ErrorFunction.erf(arg);
    }

    /**
     * Inverse Complementary Error Function. Use this, rather than {@link #erfi(double)}, when erf is so close
     * to 1 that 1 - erf is what you know.
     *
     * @param arg [0,2]
     * @see "http://mathworld.wolfram.com/InverseErfc.html"
     */
    public static double erfci(final double arg) {

        if (arg < ZERO || arg > TWO || Double.isNaN(arg)) {
            return NaN;
        }

        if (arg == ZERO) {
            return POSITIVE_INFINITY;
        }

        if (arg > ONE) {
            return -ErrorFunction.erfci(TWO - arg);
        }

        if (arg >= ONE - SERIES_LIMIT) {
            return ErrorFunction.inverseSeries(ONE - arg);
        }

        // Abramowitz and Stegun 26.2.23, with an absolute error less than 4.5E-4 (before the division)
        double t = Math.sqrt(-TWO * Math.log(arg / TWO));
        double numer = 2.515517 + (t * (0.802853 + (t * 0.010328)));
        double denom = ONE + (t * (1.432788 + (t * (0.189269 + (t * 0.001308)))));
        double retVal = (t - (numer / denom)) / SQRT_TWO;

        // Halley's method
        for (int i = 0; i < 2; i++) {
            double error = ErrorFunction.erfc(retVal) - arg;
            retVal += error / (((TWO * Math.exp(-retVal * retVal)) / SQRT_PI) - (retVal * error));
        }

        return retVal;
    }

    /**
     * Inverse Error Function
     *
     * @see "http://en.wikipedia.org/wiki/Error_function"
     * @see "http://mathworld.wolfram.com/InverseErf.html"
     */
    public static double erfi(final double arg) {

        if (Math.abs(arg) <= SERIES_LIMIT) {
            return ErrorFunction.inverseSeries(arg);
        }

        return arg < ZERO ? -ErrorFunction.erfci(ONE + arg) : ErrorFunction.erfci(ONE - arg);
    }

    private static double inverseSeries(final double arg) {

        double base = (SQRT_PI * arg) / TWO;
        double squared = base * base;

        double retVal = ZERO;
        for (int k = C.length - 1; k >= 0; k--) {
            retVal = (retVal * squared) + (C[k] / ((2 * k) + 1));
        }

        return retVal * base;
    }

    private static double upperTail(final double arg) {
        return GammaFunction.Regularized.upper(HALF, arg * arg);
    }

    private ErrorFunction() {}

}
