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
package org.ojalgo.optimisation.linear;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map.Entry;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Optimisation.Result;
import org.ojalgo.optimisation.Optimisation.State;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.type.context.NumberContext;
import org.ojalgo.type.keyvalue.KeyValue;

/**
 * LPs with a finite optimum, but a feasible set that is unbounded along directions in which the objective
 * function does not change: rays of zero cost. Production planning models have many – recipes that undo each
 * other (package and unpackage), and items that can be made in a loop and sunk. Moving along such a ray does
 * not improve the solution, so the LP must never be reported UNBOUNDED.
 * <p>
 * In exact arithmetic the reduced cost of such a ray is 0, so it never enters the basis. With rounding errors
 * it can be a little negative, and then nothing bounds the step.
 */
public class ZeroCostRayTest extends OptimisationLinearTests {

    private static final NumberContext ACCURACY = NumberContext.of(8, 6);

    /**
     * Rates per minute, as in the recipes of a factory building game.
     */
    private static final double[] RATES = { 1.875, 2.5, 3.75, 5.0, 6.666666666666667, 7.5, 10.0, 12.5, 13.333333333333334, 15.0, 20.0, 22.5, 30.0, 37.5, 45.0,
            60.0 };

    /**
     * OPTIMAL, with every constraint and every bound satisfied relative to the size of the terms (1E-7).
     */
    static void assertOptimalAndFeasible(final String message, final ExpressionsBasedModel model, final Result result) {

        double tolerance = 1E-7;

        TestUtils.assertEquals(message, State.OPTIMAL, result.getState());

        for (int j = 0, limit = model.countVariables(); j < limit; j++) {
            Variable variable = model.getVariable(j);
            double x = result.doubleValue(j);
            double margin = tolerance * (1.0 + Math.abs(x));
            if (variable.isLowerLimitSet()) {
                TestUtils.assertTrue(message + ": " + variable.getName() + " = " + x, variable.getLowerLimit().doubleValue() - margin <= x);
            }
            if (variable.isUpperLimitSet()) {
                TestUtils.assertTrue(message + ": " + variable.getName() + " = " + x, x <= variable.getUpperLimit().doubleValue() + margin);
            }
        }

        for (Expression expression : model.getExpressions()) {
            double activity = 0.0;
            double terms = 1.0;
            for (Entry<IntIndex, BigDecimal> entry : expression.getLinearEntrySet()) {
                double term = entry.getValue().doubleValue() * result.doubleValue(entry.getKey().index);
                activity += term;
                terms += Math.abs(term);
            }
            double margin = tolerance * terms;
            if (expression.isLowerLimitSet()) {
                TestUtils.assertTrue(message + ": " + expression.getName() + " = " + activity, expression.getLowerLimit().doubleValue() - margin <= activity);
            }
            if (expression.isUpperLimitSet()) {
                TestUtils.assertTrue(message + ": " + expression.getName() + " = " + activity, activity <= expression.getUpperLimit().doubleValue() + margin);
            }
        }
    }

    /**
     * Oil (at most 1200 per minute) is refined to acid or to tanks, and acid is made into a product. Acid can
     * be packaged in tanks, and unpackaged: 2 package + 3 unpackage has no net effect on any item, so the
     * feasible set is unbounded in that direction. Surplus of any item can be sunk. Maximise lambda, the
     * amount of product delivered. All oil goes to acid, and the optimum is lambda = 200.
     */
    static ExpressionsBasedModel makeCycle(final Optimisation.Environment environment, final boolean boundedLambda) {

        ExpressionsBasedModel model = environment.newModel();

        Variable lambda = model.newVariable("lambda").lower(0.0).weight(1.0);
        if (boundedLambda) {
            lambda.upper(9.0E7);
        }

        Variable oil = model.newVariable("e:oil").lower(0.0).upper(1200.0);
        Variable acid = model.newVariable("n:acid").lower(0.0);
        Variable tank = model.newVariable("n:tank").lower(0.0);
        Variable pack = model.newVariable("n:package").lower(0.0);
        Variable unpack = model.newVariable("n:unpackage").lower(0.0);
        Variable product = model.newVariable("n:product").lower(0.0);
        Variable sinkAcid = model.newVariable("s:acid").lower(0.0);
        Variable sinkTank = model.newVariable("s:tank").lower(0.0);
        Variable sinkPackaged = model.newVariable("s:packaged").lower(0.0);
        Variable sinkProduct = model.newVariable("s:product").lower(0.0);

        model.newExpression("balance:oil").level(0.0).set(oil, 1.0).set(acid, -30.0).set(tank, -20.0);
        model.newExpression("balance:acid").level(0.0).set(acid, 20.0).set(pack, -30.0).set(unpack, 20.0).set(product, -40.0).set(sinkAcid, -1.0);
        model.newExpression("balance:tank").level(0.0).set(tank, 10.0).set(pack, -30.0).set(unpack, 20.0).set(sinkTank, -1.0);
        model.newExpression("balance:packaged").level(0.0).set(pack, 30.0).set(unpack, -20.0).set(sinkPackaged, -1.0);
        model.newExpression("balance:product").level(0.0).set(product, 10.0).set(sinkProduct, -1.0).set(lambda, -1.0);

        model.newExpression("level:POWER").set(acid, 30.0).set(tank, 20.0).set(pack, 10.0).set(unpack, 10.0).set(product, 75.0);
        model.newExpression("level:MACHINES").set(acid, 1.0).set(tank, 1.0).set(pack, 1.0).set(unpack, 1.0).set(product, 1.0);

        return model;
    }

    /**
     * A random production network, structured as the model in
     * https://github.com/tatasss/satisfactory-copilot/issues/58
     * <ul>
     * <li>Items 0 to nbItems/6 are raw, with capped extraction. Item nbItems/6 is also a container (tank).
     * <li>Every other item has 1 to 3 recipes (alternates), each with 1 to 3 inputs of items before it, and
     * sometimes a by-product – which can make an item from nothing, in a loop.
     * <li>nbCycles fluids can be packaged in tanks, and unpackaged.
     * <li>Surplus of any item can be sunk.
     * <li>Free rows, POWER and MACHINES, sum up the recipes.
     * <li>Maximise lambda, in [0, 9E7], the amount delivered of the last item, and of another one with a very
     * small coefficient (5.6E-9).
     * </ul>
     * Lambda is bounded, so the optimum is finite.
     */
    static ExpressionsBasedModel makeNetwork(final Optimisation.Environment environment, final long seed, final int nbItems, final int nbCycles) {

        Random random = new Random(seed);

        ExpressionsBasedModel model = environment.newModel();

        int nbRaw = Math.max(2, nbItems / 6);
        int tank = nbRaw;
        int nbAll = nbItems + nbCycles;

        Variable lambda = model.newVariable("lambda").lower(0.0).upper(9.0E7).weight(1.0);

        Expression[] balance = new Expression[nbAll];
        for (int i = 0; i < nbAll; i++) {
            balance[i] = model.newExpression("balance:" + i).level(0.0);
        }
        Expression power = model.newExpression("level:POWER");
        Expression machines = model.newExpression("level:MACHINES");

        for (int i = 0; i < nbRaw; i++) {
            Variable extraction = model.newVariable("e:" + i).lower(0.0).upper(1000.0 * (1 + random.nextInt(100)));
            balance[i].set(extraction, 1.0);
        }
        for (int i = 0; i < nbAll; i++) {
            Variable sink = model.newVariable("s:" + i).lower(0.0);
            balance[i].set(sink, -1.0);
        }

        int nbRecipes = 0;
        for (int out = nbRaw; out < nbItems; out++) {
            int alternatives = 1 + random.nextInt(3);
            for (int a = 0; a < alternatives; a++) {
                Variable recipe = model.newVariable("n:" + nbRecipes++).lower(0.0);
                balance[out].set(recipe, RATES[random.nextInt(RATES.length)]);
                int nbInputs = 1 + random.nextInt(Math.min(3, out));
                List<Integer> used = new ArrayList<>();
                for (int k = 0; k < nbInputs; k++) {
                    int in = random.nextInt(out);
                    if (!used.contains(in)) {
                        used.add(in);
                        balance[in].set(recipe, -RATES[random.nextInt(RATES.length)]);
                    }
                }
                if (random.nextInt(5) == 0) {
                    int by = random.nextInt(out);
                    if (!used.contains(by)) {
                        balance[by].set(recipe, RATES[random.nextInt(RATES.length)]);
                    }
                }
                power.set(recipe, 4.0 + random.nextInt(60));
                machines.set(recipe, 1.0);
            }
        }

        for (int c = 0; c < nbCycles; c++) {
            int fluid = nbRaw + 1 + random.nextInt(nbItems - nbRaw - 1);
            int packaged = nbItems + c;
            double rateIn = RATES[random.nextInt(RATES.length)];
            double rateOut = RATES[random.nextInt(RATES.length)];
            Variable pack = model.newVariable("n:package" + c).lower(0.0);
            balance[packaged].set(pack, rateIn);
            balance[fluid].set(pack, -rateIn);
            balance[tank].set(pack, -rateIn);
            power.set(pack, 10.0);
            machines.set(pack, 1.0);
            Variable unpack = model.newVariable("n:unpackage" + c).lower(0.0);
            balance[packaged].set(unpack, -rateOut);
            balance[fluid].set(unpack, rateOut);
            balance[tank].set(unpack, rateOut);
            power.set(unpack, 10.0);
            machines.set(unpack, 1.0);
        }

        balance[nbItems - 1].set(lambda, -1.0);
        int other = nbRaw + 1 + random.nextInt(nbItems - nbRaw - 2);
        balance[other].set(lambda, -0.5 / 9.0E7);

        return model;
    }

    /**
     * With every LP solver integration, with and without presolve, and with and without an upper bound on
     * lambda (with it lambda starts at its upper bound).
     */
    @Test
    public void testPackageUnpackageCycle() {

        for (KeyValue<String, ExpressionsBasedModel.Integration<LinearSolver>> entry : INTEGRATIONS) {
            for (boolean presolve : new boolean[] { true, false }) {
                for (boolean bounded : new boolean[] { true, false }) {

                    Optimisation.Environment environment = Optimisation.newEnvironment();
                    environment.clearIntegrations();
                    environment.addIntegration(entry.getValue());
                    if (!presolve) {
                        environment.clearPresolvers();
                    }

                    ExpressionsBasedModel model = ZeroCostRayTest.makeCycle(environment, bounded);

                    Result result = model.maximise();

                    String message = entry.getKey() + ", presolve=" + presolve + ", bounded=" + bounded;
                    ZeroCostRayTest.assertOptimalAndFeasible(message, model, result);
                    TestUtils.assertEquals(message, 200.0, result.getValue(), ACCURACY);
                }
            }
        }
    }

    /**
     * 1000 random production networks, see {@link #makeNetwork(Optimisation.Environment, long, int, int)},
     * with 20 items and 3 package/unpackage cycles, solved with the sparse (revised) store and no presolve.
     * <p>
     * 4 of them (seeds 173, 366, 671 and 934) were reported UNBOUNDED. Between refactorisations of the basis
     * the reduced costs are updated with each iteration, and the reduced cost of a zero cost ray had drifted
     * below 0 by more than the tolerance – to -7.3E-7 for seed 173.
     */
    @Test
    public void testProductionNetworks() {

        Optimisation.Environment environment = Optimisation.newEnvironment();
        environment.clearPresolvers();

        for (long seed = 0L; seed < 1000L; seed++) {

            ExpressionsBasedModel model = ZeroCostRayTest.makeNetwork(environment, seed, 20, 3);
            model.options.sparse = Boolean.TRUE;

            Result result = model.maximise();

            ZeroCostRayTest.assertOptimalAndFeasible("seed " + seed, model, result);
        }
    }

}
