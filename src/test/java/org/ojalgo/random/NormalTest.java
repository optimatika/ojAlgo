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

public class NormalTest {

    /**
     * Expected values from SciPy
     */
    @Test
    public void testDistributionInTheTails() {

        Normal standard = Normal.standard();

        TestUtils.assertEquals(1.0, standard.getDistribution(-5.0) / 2.866515718791933E-7, 1E-12);
        TestUtils.assertEquals(1.0, standard.getDistribution(-6.0) / 9.865876450376946E-10, 1E-12);
        TestUtils.assertEquals(1.0, standard.getDistribution(-10.0) / 7.61985302416047E-24, 1E-12);
        TestUtils.assertEquals(0.9999999990134123, standard.getDistribution(6.0), 1E-15);
        TestUtils.assertEquals(0.5, standard.getDistribution(0.0), 1E-15);

        TestUtils.assertEquals(1.0, Normal.of(3.0, 2.0).getDistribution(-9.0) / 9.865876450376946E-10, 1E-12);
    }

    /**
     * Expected values from SciPy
     */
    @Test
    public void testQuantileInTheTails() {

        Normal standard = Normal.standard();

        TestUtils.assertEquals(-3.090232306167813, standard.getQuantile(0.001), 1E-12);
        TestUtils.assertEquals(3.719016485455709, standard.getQuantile(0.9999), 1E-12);
        TestUtils.assertEquals(-4.753424308822899, standard.getQuantile(1E-6), 1E-12);
        TestUtils.assertEquals(-9.262340089798409, standard.getQuantile(1E-20), 1E-12);
        TestUtils.assertEquals(0.0, standard.getQuantile(0.5), 1E-15);
        TestUtils.assertEquals(Double.NEGATIVE_INFINITY, standard.getQuantile(0.0));
        TestUtils.assertEquals(Double.POSITIVE_INFINITY, standard.getQuantile(1.0));

        TestUtils.assertEquals(3.0 - (2.0 * 4.753424308822899), Normal.of(3.0, 2.0).getQuantile(1E-6), 1E-12);
    }

}
