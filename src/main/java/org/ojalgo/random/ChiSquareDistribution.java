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

import org.ojalgo.function.special.GammaFunction;
import org.ojalgo.function.special.MissingMath;

public class ChiSquareDistribution extends AbstractContinuous {

    static final class Degree2 extends ChiSquareDistribution {

        Degree2() {
            super(TWO);
        }

        @Override
        public double getDistribution(final double value) {
            if (value <= ZERO) {
                return ZERO;
            } else {
                return -Math.expm1(-value / TWO);
            }
        }

        @Override
        double calculateDensity(final double value) {
            return Math.exp(-value / TWO) / TWO;
        }

    }

    private static final double QUANTILE_ACCURACY = 1E-13;

    static final Normal NORMAL = new Normal();

    public static ChiSquareDistribution of(final int degreesOfFreedom) {
        if (degreesOfFreedom == 2) {
            return new Degree2();
        } else {
            return new ChiSquareDistribution(degreesOfFreedom);
        }
    }

    private final double myDegreesOfFreedom;
    /**
     * The logarithm of the constant that the density is divided by
     */
    private final double myLogConstant;

    ChiSquareDistribution(final double degreesOfFreedom) {

        super();

        double halfFreedom = degreesOfFreedom / TWO;

        myDegreesOfFreedom = degreesOfFreedom;
        myLogConstant = (halfFreedom * Math.log(TWO)) + GammaFunction.Logarithmic.gamma(halfFreedom);
    }

    @Override
    public final double getDensity(final double value) {
        if (value <= ZERO || Double.isInfinite(value)) {
            return ZERO;
        } else {
            return this.calculateDensity(value);
        }
    }

    public double getDistribution(final double value) {
        if (value <= ZERO) {
            return ZERO;
        } else {
            return GammaFunction.Regularized.lower(myDegreesOfFreedom / TWO, value / TWO);
        }
    }

    public double getExpected() {
        return myDegreesOfFreedom;
    }

    /**
     * Newton's method, starting from an approximation. Falls back to bisection when a step ends up outside
     * the interval known to contain the quantile.
     */
    public double getQuantile(final double probability) {

        if (probability == ZERO) {
            return ZERO;
        }

        double retVal = this.approximateQuantile(probability);

        if (Double.isInfinite(retVal)) {
            return retVal;
        }

        double lower = ZERO, higher = POSITIVE_INFINITY;

        for (int i = 0; i < 100; i++) {

            double current = retVal;
            double error = this.getDistribution(current) - probability;

            if (error > ZERO) {
                higher = current;
            } else if (error < ZERO) {
                lower = current;
            } else {
                return current;
            }

            retVal = current - (error / this.getDensity(current));

            if (retVal <= lower || retVal >= higher || Double.isNaN(retVal)) {
                if (Double.isInfinite(higher)) {
                    retVal = ONE + (TWO * current);
                } else {
                    retVal = (lower + higher) / TWO;
                }
            }

            if (Math.abs(retVal - current) <= QUANTILE_ACCURACY * current) {
                return retVal;
            }
        }

        return retVal;
    }

    @Override
    public double getVariance() {
        return TWO * myDegreesOfFreedom;
    }

    private double approximateQuantile(final double probability) {
        return MissingMath.power(NORMAL.getQuantile(probability) + Math.sqrt((TWO * myDegreesOfFreedom) - ONE), 2) / TWO;
    }

    double calculateDensity(final double value) {
        return Math.exp((((myDegreesOfFreedom / TWO) - ONE) * Math.log(value)) - (value / TWO) - myLogConstant);
    }

}
