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

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;

public class CauchyTest {

    /**
     * The expected values are calculated with 60 digits.
     */
    @Test
    public void testDistribution() {

        Cauchy standard = Cauchy.standard();

        TestUtils.assertEquals(0.5, standard.getDistribution(0.0), 1E-15);
        TestUtils.assertEquals(0.25, standard.getDistribution(-1.0), 1E-15);
        TestUtils.assertEquals(0.75, standard.getDistribution(1.0), 1E-15);
        TestUtils.assertEquals(0.0, standard.getDistribution(Double.NEGATIVE_INFINITY), 1E-15);
        TestUtils.assertEquals(1.0, standard.getDistribution(Double.POSITIVE_INFINITY), 1E-15);

        TestUtils.assertEquals(1.0, standard.getDistribution(-1000.0) / 0.0003183097800805589, 1E-14);
        TestUtils.assertEquals(1.0, standard.getDistribution(-1E5) / 3.1830988617318035E-6, 1E-14);

        TestUtils.assertEquals(1.0, Cauchy.of(3.0, 2.0).getDistribution(-1997.0) / 0.0003183097800805589, 1E-14);
    }

    /**
     * The expected values are calculated with 80 digits.
     */
    @Test
    public void testQuantile() {

        double[][] cases = { // probability, quantile
                { 1E-300, -3.1830988618379066E299 }, { 1E-20, -3.1830988618379067E19 }, { 1E-12, -3.1830988618379065E11 }, { 0.001, -318.30883898555044 },
                { 0.1, -3.077683537175253 }, { 0.3, -0.7265425280053609 }, { 0.6, 0.32491969623290623 }, { 0.9, 3.077683537175254 },
                { 0.999, 318.30883898555015 }, };

        Cauchy standard = Cauchy.standard();
        Cauchy other = Cauchy.of(3.0, 2.0);

        for (double[] c : cases) {
            TestUtils.assertEquals("p=" + c[0], 1.0, standard.getQuantile(c[0]) / c[1], 1E-14);
            TestUtils.assertEquals("p=" + c[0], 1.0, other.getQuantile(c[0]) / (3.0 + (2.0 * c[1])), 1E-14);
            TestUtils.assertEquals("p=" + c[0], 1.0, standard.getDistribution(standard.getQuantile(c[0])) / c[0], 1E-14);
        }

        TestUtils.assertEquals(0.0, standard.getQuantile(0.5), 1E-15);
        TestUtils.assertTrue(standard.getQuantile(0.0) == Double.NEGATIVE_INFINITY);
        TestUtils.assertTrue(standard.getQuantile(1.0) == Double.POSITIVE_INFINITY);
    }

}
