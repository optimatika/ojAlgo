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

import static org.ojalgo.function.constant.PrimitiveMath.TWO;

import java.util.Collection;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.array.Array1D;
import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.matrix.store.RawStore;
import org.ojalgo.random.Normal;
import org.ojalgo.random.Normal1D;
import org.ojalgo.random.process.GaussianField.Mean;
import org.ojalgo.type.context.NumberContext;
import org.ojalgo.type.keyvalue.EntryPair;

/**
 * @author apete
 */
public class GaussianProcessTest {

    /**
     * k(x1,x2) = exp(-|x1-x2|), without any noise
     */
    private static final GaussianField.Covariance<Double> EXPONENTIAL = new GaussianField.Covariance<>() {

        @Override
        public void calibrate(final Collection<EntryPair.KeyedPrimitive<Double>> observations, final Mean<Double> mean) {}

        @Override
        public double invoke(final Double key1, final Double key2) {
            return Math.exp(-Math.abs(key1.doubleValue() - key2.doubleValue()));
        }
    };

    /**
     * The current value is that of the last key, not the largest value.
     */
    @Test
    public void testCurrentValueIsAtLastKey() {

        GaussianProcess process = new GaussianProcess(EXPONENTIAL);
        process.addObservation(0.0, 2.0);
        process.addObservation(1.0, 1.0);

        TestUtils.assertEquals(1.0, process.getValue());

        process.setValue(3.0);

        TestUtils.assertEquals(3.0, process.getValue());
        TestUtils.assertEquals(2.0, process.getDistribution(-1.0).getExpected());
        TestUtils.assertEquals(3.0, process.getDistribution(0.0).getExpected());
    }

    /**
     * A single evaluation point is relative to the last key, several are the actual keys. With this
     * covariance function only the last observation matters for what comes after it: At distance d the mean
     * is exp(-d) times that value, and the variance is 1 - exp(-2d).
     */
    @Test
    public void testDistributionRelativeToLastKey() {

        GaussianProcess process = new GaussianProcess(EXPONENTIAL);
        process.addObservation(0.0, 1.0);
        process.addObservation(3.0, 2.0);

        for (double distance : new double[] { 0.5, 1.0, 2.0 }) {

            double expected = 2.0 * Math.exp(-distance);
            double variance = 1.0 - Math.exp(-2.0 * distance);

            Normal relative = process.getDistribution(distance);
            TestUtils.assertEquals(expected, relative.getExpected(), 1E-12);
            TestUtils.assertEquals(variance, relative.getVariance(), 1E-12);

            Normal1D absolute = process.getDistribution(new Double[] { 3.0 + distance });
            TestUtils.assertEquals(expected, absolute.getExpected().doubleValue(0), 1E-12);
            TestUtils.assertEquals(variance, absolute.getVariance().doubleValue(0), 1E-12);
        }

        Normal next = process.getDistribution(1.0);
        TestUtils.assertEquals(next.getExpected(), process.getExpected(), 1E-12);
        TestUtils.assertEquals(next.getVariance(), process.getVariance(), 1E-12);
        TestUtils.assertEquals(next.getStandardDeviation(), process.getStandardDeviation(), 1E-12);
        TestUtils.assertEquals(next.getLowerConfidenceQuantile(0.9), process.getLowerConfidenceQuantile(0.9), 1E-12);
        TestUtils.assertEquals(next.getUpperConfidenceQuantile(0.9), process.getUpperConfidenceQuantile(0.9), 1E-12);
    }

    /**
     * Without noise the process is known, with variance 0, where there is an observation. With this
     * covariance function only the closest observation matters outside the range of the observations: At
     * distance 1 the mean is exp(-1) times that value, and the variance is 1 - exp(-2).
     */
    @Test
    public void testObservationsWithEqualValues() {

        GaussianProcess process = new GaussianProcess(EXPONENTIAL);
        TestUtils.assertTrue(process.addObservation(0.0, 1.0));
        TestUtils.assertTrue(process.addObservation(1.0, 1.0));

        GaussianField<Double> field = new GaussianField<>(EXPONENTIAL);
        field.addObservation(0.0, 1.0);
        field.addObservation(1.0, 1.0);

        for (Normal1D actual : new Normal1D[] { process.getDistribution(1.0, 2.0), field.getDistribution(1.0, 2.0) }) {
            TestUtils.assertEquals(1.0, actual.getExpected().doubleValue(0));
            TestUtils.assertEquals(Math.exp(-1.0), actual.getExpected().doubleValue(1));
            TestUtils.assertEquals(1.0 - Math.exp(-2.0), actual.getVariance().doubleValue(1));
        }
        TestUtils.assertEquals(0.0, process.getDistribution(0.0).getVariance());
    }

    /**
     * With this covariance function only the last observation matters for what comes after it: At distance d
     * the mean is exp(-d) times that value, and the variance is 1 - exp(-2d).
     */
    @Test
    public void testSimulateFromLastKey() {

        GaussianProcess process = new GaussianProcess(EXPONENTIAL);
        process.addObservation(0.0, 1.0);
        process.addObservation(3.0, 2.0);

        RandomProcess.SimulationResults results = process.simulate(10_000, 3, 0.5);

        for (int s = 0; s < 3; s++) {
            double distance = 0.5 * (s + 1);
            TestUtils.assertEquals(2.0 * Math.exp(-distance), results.getSampleSet(s).getMean(), 0.1);
            TestUtils.assertEquals(1.0 - Math.exp(-2.0 * distance), results.getSampleSet(s).getVariance(), 0.1);
        }

        TestUtils.assertEquals(2.0, process.getValue());
    }

    /**
     * Each step starts from the last key, also when the largest value is at another key, and when there
     * already is an observation at the key equal to the step size.
     */
    @Test
    public void testStepFromLastKey() {

        double stepSize = 1.0;
        double innovation = 0.7;

        GaussianProcess process = new GaussianProcess(EXPONENTIAL);
        process.addObservation(0.0, 2.0);
        process.addObservation(1.0, 1.5);
        process.addObservation(3.0, 1.0);

        double expected = 1.0;
        for (int s = 1; s <= 4; s++) {

            expected = (Math.exp(-stepSize) * expected) + (Math.sqrt(1.0 - Math.exp(-2.0 * stepSize)) * innovation);

            TestUtils.assertEquals(expected, process.step(stepSize, innovation), 1E-12);
            TestUtils.assertEquals(expected, process.getValue(), 1E-12);
            TestUtils.assertEquals(expected, process.getDistribution(0.0).getExpected(), 1E-12);
        }
    }

    @Test
    public void testTutorial() {

        GaussianField.Covariance<Double> tmpCovar = new GaussianField.Covariance<Double>() {

            @Override
            public void calibrate(final Collection<EntryPair.KeyedPrimitive<Double>> observations, final Mean<Double> mean) {}

            @Override
            public double invoke(final Double anArg1, final Double anArg2) {
                return this.invoke(anArg1.doubleValue(), anArg2.doubleValue());
            }

            double invoke(final double anArg1, final double anArg2) {

                double tmpSF = 1.27;
                double tmpSN = 0.3;

                double tmpL = 1.0;

                double retVal = tmpSF * tmpSF * PrimitiveMath.EXP.invoke(-PrimitiveMath.POW.invoke(anArg1 - anArg2, TWO) / (TWO * tmpL * tmpL));

                if (anArg1 == anArg2) {
                    retVal += tmpSN * tmpSN;
                }

                return retVal;
            }

        };

        GaussianProcess tmpProc = new GaussianProcess(tmpCovar);
        tmpProc.addObservation(-1.5, -1.6);
        tmpProc.addObservation(-1.0, -1.1);
        tmpProc.addObservation(-0.75, -0.4);
        tmpProc.addObservation(-0.4, 0.1);
        tmpProc.addObservation(-0.25, 0.5);
        tmpProc.addObservation(0.0, 0.8);

        RawStore expected = RawStore
                .wrap(new double[][] { { 1.7029, 1.423379254178694, 1.2174807940480699, 0.8807634427271873, 0.7384394292014367, 0.5236319646022823 },
                        { 1.423379254178694, 1.7029, 1.5632762838868954, 1.3472073239852407, 1.2174807940480699, 0.9782733010505065 },
                        { 1.2174807940480699, 1.5632762838868954, 1.7029, 1.5170744874003474, 1.423379254178694, 1.2174807940480699 },
                        { 0.8807634427271873, 1.3472073239852407, 1.5170744874003474, 1.7029, 1.5948565596534579, 1.4888943550870049 },
                        { 0.7384394292014367, 1.2174807940480699, 1.423379254178694, 1.5948565596534579, 1.7029, 1.5632762838868954 },
                        { 0.5236319646022823, 0.9782733010505065, 1.2174807940480699, 1.4888943550870049, 1.5632762838868954, 1.7029 } });

        TestUtils.assertEquals(expected, tmpProc.getCovariances(), NumberContext.of(8, 2));

        Normal tmpDistr = tmpProc.getDistribution(0.2);
        TestUtils.assertEquals("Mean", 0.911277527445648, tmpDistr.getExpected(), 0.005);
        TestUtils.assertEquals("Variance", 0.20604504349662636, tmpDistr.getVariance(), 0.005);
    }

    /**
     * Without noise the variance is 0 at the keys with an observation. A sample then has the observed values
     * at those keys, also when it includes other keys.
     */
    @Test
    public void testVarianceAtObservedKeys() {

        for (int n = 1; n <= 10; n++) {

            GaussianProcess process = new GaussianProcess(EXPONENTIAL);
            Double[] keys = new Double[n + 1];
            for (int i = 0; i < n; i++) {
                keys[i] = Math.sqrt(i + 1.0);
                process.addObservation(keys[i], Math.sin(i));
            }
            keys[n] = 5.0;

            Normal1D distribution = process.getDistribution(keys);
            Array1D<Double> sample = distribution.doubleValue();

            for (int i = 0; i < n; i++) {
                TestUtils.assertTrue(distribution.getVariance().doubleValue(i) == 0.0);
                TestUtils.assertTrue(process.getDistribution(new Double[] { keys[i] }).getVariance().doubleValue(0) == 0.0);
                TestUtils.assertEquals(Math.sin(i), sample.doubleValue(i), 1E-12);
            }
            TestUtils.assertTrue(process.getDistribution(0.0).getVariance() == 0.0);
            TestUtils.assertTrue(distribution.getVariance().doubleValue(n) > 0.0);
            TestUtils.assertTrue(Double.isFinite(sample.doubleValue(n)));
        }
    }

}
