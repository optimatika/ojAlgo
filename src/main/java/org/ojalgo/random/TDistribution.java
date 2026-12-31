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

import org.ojalgo.function.special.BetaFunction;
import org.ojalgo.function.special.GammaFunction;

public class TDistribution extends AbstractContinuous {

    static final class Degree1 extends TDistribution {

        private final Cauchy myCauchy = new Cauchy();

        Degree1() {
            super(ONE);
        }

        @Override
        public double getDensity(final double value) {
            return myCauchy.getDensity(value);
        }

        @Override
        public double getDistribution(final double value) {
            return myCauchy.getDistribution(value);
        }

        @Override
        public double getQuantile(final double probability) {
            return myCauchy.getQuantile(probability);
        }

        @Override
        protected double generate() {
            return myCauchy.generate();
        }

    }

    static final class Degree2 extends TDistribution {

        Degree2() {
            super(TWO);
        }

        @Override
        public double getDensity(final double value) {
            return ONE / Math.pow(TWO + (value * value), THREE / TWO);
        }

        @Override
        public double getQuantile(final double probability) {
            double alpha = FOUR * probability * (ONE - probability);
            return TWO * (probability - HALF) * Math.sqrt(TWO / alpha);
        }

        @Override
        double calculateUpperTail(final double value) {
            double root = Math.sqrt(TWO + (value * value));
            return ONE / (root * (root + value));
        }

    }

    static final class Degree3 extends TDistribution {

        private static final double SQRT3 = SQRT.invoke(THREE);

        Degree3() {
            super(THREE);
        }

        @Override
        public double getDensity(final double value) {
            return (SIX * Math.sqrt(THREE)) / (PI * Math.pow(THREE + (value * value), TWO));
        }

        @Override
        double calculateUpperTail(final double value) {

            if (value > CLOSED_FORM_LIMIT) {
                return super.calculateUpperTail(value);
            }

            double ratio = value / SQRT3;

            return (Math.atan2(ONE, ratio) - (ratio / (ONE + (ratio * ratio)))) / PI;
        }

    }

    static final class Degree4 extends TDistribution {

        Degree4() {
            super(FOUR);
        }

        @Override
        public double getDensity(final double value) {
            return THREE / (EIGHT * POW.invoke(ONE + ((value * value) / FOUR), FIVE / TWO));
        }

        @Override
        public double getQuantile(final double probability) {
            double alpha = FOUR * probability * (ONE - probability);
            double sqrt = Math.sqrt(alpha);
            double q = Math.cos(THIRD * Math.acos(sqrt)) / sqrt;
            return Math.signum(probability - HALF) * TWO * Math.sqrt(q - ONE);
        }

        @Override
        double calculateUpperTail(final double value) {
            double root = Math.sqrt(FOUR + (value * value));
            double part = FOUR / (root * (root + value));
            return (part * part * (THREE - part)) / FOUR;
        }

    }

    static final class Degree5 extends TDistribution {

        private static final double SQRT5 = SQRT.invoke(FIVE);

        Degree5() {
            super(FIVE);
        }

        @Override
        public double getDensity(final double value) {
            return EIGHT / (THREE * PI * SQRT5 * POW.invoke(ONE + ((value * value) / FIVE), THREE));
        }

        @Override
        double calculateUpperTail(final double value) {

            if (value > CLOSED_FORM_LIMIT) {
                return super.calculateUpperTail(value);
            }

            double ratio = value / SQRT5;
            double base = ONE + (ratio * ratio);

            return (Math.atan2(ONE, ratio) - ((ratio / base) * (ONE + (TWO / (THREE * base))))) / PI;
        }

    }

    static final class DegreeInfinity extends TDistribution {

        private final Normal myNormal = new Normal();

        DegreeInfinity() {
            super(POSITIVE_INFINITY);
        }

        @Override
        public double getDensity(final double value) {
            return myNormal.getDensity(value);
        }

        @Override
        public double getDistribution(final double value) {
            return myNormal.getDistribution(value);
        }

        @Override
        public double getQuantile(final double probability) {
            return myNormal.getQuantile(probability);
        }

        @Override
        protected double generate() {
            return myNormal.generate();
        }

    }

    /**
     * The closed forms for 3 and 5 degrees of freedom are differences that lose accuracy as the value grows.
     */
    private static final double CLOSED_FORM_LIMIT = THREE;

    public static TDistribution of(final int degreesOfFreedom) {
        return switch (degreesOfFreedom) {
            case 1                 -> new Degree1();
            case 2                 -> new Degree2();
            case 3                 -> new Degree3();
            case 4                 -> new Degree4();
            case 5                 -> new Degree5();
            case Integer.MAX_VALUE -> new DegreeInfinity();
            default                -> new TDistribution(degreesOfFreedom);
        };
    }

    public static TDistribution ofInfinity() {
        return TDistribution.of(Integer.MAX_VALUE);
    }

    /**
     * The density and distribution functions share a common constant factor
     */
    private final double myConstant;

    private final double myDegreesOfFreedom;

    TDistribution(final double degreesOfFreedom) {
        super();
        myDegreesOfFreedom = Math.min(100, degreesOfFreedom);
        myConstant = GammaFunction.gamma((myDegreesOfFreedom + ONE) / TWO)
                / (Math.sqrt(myDegreesOfFreedom * PI) * GammaFunction.gamma(myDegreesOfFreedom / TWO));
    }

    @Override
    public double getDensity(final double value) {
        return myConstant * Math.pow(ONE + ((value * value) / myDegreesOfFreedom), (NEG - myDegreesOfFreedom) / TWO);
    }

    @Override
    public double getDistribution(final double value) {

        if (value >= ZERO) {

            return ONE - this.calculateUpperTail(value);

        } else {

            return this.calculateUpperTail(-value);
        }

        //        return HALF + (value * myConstant
        //                * HypergeometricFunction.hypergeometric(HALF, (myDegreesOfFreedom - ONE) / TWO, THREE / TWO, -(value * value) / myDegreesOfFreedom));
    }

    @Override
    public double getExpected() {
        if (myDegreesOfFreedom > ONE) {
            return ZERO;
        } else {
            return NaN;
        }
    }

    @Override
    public double getQuantile(final double probability) {

        this.checkProbabilty(probability);

        if (probability < HALF) {
            return -this.calculateUpperQuantile(probability);
        } else {
            return this.calculateUpperQuantile(ONE - probability);
        }
    }

    @Override
    public double getVariance() {
        if (myDegreesOfFreedom > TWO) {
            return myDegreesOfFreedom / (myDegreesOfFreedom - TWO);
        } else if (myDegreesOfFreedom > ONE) {
            return POSITIVE_INFINITY;
        } else {
            return NaN;
        }
    }

    /**
     * Newton's method on the logarithms of the value and the probability. The upper tail is at most half of
     * (1 + x<sup>2</sup>/n)<sup>-n/2</sup>, so the search starts from a value that is too large, and it then
     * decreases until it has converged. The slope is the value times the density, in a form that does not
     * underflow before the tail does.
     *
     * @param probability The probability of a larger value, not more than 0.5
     */
    private double calculateUpperQuantile(final double probability) {

        double retVal, next = Math.sqrt(myDegreesOfFreedom * (Math.pow(TWO * probability, -TWO / myDegreesOfFreedom) - ONE));

        do {
            retVal = next;
            double tail = this.calculateUpperTail(retVal);
            double base = ONE + ((retVal * retVal) / myDegreesOfFreedom);
            double slope = myConstant * (retVal / Math.sqrt(base)) * Math.pow(base, -myDegreesOfFreedom / TWO);
            next = retVal * Math.exp((Math.log(tail / probability) * tail) / slope);
        } while (next < retVal);

        return retVal;
    }

    /**
     * @param value Not negative
     * @return P(>value)
     */
    double calculateUpperTail(final double value) {

        double x = myDegreesOfFreedom / ((value * value) + myDegreesOfFreedom);

        return HALF * BetaFunction.Regularized.beta(x, myDegreesOfFreedom / TWO, HALF);
    }

}
