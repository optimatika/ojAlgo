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

import static org.ojalgo.function.constant.PrimitiveMath.ONE;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;

public class ErrorFunctionTest {

    private static void assertRelative(final double expected, final double actual) {
        TestUtils.assertEquals(ONE, actual / expected, 1E-12);
    }

    /**
     * Expected values from SciPy
     */
    @Test
    public void testComplementary() {

        ErrorFunctionTest.assertRelative(0.4795001221869535, ErrorFunction.erfc(0.5));
        ErrorFunctionTest.assertRelative(2.2090496998585445E-5, ErrorFunction.erfc(3.0));
        ErrorFunctionTest.assertRelative(1.541725790028002E-8, ErrorFunction.erfc(4.0));
        ErrorFunctionTest.assertRelative(1.5374597944280347E-12, ErrorFunction.erfc(5.0));
        ErrorFunctionTest.assertRelative(2.0884875837625446E-45, ErrorFunction.erfc(10.0));
        ErrorFunctionTest.assertRelative(1.9999999845827421, ErrorFunction.erfc(-4.0));

        TestUtils.assertEquals(1.0, ErrorFunction.erfc(0.0));
        TestUtils.assertEquals(0.0, ErrorFunction.erfc(Double.POSITIVE_INFINITY));
        TestUtils.assertEquals(2.0, ErrorFunction.erfc(Double.NEGATIVE_INFINITY));
    }

    /**
     * Expected values from SciPy
     */
    @Test
    public void testInverse() {

        ErrorFunctionTest.assertRelative(1.8213863677184496, ErrorFunction.erfi(0.99));
        ErrorFunctionTest.assertRelative(2.7510639057120803, ErrorFunction.erfi(0.9999));
        ErrorFunctionTest.assertRelative(-4.052237243268763, ErrorFunction.erfi(-0.99999999));

        TestUtils.assertEquals(0.0, ErrorFunction.erfi(0.0));
        TestUtils.assertEquals(Double.POSITIVE_INFINITY, ErrorFunction.erfi(1.0));
        TestUtils.assertEquals(Double.NEGATIVE_INFINITY, ErrorFunction.erfi(-1.0));
        TestUtils.assertTrue(Double.isNaN(ErrorFunction.erfi(1.1)));
        TestUtils.assertTrue(Double.isNaN(ErrorFunction.erfi(-1.1)));
    }

    @Test
    public void testInverseComplementary() {

        for (double arg = -5.0; arg <= 25.0; arg += 0.125) {
            // An argument of -5.0 makes the function 2 - 1.5E-12, with few digits left for the difference from 2
            double precision = arg < -1.0 ? 1E-4 : 1E-12;
            TestUtils.assertEquals(arg, ErrorFunction.erfci(ErrorFunction.erfc(arg)), precision);
        }

        TestUtils.assertEquals(Double.POSITIVE_INFINITY, ErrorFunction.erfci(0.0));
        TestUtils.assertEquals(Double.NEGATIVE_INFINITY, ErrorFunction.erfci(2.0));
        TestUtils.assertTrue(Double.isNaN(ErrorFunction.erfci(-0.1)));
        TestUtils.assertTrue(Double.isNaN(ErrorFunction.erfci(2.1)));
    }

}
