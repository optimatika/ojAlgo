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
package org.ojalgo.random;

import static org.ojalgo.function.constant.PrimitiveMath.*;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.type.StandardType;
import org.ojalgo.type.context.NumberContext;

public class ChiSquareDistributionTest {

    private static final NumberContext ACCURACY = StandardType.MATH_032.withPrecision(2).withScale(3);

    static void doTestLowerTail(final int degreesOfFreedom, final double[] criticalValues) {

        double[] probabilities = new double[] { 0.10, 0.05, 0.025, 0.01, 0.001 };

        ChiSquareDistribution distribution = ChiSquareDistribution.of(degreesOfFreedom);

        for (int i = 0; i < probabilities.length; i++) {
            // BasicLogger.debug("Degree {} ({}): {} <=> {}", degreesOfFreedom, probabilities[i], criticalValues[i], distribution.getQuantile(probabilities[i]));
            TestUtils.assertEquals(criticalValues[i], distribution.getQuantile(probabilities[i]), ACCURACY);
        }
    }

    static void doTestUpperTail(final int degreesOfFreedom, final double[] criticalValues) {

        double[] probabilities = new double[] { 0.90, 0.95, 0.975, 0.99, 0.999 };

        ChiSquareDistribution distribution = ChiSquareDistribution.of(degreesOfFreedom);

        for (int i = 0; i < probabilities.length; i++) {
            // BasicLogger.debug("Degree {} ({}): {} <=> {}", degreesOfFreedom, probabilities[i], criticalValues[i], distribution.getQuantile(probabilities[i]));
            TestUtils.assertEquals(criticalValues[i], distribution.getQuantile(probabilities[i]), ACCURACY);
        }
    }

    @Test
    public void testApproximation() {

        NumberContext accuracy1 = StandardType.MATH_032;
        NumberContext accuracy2 = accuracy1.withPrecision(2);

        int degree = 100;

        Normal normal = new Normal(degree, Math.sqrt(2 * degree));

        ChiSquareDistribution general = new ChiSquareDistribution(degree);

        TestUtils.assertEquals(normal.getExpected(), general.getExpected(), accuracy1);
        TestUtils.assertEquals(normal.getVariance(), general.getVariance(), accuracy1);
        TestUtils.assertEquals(normal.getStandardDeviation(), general.getStandardDeviation(), accuracy1);

        for (int i = 1; i < 10; i++) {
            double p = i / TEN;
            double x = normal.getQuantile(p);

            TestUtils.assertEquals(normal.getDensity(x), general.getDensity(x), accuracy2);
            TestUtils.assertEquals(p, general.getDistribution(x), accuracy2);
            TestUtils.assertEquals(x, general.getQuantile(p), accuracy2);
        }
    }

    @Test
    public void testDegree2() {

        ChiSquareDistribution specific = new ChiSquareDistribution.Degree2();
        ChiSquareDistribution general = new ChiSquareDistribution(2);

        TestUtils.assertEquals(general.getExpected(), specific.getExpected());
        TestUtils.assertEquals(general.getVariance(), specific.getVariance());
        TestUtils.assertEquals(general.getStandardDeviation(), specific.getStandardDeviation());

        for (int i = 0; i <= 16; i++) {

            double x = i / TWO; // [0,8]
            double p = i / (EIGHT + EIGHT); // [0,1]
            // BasicLogger.debug("x={} & p={}", x, p);

            TestUtils.assertEquals(general.getDensity(x), specific.getDensity(x));
            TestUtils.assertEquals(general.getDistribution(x), specific.getDistribution(x));

            TestUtils.assertEquals(general.getQuantile(p), specific.getQuantile(p));

            // BasicLogger.debug("Distribution: gen={} & spec={}", general.getDistribution(x), specific.getDistribution(x));

        }

    }

    @Test
    public void testDistributionOfInfinity() {

        for (int degreesOfFreedom = 1; degreesOfFreedom <= 100; degreesOfFreedom++) {

            ChiSquareDistribution distribution = ChiSquareDistribution.of(degreesOfFreedom);

            TestUtils.assertEquals("" + degreesOfFreedom, ONE, distribution.getDistribution(Double.POSITIVE_INFINITY), ZERO);
            TestUtils.assertEquals("" + degreesOfFreedom, ZERO, distribution.getDensity(Double.POSITIVE_INFINITY), ZERO);
        }
    }

    @Test
    public void testDistributionOfLargeValues() {

        for (int degreesOfFreedom = 1; degreesOfFreedom <= 50; degreesOfFreedom++) {

            ChiSquareDistribution distribution = ChiSquareDistribution.of(degreesOfFreedom);

            double previous = ZERO;
            for (double value = ONE; value <= 1000; value++) {
                double probability = distribution.getDistribution(value);
                TestUtils.assertTrue(degreesOfFreedom + ": " + value, probability >= previous - 1E-12 && probability <= ONE + 1E-12);
                previous = probability;
            }
            TestUtils.assertEquals(ONE, previous, 1E-12);
        }
    }

    @Test
    public void testDistributionOfNegativeValues() {

        for (int degreesOfFreedom = 1; degreesOfFreedom <= 100; degreesOfFreedom++) {

            ChiSquareDistribution distribution = ChiSquareDistribution.of(degreesOfFreedom);

            for (double value : new double[] { ZERO, -0.5, -1.0, -10.0, -1000.0 }) {
                TestUtils.assertEquals(degreesOfFreedom + ": " + value, ZERO, distribution.getDistribution(value), ZERO);
            }
        }
    }

    /**
     * The expected values are calculated with mpmath.
     */
    @Test
    public void testManyDegreesOfFreedom() {

        NumberContext accuracy = NumberContext.of(8);

        TestUtils.assertEquals(0.52633934671803086, ChiSquareDistribution.of(51).getDistribution(51.0), accuracy);
        TestUtils.assertEquals(0.039372300368661293, ChiSquareDistribution.of(51).getDensity(51.0), accuracy);
        TestUtils.assertEquals(0.97648760219019132, ChiSquareDistribution.of(100).getDistribution(130.0), accuracy);
        TestUtils.assertEquals(0.0032997291091396676, ChiSquareDistribution.of(100).getDensity(130.0), accuracy);
        TestUtils.assertEquals(0.034115194861467119, ChiSquareDistribution.of(400).getDistribution(350.0), accuracy);
        TestUtils.assertEquals(0.0029251538668280451, ChiSquareDistribution.of(400).getDensity(350.0), accuracy);
        TestUtils.assertEquals(0.50594714617076036, ChiSquareDistribution.of(1000).getDistribution(1000.0), accuracy);
        TestUtils.assertEquals(0.0089191339347558895, ChiSquareDistribution.of(1000).getDensity(1000.0), accuracy);
        TestUtils.assertEquals(0.76032319517447864, ChiSquareDistribution.of(1000000).getDistribution(1001000.0), accuracy);
        TestUtils.assertEquals(0.00021951268697256289, ChiSquareDistribution.of(1000000).getDensity(1001000.0), accuracy);

        TestUtils.assertEquals(95.968748478163831, ChiSquareDistribution.of(50).getQuantile(0.9999), accuracy);
        TestUtils.assertEquals(25.368018495373527, ChiSquareDistribution.of(51).getQuantile(0.001), accuracy);
        TestUtils.assertEquals(97.337098355968687, ChiSquareDistribution.of(51).getQuantile(0.9999), accuracy);
        TestUtils.assertEquals(999.33341240338097, ChiSquareDistribution.of(1000).getQuantile(0.5), accuracy);
        TestUtils.assertEquals(1003292.8936864126, ChiSquareDistribution.of(1000000).getQuantile(0.99), accuracy);
    }

    @Test
    public void testQuantileIsInverseOfDistribution() {

        for (int degreesOfFreedom : new int[] { 1, 2, 3, 4, 5, 10, 30, 50, 51, 100, 342, 343, 1_000, 10_000 }) {

            ChiSquareDistribution distribution = ChiSquareDistribution.of(degreesOfFreedom);

            for (double probability : new double[] { 1E-9, 1E-6, 0.001, 0.01, 0.1, 0.25, 0.5, 0.75, 0.9, 0.99, 0.999, 0.9999, 0.999999 }) {
                TestUtils.assertEquals(degreesOfFreedom + ": " + probability, probability, distribution.getDistribution(distribution.getQuantile(probability)),
                        1E-11);
            }

            TestUtils.assertEquals(ZERO, distribution.getQuantile(ZERO), ZERO);
            TestUtils.assertTrue(Double.POSITIVE_INFINITY == distribution.getQuantile(ONE));
        }
    }

    /**
     * https://www.itl.nist.gov/div898/handbook/eda/section3/eda3674.htm
     */
    @Test
    public void testTableComparison() {

        ChiSquareDistributionTest.doTestUpperTail(1, new double[] { 2.706, 3.841, 5.024, 6.635, 10.828 });
        ChiSquareDistributionTest.doTestUpperTail(2, new double[] { 4.605, 5.991, 7.378, 9.210, 13.816 });
        ChiSquareDistributionTest.doTestUpperTail(5, new double[] { 9.236, 11.070, 12.833, 15.086, 20.515 });
        ChiSquareDistributionTest.doTestUpperTail(10, new double[] { 15.987, 18.307, 20.483, 23.209, 29.588 });
        ChiSquareDistributionTest.doTestUpperTail(20, new double[] { 28.412, 31.410, 34.170, 37.566, 45.315 });
        ChiSquareDistributionTest.doTestUpperTail(50, new double[] { 63.167, 67.505, 71.420, 76.154, 86.661 });
        ChiSquareDistributionTest.doTestUpperTail(100, new double[] { 118.498, 124.342, 129.561, 135.807, 149.449 });

        ChiSquareDistributionTest.doTestLowerTail(1, new double[] { .016, .004, .001, .000, .000 });
        ChiSquareDistributionTest.doTestLowerTail(2, new double[] { .211, .103, .051, .020, .002 });
        ChiSquareDistributionTest.doTestLowerTail(5, new double[] { 1.610, 1.145, .831, .554, .210 });
        ChiSquareDistributionTest.doTestLowerTail(10, new double[] { 4.865, 3.940, 3.247, 2.558, 1.479 });
        ChiSquareDistributionTest.doTestLowerTail(20, new double[] { 12.443, 10.851, 9.591, 8.260, 5.921 });
        ChiSquareDistributionTest.doTestLowerTail(50, new double[] { 37.689, 34.764, 32.357, 29.707, 24.674 });
        ChiSquareDistributionTest.doTestLowerTail(100, new double[] { 82.358, 77.929, 74.222, 70.065, 61.918 });
    }

}
