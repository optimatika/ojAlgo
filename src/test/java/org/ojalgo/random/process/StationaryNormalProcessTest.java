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
package org.ojalgo.random.process;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.random.scedasticity.ARCH;
import org.ojalgo.random.scedasticity.GARCH;
import org.ojalgo.random.scedasticity.ScedasticityModel;

public class StationaryNormalProcessTest extends RandomProcessTests {

    /**
     * Every simulated realisation should start with the current variance. After that the expected variance is
     * {@code base + totalWeight * previousVariance} for ARCH(1) and GARCH(1,1). The process itself, and its
     * model, should not be affected by the simulation.
     */
    private static void doTestSimulate(final ScedasticityModel model, final double base, final double totalWeight) {

        StationaryNormalProcess process = StationaryNormalProcess.of(model);
        process.setValue(5.0);

        double initialVariance = model.getVariance();

        RandomProcess.SimulationResults results = process.simulate(100_000, 5, 1.0);

        double expected = initialVariance;
        for (int s = 0; s < 5; s++) {
            TestUtils.assertEquals(5.0, results.getSampleSet(s).getMean(), 0.05);
            TestUtils.assertEquals(expected, results.getSampleSet(s).getVariance(), 0.05 * expected);
            expected = base + totalWeight * expected;
        }

        TestUtils.assertEquals(5.0, process.getValue());
        TestUtils.assertEquals(initialVariance, model.getVariance());
    }

    /**
     * The current variance is lower than the long term variance, 1.0
     */
    @Test
    public void testSimulateARCH() {

        ARCH model = new ARCH(1).base(0.7).errorWeights(0.3);
        model.initialise(5.0, 1.0);

        StationaryNormalProcessTest.doTestSimulate(model, 0.7, 0.3);
    }

    /**
     * The current variance is higher than the long term variance, 0.1
     */
    @Test
    public void testSimulateGARCH() {

        GARCH model = new GARCH(1, 1).base(0.01).errorWeights(0.1).varianceWeights(0.8);
        model.initialise(5.0, 1.0);

        StationaryNormalProcessTest.doTestSimulate(model, 0.01, 0.9);
    }

    /**
     * A model that can't be copied can be used for everything but to simulate, and that leaves it unchanged.
     */
    @Test
    public void testSimulateWithoutCopy() {

        ScedasticityModel model = new ScedasticityModel() {

            private double myVariance = 1.0;

            @Override
            public double getMean() {
                return 0.0;
            }

            @Override
            public double getVariance() {
                return myVariance;
            }

            @Override
            public void initialise(final double mean, final double variance) {
                myVariance = variance;
            }

            @Override
            public void update(final double value) {
                myVariance = 0.5 * (myVariance + (value * value));
            }
        };

        StationaryNormalProcess process = StationaryNormalProcess.of(model);
        process.setValue(3.0);

        TestUtils.assertThrows(UnsupportedOperationException.class, () -> process.simulate(10, 5, 1.0));

        TestUtils.assertEquals(3.0, process.getValue());
        TestUtils.assertEquals(5.0, process.getDistribution(1.0).getVariance());
    }

}
