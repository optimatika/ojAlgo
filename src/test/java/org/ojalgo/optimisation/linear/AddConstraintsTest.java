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
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.ExpressionsBasedModel.EntityMap;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.optimisation.integer.IntegerStrategy;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.type.context.NumberContext;

/**
 * {@link SimplexSolver#addConstraints(Collection)}: constraints added to the model after the solver was built
 * are added to the solver as well, as rows after the others, and the next solve continues from where the last
 * one ended. Only a {@link RevisedStore} can, the tableaus refuse. The results are compared with those of a
 * solver built from the model, with the constraints.
 */
public class AddConstraintsTest extends OptimisationLinearTests {

    private static final NumberContext ACCURACY = NumberContext.of(10);

    /**
     * The solution, the value and the dual values are those of a solver built from the model.
     */
    private static void assertSameAsBuilt(final String id, final ExpressionsBasedModel model, final LinearSolver solver) {

        Optimisation.Result actual = solver.solve();
        Optimisation.Result expected = SimplexSolver.build(model, RevisedStore::new).newPhasedSimplexSolver(new Optimisation.Options()).solve();

        TestUtils.assertStateNotLessThanOptimal(expected);
        TestUtils.assertStateNotLessThanOptimal(actual);

        TestUtils.assertEquals(id + " value", expected.getValue(), actual.getValue(), ACCURACY);
        TestUtils.assertEquals(id + " x", expected.doubleValue(0), actual.doubleValue(0), ACCURACY);
        TestUtils.assertEquals(id + " y", expected.doubleValue(1), actual.doubleValue(1), ACCURACY);

        for (Expression constraint : model.constraints().toList()) {
            String name = constraint.getName();
            double expectedDual = OptimisationLinearTests.getDualValue(expected, name);
            double actualDual = OptimisationLinearTests.getDualValue(actual, name);
            TestUtils.assertEquals(id + " dual " + name, expectedDual, actualDual, ACCURACY);
        }
    }

    /**
     * x and y integer in [0, 10], minimise x + y subject to
     * <ul>
     * <li>r1: 7 ≤ 2x + 3.5y ≤ 30
     * <li>r2: x − y ≤ 2
     * <li>r3: 3x + y ≥ 4
     * </ul>
     * The LP optimum is x + y = 40/17. Every integer feasible point has x + y ≥ 3.
     */
    private static ExpressionsBasedModel makeIntegerModel() {
        ExpressionsBasedModel model = new ExpressionsBasedModel();
        Variable x = model.newVariable("x").integer().lower(0).upper(10).weight(1);
        Variable y = model.newVariable("y").integer().lower(0).upper(10).weight(1);
        model.newExpression("r1").set(x, 2).set(y, 3.5).lower(7).upper(30);
        model.newExpression("r2").set(x, 1).set(y, -1).upper(2);
        model.newExpression("r3").set(x, 3).set(y, 1).lower(4);
        return model;
    }

    /**
     * x and y in [0, 10], and z fixed at 1 (not in the solver), minimise −x − 2y subject to
     * <ul>
     * <li>r1: x + 2y + z ≤ 9
     * <li>r2: x − y = 1
     * <li>r3: 1 ≤ x + z ≤ 5
     * </ul>
     * The optimum is x = 10/3, y = 7/3.
     */
    private static ExpressionsBasedModel makeModel() {
        ExpressionsBasedModel model = new ExpressionsBasedModel();
        Variable x = model.newVariable("x").lower(0).upper(10).weight(-1);
        Variable y = model.newVariable("y").lower(0).upper(10).weight(-2);
        Variable z = model.newVariable("z").level(1);
        model.newExpression("r1").set(x, 1).set(y, 2).set(z, 1).upper(9);
        model.newExpression("r2").set(x, 1).set(y, -1).level(1);
        model.newExpression("r3").set(x, 1).set(z, 1).lower(1).upper(5);
        return model;
    }

    /**
     * An equality constraint is refused, and so is any constraint before the solver is solved. Nothing is
     * changed then.
     */
    @Test
    public void testRefused() {

        ExpressionsBasedModel model = AddConstraintsTest.makeModel();
        Variable x = model.getVariable(0);
        Variable y = model.getVariable(1);

        PhasedSimplexSolver solver = SimplexSolver.build(model, RevisedStore::new).newPhasedSimplexSolver(new Optimisation.Options());

        Expression c1 = model.newExpression("c1").set(y, 1).upper(2);
        TestUtils.assertFalse(solver.addConstraints(List.of(c1)));
        model.removeExpression("c1");

        TestUtils.assertStateNotLessThanOptimal(solver.solve());

        Expression c2 = model.newExpression("c2").set(x, 1).set(y, 1).level(4);
        Expression c3 = model.newExpression("c3").set(y, 1).upper(2);
        TestUtils.assertFalse(solver.addConstraints(List.of(c3, c2)));
        model.removeExpression("c2");
        model.removeExpression("c3");

        AddConstraintsTest.assertSameAsBuilt("refused", model, solver);
    }

    /**
     * Two rounds: first an upper limit on y + z, active at the new optimum, then a lower limit on −x − z,
     * active, with the first no longer active. Then a bound update. The rows have coefficients on z, which is
     * not in the solver.
     */
    @Test
    public void testSameAsBuilt() {

        for (Function<LinearStructure, SimplexStore> factory : OptimisationLinearTests.STORE_FACTORIES) {

            ExpressionsBasedModel model = AddConstraintsTest.makeModel();
            Variable x = model.getVariable(0);
            Variable y = model.getVariable(1);
            Variable z = model.getVariable(2);

            SimplexStore store = SimplexSolver.build(model, factory);
            String id = store.getClass().getSimpleName();
            boolean revised = store instanceof RevisedStore;

            PhasedSimplexSolver solver = store.newPhasedSimplexSolver(new Optimisation.Options());

            AddConstraintsTest.assertSameAsBuilt(id + " built", model, solver);

            Expression c1 = model.newExpression("c1").set(y, 1).set(z, 1).upper(3);
            TestUtils.assertEquals(id + " c1 added", revised, solver.addConstraints(List.of(c1)));

            if (revised) {

                AddConstraintsTest.assertSameAsBuilt(id + " c1", model, solver);

                Expression c2 = model.newExpression("c2").set(x, -1).set(z, -1).lower(-3.5);
                TestUtils.assertTrue(solver.addConstraints(List.of(c2)));
                AddConstraintsTest.assertSameAsBuilt(id + " c2", model, solver);

                y.upper(1);
                TestUtils.assertTrue(solver.updateRange(1, 0.0, 1.0));
                AddConstraintsTest.assertSameAsBuilt(id + " y updated", model, solver);
            }
        }
    }

    /**
     * After a valid cut, x + y ≥ 3, active at the new LP optimum, is added: the GMI cut candidates, some of
     * them with a coefficient on its slack, must not cut off any integer feasible point, and must cut off the
     * LP optimum.
     */
    @Test
    public void testGomoryCutsOnAddedRow() {

        ExpressionsBasedModel model = AddConstraintsTest.makeIntegerModel();
        Variable x = model.getVariable(0);
        Variable y = model.getVariable(1);

        PhasedSimplexSolver solver = SimplexSolver.build(model, RevisedStore::new).newPhasedSimplexSolver(new Optimisation.Options());
        TestUtils.assertStateNotLessThanOptimal(solver.solve());

        Expression cut = model.newExpression("cut").set(x, 1).set(y, 1).lower(3);
        TestUtils.assertTrue(solver.addConstraints(List.of(cut)));

        Optimisation.Result result = solver.solve();
        TestUtils.assertStateNotLessThanOptimal(result);
        double lpX = result.doubleValue(0);
        double lpY = result.doubleValue(1);
        TestUtils.assertEquals("cut active", 3.0, lpX + lpY, ACCURACY);

        EntityMap map = solver.getEntityMap().get();
        int slack = -1;
        for (int j = 0; j < map.countSlackVariables(); j++) {
            if ("cut".equals(map.getSlack(j).left().getName())) {
                slack = map.countModelVariables() + j;
            }
        }
        TestUtils.assertEquals("the cut's slack is the last column", map.countVariables() - 1, slack);

        Collection<Equation> candidates = solver.generateCutCandidates(map.integers(model),
                IntegerStrategy.DEFAULT.getCutConfiguration().withFractionality(PrimitiveMath.ELEVENTH));

        boolean slackUsed = false;
        boolean lpCutOff = false;

        for (Equation candidate : candidates) {

            slackUsed |= candidate.doubleValue(slack) != 0.0;

            double[] modelCut = OptimisationLinearTests.toModelSpace(candidate, map);

            lpCutOff |= modelCut[0] * lpX + modelCut[1] * lpY < modelCut[2] - 1E-9;

            for (int xi = 0; xi <= 10; xi++) {
                for (int yi = 0; yi <= 10; yi++) {
                    double activity = 2 * xi + 3.5 * yi;
                    boolean feasible = activity >= 7.0 && activity <= 30.0 && xi - yi <= 2 && 3 * xi + yi >= 4;
                    if (feasible) {
                        TestUtils.assertTrue("candidate " + candidate + " cuts off " + xi + ", " + yi,
                                modelCut[0] * xi + modelCut[1] * yi >= modelCut[2] - 1E-9);
                    }
                }
            }
        }

        TestUtils.assertTrue("a candidate on the cut's slack", slackUsed);
        TestUtils.assertTrue("the LP optimum cut off", lpCutOff);
    }

}
