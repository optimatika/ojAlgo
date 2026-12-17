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
package org.ojalgo.optimisation.integer;

import java.util.Random;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.optimisation.linear.LinearSolver;
import org.ojalgo.type.context.NumberContext;

/**
 * A node that can't be solved is branched anyway. One that can't be branched leaves its subtree unexplored –
 * it does not stop the whole search. The result is optimal only if that subtree could not contain a better
 * solution.
 * <p>
 * The models with a node that can't be branched: two binary items in a knapsack, {@code b1} and {@code b2},
 * and an integer variable {@code x} with {@code 2x + b2 + y = 6000000001}, where {@code y >= 0} is continuous
 * and costs 1 per unit. In the LP relaxation {@code b1 = 1} and {@code b2} is fractional, and the dive
 * continues with {@code b2 = 0} first. There {@code x = 3000000000.5}: fractional, but outside the int range,
 * so it can't be branched on – the node is left unresolved, with its LP value 5 as bound. With {@code b2 = 1}
 * there is an integer solution, {@code b1 = 0} and {@code x = 3000000000}. Before, the unresolved node
 * stopped the search, with no solution found (FAILED). No cuts, as those would change the LP relaxation.
 */
public class UnresolvedNodeTest extends OptimisationIntegerTests {

    /**
     * An LP solver that fails for some of the node problems. The first, the root, is always solved. For the
     * others it depends on the variables' bounds only, so solving the same node problem again doesn't help.
     * The solvers are not updatable, a new one is built for every node.
     */
    private static final class FailingIntegration extends ExpressionsBasedModel.Integration<Optimisation.Solver> {

        private static int hash(final ExpressionsBasedModel model) {
            int retVal = 1;
            for (Variable variable : model.getVariables()) {
                retVal = 31 * retVal + variable.getLowerLimit().intValue();
                retVal = 31 * retVal + variable.getUpperLimit().intValue();
            }
            return retVal;
        }

        private final int myFrequency;
        int nbFailed = 0;
        int nbSolved = 0;

        /**
         * @param frequency 1 in this many node problems fail
         */
        FailingIntegration(final int frequency) {
            super();
            myFrequency = frequency;
        }

        @Override
        public Optimisation.Solver build(final ExpressionsBasedModel model) {

            LinearSolver solver = LinearSolver.INTEGRATION.build(model);

            if (nbSolved == 0 || Math.floorMod(FailingIntegration.hash(model), myFrequency) != 0) {
                nbSolved++;
                return kickStarter -> solver.solve(kickStarter);
            } else {
                nbFailed++;
                return kickStarter -> solver.solve(kickStarter).withState(Optimisation.State.FAILED);
            }
        }

        @Override
        public boolean isCapable(final ExpressionsBasedModel model) {
            return !model.isAnyVariableInteger() && LinearSolver.INTEGRATION.isCapable(model);
        }

        @Override
        public Optimisation.Result prepareSolverCandidate(final Optimisation.Result candidateModelState, final ExpressionsBasedModel model) {
            return LinearSolver.INTEGRATION.prepareSolverCandidate(candidateModelState, model);
        }

        @Override
        public Optimisation.Result toModelState(final Optimisation.Result solverState, final ExpressionsBasedModel model) {
            return LinearSolver.INTEGRATION.toModelState(solverState, model);
        }

        @Override
        public Optimisation.Result toSolverState(final Optimisation.Result modelState, final ExpressionsBasedModel model) {
            return LinearSolver.INTEGRATION.toSolverState(modelState, model);
        }

    }

    private static ExpressionsBasedModel newModel(final double valueB2) {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable b1 = model.newVariable("b1").binary().weight(5);
        Variable b2 = model.newVariable("b2").binary().weight(valueB2);
        Variable x = model.newVariable("x").lower(0).integer();
        Variable y = model.newVariable("y").lower(0).weight(-1);

        Expression knapsack = model.newExpression("knapsack").upper(4);
        knapsack.set(b1, 3);
        knapsack.set(b2, 3.5);

        Expression link = model.newExpression("link").level(6000000001L);
        link.set(x, 2);
        link.set(b2, 1);
        link.set(y, 1);

        model.options.parallelism(1);
        model.options.integer(IntegerStrategy.DEFAULT.withCutConfiguration(IntegerStrategy.DEFAULT.getCutConfiguration().withTypes()));

        return model;
    }

    /**
     * Integer variables in [0, upper], with positive objective weights, and 3 random less-than-or-equal
     * constraints with positive coefficients – to be maximised. No cuts.
     */
    private static ExpressionsBasedModel newRandomModel(final Optimisation.Environment environment, final int nbVariables, final int upper, final long seed) {

        Random random = new Random(seed);

        ExpressionsBasedModel model = environment.newModel();

        Variable[] variables = new Variable[nbVariables];
        for (int j = 0; j < variables.length; j++) {
            variables[j] = model.newVariable("x" + j).integer().lower(0).upper(upper).weight(10 + random.nextInt(20));
        }

        for (int i = 0; i < 3; i++) {
            Expression constraint = model.newExpression("c" + i).upper(nbVariables * upper);
            for (Variable variable : variables) {
                constraint.set(variable, 1 + random.nextInt(5));
            }
        }

        model.options.parallelism(1);
        model.options.integer(IntegerStrategy.DEFAULT.withCutConfiguration(IntegerStrategy.DEFAULT.getCutConfiguration().withTypes()));

        return model;
    }

    /**
     * The LP solver can't solve any node problem, other than the root. Branching anyway is then pointless, it
     * would enumerate the integer solutions (2^30). The search gives up, and does not claim optimality.
     */
    @Test
    public void testGivesUpWhenAllNodesFail() {

        FailingIntegration integration = new FailingIntegration(1);
        Optimisation.Environment environment = Optimisation.newEnvironment();
        environment.addIntegration(integration);

        ExpressionsBasedModel model = UnresolvedNodeTest.newRandomModel(environment, 30, 1, 1L);
        model.options.time_abort = 30_000L;

        Optimisation.Result result = model.maximise();

        TestUtils.assertFalse(result.getState().isOptimal());
        TestUtils.assertTrue("Failed: " + integration.nbFailed, integration.nbFailed > 0 && integration.nbFailed < 1_000);
    }

    /**
     * 1 in 10 node problems can't be solved. Those nodes are branched anyway, their subtrees are explored,
     * and the result is the same, and optimal, as when all node problems are solved. Before, the subtrees
     * were left unexplored. Then the result was at most feasible, even if the optimal solution was found.
     */
    @Test
    public void testNodesThatFailAreBranched() {

        int nbFailed = 0;

        for (long seed = 0L; seed < 40L; seed++) {

            String id = "Seed " + seed;

            Optimisation.Result expected = UnresolvedNodeTest.newRandomModel(Optimisation.newEnvironment(), 10, 3, seed).maximise();
            TestUtils.assertStateNotLessThanOptimal(expected);

            FailingIntegration integration = new FailingIntegration(10);
            Optimisation.Environment environment = Optimisation.newEnvironment();
            environment.addIntegration(integration);

            ExpressionsBasedModel model = UnresolvedNodeTest.newRandomModel(environment, 10, 3, seed);
            Optimisation.Result actual = model.maximise();

            nbFailed += integration.nbFailed;

            TestUtils.assertStateNotLessThanOptimal(actual);
            TestUtils.assertTrue(id, model.validate(actual));
            TestUtils.assertEquals(id, expected.getValue(), actual.getValue(), NumberContext.of(8));
        }

        // Some of the models are solved at the root
        TestUtils.assertTrue("Failed: " + nbFailed, nbFailed > 0);
    }

    /**
     * The unresolved subtree has bound 5, the best solution found is 5: that subtree can't contain anything
     * better, so the solution is optimal.
     */
    @Test
    public void testOptimalDespiteUnresolvedNode() {

        ExpressionsBasedModel model = UnresolvedNodeTest.newModel(5);

        Optimisation.Result result = model.maximise();

        TestUtils.assertStateNotLessThanOptimal(result);
        TestUtils.assertEquals(5.0, result.getValue(), 1E-9);
        TestUtils.assertEquals(0.0, result.doubleValue(0), 1E-9);
        TestUtils.assertEquals(1.0, result.doubleValue(1), 1E-9);
        TestUtils.assertEquals(3000000000.0, result.doubleValue(2), 1E-9);
    }

    /**
     * The unresolved subtree has bound 5, the best solution found is 4.5: that subtree could contain
     * something better, so the solution is only feasible.
     */
    @Test
    public void testSearchContinuesAfterUnresolvedNode() {

        ExpressionsBasedModel model = UnresolvedNodeTest.newModel(4.5);

        Optimisation.Result result = model.maximise();

        TestUtils.assertEquals(Optimisation.State.FEASIBLE, result.getState());
        TestUtils.assertEquals(4.5, result.getValue(), 1E-9);
        TestUtils.assertEquals(0.0, result.doubleValue(0), 1E-9);
        TestUtils.assertEquals(1.0, result.doubleValue(1), 1E-9);
        TestUtils.assertEquals(3000000000.0, result.doubleValue(2), 1E-9);
    }

}
