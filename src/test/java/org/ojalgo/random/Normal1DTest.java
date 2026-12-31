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
import org.ojalgo.array.Array1D;
import org.ojalgo.array.ArrayR064;
import org.ojalgo.matrix.store.RawStore;

public class Normal1DTest {

    /**
     * A variable with zero variance is always equal to its expected value, and does not affect the others.
     */
    @Test
    public void testZeroVariance() {

        double[] locations = { 1.0, 2.0, 3.0 };
        double[][] covariances = { { 4.0, 0.0, 1.0 }, { 0.0, 0.0, 0.0 }, { 1.0, 0.0, 1.0 } };

        Normal1D distribution = new Normal1D(ArrayR064.wrap(locations), RawStore.wrap(covariances));

        int nbSamples = 100_000;
        double[] first = new double[nbSamples];
        double[] third = new double[nbSamples];

        for (int s = 0; s < nbSamples; s++) {
            Array1D<Double> sample = distribution.doubleValue();
            first[s] = sample.doubleValue(0);
            TestUtils.assertEquals(2.0, sample.doubleValue(1), 1E-12);
            third[s] = sample.doubleValue(2);
        }

        SampleSet firstSet = SampleSet.wrap(ArrayR064.wrap(first));
        SampleSet thirdSet = SampleSet.wrap(ArrayR064.wrap(third));

        TestUtils.assertEquals(1.0, firstSet.getMean(), 0.1);
        TestUtils.assertEquals(3.0, thirdSet.getMean(), 0.1);
        TestUtils.assertEquals(4.0, firstSet.getVariance(), 0.2);
        TestUtils.assertEquals(1.0, thirdSet.getVariance(), 0.1);
        TestUtils.assertEquals(1.0, firstSet.getCovariance(thirdSet), 0.1);
    }

}
