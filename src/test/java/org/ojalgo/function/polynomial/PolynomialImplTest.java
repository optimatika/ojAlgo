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
package org.ojalgo.function.polynomial;

import java.math.BigDecimal;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.random.Uniform;
import org.ojalgo.scalar.RationalNumber;
import org.ojalgo.structure.Access1D;
import org.ojalgo.type.context.NumberContext;

public class PolynomialImplTest {

    @Test
    public void testAddPolynomials() {

        PolynomialR064 degree3 = PolynomialR064.wrap(1D, 1D, 1D, 1D);
        PolynomialR064 degree2 = PolynomialR064.wrap(1D, 1D, 1D);
        PolynomialR064 degree1 = PolynomialR064.wrap(1D, 1D);
        PolynomialR064 degree0 = PolynomialR064.wrap(1D);

        PolynomialFunction<Double> expected = PolynomialR064.wrap(4D, 3D, 2D, 1D);
        PolynomialFunction<Double> actual = degree3.add(degree2).add(degree1).add(degree0);

        TestUtils.assertEquals(expected, actual);
    }

    @Test
    @Tag("unstable")
    public void testEstimation() {

        final int tmpMaxSamples = 9;

        for (int tmpSamples = 1; tmpSamples <= tmpMaxSamples; tmpSamples++) {

            final Uniform tmpRndm = new Uniform(-100, 200);

            final double[] x = new double[tmpSamples];
            final double[] y = new double[tmpSamples];

            for (int i = 0; i < tmpSamples; i++) {
                x[i] = tmpRndm.doubleValue();
                y[i] = tmpRndm.doubleValue();
            }

            final int tmpDegree = tmpSamples - 1;
            final PolynomialR064 tmpPoly = new PolynomialR064(tmpDegree);

            tmpPoly.estimate(Access1D.wrap(x), Access1D.wrap(y));

            final NumberContext tmpEquals = NumberContext.of(7, 14);
            for (int i = 0; i < tmpSamples; i++) {
                TestUtils.assertEquals(y[i], tmpPoly.invoke(x[i]), tmpEquals);
            }
        }
    }

    /**
     * The least squares line is exactly 1.09 + 1.94x. The result should have the precision of the number
     * type.
     */
    @Test
    public void testEstimationAccuracy() {

        Access1D<BigDecimal> x = Access1D.wrap(new BigDecimal[] { BigDecimal.ZERO, BigDecimal.ONE, new BigDecimal("2"), new BigDecimal("3") });
        Access1D<BigDecimal> y = Access1D.wrap(new BigDecimal[] { new BigDecimal("1.1"), new BigDecimal("2.9"), new BigDecimal("5.2"), new BigDecimal("6.8") });

        BigDecimal[] expected = { new BigDecimal("1.09"), new BigDecimal("1.94") };

        PolynomialR128 quadruple = new PolynomialR128(1);
        PolynomialR256 decimal = new PolynomialR256(1);
        PolynomialQ128 rational = new PolynomialQ128(1);

        quadruple.estimate(x, y);
        decimal.estimate(x, y);
        rational.estimate(x, y);

        for (int i = 0; i < expected.length; i++) {
            TestUtils.assertEquals(0D, quadruple.get(i).toBigDecimal().subtract(expected[i]).doubleValue(), 1E-29);
            TestUtils.assertEquals(0D, decimal.get(i).subtract(expected[i]).doubleValue(), 1E-29);
            TestUtils.assertEquals(0D, rational.get(i).toBigDecimal().subtract(expected[i]).doubleValue(), 1E-17);
        }
    }

    /**
     * The number of coefficients to estimate is given by the size, also when they are all zero to start with.
     */
    @Test
    public void testEstimationR256() {

        Access1D<?> x = Access1D.wrap(new double[] { -1D, 0D, 1D, 2D, 3D });
        Access1D<?> y = Access1D.wrap(new double[] { 2D, 1D, 6D, 17D, 34D }); // 1 + 2x + 3x^2

        PolynomialR256 polynomial = new PolynomialR256(2);

        for (int i = 0; i < 2; i++) { // The second time there are coefficients already

            polynomial.estimate(x, y);

            TestUtils.assertEquals(3, polynomial.size());
            TestUtils.assertEquals(1D, polynomial.doubleValue(0), 1E-12);
            TestUtils.assertEquals(2D, polynomial.doubleValue(1), 1E-12);
            TestUtils.assertEquals(3D, polynomial.doubleValue(2), 1E-12);
        }
    }

    @Test
    public void testEvaluation() {

        final int tmpDegree = 10;

        final PolynomialR064 tmpPoly = new PolynomialR064(tmpDegree);

        tmpPoly.set(0, 5.0);

        for (double i = -100.0; i <= 100; i = i + 10.0) {
            TestUtils.assertEquals(5.0, tmpPoly.invoke(i), 1E-14 / PrimitiveMath.THREE);
        }

        tmpPoly.set(1, 1.0);

        for (double i = -100.0; i <= 100; i = i + 10.0) {
            TestUtils.assertEquals(5.0 + i, tmpPoly.invoke(i), 1E-14 / PrimitiveMath.THREE);
        }

        tmpPoly.set(2, 10.0);

        for (double i = -100.0; i <= 100; i = i + 10.0) {
            TestUtils.assertEquals(5.0 + i + 10.0 * (i * i), tmpPoly.invoke(i), 1E-14 / PrimitiveMath.THREE);
        }
    }

    /**
     * The products should be added up in double precision, so that the error doesn't grow with the degree.
     */
    @Test
    public void testMultiplyAccuracyR032() {

        float[] coefficients = new float[1001];
        double[] same = new double[1001];
        for (int i = 0; i < coefficients.length; i++) {
            coefficients[i] = 1F / (i + 1);
            same[i] = coefficients[i];
        }

        PolynomialR032 actual = PolynomialR032.wrap(coefficients).power(2);
        PolynomialR064 expected = PolynomialR064.wrap(same).power(2);

        TestUtils.assertEquals(expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            TestUtils.assertEquals(expected.doubleValue(i), actual.doubleValue(i), 6.0E-8 * expected.doubleValue(i));
        }
    }

    @Test
    public void testPower() {

        PolynomialR064 degree3 = PolynomialR064.wrap(1D, 1D, 1D, 1D);

        TestUtils.assertEquals(3, degree3.degree());

        TestUtils.assertEquals(0, degree3.power(0).degree());
        TestUtils.assertEquals(3, degree3.power(1).degree());
        TestUtils.assertEquals(6, degree3.power(2).degree());
        TestUtils.assertEquals(9, degree3.power(3).degree());
        TestUtils.assertEquals(12, degree3.power(4).degree());
        TestUtils.assertEquals(15, degree3.power(5).degree());

        degree3 = PolynomialR064.wrap(2D, 1D, 4D, 3D);

        PolynomialFunction<Double> expected = degree3.multiply(degree3);
        expected = expected.multiply(expected);
        expected = expected.multiply(expected);

        PolynomialFunction<Double> actual = degree3.power(8);

        TestUtils.assertEquals(expected, actual);
    }

    /**
     * (x + 100)^8 has coefficients of very different magnitude, and (x + 1/3)^5 should be exact.
     */
    @Test
    public void testPowerAccuracy() {

        PolynomialR064 primitive = PolynomialR064.wrap(100D, 1D).power(8);

        double[] expected = { 1E16, 8E14, 2.8E13, 5.6E11, 7E9, 5.6E7, 2.8E5, 800D, 1D };
        for (int i = 0; i < expected.length; i++) {
            TestUtils.assertEquals(expected[i], primitive.doubleValue(i), 1E-14 * expected[i]);
        }

        PolynomialQ128 rational = PolynomialQ128.wrap(RationalNumber.of(1, 3), RationalNumber.ONE).power(5);

        TestUtils.assertEquals(0, RationalNumber.of(1, 243).compareTo(rational.get(0)));
        TestUtils.assertEquals(0, RationalNumber.of(5, 81).compareTo(rational.get(1)));
        TestUtils.assertEquals(0, RationalNumber.of(5, 3).compareTo(rational.get(4)));
    }

    /**
     * A small leading coefficient matters when the argument is large, and must not be treated as zero.
     */
    @Test
    public void testSmallLeadingCoefficient() {

        PolynomialR064 polynomial = PolynomialR064.wrap(1D, 0D, 1E-17);

        TestUtils.assertEquals(2, polynomial.degree());
        TestUtils.assertEquals(1001D, polynomial.invoke(1E10), 1E-10);
        TestUtils.assertEquals(1001D, polynomial.negate().negate().invoke(1E10), 1E-10);
        TestUtils.assertEquals(1002D, polynomial.add(PolynomialR064.ONE).invoke(1E10), 1E-10);
        TestUtils.assertEquals(1001D, polynomial.multiply(PolynomialR064.ONE).invoke(1E10), 1E-10);

        TestUtils.assertEquals(16, PolynomialR064.wrap(1D, 0.001).power(16).degree());

        TestUtils.assertEquals(1, PolynomialR064.wrap(1D, 1D, 0D, 0D).degree());
    }

}
