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

import static org.ojalgo.function.constant.PrimitiveMath.HALF;
import static org.ojalgo.function.constant.PrimitiveMath.ONE;
import static org.ojalgo.function.constant.PrimitiveMath.ZERO;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.scalar.ComplexNumber;
import org.ojalgo.type.StandardType;

public class BetaFunctionTest {

    @Test
    public void testCompareImplementations() {

        int lim = 50;
        for (int a = 1; a < lim; a++) {
            for (int b = 1; b < lim; b++) {

                double intResult = BetaFunction.beta(a, b);
                double doubleResult = BetaFunction.beta((double) a, (double) b);
                ComplexNumber complexResult = BetaFunction.beta(ComplexNumber.valueOf(a), ComplexNumber.valueOf(b));

                TestUtils.assertEquals(intResult, doubleResult);
                TestUtils.assertEquals(intResult, complexResult);
            }
        }
    }

    @Test
    public void testIdentities() {

        int lim = 50;
        for (int a = 1; a < lim; a++) {
            for (int b = 1; b < lim; b++) {
                TestUtils.assertEquals(BetaFunction.beta(a, b), BetaFunction.beta(a + 1, b) + BetaFunction.beta(a, b + 1));
                TestUtils.assertEquals(BetaFunction.beta(a + 1, b), (BetaFunction.beta(a, b) * a) / (a + b));
                TestUtils.assertEquals(BetaFunction.beta(a, b + 1), (BetaFunction.beta(a, b) * b) / (a + b));
            }
        }

    }

    /**
     * I_x(a, b) = 1 - I_(1 - x)(b, a), and 1/2 in the middle when a = b
     */
    @Test
    public void testIncompleteIsSymmetric() {
        double[] parameters = { 0.5, 1.0, 2.5, 5.0, 10.0, 50.0 };
        for (double a : parameters) {
            TestUtils.assertEquals("a=" + a, HALF, BetaFunction.Regularized.beta(HALF, a, a), 1E-12);
            for (double b : parameters) {
                for (double x : new double[] { 0.001, 0.1, 0.4, 0.6, 0.9, 0.999 }) {
                    TestUtils.assertEquals("x=" + x + ", a=" + a + ", b=" + b, ONE,
                            BetaFunction.Regularized.beta(x, a, b) + BetaFunction.Regularized.beta(ONE - x, b, a), 1E-12);
                }
            }
        }
    }

    @Test
    public void testIncompleteReducesToTheUsualBetaFunction() {
        int lim = 15;
        for (int a = 1; a < lim; a++) {
            for (int b = 1; b < lim; b++) {
                TestUtils.assertEquals("a=" + a + ", b=" + b, BetaFunction.beta(a, b), BetaFunction.Incomplete.beta(ONE, a, b), StandardType.MATH_032);
            }
        }
    }

    @Test
    public void testIncompleteZeroIntegral() {
        int lim = 50;
        for (int a = 1; a < lim; a++) {
            for (int b = 1; b < lim; b++) {
                TestUtils.assertEquals("a=" + a + ", b=" + b, ZERO, BetaFunction.Incomplete.beta(ZERO, a, b));
            }
        }
    }

    /**
     * scipy.special.betainc(a, b, x), SciPy 1.18.1. The rows marked "above" go through the symmetric branch.
     */
    @Test
    public void testRegularizedAgainstSciPy() {
        double[][] cases = { // x, a, b, betainc(a, b, x)
                { 0.1, 2.0, 3.0, 0.05230000000000001 }, // below (a + 1) / (a + b + 2)
                { 0.3, 0.5, 0.5, 0.36901011956554536 }, // below (a + 1) / (a + b + 2)
                { 0.2, 5.0, 10.0, 0.1298396258304001 }, // below (a + 1) / (a + b + 2)
                { 0.05, 1.5, 20.0, 0.44342120168569027 }, // below (a + 1) / (a + b + 2)
                { 0.6, 10.0, 5.0, 0.27925698723840003 }, // below (a + 1) / (a + b + 2)
                { 0.7, 2.0, 3.0, 0.9163 }, // above (a + 1) / (a + b + 2)
                { 0.9, 0.5, 2.5, 0.9988855624584926 }, // above (a + 1) / (a + b + 2)
                { 0.8, 10.0, 5.0, 0.8701603741696 }, // above (a + 1) / (a + b + 2)
                { 0.999, 50.0, 2.0, 0.9987659096068829 }, // above (a + 1) / (a + b + 2)
                { 0.95, 3.0, 0.5, 0.5945030477052723 }, // above (a + 1) / (a + b + 2)
        };
        for (double[] c : cases) {
            TestUtils.assertEquals("x=" + c[0] + ", a=" + c[1] + ", b=" + c[2], c[3], BetaFunction.Regularized.beta(c[0], c[1], c[2]), 1E-12);
        }
    }

    /**
     * a + b = 150 is beyond where the power in the Lanczos approximation of Γ(a + b) overflows
     */
    @Test
    public void testRegularizedLargeParameters() {

        TestUtils.assertEquals(BetaFunction.beta(75, 75), BetaFunction.beta(75.0, 75.0));

        TestUtils.assertEquals(HALF, BetaFunction.Regularized.beta(HALF, 75.0, 75.0), 1E-12);
    }

    @Test
    public void testRegularizedReducesToTheUsualBetaFunction() {
        int lim = 15;
        for (int a = 1; a < lim; a++) {
            for (int b = 1; b < lim; b++) {
                TestUtils.assertEquals("a=" + a + ", b=" + b, ONE, BetaFunction.Regularized.beta(ONE, a, b), StandardType.MATH_032);
            }
        }
    }

}
