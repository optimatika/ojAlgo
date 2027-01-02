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

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.ojalgo.TestUtils;
import org.ojalgo.function.constant.BigMath;
import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.function.constant.RationalMath;

public class RationalNumberTest extends ScalarTests {

    private static final Random RANDOM = new Random();

    private static void assertRounded(final BigDecimal expected, final RationalNumber actual) {
        BigDecimal error = actual.toBigDecimal().subtract(expected).abs();
        BigDecimal limit = expected.abs().multiply(new BigDecimal("2.0E-19"));
        TestUtils.assertTrue(expected + " != " + actual.toBigDecimal(), error.compareTo(limit) <= 0);
    }

    private static RationalNumber rational2(final double d) {
        final boolean negative = d < 0;
        double g = Math.abs(d);

        long[] ds = new long[40]; // TODO: 4alf: Isn't it too big? Or too small?
        double error = 1.0;

        int i;
        for (i = 0; i < ds.length && error > PrimitiveMath.MACHINE_EPSILON; i++) {
            if (g > Long.MAX_VALUE) {
                throw new ArithmeticException("Cannot fit a double into long!");
            }
            ds[i] = (long) Math.floor(g);
            double remainder = g - ds[i];
            g = 1.0 / remainder;
            error *= remainder;
        }
        i--;

        RationalNumber approximation = RationalNumber.valueOf(ds[i]);
        for (; --i >= 0;) {
            approximation = RationalNumber.valueOf(ds[i]).add(approximation.invert());
        }
        return negative ? approximation.negate() : approximation;
    }

    private final double myDiff = PrimitiveMath.MACHINE_EPSILON;

    @Test
    public void testAdd() {

        final RationalNumber tmpVal1 = RationalNumber.valueOf(1.25);
        final RationalNumber tmpVal2 = RationalNumber.valueOf(3.75);

        double myExp = 5.0;
        double myAct = tmpVal1.add(tmpVal2).doubleValue();

        TestUtils.assertEquals(myExp, myAct, PrimitiveMath.MACHINE_EPSILON);
    }

    @Test
    public void testDivide() {

        final RationalNumber tmpVal1 = RationalNumber.valueOf(1.25);
        final RationalNumber tmpVal2 = RationalNumber.valueOf(0.25);

        double myExp = 5.0;
        double myAct = tmpVal1.divide(tmpVal2).doubleValue();

        TestUtils.assertEquals(myExp, myAct, PrimitiveMath.MACHINE_EPSILON);
    }

    @Test
    public void testInfinity() {
        TestUtils.assertTrue(Double.isInfinite(RationalNumber.POSITIVE_INFINITY.doubleValue()));
        TestUtils.assertTrue(RationalNumber.POSITIVE_INFINITY.doubleValue() > 0.0);
        TestUtils.assertTrue(Double.isInfinite(RationalNumber.NEGATIVE_INFINITY.doubleValue()));
        TestUtils.assertTrue(RationalNumber.NEGATIVE_INFINITY.doubleValue() < 0.0);
        TestUtils.assertTrue(RationalNumber.isInfinite(RationalNumber.POSITIVE_INFINITY.add(RationalNumber.POSITIVE_INFINITY)));
    }

    @Test
    public void testInvert() {

        final RationalNumber tmpVal1 = RationalNumber.valueOf(1.25);

        double myExp = 0.8;
        double myAct = tmpVal1.invert().doubleValue();

        TestUtils.assertEquals(myExp, myAct, PrimitiveMath.MACHINE_EPSILON);
    }

    /**
     * {@link Long#MIN_VALUE} can't be negated. The operations used to overflow, return the wrong sign, or
     * create an instance with a negative denominator.
     */
    @Test
    public void testMinValue() {

        RationalNumber min = RationalNumber.MIN_VALUE;
        RationalNumber third = RationalNumber.of(Long.MIN_VALUE, 3L);
        RationalNumber half = RationalNumber.of(1L, 2L);

        TestUtils.assertTrue(RationalNumber.NEGATIVE_INFINITY.equals(min.multiply(RationalNumber.TWO)));
        TestUtils.assertTrue(RationalNumber.POSITIVE_INFINITY.equals(min.multiply(RationalNumber.NEG)));
        TestUtils.assertTrue(RationalNumber.POSITIVE_INFINITY.equals(min.multiply(min)));
        TestUtils.assertTrue(RationalNumber.POSITIVE_INFINITY.equals(min.power(2)));
        TestUtils.assertTrue(min.equals(min.multiply(RationalNumber.ONE)));
        TestUtils.assertTrue(RationalNumber.of(-(1L << 62), 1L).equals(min.multiply(half)));

        TestUtils.assertTrue(third.equals(min.divide(RationalNumber.of(3L, 1L))));
        TestUtils.assertTrue(RationalNumber.POSITIVE_INFINITY.equals(min.divide(RationalNumber.NEG)));
        TestUtils.assertTrue(RationalNumber.ONE.equals(min.divide(min)));
        TestUtils.assertTrue(RationalNumber.ZERO.equals(RationalNumber.ONE.divide(min)));
        TestUtils.assertTrue(RationalNumber.of(-1L, 1L << 62).equals(RationalNumber.TWO.divide(min)));

        TestUtils.assertTrue(RationalNumber.valueOf(-Long.MAX_VALUE).equals(min.add(RationalNumber.ONE)));
        TestUtils.assertTrue(RationalNumber.valueOf(-Long.MAX_VALUE).equals(min.add(half)));
        TestUtils.assertTrue(RationalNumber.NEG.equals(min.add(RationalNumber.MAX_VALUE)));
        TestUtils.assertTrue(RationalNumber.NEGATIVE_INFINITY.equals(min.subtract(RationalNumber.ONE)));
        TestUtils.assertTrue(RationalNumber.POSITIVE_INFINITY.equals(RationalNumber.ONE.subtract(min)));
        TestUtils.assertTrue(RationalNumber.ZERO.equals(min.subtract(min)));

        TestUtils.assertTrue(RationalNumber.POSITIVE_INFINITY.equals(min.negate()));
        TestUtils.assertTrue(RationalNumber.ZERO.equals(min.invert()));
        TestUtils.assertEquals(0x1.0p63 / 3.0, third.negate().doubleValue());
        TestUtils.assertEquals(-3.0 / 0x1.0p63, third.invert().doubleValue());

        TestUtils.assertTrue(RationalNumber.of(-(1L << 62), 3L).equals(RationalNumber.of(Long.MIN_VALUE, 6L)));
        TestUtils.assertTrue(RationalNumber.of(1L << 61, 1L).equals(RationalNumber.of(Long.MIN_VALUE, -4L)));
        TestUtils.assertTrue(RationalNumber.POSITIVE_INFINITY.equals(RationalNumber.of(Long.MIN_VALUE, -1L)));
        TestUtils.assertTrue(RationalNumber.ONE.equals(RationalNumber.of(Long.MIN_VALUE, Long.MIN_VALUE)));
        TestUtils.assertTrue(RationalNumber.of(-3L, 1L << 62).equals(RationalNumber.of(6L, Long.MIN_VALUE)));

        TestUtils.assertTrue(min.equals(RationalNumber.valueOf(Long.MIN_VALUE)));
        TestUtils.assertTrue(min.equals(RationalNumber.valueOf((double) Long.MIN_VALUE)));
    }

    @Test
    public void testMultiplication() {
        RationalNumber a = RationalNumber.valueOf(0.04919653065050689);
        RationalNumber b = RationalNumber.valueOf(1.2325077080153841);

        TestUtils.assertEquals(a.multiply(b).doubleValue(), a.doubleValue() * b.doubleValue(), myDiff);
    }

    @Test
    public void testMultiply() {

        final RationalNumber tmpVal1 = RationalNumber.valueOf(1.25);
        final RationalNumber tmpVal2 = RationalNumber.valueOf(4);

        double myExp = 5.0;
        double myAct = tmpVal1.multiply(tmpVal2).doubleValue();

        TestUtils.assertEquals(myExp, myAct, PrimitiveMath.MACHINE_EPSILON);
    }

    @Test
    public void testNaN() {
        TestUtils.assertEquals(Double.doubleToLongBits(RationalNumber.NaN.doubleValue()), Double.doubleToLongBits(Double.NaN));
        TestUtils.assertTrue(RationalNumber.isNaN(RationalNumber.NaN.add(RationalNumber.NaN)));
        TestUtils.assertTrue(RationalNumber.isNaN(RationalNumber.ONE.add(RationalNumber.NaN)));
        TestUtils.assertTrue(RationalNumber.isNaN(RationalNumber.NaN.add(RationalNumber.ONE)));
    }

    @Test
    public void testNegate() {

        final RationalNumber tmpVal1 = RationalNumber.valueOf(1.25);

        double myExp = -1.25;
        double myAct = tmpVal1.negate().doubleValue();

        TestUtils.assertEquals(myExp, myAct, PrimitiveMath.MACHINE_EPSILON);
    }

    @Test
    public void testPower() {

        RationalNumber base = RationalNumber.TWO;

        TestUtils.assertEquals(1L, base.power(0));
        TestUtils.assertEquals(2L, base.power(1));
        TestUtils.assertEquals(4L, base.power(2));
        TestUtils.assertEquals(8L, base.power(3));
        TestUtils.assertEquals(16L, base.power(4));
        TestUtils.assertEquals(32L, base.power(5));
        TestUtils.assertEquals(64L, base.power(6));
    }

    /**
     * {@link RationalMath.Prefix} could not be initialised, since it had prefixes that a
     * {@link RationalNumber} can not represent.
     */
    @Test
    public void testPrefix() throws ReflectiveOperationException {

        for (Field field : RationalMath.Prefix.class.getFields()) {

            BigDecimal expected = (BigDecimal) BigMath.Prefix.class.getField(field.getName()).get(null);
            RationalNumber actual = (RationalNumber) field.get(null);

            TestUtils.assertTrue(field.getName(), expected.compareTo(actual.toBigDecimal()) == 0);
        }

        TestUtils.assertEquals(RationalNumber.of(1L, 1_000_000_000_000_000_000L), RationalMath.Prefix.ATTO);
        TestUtils.assertEquals(RationalNumber.of(1_000_000_000_000_000_000L, 1L), RationalMath.Prefix.EXA);
    }

    @Test
    public void testRational() {
        TestUtils.assertEquals(RationalNumber.of(1, 10), RationalNumber.rational(0.1));
    }

    @Test
    public void testRationalNumber() {

        final RationalNumber tmpRat1 = RationalNumber.of(5, 1);
        final RationalNumber tmpRat2 = RationalNumber.of(2, 1);

        for (int i = 0; i < 100; i++) {
            tmpRat1.add(tmpRat2);
            tmpRat1.multiply(tmpRat2);
            tmpRat1.subtract(tmpRat2);
            tmpRat1.divide(tmpRat2);
        }
    }

    @Test
    public void testRationals() {
        for (int i = 0; i < 100; i++) {
            double d = RANDOM.nextGaussian();
            TestUtils.assertEquals("Failing for " + d, RationalNumberTest.rational2(d), RationalNumber.rational(d));
        }
    }

    /**
     * When the exact numerator or denominator is too large for a long both have to be rounded. That used to
     * lose more digits the further from 1 the result was.
     */
    @Test
    public void testRoundedResults() {

        MathContext context = MathContext.DECIMAL128;

        for (int exponent1 = -30; exponent1 <= 30; exponent1++) {
            for (int exponent2 = -30; exponent2 <= 30; exponent2++) {

                RationalNumber arg1 = RationalNumber.valueOf(Math.scalb(4.0 / 3.0, exponent1));
                RationalNumber arg2 = RationalNumber.valueOf(-Math.scalb(PrimitiveMath.SQRT_TWO, exponent2));

                BigDecimal numer1 = BigDecimal.valueOf(arg1.getNumerator());
                BigDecimal denom1 = BigDecimal.valueOf(arg1.getDenominator());
                BigDecimal numer2 = BigDecimal.valueOf(arg2.getNumerator());
                BigDecimal denom2 = BigDecimal.valueOf(arg2.getDenominator());

                BigDecimal product1 = numer1.multiply(denom2);
                BigDecimal product2 = numer2.multiply(denom1);
                BigDecimal denom = denom1.multiply(denom2);

                RationalNumberTest.assertRounded(product1.add(product2).divide(denom, context), arg1.add(arg2));
                RationalNumberTest.assertRounded(product1.subtract(product2).divide(denom, context), arg1.subtract(arg2));
                RationalNumberTest.assertRounded(numer1.multiply(numer2).divide(denom, context), arg1.multiply(arg2));
                RationalNumberTest.assertRounded(product1.divide(product2, context), arg1.divide(arg2));
            }
        }

        // Used to be infinity, and 1 / 9.1E18
        RationalNumber large = RationalNumber.valueOf(6_500_000_000_000_000_000L).add(RationalNumber.of(1L, 3L));
        TestUtils.assertTrue(large.toString(), RationalNumber.valueOf(6_500_000_000_000_000_000L).equals(large));
        TestUtils.assertTrue(RationalNumber.of(1L, 6_500_000_000_000_000_000L).equals(large.invert()));
        RationalNumber small = RationalNumber.of(1L, 6_500_000_000_000_000_000L).multiply(RationalNumber.of(3_000_000_001L, 3_000_000_002L));
        TestUtils.assertTrue(small.toString(), RationalNumber.of(1L, 6_500_000_002_166_666_666L).equals(small));
    }

    @Test
    public void testSubtract() {

        final RationalNumber tmpVal1 = RationalNumber.valueOf(1.25);
        final RationalNumber tmpVal2 = RationalNumber.valueOf(-3.75);

        double myExp = 5.0;
        double myAct = tmpVal1.subtract(tmpVal2).doubleValue();

        TestUtils.assertEquals(myExp, myAct, PrimitiveMath.MACHINE_EPSILON);
    }

    @ParameterizedTest(name = "#{index} valueOf({arguments})")
    @ValueSource(doubles = { 0.3, 0.25, 1e7, 5e8, -25.22e-4, 0.04919653065050689, 1.2325077080153841
    //                ,
    //                4223372036854775807.0,
    //                -4223372036854775808.0,
    //                9223372036854775807.0,
    //                -9223372036854775808.0
    })
    public void testValueOf(final double d) {

        final RationalNumber direct = RationalNumber.valueOf(d);
        final RationalNumber approximation = RationalNumber.valueOf(d);
        final RationalNumber viaBigDecimal = RationalNumber.valueOf(BigDecimal.valueOf(d));

        double viaDirect = direct.doubleValue();
        TestUtils.assertEquals(d, viaDirect, myDiff);
        TestUtils.assertEquals(d, approximation.doubleValue(), myDiff);
        TestUtils.assertEquals(d >= 0.0, direct.isAbsolute());
        double expected = viaBigDecimal.doubleValue();
        TestUtils.assertEquals(expected, viaDirect, myDiff);
    }

    @ParameterizedTest(name = "#{index} valueOf(longBitsToDouble({arguments}))")
    @ValueSource(longs = {
            //s eeeeeeeeee mmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmm
            0b0_1111111011_1001100110011001100110011001100110011001100110011010L, // 0.1
            0b0_1111110101_1111111111111111111111111111111111111111111111111111L, // * 2^{-62}
            0b0_1111110100_1111111111111111111111111111111111111111111111111111L, // * 2^{-63}
            0b0_1111110011_1111111111111111111111111111111111111111111111111111L, // * 2^{-64}
    })
    public void testValueOf(final long l) {
        this.testValueOf(Double.longBitsToDouble(l));
    }

    /**
     * Numbers too large, or too close to zero, for a numerator and denominator that are both long. The large
     * ones used to throw an ArithmeticException, and the small negative ones gave roughly -1E-19.
     */
    @Test
    public void testValueOfOutOfRange() {

        for (String number : new String[] { "9223372036854775808", "12345678901234567890.5", "1E+21", "1E+24", "1E+308" }) {

            BigDecimal value = new BigDecimal(number);

            TestUtils.assertTrue(number, RationalNumber.POSITIVE_INFINITY.equals(RationalNumber.valueOf(value)));
            TestUtils.assertTrue(number, RationalNumber.POSITIVE_INFINITY.equals(RationalNumber.parse(number)));
            TestUtils.assertTrue(number, RationalNumber.POSITIVE_INFINITY.equals(RationalNumber.valueOf(Double.valueOf(number))));
        }

        for (String number : new String[] { "-9223372036854775809", "-12345678901234567890.5", "-1E+21", "-1E+24", "-1E+308" }) {

            BigDecimal value = new BigDecimal(number);

            TestUtils.assertTrue(number, RationalNumber.NEGATIVE_INFINITY.equals(RationalNumber.valueOf(value)));
            TestUtils.assertTrue(number, RationalNumber.NEGATIVE_INFINITY.equals(RationalNumber.parse(number)));
            TestUtils.assertTrue(number, RationalNumber.NEGATIVE_INFINITY.equals(RationalNumber.valueOf(Double.valueOf(number))));
        }

        for (String number : new String[] { "1E-19", "1E-21", "1E-24", "-1E-19", "-1E-21", "-1E-24" }) {
            TestUtils.assertTrue(number, RationalNumber.ZERO.equals(RationalNumber.valueOf(new BigDecimal(number))));
        }

        // Used to give a finite number with some of the exponents, e.g. 5.4E15 rather than infinity with 1E35
        for (int exponent = 63; exponent <= Double.MAX_EXPONENT; exponent++) {
            for (double significand : new double[] { 1.0, 1.5, Math.nextDown(2.0) }) {

                double value = Math.scalb(significand, exponent);

                TestUtils.assertTrue(Double.toString(value), RationalNumber.POSITIVE_INFINITY.equals(RationalNumber.valueOf(value)));
                if (-value != Long.MIN_VALUE) {
                    TestUtils.assertTrue(Double.toString(-value), RationalNumber.NEGATIVE_INFINITY.equals(RationalNumber.valueOf(-value)));
                }
            }
        }

        // The limits are still exact
        TestUtils.assertTrue(RationalNumber.MAX_VALUE.equals(RationalNumber.valueOf(BigDecimal.valueOf(Long.MAX_VALUE))));
        TestUtils.assertTrue(RationalNumber.MIN_VALUE.equals(RationalNumber.valueOf(BigDecimal.valueOf(Long.MIN_VALUE))));
    }

    /**
     * When the numerator and denominator have to be rounded, a negative number is rounded the same way as the
     * corresponding positive.
     */
    @Test
    public void testValueOfRoundedNegative() {

        BigDecimal value = new BigDecimal("0.1234567890123456789012");
        RationalNumber positive = RationalNumber.valueOf(value);
        RationalNumber negative = RationalNumber.valueOf(value.negate());

        TestUtils.assertTrue(positive.negate().equals(negative));

        RationalNumber milli = RationalMath.Prefix.MILLI;
        RationalNumber atto = RationalMath.Prefix.ATTO;

        TestUtils.assertTrue(RationalNumber.ZERO.equals(atto.multiply(milli)));
        TestUtils.assertTrue(RationalNumber.ZERO.equals(atto.negate().multiply(milli)));
        TestUtils.assertTrue(positive.multiply(positive).negate().equals(positive.multiply(negative)));
    }

    /**
     * With numbers smaller than about 1E-3 the exact denominator can be too large for a long. The smaller the
     * number the fewer correct digits there used to be, e.g. 9 rather than 17 with 2E-10.
     */
    @Test
    public void testValueOfSmall() {

        for (double significand : new double[] { 1.0, Math.nextUp(1.0), 1.1, 4.0 / 3.0, PrimitiveMath.SQRT_TWO, 1.5, PrimitiveMath.GOLDEN_RATIO, 1.9,
                Math.nextDown(2.0) }) {
            for (int exponent = -62; exponent < 0; exponent++) {

                double value = Math.scalb(significand, exponent);

                RationalNumber positive = RationalNumber.valueOf(value);
                RationalNumber negative = RationalNumber.valueOf(-value);

                TestUtils.assertTrue(value + " != " + positive, value == positive.doubleValue());
                TestUtils.assertTrue(-value + " != " + negative, -value == negative.doubleValue());
                TestUtils.assertTrue(positive.negate().equals(negative));
            }
        }

        TestUtils.assertTrue(RationalNumber.of(1L, 1L << 62).equals(RationalNumber.valueOf(0x1.0p-62)));
        TestUtils.assertTrue(Math.nextUp(0x1.0p-63) == RationalNumber.valueOf(Math.nextUp(0x1.0p-63)).doubleValue());

        for (double value : new double[] { 0x1.0p-63, 1E-19, 1E-100, Double.MIN_NORMAL, Double.MIN_VALUE, 0.0 }) {
            TestUtils.assertTrue(RationalNumber.ZERO.equals(RationalNumber.valueOf(value)));
            TestUtils.assertTrue(RationalNumber.ZERO.equals(RationalNumber.valueOf(-value)));
        }
    }

}
