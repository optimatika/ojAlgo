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
package org.ojalgo.scalar;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.function.constant.BigMath;
import org.ojalgo.function.special.MissingMath;
import org.ojalgo.type.context.NumberContext;

public class QuadrupleTest extends ScalarTests {

    private static final NumberContext NC_EVAL = NumberContext.of(31);

    private static void assertClose(final BigDecimal expected, final Quadruple actual) {

        double error = MissingMath.divide(actual.toBigDecimal().subtract(expected), expected).doubleValue();

        TestUtils.assertEquals(0D, error, 1E-30);
    }

    static void doTestValueOfToBigDecimal(final BigDecimal value) {

        BigDecimal expected = NC_EVAL.enforce(value);

        BigDecimal actual = NC_EVAL.enforce(Quadruple.valueOf(expected).toBigDecimal());

        TestUtils.assertEquals(expected, actual, NC_EVAL);

        TestUtils.assertTrue(actual.compareTo(expected) == 0);
    }

    @Test
    public void testAdd() {

        BigDecimal pi = BigMath.PI;
        BigDecimal e = BigMath.E;

        Quadruple left = Quadruple.valueOf(pi);
        Quadruple right = Quadruple.valueOf(e);

        Quadruple sum = left.add(right);

        BigDecimal expected = NC_EVAL.enforce(pi.add(e));
        BigDecimal actual = NC_EVAL.enforce(sum.toBigDecimal());

        TestUtils.assertEquals(expected, actual, NC_EVAL);

        TestUtils.assertTrue(actual.compareTo(expected) == 0);
    }

    @Test
    public void testCreateAndExtract() {
        QuadrupleTest.doTestValueOfToBigDecimal(BigMath.E);
        QuadrupleTest.doTestValueOfToBigDecimal(BigMath.PI);
        QuadrupleTest.doTestValueOfToBigDecimal(BigMath.E.negate());
        QuadrupleTest.doTestValueOfToBigDecimal(BigMath.PI.negate());
    }

    @Test
    public void testDivide() {

        for (int n = 1; n <= 10; n++) {

            Quadruple numerator = Quadruple.valueOf(n);

            for (int d = 1; d <= 10; d++) {

                Quadruple denominator = Quadruple.valueOf(d);

                Quadruple quotient = numerator.divide(denominator);
                BigDecimal bigDecimal = quotient.toBigDecimal();

                BigDecimal expected = NC_EVAL.enforce(MissingMath.divide(BigDecimal.valueOf(n), BigDecimal.valueOf(d)));
                BigDecimal actual = NC_EVAL.enforce(bigDecimal);

                TestUtils.assertEquals(expected, actual, NC_EVAL);

                TestUtils.assertTrue(actual.compareTo(expected) == 0);
            }
        }
    }

    @Test
    public void testDivideBy3() {

        Quadruple numerator = Quadruple.ONE;
        Quadruple denominator = Quadruple.ONE.add(Quadruple.TWO);

        Quadruple quotient = numerator.divide(denominator);

        BigDecimal expected = MissingMath.divide(numerator.toBigDecimal(), denominator.toBigDecimal());
        BigDecimal actual = quotient.toBigDecimal();

        TestUtils.assertEquals(expected, actual, NC_EVAL);

        expected = NC_EVAL.enforce(expected);
        actual = NC_EVAL.enforce(actual);

        TestUtils.assertTrue(actual.compareTo(expected) == 0);

        // Negated denominator

        numerator = Quadruple.ONE;
        denominator = Quadruple.ONE.add(Quadruple.TWO).negate();

        quotient = numerator.divide(denominator);

        expected = MissingMath.divide(numerator.toBigDecimal(), denominator.toBigDecimal());
        actual = quotient.toBigDecimal();

        TestUtils.assertEquals(expected, actual, NC_EVAL);

        expected = NC_EVAL.enforce(expected);
        actual = NC_EVAL.enforce(actual);

        TestUtils.assertTrue(actual.compareTo(expected) == 0);

        // Negated numerator

        numerator = Quadruple.ONE.negate();
        denominator = Quadruple.ONE.add(Quadruple.TWO);

        quotient = numerator.divide(denominator);

        expected = MissingMath.divide(numerator.toBigDecimal(), denominator.toBigDecimal());
        actual = quotient.toBigDecimal();

        TestUtils.assertEquals(expected, actual, NC_EVAL);

        expected = NC_EVAL.enforce(expected);
        actual = NC_EVAL.enforce(actual);

        TestUtils.assertTrue(actual.compareTo(expected) == 0);

        // Negated numerator and denominator

        numerator = Quadruple.ONE.negate();
        denominator = Quadruple.ONE.add(Quadruple.TWO).negate();

        quotient = numerator.divide(denominator);

        expected = MissingMath.divide(numerator.toBigDecimal(), denominator.toBigDecimal());
        actual = quotient.toBigDecimal();

        TestUtils.assertEquals(expected, actual, NC_EVAL);

        expected = NC_EVAL.enforce(expected);
        actual = NC_EVAL.enforce(actual);

        TestUtils.assertTrue(actual.compareTo(expected) == 0);
    }

    /**
     * An operand that is a double is exact, and the result should be as accurate as with any other operand.
     */
    @Test
    public void testDoubleOperand() {

        double operand = 0.1;
        BigDecimal exact = new BigDecimal(operand);
        BigDecimal pi = BigMath.PI;

        Quadruple quadruple = Quadruple.valueOf(pi);
        BigDecimal value = quadruple.toBigDecimal();

        TestUtils.assertTrue(Quadruple.valueOf(exact).equals(Quadruple.valueOf(operand)));

        QuadrupleTest.assertClose(value.add(exact), quadruple.add(operand));
        QuadrupleTest.assertClose(value.subtract(exact), quadruple.subtract(operand));
        QuadrupleTest.assertClose(value.multiply(exact), quadruple.multiply(operand));
        QuadrupleTest.assertClose(MissingMath.divide(value, exact), quadruple.divide(operand));

        QuadrupleTest.assertClose(value.multiply(exact), quadruple.multiply(Quadruple.valueOf(operand)));
        QuadrupleTest.assertClose(MissingMath.divide(value, exact), quadruple.divide(Quadruple.valueOf(operand)));
        QuadrupleTest.assertClose(MissingMath.divide(exact, value), Quadruple.valueOf(operand).divide(quadruple));
    }

    @Test
    public void testInvert() {

        for (int i = 1; i <= 10; i++) {

            Quadruple original = Quadruple.valueOf(i);

            Quadruple inverse = original.invert();

            BigDecimal expected = NC_EVAL.enforce(MissingMath.divide(BigDecimal.ONE, BigDecimal.valueOf(i)));
            BigDecimal actual = NC_EVAL.enforce(inverse.toBigDecimal());

            TestUtils.assertEquals(expected, actual, NC_EVAL);

            TestUtils.assertTrue(actual.compareTo(expected) == 0);
        }

    }

    /**
     * Test division/inversion with small divisor using BigDecimal to avoid precision loss.
     *
     * @see #testInvertPoorlyRepresented()
     */
    @Test
    public void testInvertNicely() {

        BigDecimal scale = new BigDecimal("0.0001");

        Quadruple initial = Quadruple.valueOf(BigDecimal.ONE);
        Quadruple divisor = Quadruple.valueOf(scale);

        Quadruple expected = Quadruple.valueOf(BigDecimal.ONE.divide(scale));

        Quadruple actual = initial.divide(divisor);

        TestUtils.assertEquals(expected.toBigDecimal(), actual.toBigDecimal(), NumberContext.of(32));
    }

    /**
     * Test division/inversion with small and poorly represented divisor. Expected result is 10000 (1/0.0001)
     * but 0.0001 cannot be represented exactly as a double.
     */
    @Test
    public void testInvertPoorlyRepresented() {

        Quadruple initial = Quadruple.ONE;

        Quadruple expected = Quadruple.valueOf(BigDecimal.valueOf(10000L));

        Quadruple actual = initial.divide(0.0001);

        TestUtils.assertEquals(expected.toBigDecimal(), actual.toBigDecimal(), NumberContext.of(16));
    }

    @Test
    public void testMultiply() {

        BigDecimal pi = BigMath.PI;
        BigDecimal e = BigMath.E;

        Quadruple left = Quadruple.valueOf(pi);
        Quadruple right = Quadruple.valueOf(e);

        Quadruple product = left.multiply(right);

        BigDecimal expected = NC_EVAL.enforce(pi.multiply(e));
        BigDecimal actual = NC_EVAL.enforce(product.toBigDecimal());

        TestUtils.assertEquals(expected, actual, NC_EVAL);

        TestUtils.assertTrue(actual.compareTo(expected) == 0);

        // Negated left

        pi = BigMath.PI.negate();
        e = BigMath.E;

        left = Quadruple.valueOf(pi);
        right = Quadruple.valueOf(e);

        product = left.multiply(right);

        expected = NC_EVAL.enforce(pi.multiply(e));
        actual = NC_EVAL.enforce(product.toBigDecimal());

        TestUtils.assertEquals(expected, actual, NC_EVAL);

        TestUtils.assertTrue(actual.compareTo(expected) == 0);

        // Negated right

        pi = BigMath.PI;
        e = BigMath.E.negate();

        left = Quadruple.valueOf(pi);
        right = Quadruple.valueOf(e);

        product = left.multiply(right);

        expected = NC_EVAL.enforce(pi.multiply(e));
        actual = NC_EVAL.enforce(product.toBigDecimal());

        TestUtils.assertEquals(expected, actual, NC_EVAL);

        TestUtils.assertTrue(actual.compareTo(expected) == 0);

        // Negated both

        pi = BigMath.PI.negate();
        e = BigMath.E.negate();

        left = Quadruple.valueOf(pi);
        right = Quadruple.valueOf(e);

        product = left.multiply(right);

        expected = NC_EVAL.enforce(pi.multiply(e));
        actual = NC_EVAL.enforce(product.toBigDecimal());

        TestUtils.assertEquals(expected, actual, NC_EVAL);

        TestUtils.assertTrue(actual.compareTo(expected) == 0);
    }

    @Test
    public void testSubtract() {

        BigDecimal pi = BigMath.PI;
        BigDecimal e = BigMath.E;

        Quadruple left = Quadruple.valueOf(pi);
        Quadruple right = Quadruple.valueOf(e);

        Quadruple difference = left.subtract(right);

        BigDecimal expected = NC_EVAL.enforce(pi.subtract(e));
        BigDecimal actual = NC_EVAL.enforce(difference.toBigDecimal());

        TestUtils.assertEquals(expected, actual, NC_EVAL);

        TestUtils.assertTrue(actual.compareTo(expected) == 0);
    }

}
