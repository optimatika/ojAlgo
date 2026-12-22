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

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.Timeout.ThreadMode;
import org.ojalgo.TestUtils;
import org.ojalgo.scalar.ComplexNumber;
import org.ojalgo.type.StandardType;
import org.ojalgo.type.context.NumberContext;

public class GammaFunctionTest {

    static void doTestRegularized(final int n, final double limit, final double lower, final double upper) {
        TestUtils.assertEquals(lower, GammaFunction.Regularized.lower(n, limit), 1E-12);
        TestUtils.assertEquals(upper, GammaFunction.Regularized.upper(n, limit), 1E-12);
        TestUtils.assertEquals(lower, GammaFunction.Regularized.lower((double) n, limit), 1E-12);
        TestUtils.assertEquals(upper, GammaFunction.Regularized.upper((double) n, limit), 1E-12);
    }

    @Test
    public void testCompareImplementations() {

        int lim = 50;
        for (int a = 1; a < lim; a++) {

            double intResult = GammaFunction.gamma(a);
            double doubleResult = GammaFunction.gamma((double) a);
            ComplexNumber complexResult = GammaFunction.gamma(ComplexNumber.valueOf(a));

            TestUtils.assertEquals(intResult, doubleResult);
            TestUtils.assertEquals(intResult, complexResult);
        }
    }

    /**
     * 171 is the largest integer argument for which Γ does not overflow
     */
    @Test
    public void testCompareLargeImplementations() {

        for (int n = 50; n <= 171; n++) {
            TestUtils.assertEquals("n=" + n, GammaFunction.gamma(n), GammaFunction.gamma((double) n));
        }

        TestUtils.assertTrue("172", Double.isInfinite(GammaFunction.gamma(172.0)));
    }

    @Test
    public void testCompareLogarithmicImplementations() {

        int lim = 50;
        for (int a = 1; a < lim; a++) {

            double intResult = GammaFunction.Logarithmic.gamma(a);
            double doubleResult = GammaFunction.Logarithmic.gamma((double) a);
            ComplexNumber complexResult = GammaFunction.Logarithmic.gamma(ComplexNumber.valueOf(a));

            TestUtils.assertEquals(intResult, doubleResult);
            TestUtils.assertEquals(intResult, complexResult);
        }
    }

    @Test
    public void testGammaFunction() {

        final double tmpEps = 0.000005;

        // From a table of values 1.0 <= x <= 2.0
        TestUtils.assertEquals(ONE, GammaFunction.gamma(1.0), 1E-14 / THREE);
        TestUtils.assertEquals(0.95135, GammaFunction.gamma(1.10), tmpEps);
        TestUtils.assertEquals(0.91817, GammaFunction.gamma(1.20), tmpEps);
        TestUtils.assertEquals(0.89747, GammaFunction.gamma(1.30), tmpEps);
        TestUtils.assertEquals(0.88726, GammaFunction.gamma(1.40), tmpEps);
        TestUtils.assertEquals(0.88623, GammaFunction.gamma(1.50), tmpEps);
        TestUtils.assertEquals(0.89352, GammaFunction.gamma(1.60), tmpEps);
        TestUtils.assertEquals(0.90864, GammaFunction.gamma(1.70), tmpEps);
        TestUtils.assertEquals(0.93138, GammaFunction.gamma(1.80), tmpEps);
        TestUtils.assertEquals(0.96177, GammaFunction.gamma(1.90), tmpEps);
        TestUtils.assertEquals(ONE, GammaFunction.gamma(2.0), 1E-14 / THREE);

        // Values larger than 2.0 and smaller than 1.0
        TestUtils.assertEquals("π", GammaFunction.gamma(PI), (PI - ONE) * (PI - TWO) * GammaFunction.gamma(PI - TWO), 1E-14 / THREE);
        TestUtils.assertEquals("0.5", GammaFunction.gamma(HALF), GammaFunction.gamma(HALF + ONE) / HALF, 1E-14 / THREE);
        TestUtils.assertEquals("0.25", GammaFunction.gamma(QUARTER), GammaFunction.gamma(QUARTER + ONE) / QUARTER, 1E-14 / THREE);
        TestUtils.assertEquals("0.1", GammaFunction.gamma(TENTH), GammaFunction.gamma(TENTH + ONE) / TENTH, tmpEps);
        TestUtils.assertEquals("0.01", GammaFunction.gamma(HUNDREDTH), GammaFunction.gamma(HUNDREDTH + ONE) / HUNDREDTH, tmpEps);
        TestUtils.assertEquals("0.001", GammaFunction.gamma(THOUSANDTH), GammaFunction.gamma(THOUSANDTH + ONE) / THOUSANDTH, tmpEps);

        // Should align with n! for positve integers
        for (int n = 0; n < 10; n++) {
            TestUtils.assertEquals("n!:" + n, MissingMath.factorial(n), GammaFunction.gamma(n + ONE), tmpEps);
        }

        // Negative values
        TestUtils.assertEquals("-0.5", GammaFunction.gamma(-0.5), GammaFunction.gamma(HALF) / (-0.5), tmpEps);
        TestUtils.assertEquals("-1.5", GammaFunction.gamma(-1.5), GammaFunction.gamma(HALF) / (-1.5 * -0.5), tmpEps);
        TestUtils.assertEquals("-2.5", GammaFunction.gamma(-2.5), GammaFunction.gamma(HALF) / (-2.5 * -1.5 * -0.5), tmpEps);
        TestUtils.assertEquals("-3.5", GammaFunction.gamma(-3.5), GammaFunction.gamma(HALF) / (-3.5 * -2.5 * -1.5 * -0.5), tmpEps);
        TestUtils.assertEquals("-4.5", GammaFunction.gamma(-4.5), GammaFunction.gamma(HALF) / (-4.5 * -3.5 * -2.5 * -1.5 * -0.5), tmpEps);

        // Should be undefined for 0, -1, -2, -3...
        for (int n = 0; n < 10; n++) {
            TestUtils.assertTrue("-" + n, Double.isNaN(GammaFunction.gamma(NEG * n)));
        }

        final NumberContext tmpEval = NumberContext.of(10, 10);

        // Positive half integer
        for (int n = 0; n < 10; n++) {
            TestUtils.assertEquals(n + ".5", (SQRT_PI * MissingMath.factorial(2 * n)) / (POW.invoke(FOUR, n) * MissingMath.factorial(n)),
                    GammaFunction.gamma(n + HALF), tmpEval);
        }

    }

    @Test
    public void testIntIncompleteParts() {

        int lim = 50;
        for (int n = 1; n < lim; n++) {

            for (int e = -2; e <= 2; e++) {
                double x = Math.pow(TEN, e);

                double complete = GammaFunction.gamma(n);

                double lower = GammaFunction.Incomplete.lower(n, x);
                double upper = GammaFunction.Incomplete.upper(n, x);

                TestUtils.assertEquals(complete, lower + upper);
            }
        }
    }

    @Test
    public void testIntIncompleteSteps() {

        NumberContext accuracy = StandardType.MATH_032;

        int lim = 5;
        for (int n = 1; n < lim; n++) {

            for (int e = -1; e <= 1; e++) {
                double x = Math.pow(TEN, e);

                double lowExp = (n * GammaFunction.Incomplete.lower(n, x)) - (Math.pow(x, n) * Math.exp(-x));
                double lowAct = GammaFunction.Incomplete.lower(n + 1, x);

                TestUtils.assertEquals(lowExp, lowAct, accuracy);

                double uppExp = (n * GammaFunction.Incomplete.upper(n, x)) + (Math.pow(x, n) * Math.exp(-x));
                double uppAct = GammaFunction.Incomplete.upper(n + 1, x);

                TestUtils.assertEquals(uppExp, uppAct, accuracy);
            }
        }
    }

    @Test
    public void testLogarithmic() {

        int lim = 50;
        for (int a = 1; a < lim; a++) {
            double x = a / TEN;

            double expected = Math.log(GammaFunction.gamma(x));
            double actual = GammaFunction.Logarithmic.gamma(x);

            TestUtils.assertEquals(expected, actual);
        }
    }

    @Test
    public void testLogarithmicLargeInt() {

        TestUtils.assertEquals(706.5730622457874, GammaFunction.Logarithmic.gamma(171), 1E-10);
        TestUtils.assertEquals(711.7147258022899, GammaFunction.Logarithmic.gamma(172), 1E-10);
        TestUtils.assertEquals(857.9336698258574, GammaFunction.Logarithmic.gamma(200), 1E-10);
        TestUtils.assertEquals(5905.220423209181, GammaFunction.Logarithmic.gamma(1_000), 1E-9);
        TestUtils.assertEquals(1051287.7089736569, GammaFunction.Logarithmic.gamma(100_000), 1E-6);
    }

    /**
     * https://keisan.casio.com/exec/system/1180573447
     */
    @Test
    public void testRealIncompleteSpecific() {

        NumberContext accuracy = StandardType.MATH_032;

        TestUtils.assertEquals(0, GammaFunction.Incomplete.lower(0.1, 0), accuracy);
        TestUtils.assertEquals(7.87292003586684463, GammaFunction.Incomplete.lower(0.1, 0.1), accuracy);
        TestUtils.assertEquals(9.24338976700103295, GammaFunction.Incomplete.lower(0.1, 0.9), accuracy);
        TestUtils.assertEquals(9.3175220365756059, GammaFunction.Incomplete.lower(0.1, 1.1), accuracy);
        TestUtils.assertEquals(9.45172201500053164, GammaFunction.Incomplete.lower(0.1, 1.9), accuracy);
        TestUtils.assertEquals(0.933474570590967605, GammaFunction.Incomplete.lower(0.9, 1.9), accuracy);
        TestUtils.assertEquals(0.958776516878572364, GammaFunction.Incomplete.lower(0.9, 2.1), accuracy);
        TestUtils.assertEquals(1.02046590958725702, GammaFunction.Incomplete.lower(0.9, 2.9), accuracy);
        TestUtils.assertEquals(0.888458960465114828, GammaFunction.Incomplete.lower(1.1, 2.9), accuracy);
        TestUtils.assertEquals(0.774968113665282324, GammaFunction.Incomplete.lower(1.9, 2.9), accuracy);
        TestUtils.assertEquals(0.80174979131974618, GammaFunction.Incomplete.lower(1.9, 3.1), accuracy);
        TestUtils.assertEquals(0.877296872539556581, GammaFunction.Incomplete.lower(1.9, 3.9), accuracy);
        TestUtils.assertEquals(0.929972799769569735, GammaFunction.Incomplete.lower(2.1, 3.9), accuracy);
        TestUtils.assertEquals(0.946816930796101455, GammaFunction.Incomplete.lower(2.1, 4.1), accuracy);
        TestUtils.assertEquals(1.44919630678464887, GammaFunction.Incomplete.lower(2.9, 4.1), accuracy);
        TestUtils.assertEquals(1.60501627193664795, GammaFunction.Incomplete.lower(2.9, 4.9), accuracy);
        TestUtils.assertEquals(1.87768751008573734, GammaFunction.Incomplete.lower(3.1, 4.9), accuracy);
        TestUtils.assertEquals(3.90719438037731354, GammaFunction.Incomplete.lower(3.9, 4.9), accuracy);
        TestUtils.assertEquals(157190.141528116394, GammaFunction.Incomplete.lower(9.9, 9.9), accuracy);

        TestUtils.assertEquals(9.51350769866873184, GammaFunction.Incomplete.upper(0.1, 0), accuracy);
        TestUtils.assertEquals(1.64058766280188721, GammaFunction.Incomplete.upper(0.1, 0.1), accuracy);
        TestUtils.assertEquals(0.27011793166769889, GammaFunction.Incomplete.upper(0.1, 0.9), accuracy);
        TestUtils.assertEquals(0.195985662093125936, GammaFunction.Incomplete.upper(0.1, 1.1), accuracy);
        TestUtils.assertEquals(0.0617856836682001938, GammaFunction.Incomplete.upper(0.1, 1.9), accuracy);
        TestUtils.assertEquals(0.13515413152835175, GammaFunction.Incomplete.upper(0.9, 1.9), accuracy);
        TestUtils.assertEquals(0.109852185240746991, GammaFunction.Incomplete.upper(0.9, 2.1), accuracy);
        TestUtils.assertEquals(0.0481627925320623315, GammaFunction.Incomplete.upper(0.9, 2.9), accuracy);
        TestUtils.assertEquals(0.0628918094017583553, GammaFunction.Incomplete.upper(1.1, 2.9), accuracy);
        TestUtils.assertEquals(0.186797718242105096, GammaFunction.Incomplete.upper(1.9, 2.9), accuracy);
        TestUtils.assertEquals(0.160016040587641239, GammaFunction.Incomplete.upper(1.9, 3.1), accuracy);
        TestUtils.assertEquals(0.0844689593678308382, GammaFunction.Incomplete.upper(1.9, 3.9), accuracy);
        TestUtils.assertEquals(0.116513047083990767, GammaFunction.Incomplete.upper(2.1, 3.9), accuracy);
        TestUtils.assertEquals(0.0996689160574590466, GammaFunction.Incomplete.upper(2.1, 4.1), accuracy);
        TestUtils.assertEquals(0.37815877383938723, GammaFunction.Incomplete.upper(2.9, 4.1), accuracy);
        TestUtils.assertEquals(0.222338808687388152, GammaFunction.Incomplete.upper(2.9, 4.9), accuracy);
        TestUtils.assertEquals(0.31993276830673972, GammaFunction.Incomplete.upper(3.1, 4.9), accuracy);
        TestUtils.assertEquals(1.39213535343239114, GammaFunction.Incomplete.upper(3.9, 4.9), accuracy);
        TestUtils.assertEquals(132677.562311993013, GammaFunction.Incomplete.upper(9.9, 9.9), accuracy);

    }

    /**
     * The integer variant is a finite sum
     */
    @Test
    public void testRealIncompleteAgainstInt() {

        for (int n : new int[] { 1, 2, 5, 10, 25, 50, 100 }) {
            for (double x : new double[] { 0.1, 1.0, 10.0, 30.0, 50.0, 75.0, 100.0, 200.0, 500.0 }) {
                TestUtils.assertEquals("n=" + n + ", x=" + x, GammaFunction.Regularized.lower(n, x), GammaFunction.Regularized.lower((double) n, x), 1E-12);
                TestUtils.assertEquals("n=" + n + ", x=" + x, GammaFunction.Regularized.upper(n, x), GammaFunction.Regularized.upper((double) n, x), 1E-12);
            }
        }
    }

    /**
     * The expected values are calculated with mpmath.
     */
    @Test
    public void testIntIncompleteLargeLimit() {

        NumberContext accuracy = NumberContext.of(12);

        TestUtils.assertEquals(2.8313545808812749E179, GammaFunction.Incomplete.upper(171, 701.0), accuracy);
        TestUtils.assertEquals(1.5605456270644228E146, GammaFunction.Incomplete.upper(171, 800.0), accuracy);
        TestUtils.assertEquals(5.7448042200930499E102, GammaFunction.Incomplete.upper(150, 750.0), accuracy);
        TestUtils.assertEquals(5.6330094041285788E-138, GammaFunction.Incomplete.upper(100, 1000.0), accuracy);

        for (int n = 1; n <= 171; n++) {
            for (double limit : new double[] { 1_000.0, 10_000.0, 1E6, 1E300, Double.MAX_VALUE, Double.POSITIVE_INFINITY }) {
                String message = "n=" + n + ", limit=" + limit;
                TestUtils.assertEquals(message, GammaFunction.gamma(n), GammaFunction.Incomplete.lower(n, limit), ZERO);
                TestUtils.assertEquals(message, ONE, GammaFunction.Regularized.lower(n, limit), ZERO);
                TestUtils.assertEquals(message, ZERO, GammaFunction.Regularized.upper(n, limit), 1E-12);
            }
            TestUtils.assertEquals("n=" + n, ZERO, GammaFunction.Incomplete.upper(n, Double.POSITIVE_INFINITY), ZERO);
        }
    }

    /**
     * The gamma function does not fit in a double, but these do. The expected values are calculated with
     * mpmath.
     */
    @Test
    public void testIncompleteLargeArgument() {

        NumberContext accuracy = NumberContext.of(12);

        TestUtils.assertEquals(0.0021512686236037771, GammaFunction.Incomplete.lower(172, 1.0), accuracy);
        TestUtils.assertEquals(5.0735292772274968E298, GammaFunction.Incomplete.lower(172, 100.0), accuracy);
        TestUtils.assertEquals(1.453032364206577E297, GammaFunction.Incomplete.lower(1000, 2.0), accuracy);
        TestUtils.assertEquals(2.4798517307047979E307, GammaFunction.Incomplete.upper(172, 200.0), accuracy);
        TestUtils.assertEquals(3.6118071988068522E244, GammaFunction.Incomplete.upper(172, 500.0), accuracy);
        TestUtils.assertEquals(4.8867628567322074E41, GammaFunction.Incomplete.upper(1000, 9000.0), accuracy);

        TestUtils.assertEquals(ZERO, GammaFunction.Incomplete.lower(200, ZERO), ZERO);
        TestUtils.assertTrue(Double.POSITIVE_INFINITY == GammaFunction.Incomplete.upper(200, ZERO));
        TestUtils.assertTrue(Double.POSITIVE_INFINITY == GammaFunction.Incomplete.lower(200, Double.POSITIVE_INFINITY));
        TestUtils.assertEquals(ZERO, GammaFunction.Incomplete.upper(200, Double.POSITIVE_INFINITY), ZERO);
    }

    @Test
    public void testRealIncompleteInfiniteLimit() {

        for (double x : new double[] { 0.1, 1.0, 2.5, 10.0, 100.0, -0.5 }) {
            TestUtils.assertEquals("x=" + x, GammaFunction.gamma(x), GammaFunction.Incomplete.lower(x, Double.POSITIVE_INFINITY), ZERO);
            TestUtils.assertEquals("x=" + x, ZERO, GammaFunction.Incomplete.upper(x, Double.POSITIVE_INFINITY), ZERO);
            TestUtils.assertEquals("x=" + x, ONE, GammaFunction.Regularized.lower(x, Double.POSITIVE_INFINITY), ZERO);
            TestUtils.assertEquals("x=" + x, ZERO, GammaFunction.Regularized.upper(x, Double.POSITIVE_INFINITY), ZERO);
        }
    }

    /**
     * Real only if x is an integer. The expected values are calculated with mpmath.
     */
    @Test
    public void testRealIncompleteNegativeLimit() {

        NumberContext accuracy = NumberContext.of(12);

        TestUtils.assertEquals(1.0, GammaFunction.Incomplete.lower(2.0, -1.0), accuracy);
        TestUtils.assertEquals(-0.060901588375160184, GammaFunction.Incomplete.lower(3.0, -0.5), accuracy);
        TestUtils.assertEquals(20.7781121978613, GammaFunction.Incomplete.lower(4.0, -2.0), accuracy);
        TestUtils.assertEquals(-64208702621289.285, GammaFunction.Incomplete.lower(5.0, -20.0), accuracy);
        TestUtils.assertEquals(8.5588866069064357E36, GammaFunction.Incomplete.lower(10.0, -50.0), accuracy);

        TestUtils.assertEquals(ZERO, GammaFunction.Incomplete.upper(2.0, -1.0), accuracy);
        TestUtils.assertEquals(2.0609015883751602, GammaFunction.Incomplete.upper(3.0, -0.5), accuracy);
        TestUtils.assertEquals(-14.7781121978613, GammaFunction.Incomplete.upper(4.0, -2.0), accuracy);
        TestUtils.assertEquals(64208702621313.285, GammaFunction.Incomplete.upper(5.0, -20.0), accuracy);
        TestUtils.assertEquals(-8.5588866069064357E36, GammaFunction.Incomplete.upper(10.0, -50.0), accuracy);

        TestUtils.assertTrue(Double.isNaN(GammaFunction.Incomplete.lower(0.5, -1.0)));
        TestUtils.assertTrue(Double.isNaN(GammaFunction.Incomplete.upper(0.5, -1.0)));
    }

    /**
     * The number of terms needed must not grow without bound
     */
    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS, threadMode = ThreadMode.SEPARATE_THREAD)
    public void testRegularizedHugeArgument() {

        for (double x : new double[] { 1E10, 1E14, 1E18, 1E300 }) {
            TestUtils.assertEquals(HALF, GammaFunction.Regularized.lower(x, x), 1E-5);
            TestUtils.assertEquals(HALF, GammaFunction.Regularized.upper(x, x), 1E-5);
            TestUtils.assertTrue(Double.POSITIVE_INFINITY == GammaFunction.Incomplete.lower(x, x));
            TestUtils.assertTrue(Double.POSITIVE_INFINITY == GammaFunction.Incomplete.upper(x, x));
        }
    }

    /**
     * The expected values are calculated with mpmath.
     */
    @Test
    public void testRegularizedLargeArgument() {

        GammaFunctionTest.doTestRegularized(172, 150.0, 0.041889780115172679, 0.95811021988482732);
        GammaFunctionTest.doTestRegularized(200, 200.0, 0.50940341800723633, 0.49059658199276367);
        GammaFunctionTest.doTestRegularized(200, 300.0, 0.99999999966288967, 3.3711032555258843E-10);
        GammaFunctionTest.doTestRegularized(1000, 1050.0, 0.94132888862268192, 0.058671111377318077);
        GammaFunctionTest.doTestRegularized(1000000, 1001000.0, 0.84134478636834029, 0.15865521363165971);
        TestUtils.assertEquals(0.46438178191632214, GammaFunction.Regularized.lower(171.5, 170.0), 1E-12);
        TestUtils.assertEquals(0.53561821808367786, GammaFunction.Regularized.upper(171.5, 170.0), 1E-12);
        TestUtils.assertEquals(0.05330177233892692, GammaFunction.Regularized.lower(1000.5, 950.0), 1E-12);
        TestUtils.assertEquals(0.94669822766107308, GammaFunction.Regularized.upper(1000.5, 950.0), 1E-12);

        for (int n : new int[] { 172, 1_000, 1_000_000 }) {
            GammaFunctionTest.doTestRegularized(n, ZERO, ZERO, ONE);
            GammaFunctionTest.doTestRegularized(n, Double.POSITIVE_INFINITY, ONE, ZERO);
        }
    }

    @Test
    public void testSpecialCaseLimitZero() {

        double x = ZERO;

        int lim = 50;
        for (int n = 1; n < lim; n++) {

            double complete = GammaFunction.gamma(n);

            double lower = GammaFunction.Incomplete.lower(n, x);
            double upper = GammaFunction.Incomplete.upper(n, x);

            TestUtils.assertEquals(complete, upper);
            TestUtils.assertEquals(ZERO, lower);
            TestUtils.assertEquals(complete, lower + upper);
        }
    }

    @Test
    public void testSpecialCaseValueOne() {

        int n = 1;

        for (int e = -2; e <= 2; e++) {
            double x = Math.pow(TEN, e);

            double lowExp = ONE - Math.exp(-x);
            double lowAct = GammaFunction.Incomplete.lower(n, x);

            TestUtils.assertEquals(lowExp, lowAct);

            double uppExp = Math.exp(-x);
            double uppAct = GammaFunction.Incomplete.upper(n, x);

            TestUtils.assertEquals(uppExp, uppAct);
        }
    }

}
