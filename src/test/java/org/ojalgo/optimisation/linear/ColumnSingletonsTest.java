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

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.optimisation.DualConventionTest;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.IntermediateSolver;
import org.ojalgo.optimisation.ModelEntity;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.structure.Access1D;
import org.ojalgo.type.context.NumberContext;
import org.ojalgo.type.keyvalue.EntryPair;
import org.ojalgo.type.keyvalue.EntryPair.KeyedPrimitive;

/**
 * {@link ColumnSingletons}: column singletons substituted out when the simplex is built from a model.
 * <p>
 * The model, see {@link #makeModel(double)}: minimise -3x + y - 2z + w, with x in [3, 10], y in [0, 5], z in
 * [0, 10] and w free, subject to
 * <ul>
 * <li>r1: x + z - w <= 4 – w is substituted out, w = x + z - 4, and the row removed.
 * <li>r2: x - y <= 2 – y is substituted out, y = x - 2 (at least 1, so y's lower bound is implied), and the
 * row becomes the bound x <= 7.
 * </ul>
 * The optimum is x = 7, y = 5, z = 10 and w = 13, with the value -23. The dual values (minimising) are -1 for
 * r1 and -2 for r2, and the reduced gradients 0 for x and w, and -1 for y and z.
 */
public class ColumnSingletonsTest extends OptimisationLinearTests {

    private static final NumberContext ACCURACY = NumberContext.of(10);

    private static void assertOptimum(final String id, final ExpressionsBasedModel model, final Optimisation.Result result, final double sign) {

        TestUtils.assertStateNotLessThanOptimal(result);

        TestUtils.assertEquals(id + " value", -23.0 * sign, result.getValue(), ACCURACY);
        TestUtils.assertEquals(id + " x", 7.0, result.doubleValue(0), ACCURACY);
        TestUtils.assertEquals(id + " y", 5.0, result.doubleValue(1), ACCURACY);
        TestUtils.assertEquals(id + " z", 10.0, result.doubleValue(2), ACCURACY);
        TestUtils.assertEquals(id + " w", 13.0, result.doubleValue(3), ACCURACY);

        TestUtils.assertEquals(id + " dual value r1", -1.0, sign * ColumnSingletonsTest.getDualValue(result, model.getExpression("r1")), ACCURACY);
        TestUtils.assertEquals(id + " dual value r2", -2.0, sign * ColumnSingletonsTest.getDualValue(result, model.getExpression("r2")), ACCURACY);

        Access1D<?> gradient = result.getReducedGradient().get().get();
        TestUtils.assertEquals(id + " reduced gradient x", 0.0, sign * gradient.doubleValue(0), ACCURACY);
        TestUtils.assertEquals(id + " reduced gradient y", -1.0, sign * gradient.doubleValue(1), ACCURACY);
        TestUtils.assertEquals(id + " reduced gradient z", -1.0, sign * gradient.doubleValue(2), ACCURACY);
        TestUtils.assertEquals(id + " reduced gradient w", 0.0, sign * gradient.doubleValue(3), ACCURACY);
    }

    private static ColumnSingletons build(final ExpressionsBasedModel model) {
        return SimplexSolver.build(model, SimplexStore.newStoreFactory(model.options)).structure.columnSingletons;
    }

    private static double getDualValue(final Optimisation.Result result, final ModelEntity<?> constraint) {
        double retVal = 0.0;
        for (KeyedPrimitive<EntryPair<ModelEntity<?>, Optimisation.ConstraintType>> dual : result.getDualValues()) {
            if (dual.getKey().left() == constraint) {
                retVal += dual.doubleValue();
            }
        }
        return retVal;
    }

    /**
     * Minimise c, with x1 and x2 in [0, 2], c >= 0 and z in [0, 10], subject to
     * <ul>
     * <li>e1: c - 3x1 - 2x2 == 0 – c is substituted out, c = 3x1 + 2x2 (in [0, 10], so its bounds are
     * implied), and the row removed.
     * <li>e2: z - x1 - x2 == 1 – z, without a cost, is substituted out, z = 1 + x1 + x2 (in [1, 5]), and the
     * row removed.
     * <li>r1: x1 + x2 >= 1.
     * </ul>
     * The optimum is x1 = 0, x2 = 1, c = 2 and z = 2, with the value 2. The dual values (minimising) are 1
     * for e1, 0 for e2 and 2 for r1, and the reduced gradients 1 for x1 and 0 for the others. The objective
     * is negated when maximising.
     */
    private static ExpressionsBasedModel makeEqualityModel(final boolean presolve, final double sign) {
        Optimisation.Environment environment = Optimisation.newEnvironment();
        if (!presolve) {
            environment.clearPresolvers();
        }
        ExpressionsBasedModel model = environment.newModel();
        Variable x1 = model.newVariable("x1").lower(0).upper(2);
        Variable x2 = model.newVariable("x2").lower(0).upper(2);
        Variable c = model.newVariable("c").lower(0).weight(sign);
        Variable z = model.newVariable("z").lower(0).upper(10);
        model.newExpression("e1").set(c, 1).set(x1, -3).set(x2, -2).level(0);
        model.newExpression("e2").set(z, 1).set(x1, -1).set(x2, -1).level(1);
        model.newExpression("r1").set(x1, 1).set(x2, 1).lower(1);
        return model;
    }

    /**
     * The objective is negated when maximising, so that the optimum is the same. Without presolve the bound x
     * <= 7 is only that from r2.
     */
    private static ExpressionsBasedModel makeModel(final boolean presolve, final double sign) {
        Optimisation.Environment environment = Optimisation.newEnvironment();
        if (!presolve) {
            environment.clearPresolvers();
        }
        ExpressionsBasedModel model = environment.newModel();
        Variable x = model.newVariable("x").lower(3).upper(10).weight(-3 * sign);
        Variable y = model.newVariable("y").lower(0).upper(5).weight(sign);
        Variable z = model.newVariable("z").lower(0).upper(10).weight(-2 * sign);
        Variable w = model.newVariable("w").weight(sign);
        model.newExpression("r1").set(x, 1).set(z, 1).set(w, -1).upper(4);
        model.newExpression("r2").set(x, 1).set(y, -1).upper(2);
        return model;
    }

    private static Optimisation.Result solve(final ExpressionsBasedModel model, final Optimisation.Sense sense) {
        return sense == Optimisation.Sense.MAX ? model.maximise() : model.minimise();
    }

    /**
     * Column singletons in equality rows, with and without a cost.
     */
    @Test
    public void testEquality() {
        for (boolean presolve : new boolean[] { false, true }) {
            for (Optimisation.Sense sense : Optimisation.Sense.values()) {
                double sign = sense == Optimisation.Sense.MAX ? -1.0 : 1.0;
                String id = "presolve " + presolve + " " + sense;

                ExpressionsBasedModel model = ColumnSingletonsTest.makeEqualityModel(presolve, sign);
                Optimisation.Result result = ColumnSingletonsTest.solve(model, sense);

                if (!presolve) {
                    TestUtils.assertEquals(id + " substitutions", 2, ColumnSingletonsTest.build(model).countSubstitutions());
                }

                TestUtils.assertStateNotLessThanOptimal(result);
                TestUtils.assertTrue(id + " feasible", model.validate(result, ACCURACY));

                TestUtils.assertEquals(id + " value", 2.0 * sign, result.getValue(), ACCURACY);
                TestUtils.assertEquals(id + " x1", 0.0, result.doubleValue(0), ACCURACY);
                TestUtils.assertEquals(id + " x2", 1.0, result.doubleValue(1), ACCURACY);
                TestUtils.assertEquals(id + " c", 2.0, result.doubleValue(2), ACCURACY);
                TestUtils.assertEquals(id + " z", 2.0, result.doubleValue(3), ACCURACY);

                TestUtils.assertEquals(id + " dual value e1", 1.0, sign * ColumnSingletonsTest.getDualValue(result, model.getExpression("e1")), ACCURACY);
                TestUtils.assertEquals(id + " dual value e2", 0.0, sign * ColumnSingletonsTest.getDualValue(result, model.getExpression("e2")), ACCURACY);
                TestUtils.assertEquals(id + " dual value r1", 2.0, sign * ColumnSingletonsTest.getDualValue(result, model.getExpression("r1")), ACCURACY);

                Access1D<?> gradient = result.getReducedGradient().get().get();
                TestUtils.assertEquals(id + " reduced gradient x1", 1.0, sign * gradient.doubleValue(0), ACCURACY);
                for (int j = 1; j < 4; j++) {
                    TestUtils.assertEquals(id + " reduced gradient " + j, 0.0, sign * gradient.doubleValue(j), ACCURACY);
                }
            }
        }
    }

    /**
     * x1 + x2 <= 0.5 contradicts r1. The removed equality rows play no part in the certificate.
     */
    @Test
    public void testEqualityInfeasible() {
        for (Optimisation.Sense sense : Optimisation.Sense.values()) {

            ExpressionsBasedModel model = ColumnSingletonsTest.makeEqualityModel(false, sense == Optimisation.Sense.MAX ? -1.0 : 1.0);
            model.newExpression("r2").set(model.getVariable(0), 1).set(model.getVariable(1), 1).upper(0.5);

            Optimisation.Result result = ColumnSingletonsTest.solve(model, sense);

            TestUtils.assertEquals(2, ColumnSingletonsTest.build(model).countSubstitutions());

            DualConventionTest.assertInfeasibilityCertificate("infeasible " + sense, model, result, NumberContext.of(8));

            TestUtils.assertEquals(sense + " dual value e1", 0.0, ColumnSingletonsTest.getDualValue(result, model.getExpression("e1")), ACCURACY);
            TestUtils.assertEquals(sense + " dual value e2", 0.0, ColumnSingletonsTest.getDualValue(result, model.getExpression("e2")), ACCURACY);
        }
    }

    /**
     * Any integer variable, even a fixed one, and nothing is substituted out.
     */
    @Test
    public void testInteger() {

        TestUtils.assertEquals(2, ColumnSingletonsTest.build(ColumnSingletonsTest.makeModel(false, 1.0)).countSubstitutions());

        ExpressionsBasedModel model = ColumnSingletonsTest.makeModel(false, 1.0);
        model.newVariable("i").integer().level(0);

        TestUtils.assertNull(ColumnSingletonsTest.build(model));
    }

    /**
     * x + z >= 18 can not be met with z <= 10 and x <= 7 – a bound from r2 and y's upper bound. The
     * certificate must blame r2 and y's upper bound, not x's.
     */
    @Test
    public void testInfeasible() {
        for (Optimisation.Sense sense : Optimisation.Sense.values()) {

            ExpressionsBasedModel model = ColumnSingletonsTest.makeModel(false, sense == Optimisation.Sense.MAX ? -1.0 : 1.0);
            Expression r3 = model.newExpression("r3").set(model.getVariable(0), 1).set(model.getVariable(2), 1).lower(18);

            Optimisation.Result result = ColumnSingletonsTest.solve(model, sense);

            TestUtils.assertEquals(2, ColumnSingletonsTest.build(model).countSubstitutions());

            double[] gradient = DualConventionTest.assertInfeasibilityCertificate("infeasible " + sense, model, result, NumberContext.of(8));

            TestUtils.assertEquals(sense + " reduced gradient x", 0.0, gradient[0], ACCURACY);
            TestUtils.assertTrue(sense + " reduced gradient y", gradient[1] < 0.0);
            TestUtils.assertTrue(sense + " reduced gradient z", gradient[2] < 0.0);
            TestUtils.assertTrue(sense + " dual value r2", ColumnSingletonsTest.getDualValue(result, model.getExpression("r2")) != 0.0);
            TestUtils.assertTrue(sense + " dual value r3", ColumnSingletonsTest.getDualValue(result, r3) != 0.0);
        }
    }

    /**
     * Without presolve x is at the bound from r2, and with presolve that is also x's own bound, but y is at
     * its upper bound. Either way the dual value belongs to r2.
     */
    @Test
    public void testOptimum() {
        for (boolean presolve : new boolean[] { false, true }) {
            for (Optimisation.Sense sense : Optimisation.Sense.values()) {
                double sign = sense == Optimisation.Sense.MAX ? -1.0 : 1.0;

                ExpressionsBasedModel model = ColumnSingletonsTest.makeModel(presolve, sign);
                Optimisation.Result result = ColumnSingletonsTest.solve(model, sense);

                ColumnSingletonsTest.assertOptimum("presolve " + presolve + " " + sense, model, result, sign);
                TestUtils.assertTrue("presolve " + presolve + " " + sense + " feasible", model.validate(result, ACCURACY));
            }
        }
    }

    /**
     * Bounds set on the solver only, not the model: when the solver refuses one, it is rebuilt without
     * substitutions, so that it accepts them. The model's bounds are unchanged.
     */
    @Test
    public void testSolverOnlyBounds() {

        ExpressionsBasedModel model = ColumnSingletonsTest.makeModel(false, 1.0);
        IntermediateSolver intermediate = model.prepare(Optimisation.Sense.MIN, prepared -> new IntermediateSolver(prepared) {});
        TestUtils.assertEquals(-23.0, intermediate.solve().getValue(), ACCURACY);

        intermediate.update(1, 0.0, 3.0);
        TestUtils.assertEquals(-21.0, intermediate.solve().getValue(), ACCURACY);

        intermediate.update(2, 0.0, 8.0);
        TestUtils.assertEquals(-19.0, intermediate.solve().getValue(), ACCURACY);

        TestUtils.assertEquals(5.0, model.getVariable(1).getUpperLimit().doubleValue());
        TestUtils.assertEquals(10.0, model.getVariable(2).getUpperLimit().doubleValue());
        TestUtils.assertEquals(2, ColumnSingletonsTest.build(model).countSubstitutions());

        intermediate.reset();
        TestUtils.assertEquals(-23.0, intermediate.solve().getValue(), ACCURACY);
    }

    /**
     * The variables in removed rows can not be updated in place: the solver refuses, and is rebuilt. Other
     * variables can.
     */
    @Test
    public void testUpdate() {

        ExpressionsBasedModel model = ColumnSingletonsTest.makeModel(false, 1.0);
        Variable v = model.newVariable("v").lower(0).upper(5).weight(-1);
        model.newExpression("r3").set(v, 1).set(model.getVariable(0), 1).upper(20);

        LinearSolver solver = LinearSolver.INTEGRATION.build(model);
        TestUtils.assertEquals(-28.0, solver.solve().getValue(), ACCURACY);

        for (int j = 0; j < 4; j++) {
            TestUtils.assertFalse(solver.updateRange(model.indexOfFreeVariable(j), 0.0, 3.0));
        }
        TestUtils.assertTrue(solver.updateRange(model.indexOfFreeVariable(v), 0.0, 3.0));
        TestUtils.assertEquals(-26.0, solver.solve().getValue(), ACCURACY);

        model = ColumnSingletonsTest.makeModel(true, 1.0);
        IntermediateSolver intermediate = model.prepare(Optimisation.Sense.MIN, prepared -> new IntermediateSolver(prepared) {});
        TestUtils.assertEquals(-23.0, intermediate.solve().getValue(), ACCURACY);

        Variable y = model.getVariable(1);
        y.upper(3);
        intermediate.update(y);
        TestUtils.assertEquals(-21.0, intermediate.solve().getValue(), ACCURACY);

        Variable z = model.getVariable(2);
        z.upper(8);
        intermediate.update(z);
        TestUtils.assertEquals(-19.0, intermediate.solve().getValue(), ACCURACY);
    }

}
