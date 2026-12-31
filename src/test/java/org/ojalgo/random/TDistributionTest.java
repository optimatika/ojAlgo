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

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.Timeout.ThreadMode;
import org.ojalgo.TestUtils;
import org.ojalgo.type.StandardType;
import org.ojalgo.type.context.NumberContext;

public class TDistributionTest {

    private static final NumberContext ACCURACY = StandardType.MATH_032.withPrecision(2).withScale(3);

    static void doTableTest(final int degreesOfFreedom, final double[] values) {

        double[] probabilities = { 0.90, 0.95, 0.975, 0.99, 0.995, 0.999, 0.9995 };

        TDistribution distribution = TDistribution.of(degreesOfFreedom);

        for (int i = 0; i < probabilities.length; i++) {
            // BasicLogger.debug("Degree {} ({}): {} <=> {}", degreesOfFreedom, probabilities[i], values[i], distribution.getQuantile(probabilities[i]));
            TestUtils.assertEquals(values[i], distribution.getQuantile(probabilities[i]), ACCURACY);
        }
    }

    @Test
    public void testAgainstSpecificVariants() {

        TDistribution s1 = new TDistribution.Degree1();
        TDistribution g1 = new TDistribution(1);

        TDistribution s2 = new TDistribution.Degree2();
        TDistribution g2 = new TDistribution(2);

        TDistribution s3 = new TDistribution.Degree3();
        TDistribution g3 = new TDistribution(3);

        TDistribution s4 = new TDistribution.Degree4();
        TDistribution g4 = new TDistribution(4);

        TDistribution s5 = new TDistribution.Degree5();
        TDistribution g5 = new TDistribution(5);

        //        TDistribution sInf = new TDistribution.DegreeInfinity();
        //        TDistribution gInf = new TDistribution(Integer.MAX_VALUE);

        for (int x = -5; x <= 5; x++) {

            TestUtils.assertEquals("Density(1): " + x, s1.getDensity(x), g1.getDensity(x));
            TestUtils.assertEquals("Distribution(1): " + x, s1.getDistribution(x), g1.getDistribution(x), ACCURACY);

            TestUtils.assertEquals("Density(2): " + x, s2.getDensity(x), g2.getDensity(x));
            TestUtils.assertEquals("Distribution(2): " + x, s2.getDistribution(x), g2.getDistribution(x), ACCURACY);

            TestUtils.assertEquals("Density(3): " + x, s3.getDensity(x), g3.getDensity(x));
            TestUtils.assertEquals("Distribution(3): " + x, s3.getDistribution(x), g3.getDistribution(x), ACCURACY);

            TestUtils.assertEquals("Density(4): " + x, s4.getDensity(x), g4.getDensity(x));
            TestUtils.assertEquals("Distribution(4): " + x, s4.getDistribution(x), g4.getDistribution(x), ACCURACY);

            TestUtils.assertEquals("Density(5): " + x, s5.getDensity(x), g5.getDensity(x));
            TestUtils.assertEquals("Distribution(5): " + x, s5.getDistribution(x), g5.getDistribution(x), ACCURACY);

            //            TestUtils.assertEquals("Density(Inf): " + x, sInf.getDensity(x), gInf.getDensity(x), ACCURACY);
            //            TestUtils.assertEquals("Distribution(Inf): " + x, sInf.getDistribution(x), gInf.getDistribution(x), ACCURACY);
        }
    }

    /**
     * scipy.stats.t.cdf(x, df), SciPy 1.18.1
     */
    @Test
    public void testDistributionAgainstSciPy() {
        double[][] cases = { // degrees of freedom, x, cdf
                { 3, -3.0, 0.02883444281121865 }, { 3, -0.5, 0.3257239824240755 }, { 3, 0.2, 0.5728648353768605 }, { 3, 2.5, 0.9561466764959672 },
                { 6, -3.0, 0.012004098377865468 }, { 6, -0.5, 0.31744 }, { 6, 0.2, 0.5759565042430292 }, { 6, 2.5, 0.9767358838579163 },
                { 10, -3.0, 0.006671827511284785 }, { 10, -0.5, 0.3139468028714865 }, { 10, 0.2, 0.5772554043098272 }, { 10, 2.5, 0.9842765778816955 },
                { 30, -3.0, 0.0026949820328259727 }, { 30, -0.5, 0.3103615024425636 }, { 30, 0.2, 0.5785849214703376 }, { 30, 2.5, 0.9909421754659666 }, };
        for (double[] c : cases) {
            TestUtils.assertEquals("df=" + c[0] + ", x=" + c[1], c[2], TDistribution.of((int) c[0]).getDistribution(c[1]), 1E-10);
        }
    }

    @Test
    public void testDistributionAtInfinity() {

        for (int degreesOfFreedom : new int[] { 1, 2, 3, 4, 5, 6, 10, 30, 100 }) {

            TDistribution distribution = TDistribution.of(degreesOfFreedom);

            for (double value : new double[] { 1E200, Double.POSITIVE_INFINITY }) {
                TestUtils.assertEquals(1.0, distribution.getDistribution(value), 1E-15);
                TestUtils.assertEquals(0.0, distribution.getDistribution(-value), 1E-15);
            }
        }
    }

    @Test
    public void testDistributionCloseToZero() {

        for (int degreesOfFreedom : new int[] { 1, 2, 3, 4, 5, 6, 10, 30, 100 }) {
            TestUtils.assertEquals(0.5, TDistribution.of(degreesOfFreedom).getDistribution(0.0), 1E-12);
        }

        TestUtils.assertEquals(0.538839640717796, TDistribution.of(10).getDistribution(0.1), 1E-12);
        TestUtils.assertEquals(0.461160359282204, TDistribution.of(10).getDistribution(-0.1), 1E-12);
    }

    /**
     * The expected values are calculated with 60 digits.
     */
    @Test
    public void testDistributionInTheLowerTail() {
        double[][] cases = { // degrees of freedom, x, cdf
                { 1, -4.0, 0.07797913037736932 }, { 1, -10.0, 0.03172551743055357 }, { 1, -1000.0, 0.0003183097800805589 }, { 1, -1E5, 3.1830988617318035E-6 },
                { 2, -4.0, 0.02859547920896832 }, { 2, -10.0, 0.004926228511662845 }, { 2, -1000.0, 4.9999925000125E-7 }, { 2, -1E5, 4.99999999925E-11 },
                { 3, -4.0, 0.014004228005073083 }, { 3, -10.0, 0.0010641995292070751 }, { 3, -1000.0, 1.1026538212882963E-9 },
                { 3, -1E5, 1.1026577904466273E-15 }, { 4, -4.0, 0.008065044950046266 }, { 4, -10.0, 0.00028100181135799556 },
                { 4, -1000.0, 2.9999800001049993E-12 }, { 4, -1E5, 2.999999998E-20 }, { 5, -4.0, 0.005161707740415727 }, { 5, -10.0, 8.54737878714818E-5 },
                { 5, -1000.0, 9.490065565989857E-15 }, { 5, -1E5, 9.490167235394325E-25 }, { 6, -4.0, 0.003559488981874051 },
                { 6, -10.0, 2.8959913774768127E-5 }, { 6, -1000.0, 3.374946844324082E-17 }, { 6, -1E5, 3.374999994684375E-29 }, };
        for (double[] c : cases) {
            double actual = TDistribution.of((int) c[0]).getDistribution(c[1]);
            TestUtils.assertEquals("df=" + c[0] + ", x=" + c[1], 1.0, actual / c[2], 1E-12);
        }
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS, threadMode = ThreadMode.SEPARATE_THREAD)
    public void testLowerTail() {

        for (int degreesOfFreedom : new int[] { 1, 2, 3, 4, 5, 6, 10, 30, 100 }) {

            TDistribution distribution = TDistribution.of(degreesOfFreedom);

            TestUtils.assertEquals(0.0, distribution.getQuantile(0.5), 1E-12);

            for (double probability : new double[] { 0.0005, 0.005, 0.025, 0.1, 0.25, 0.4 }) {
                TestUtils.assertEquals(-distribution.getQuantile(1.0 - probability), distribution.getQuantile(probability), ACCURACY);
                TestUtils.assertEquals(probability, distribution.getDistribution(distribution.getQuantile(probability)), 0.001);
            }
        }
    }

    /**
     * scipy.stats.t.ppf(p, df), SciPy 1.18.1
     */
    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS, threadMode = ThreadMode.SEPARATE_THREAD)
    public void testQuantileAgainstSciPy() {
        double[][] cases = { // degrees of freedom, p, ppf
                { 3, 0.05, -2.353363434801824 }, { 3, 0.25, -0.7648923284043444 }, { 3, 0.4, -0.2766706623326898 }, { 3, 0.6, 0.2766706623326898 },
                { 3, 0.9, 1.637744353696209 }, { 3, 0.975, 3.1824463052837078 }, { 6, 0.05, -1.943180280515305 }, { 6, 0.25, -0.7175581964914126 },
                { 6, 0.4, -0.2648345329335734 }, { 6, 0.6, 0.2648345329335734 }, { 6, 0.9, 1.4397557472651483 }, { 6, 0.975, 2.4469118511449786 },
                { 10, 0.05, -1.812461122811676 }, { 10, 0.25, -0.6998120613124317 }, { 10, 0.4, -0.2601848294920803 }, { 10, 0.6, 0.2601848294920803 },
                { 10, 0.9, 1.372183641110336 }, { 10, 0.975, 2.228138851986274 }, { 30, 0.05, -1.6972608865939574 }, { 30, 0.25, -0.6827556933212927 },
                { 30, 0.4, -0.2556053649519128 }, { 30, 0.6, 0.2556053649519128 }, { 30, 0.9, 1.3104150253913955 }, { 30, 0.975, 2.0422724563012378 }, };
        for (double[] c : cases) {
            TestUtils.assertEquals("df=" + c[0] + ", p=" + c[1], c[2], TDistribution.of((int) c[0]).getQuantile(c[1]), NumberContext.of(8));
        }
    }

    /**
     * The expected values are calculated with mpmath.
     */
    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS, threadMode = ThreadMode.SEPARATE_THREAD)
    public void testQuantileInTheTails() {
        double[][] cases = { // degrees of freedom, p, quantile
                { 3, 1E-9, -1033.1096745038078 }, { 3, 1E-6, -103.29946778041935 }, { 3, 0.0001, -22.203742273204185 }, { 3, 0.999, 10.214531852407386 },
                { 3, 0.9999, 22.203742273204185 }, { 3, 0.999999, 103.29946778041935 }, { 5, 1E-9, -98.93722464836996 }, { 5, 1E-6, -24.771029720515944 },
                { 5, 0.0001, -9.67756630088259 }, { 5, 0.999, 5.89342953135601 }, { 5, 0.9999, 9.67756630088259 }, { 5, 0.999999, 24.771029720515944 },
                { 10, 1E-9, -20.144697766673996 }, { 10, 1E-6, -9.75199549094058 }, { 10, 0.0001, -5.693820101457512 }, { 10, 0.999, 4.143700494046589 },
                { 10, 0.9999, 5.693820101457512 }, { 10, 0.999999, 9.75199549094058 }, { 30, 1E-9, -8.445862796274243 }, { 30, 1E-6, -5.871117120418883 },
                { 30, 0.0001, -4.233985957272021 }, { 30, 0.999, 3.385184866829305 }, { 30, 0.9999, 4.233985957272021 }, { 30, 0.999999, 5.871117120418883 },
                { 100, 1E-9, -6.598939820655532 }, { 100, 1E-6, -5.048830877228346 }, { 100, 0.0001, -3.8615997909500597 }, { 100, 0.999, 3.173739493738783 },
                { 100, 0.9999, 3.8615997909500597 }, { 100, 0.999999, 5.048830877228346 }, };
        for (double[] c : cases) {
            TDistribution distribution = TDistribution.of((int) c[0]);
            TestUtils.assertEquals("df=" + c[0] + ", p=" + c[1], c[2], distribution.getQuantile(c[1]), NumberContext.of(8));
        }
        for (int degreesOfFreedom : new int[] { 3, 5, 6, 10, 30, 100 }) {
            TDistribution distribution = TDistribution.of(degreesOfFreedom);
            TestUtils.assertTrue(Double.NEGATIVE_INFINITY == distribution.getQuantile(0.0));
            TestUtils.assertTrue(Double.POSITIVE_INFINITY == distribution.getQuantile(1.0));
        }
    }

    /**
     * https://www.statisticshowto.com/tables/inverse-t-distribution-table/
     */
    @Test
    public void testTableComparison() {

        TDistributionTest.doTableTest(1, new double[] { 3.078, 6.314, 12.706, 31.821, 63.656, 318.289, 636.578 });
        TDistributionTest.doTableTest(2, new double[] { 1.886, 2.920, 4.303, 6.965, 9.925, 22.328, 31.600 });
        TDistributionTest.doTableTest(3, new double[] { 1.638, 2.353, 3.182, 4.541, 5.841, 10.214, 12.924 });
        TDistributionTest.doTableTest(4, new double[] { 1.533, 2.132, 2.776, 3.747, 4.604, 7.173, 8.610 });
        TDistributionTest.doTableTest(5, new double[] { 1.476, 2.015, 2.571, 3.365, 4.032, 5.894, 6.869 });
        TDistributionTest.doTableTest(10, new double[] { 1.372, 1.812, 2.228, 2.764, 3.169, 4.144, 4.587 });
        TDistributionTest.doTableTest(Integer.MAX_VALUE, new double[] { 1.282, 1.645, 1.960, 2.326, 2.576, 3.091, 3.291 });
    }

}
