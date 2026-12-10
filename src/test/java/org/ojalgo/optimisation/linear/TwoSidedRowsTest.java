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

import java.util.Collection;
import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.equation.Equation;
import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.ExpressionsBasedModel.EntityMap;
import org.ojalgo.optimisation.ModelEntity;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Optimisation.ConstraintType;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.optimisation.integer.IntegerStrategy;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.type.context.NumberContext;
import org.ojalgo.type.keyvalue.EntryPair;
import org.ojalgo.type.keyvalue.EntryPair.KeyedPrimitive;

/**
 * {@link SimplexSolver#build(ExpressionsBasedModel, Function)} makes one row per constraint, l ≤ a·x ≤ u,
 * with its logical variable bounded to match, see {@link SimplexStore#load(LinearData)}. A two-sided (RANGE)
 * row's slack, s = u − a·x in [0, u − l], is at its lower bound when the upper limit is active, and at its
 * upper bound when the lower limit is. Each test is done with every {@link SimplexStore}.
 */
public class TwoSidedRowsTest extends OptimisationLinearTests {

    private static final NumberContext ACCURACY = NumberContext.of(10);

    /**
     * x and y integer in [0, 10], minimise x + y subject to
     * <ul>
     * <li>r1: 7 ≤ 2x + b·y ≤ 30
     * <li>r2: x − y ≤ 2
     * <li>r3: 3x + y ≥ 4
     * </ul>
     * The LP optimum has r1 at its lower limit and r3 at its limit, with x and y fractional. The integer
     * optimum is x = 1, y = 2.
     */
    private static ExpressionsBasedModel makeIntegerModel(final double b) {
        ExpressionsBasedModel model = new ExpressionsBasedModel();
        Variable x = model.newVariable("x").integer().lower(0).upper(10).weight(1);
        Variable y = model.newVariable("y").integer().lower(0).upper(10).weight(1);
        model.newExpression("r1").set(x, 2).set(y, b).lower(7).upper(30);
        model.newExpression("r2").set(x, 1).set(y, -1).upper(2);
        model.newExpression("r3").set(x, 3).set(y, 1).lower(4);
        return model;
    }

    /**
     * x, y and z in [0, 4], with a constraint of each kind, and one without limits.
     */
    private static ExpressionsBasedModel makeKindsModel() {
        ExpressionsBasedModel model = new ExpressionsBasedModel();
        Variable x = model.newVariable("x").lower(0).upper(4).weight(-1);
        Variable y = model.newVariable("y").lower(0).upper(4).weight(-2);
        Variable z = model.newVariable("z").lower(0).upper(4).weight(1);
        model.newExpression("free").set(x, 1).set(z, 1);
        model.newExpression("r1").set(x, 1).set(y, 1).upper(5);
        model.newExpression("r2").set(x, 1).set(z, 1).lower(1);
        model.newExpression("r3").set(y, 1).set(z, -1).lower(-2).upper(3);
        model.newExpression("r4").set(x, 1).set(y, 1).set(z, 1).level(6);
        return model;
    }

    /**
     * x and y in [0, 10], minimise x − y subject to r1: 7 ≤ 2x + 3y ≤ 27.
     */
    private static ExpressionsBasedModel makeWarmStartModel() {
        ExpressionsBasedModel model = new ExpressionsBasedModel();
        Variable x = model.newVariable("x").lower(0).upper(10).weight(1);
        Variable y = model.newVariable("y").lower(0).upper(10).weight(-1);
        model.newExpression("r1").set(x, 2).set(y, 3).lower(7).upper(27);
        return model;
    }

    /**
     * Asserts the solution, the value, and r1's dual multiplier: signed, positive when the upper limit is
     * active and negative when the lower limit is, and reported with the active limit and its absolute value.
     */
    private static void assertWarmStart(final String id, final LinearSolver solver, final double x, final double y, final double multiplier,
            final ConstraintType active) {

        Optimisation.Result result = solver.solve();

        TestUtils.assertStateNotLessThanOptimal(result);
        TestUtils.assertEquals(id + " x", x, result.doubleValue(0), ACCURACY);
        TestUtils.assertEquals(id + " y", y, result.doubleValue(1), ACCURACY);
        TestUtils.assertEquals(id + " value", x - y, result.getValue(), ACCURACY);

        KeyedPrimitive<EntryPair<ModelEntity<?>, ConstraintType>> dual = result.getDualValues().get(0);
        TestUtils.assertEquals(id + " dual value", Math.abs(multiplier), dual.doubleValue(), ACCURACY);

        if (active != null) {
            TestUtils.assertEquals(id + " active limit", active, dual.getKey().right());
            TestUtils.assertEquals(id + " multiplier sign", Math.signum(multiplier), Math.signum(solver.getDualMultiplier(0)));
        }
    }

    /**
     * The GMI cut candidates of the LP optimum, with r1's lower limit active – its slack at the upper bound
     * of [0, 23] – must not cut off any integer feasible point, and must cut off the LP optimum. Some of them
     * have a coefficient on r1's slack. Done with b = 3, where r1's slack is integer, and with b = 3.5, where
     * it is not.
     */
    @Test
    public void testGomoryCutsWithSlackAtUpperBound() {

        for (double b : new double[] { 3.0, 3.5 }) {
            for (Function<LinearStructure, SimplexStore> factory : OptimisationLinearTests.STORE_FACTORIES) {

                ExpressionsBasedModel model = TwoSidedRowsTest.makeIntegerModel(b);

                SimplexStore store = SimplexSolver.build(model, factory);
                String id = store.getClass().getSimpleName() + " " + b;

                DualSimplexSolver solver = store.newDualSimplexSolver(new Optimisation.Options());
                Optimisation.Result result = solver.solve();

                TestUtils.assertStateNotLessThanOptimal(result);
                double lpX = result.doubleValue(0);
                double lpY = result.doubleValue(1);
                TestUtils.assertEquals(id + " r1 at its lower limit", 7.0, 2 * lpX + b * lpY, ACCURACY);

                EntityMap map = solver.getEntityMap().get();
                int r1 = -1;
                for (int j = 0; j < map.countSlackVariables(); j++) {
                    if ("r1".equals(map.getSlack(j).left().getName())) {
                        r1 = map.countModelVariables() + j;
                    }
                }

                Collection<Equation> cuts = solver.generateCutCandidates(map.integers(model),
                        IntegerStrategy.DEFAULT.getCutConfiguration().withFractionality(PrimitiveMath.ELEVENTH));

                boolean slackUsed = false;
                boolean lpCutOff = false;

                for (Equation cut : cuts) {

                    slackUsed |= cut.doubleValue(r1) != 0.0;

                    double[] modelCut = OptimisationLinearTests.toModelSpace(cut, map);

                    lpCutOff |= modelCut[0] * lpX + modelCut[1] * lpY < modelCut[2] - 1E-9;

                    for (int x = 0; x <= 10; x++) {
                        for (int y = 0; y <= 10; y++) {
                            double activity = 2 * x + b * y;
                            boolean feasible = activity >= 7.0 && activity <= 30.0 && x - y <= 2 && 3 * x + y >= 4;
                            if (feasible) {
                                TestUtils.assertTrue(id + " cut " + cut + " cuts off " + x + ", " + y, modelCut[0] * x + modelCut[1] * y >= modelCut[2] - 1E-9);
                            }
                        }
                    }
                }

                TestUtils.assertTrue(id + " a cut on r1's slack", slackUsed);
                TestUtils.assertTrue(id + " the LP optimum cut off", lpCutOff);
            }
        }
    }

    /**
     * One row per constraint with limits, the inequalities first, then the equalities. The logical variables'
     * bounds: [0, ∞) for an upper limit, (−∞, 0] for a lower limit, [0, u − l] for a two-sided row and [0, 0]
     * for an equality.
     */
    @Test
    public void testOneRowPerConstraint() {

        List<String> names = List.of("r1", "r2", "r3", "r4");
        double[] lower = { 0, Double.NEGATIVE_INFINITY, 0, 0 };
        double[] upper = { Double.POSITIVE_INFINITY, 0, 5, 0 };

        for (Function<LinearStructure, SimplexStore> factory : OptimisationLinearTests.STORE_FACTORIES) {

            SimplexStore store = SimplexSolver.build(TwoSidedRowsTest.makeKindsModel(), factory);
            String id = store.getClass().getSimpleName();

            TestUtils.assertEquals(id + " constraints", 4, store.structure.countConstraints());
            TestUtils.assertEquals(id + " equalities", 1, store.structure.countEqualityConstraints());
            TestUtils.assertEquals(id + " the equality last", "r4", store.structure.getConstraint(3).left().getName());

            store.newDualSimplexSolver(new Optimisation.Options());

            for (int i = 0; i < names.size(); i++) {
                int k = names.indexOf(store.structure.getConstraint(i).left().getName());
                TestUtils.assertEquals(id + " lower bound of " + names.get(k), lower[k], store.getLowerBound(3 + i));
                TestUtils.assertEquals(id + " upper bound of " + names.get(k), upper[k], store.getUpperBound(3 + i));
            }
        }
    }

    /**
     * The solution, value and dual values must be those of {@link SimplexTableauSolver}, which makes two rows
     * of a two-sided constraint, with either store, and with the problem equilibrated or not.
     */
    @Test
    public void testSameAsTwoRows() {

        String[] names = { "r1", "r2", "r3", "r4" };

        ExpressionsBasedModel reference = TwoSidedRowsTest.makeKindsModel();
        reference.options.linear().primal();
        Optimisation.Result expected = reference.minimise();
        TestUtils.assertStateNotLessThanOptimal(expected);

        for (boolean sparse : new boolean[] { true, false }) {
            for (int equilibration : new int[] { 0, 10 }) {

                String id = (sparse ? "revised" : "dense") + " " + equilibration;

                ExpressionsBasedModel model = TwoSidedRowsTest.makeKindsModel();
                model.options.sparse = Boolean.valueOf(sparse);
                model.options.equilibration(equilibration);
                Optimisation.Result actual = model.minimise();
                TestUtils.assertStateNotLessThanOptimal(actual);
                TestUtils.assertEquals(id + " value", expected.getValue(), actual.getValue(), ACCURACY);
                for (int j = 0; j < 3; j++) {
                    TestUtils.assertEquals(id + " x" + j, expected.doubleValue(j), actual.doubleValue(j), ACCURACY);
                }
                for (String name : names) {
                    double expectedDual = OptimisationLinearTests.getDualValue(expected, name);
                    double actualDual = OptimisationLinearTests.getDualValue(actual, name);
                    TestUtils.assertEquals(id + " dual value of " + name, expectedDual, actualDual, ACCURACY);
                }
            }
        }
    }

    /**
     * The same solver is solved, its ranges updated in place, and solved again: r1's upper limit active
     * (slack at 0), then its lower limit (slack at 20), then neither (slack basic), then its upper limit
     * again.
     */
    @Test
    public void testWarmStartAcrossLimits() {

        for (Function<LinearStructure, SimplexStore> factory : OptimisationLinearTests.STORE_FACTORIES) {

            ExpressionsBasedModel model = TwoSidedRowsTest.makeWarmStartModel();

            SimplexStore store = SimplexSolver.build(model, factory, true);
            String id = store.getClass().getSimpleName();

            DualSimplexSolver solver = store.newDualSimplexSolver(new Optimisation.Options());

            TwoSidedRowsTest.assertWarmStart(id + " upper", solver, 0.0, 9.0, 1.0 / 3.0, ConstraintType.UPPER);

            TestUtils.assertTrue(solver.updateRange(1, 0.0, 2.0));
            TwoSidedRowsTest.assertWarmStart(id + " lower", solver, 0.5, 2.0, -0.5, ConstraintType.LOWER);

            TestUtils.assertTrue(solver.updateRange(1, 0.0, 5.0));
            TwoSidedRowsTest.assertWarmStart(id + " neither", solver, 0.0, 5.0, 0.0, null);

            TestUtils.assertTrue(solver.updateRange(1, 0.0, 10.0));
            TwoSidedRowsTest.assertWarmStart(id + " upper again", solver, 0.0, 9.0, 1.0 / 3.0, ConstraintType.UPPER);
        }
    }

}
