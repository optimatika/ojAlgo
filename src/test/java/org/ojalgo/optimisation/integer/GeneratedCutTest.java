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

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.ModelFileTest;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Optimisation.Result;
import org.ojalgo.optimisation.OptimisationCase;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.optimisation.integer.NodeSolver.CutRound;
import org.ojalgo.optimisation.integer.NodeSolver.CutSignature;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.type.context.NumberContext;

/**
 * MIP models with a known solution. Tests verify that the generated cuts do not cut off the known optimal
 * solution. Primarily of interest while developing cut generation features.
 *
 * @author apete
 */
public class GeneratedCutTest extends OptimisationIntegerTests implements ModelFileTest {

    private static final NumberContext ACCURACY = NumberContext.of(8);

    private static void doTest(final ExpressionsBasedModel model, final Optimisation.Result minSolution, final Optimisation.Result maxSolution) {

        model.options.validate = true; // This is what turns on validation

        if (DEBUG) {
            // model.options.debug(Optimisation.Solver.class);
            model.options.debug(IntegerSolver.class);
            // model.options.debug(ConvexSolver.class);
            // model.options.debug(LinearSolver.class);
            // model.options.progress(IntegerSolver.class);
            // model.options.validate = false;
            // model.options.integer(IntegerStrategy.DEFAULT.withGapTolerance(NumberContext.of(3)));

            model.options.validate = true;
        }

        if (minSolution != null) {

            TestUtils.assertSolutionValid(model, minSolution, ACCURACY);

            //            model.setKnownSolution(minSolution, (m, s) -> {
            //                if (!DEBUG) {
            //                    BasicLogger.error(s);
            //                    BasicLogger.error(m);
            //                    throw new AssertionFailedError();
            //                }
            //            });

            Result result = model.minimise();

            if (DEBUG) {
                BasicLogger.debug(minSolution);
                BasicLogger.debug(result);
            }

            TestUtils.assertSolutionValid(model, result, ACCURACY);
            TestUtils.assertResult(minSolution, result, ACCURACY);
        }

        if (maxSolution != null) {

            TestUtils.assertSolutionValid(model, maxSolution, ACCURACY);

            //            model.setKnownSolution(maxSolution, (m, s) -> {
            //                if (!DEBUG) {
            //                    BasicLogger.error(s);
            //                    BasicLogger.error(m);
            //                    throw new AssertionFailedError();
            //                }
            //            });

            Result result = model.maximise();

            if (DEBUG) {
                BasicLogger.debug(maxSolution);
                BasicLogger.debug(result);
            }

            TestUtils.assertSolutionValid(model, result, ACCURACY);
            TestUtils.assertResult(maxSolution, result, ACCURACY);
        }
    }

    /**
     * Three binary variables, of which at most one may be 1, but stated pairwise. At the LP solution (all
     * 0.5) there is exactly one clique cut: x1 + x2 + x3 &lt;= 1.
     */
    private static int separateTriangle(final CliqueSeparator separator) {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable[] x = new Variable[3];
        for (int i = 0; i < x.length; i++) {
            x[i] = model.newVariable("x" + i).binary().weight(1);
        }
        for (int i = 0; i < x.length; i++) {
            Expression pair = model.newExpression("pair" + i).upper(1);
            pair.set(x[i], 1);
            pair.set(x[(i + 1) % x.length], 1);
        }

        Result lpResult = Result.of(1.5, Optimisation.State.OPTIMAL, 0.5, 0.5, 0.5);

        return GeneratedCutTest.separate(separator, model, lpResult);
    }

    /**
     * With the binary variables fixed, all combinations, find the feasible solution that violates the cut the
     * most. (The LP solver only – the {@link IntegerSolver} would generate the cuts that are to be verified.)
     */
    private static void assertValid(final ExpressionsBasedModel original, final Variable[] binaries, final Expression cut) {

        for (int combination = 0; combination < 1 << binaries.length; combination++) {

            ExpressionsBasedModel model = original.copy();
            model.relax(true);
            for (int i = 0; i < binaries.length; i++) {
                model.getVariable(binaries[i].getIndex()).level(combination >> i & 1);
            }

            Expression activity = model.newExpression("activity").weight(1);
            for (IntIndex key : cut.getLinearKeySet()) {
                activity.set(key.index, cut.get(key));
            }

            if (cut.isUpperLimitSet()) {
                Result result = model.copy().maximise();
                if (result.getState().isFeasible()) {
                    TestUtils.assertTrue(cut.toString(), result.getValue() <= cut.getUpperLimit().doubleValue() + 1.0E-6);
                }
            }
            if (cut.isLowerLimitSet()) {
                Result result = model.copy().minimise();
                if (result.getState().isFeasible()) {
                    TestUtils.assertTrue(cut.toString(), result.getValue() >= cut.getLowerLimit().doubleValue() - 1.0E-6);
                }
            }
        }
    }

    /**
     * The number of flow cover cuts in the model with the same variables and coefficients as the expected one
     */
    private static long countFlowCover(final ExpressionsBasedModel model, final Expression expected) {
        expected.tighten();
        CutSignature signature = new CutSignature(expected);
        return model.getExpressions().stream().filter(GeneratedCutTest::isFlowCover).filter(cut -> new CutSignature(cut).equals(signature)).count();
    }

    private static boolean isFlowCover(final Expression expression) {
        return expression.getName().startsWith("CUT_FC_");
    }

    private static int separateFlowCover(final ExpressionsBasedModel model, final Result lpResult) {
        return new FlowCoverSeparator().generateCuts(
                new CutRound(model, null, lpResult, IntegerStrategy.DEFAULT.getCutConfiguration(), new HashMap<>(), new CutStatistics(Optimisation.Sense.MIN)));
    }

    /**
     * Rounds of flow cover cuts only, for the LP relaxation of a MIPLIB model (to be minimised)
     *
     * @return How much of the gap between the LP bound and the optimal value the cuts closed, 0 to 1
     */
    private static double separateFlowCover(final String modelName, final double optimalValue) {

        ExpressionsBasedModel model = ModelFileTest.makeModel("MIPLIB", modelName + ".mps", false);
        FlowCoverSeparator separator = new FlowCoverSeparator();
        Map<CutSignature, Expression> signatures = new HashMap<>();
        CutStatistics statistics = new CutStatistics(Optimisation.Sense.MIN);

        Result lpResult = ModelFileTest.makeModel("MIPLIB", modelName + ".mps", true).minimise();
        double lpValue = lpResult.getValue();

        long totalCuts = 0;
        for (int round = 0; round < 10; round++) {
            separator.generateCuts(new CutRound(model, null, lpResult, IntegerStrategy.DEFAULT.getCutConfiguration(), signatures, statistics));
            long count = model.getExpressions().stream().filter(GeneratedCutTest::isFlowCover).count();
            if (count == totalCuts) {
                break;
            }
            totalCuts = count;
            ExpressionsBasedModel cutLP = model.copy();
            cutLP.relax(true);
            lpResult = cutLP.minimise();
        }

        TestUtils.assertTrue(modelName + ": should generate cuts", totalCuts > 0);

        double gapClosed = (lpResult.getValue() - lpValue) / (optimalValue - lpValue);
        TestUtils.assertTrue(modelName + ": cuts should not exclude the optimal solution", gapClosed <= 1.0 + 1.0E-6);

        return gapClosed;
    }

    private static int separate(final CliqueSeparator separator, final ExpressionsBasedModel model, final Result lpResult) {
        return separator.generateCuts(
                new CutRound(model, null, lpResult, IntegerStrategy.DEFAULT.getCutConfiguration(), new HashMap<>(), new CutStatistics(Optimisation.Sense.MAX)));
    }

    /**
     * A separator is kept, one per thread, and used for every node model of every solve. Its limit on the
     * number of conflict pairs is for the model at hand – not the total for all models it has been used with,
     * which once reached would leave it without conflicts, and cuts, from then on.
     */
    @Test
    public void testCliqueCutsAfterLargeModels() {

        CliqueSeparator separator = new CliqueSeparator();

        TestUtils.assertEquals(1, GeneratedCutTest.separateTriangle(separator));

        // About 1.1 million conflict pairs in each model, and the limit is 4 million
        int dim = 1500;
        for (int m = 0; m < 5; m++) {
            ExpressionsBasedModel model = new ExpressionsBasedModel();
            Expression packing = model.newExpression("packing").upper(1);
            for (int j = 0; j < dim; j++) {
                packing.set(model.newVariable("x" + j).binary(), 1);
            }
            GeneratedCutTest.separate(separator, model, Result.of(0.0, Optimisation.State.OPTIMAL, new double[dim]));
        }

        TestUtils.assertEquals(1, GeneratedCutTest.separateTriangle(separator));
    }

    /**
     * MIP with non-zero lower bounds (shifted variables) solved with both the newer dual SimplexSolver and
     * the older primal SimplexTableauSolver, verifying that GMI cuts are actually generated and that both
     * solvers produce the correct optimum. Uses a model known to need cuts for proof of optimality.
     */
    @Test
    public void testCutGenerationWithShiftedVariables() {

        // Based on the branch-and-cut example but with shifted (non-zero) lower bounds
        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable x1 = model.newVariable("x1").integer(true).lower(1).weight(-6);
        Variable x2 = model.newVariable("x2").integer(true).lower(1).weight(-5);

        model.addExpression().upper(11).set(x1, 3).set(x2, 1);
        model.addExpression().upper(5).set(x1, -1).set(x2, 2);

        // Known MIP optimum: x1=3, x2=2 => -28
        Result expected = Result.of(-28, Optimisation.State.OPTIMAL, 3, 2);

        // Solve with newer dual SimplexSolver
        ExpressionsBasedModel dualModel = model.copy();
        dualModel.options.linear().dual();
        dualModel.options.validate = true;

        Result dualResult = dualModel.minimise();
        TestUtils.assertStateNotLessThanOptimal(dualResult);
        TestUtils.assertResult(expected, dualResult, ACCURACY);

        // Solve with older primal SimplexTableauSolver
        ExpressionsBasedModel primalModel = model.copy();
        primalModel.options.linear().primal();
        primalModel.options.validate = true;

        Result primalResult = primalModel.minimise();
        TestUtils.assertStateNotLessThanOptimal(primalResult);
        TestUtils.assertResult(expected, primalResult, ACCURACY);
    }

    @Test
    public void testFacilityLocationCase() {

        OptimisationCase testCase = DesignCase.makeFacilityLocationCase();

        GeneratedCutTest.doTest(testCase.model, null, testCase.result);
    }

    /**
     * pp08a is a capacitated lot-sizing model with 64 VUB constraints linking production to setup variables.
     * The flow cover separator should detect all 64 VUB nodes and generate violated cuts from the LP
     * relaxation that tighten the formulation.
     */
    /**
     * Verifies that the flow cover separator reproduces the cuts in pp08aCUTS (110 cuts; a couple of them are
     * too weakly violated to pass the efficacy filter). After the separation rounds the LP relaxation
     * tightens from ~2748 to ~5481 — the same bound as pp08aCUTS.
     */
    @Test
    public void testFlowCoverDetection() {

        ExpressionsBasedModel model = ModelFileTest.makeModel("MIPLIB", "pp08a.mps", false);
        FlowCoverSeparator separator = new FlowCoverSeparator();
        TestUtils.assertTrue("Should detect VUB nodes", separator.countVUBNodes(model) > 0);

        // Iterative separation: generate cuts, re-solve LP, repeat
        ExpressionsBasedModel lpModel = ModelFileTest.makeModel("MIPLIB", "pp08a.mps", true);
        Optimisation.Result lpResult = lpModel.minimise();
        TestUtils.assertTrue("LP should be optimal", lpResult.getState().isOptimal());

        Map<CutSignature, Expression> signatures = new HashMap<>();
        CutStatistics statistics = new CutStatistics(Optimisation.Sense.MIN);

        int totalCuts = 0;
        for (int round = 0; round < 10; round++) {
            separator.generateCuts(new CutRound(model, null, lpResult, IntegerStrategy.DEFAULT.getCutConfiguration(), signatures, statistics));
            long count = model.getExpressions().stream().filter(e -> e.getName().startsWith("CUT_FC_")).count();
            if (count == totalCuts) {
                break;
            }
            totalCuts = (int) count;
            ExpressionsBasedModel cutLP = model.copy();
            cutLP.relax(true);
            lpResult = cutLP.minimise();
        }

        // pp08aCUTS holds 110 cuts; the separator reproduces them except for the ones that are not violated
        // enough (normalised efficacy below the configured minimum) at the LP points it sees
        TestUtils.assertTrue("Too few cuts: " + totalCuts, totalCuts >= 100);

        // LP with our cuts must match pp08aCUTS LP
        ExpressionsBasedModel cutsLP = ModelFileTest.makeModel("MIPLIB", "pp08aCUTS.mps", true);
        Optimisation.Result cutsLPResult = cutsLP.minimise();
        TestUtils.assertEquals(cutsLPResult.getValue(), lpResult.getValue(), ACCURACY);
    }

    /**
     * The cuts must tighten the LP bound, without cutting off the optimal solution.
     */
    @Test
    public void testFlowCoverGapClosure() {

        String[] models = { "set1al", "set1ch", "set1cl", "exp-1-500-5-5", "fixnet3" };
        double[] optimals = { 15869.75, 54537.75, 11586.0, 65887.0, 51973.0 };

        for (int i = 0; i < models.length; i++) {
            double gapClosed = GeneratedCutTest.separateFlowCover(models[i], optimals[i]);
            TestUtils.assertTrue(models[i] + ": cuts should tighten LP bound", gapClosed > 0.0);
        }
    }

    /**
     * Networks where most arcs are between two nodes with a demand each, and the demand is brought by several
     * arcs. Separating only for the arcs that happened to have the right equality first closed 3% of the gap
     * of fixnet3. Without the joint cuts 19% is closed for beavma.
     */
    @Test
    public void testFlowCoverGapClosureNetworks() {

        String[] models = { "fixnet3", "fixnet4", "fixnet6", "beavma" };
        double[] optimals = { 51973.0, 8936.0, 3983.0, 383285.0 };

        for (int i = 0; i < models.length; i++) {
            double gapClosed = GeneratedCutTest.separateFlowCover(models[i], optimals[i]);
            TestUtils.assertTrue(models[i] + ": " + gapClosed, gapClosed > 0.7);
        }
    }

    /**
     * 2 arcs into a node with a demand, and 1 out of it. Each arc brings half of what is needed, at an LP
     * solution that pays for that share of the big-M only.
     */
    @Test
    public void testFlowCoverJointCut() {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable x1 = model.newVariable("x1").lower(0);
        Variable x2 = model.newVariable("x2").lower(0);
        Variable out = model.newVariable("out").lower(0);
        Variable y1 = model.newVariable("y1").binary();
        Variable y2 = model.newVariable("y2").binary();

        model.newExpression("balance").level(10).set(x1, 1).set(x2, 1).set(out, -1);
        model.newExpression("vub1").upper(0).set(x1, 1).set(y1, -100);
        model.newExpression("vub2").upper(0).set(x2, 1).set(y2, -100);

        GeneratedCutTest.separateFlowCover(model, Result.of(0.0, Optimisation.State.OPTIMAL, 6, 6, 2, 0.06, 0.06));

        // x1 + x2 <= 10 * y1 + 10 * y2 + out
        Expression expected = model.newExpression("expected").upper(0).set(x1, 1).set(x2, 1).set(out, -1).set(y1, -10).set(y2, -10);
        TestUtils.assertEquals(1L, GeneratedCutTest.countFlowCover(model, expected));
    }

    /**
     * With nothing out of the node the joint cut is the sum of the cuts for one arc at a time, and should not
     * be generated.
     */
    @Test
    public void testFlowCoverJointCutNoOutflow() {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable x1 = model.newVariable("x1").lower(0);
        Variable x2 = model.newVariable("x2").lower(0);
        Variable y1 = model.newVariable("y1").binary();
        Variable y2 = model.newVariable("y2").binary();

        model.newExpression("balance").level(10).set(x1, 1).set(x2, 1);
        model.newExpression("vub1").upper(0).set(x1, 1).set(y1, -100);
        model.newExpression("vub2").upper(0).set(x2, 1).set(y2, -100);

        GeneratedCutTest.separateFlowCover(model, Result.of(0.0, Optimisation.State.OPTIMAL, 5, 5, 0.05, 0.05));

        Expression single1 = model.newExpression("single1").upper(0).set(x1, 1).set(y1, -10);
        Expression single2 = model.newExpression("single2").upper(0).set(x2, 1).set(y2, -10);
        Expression joint = model.newExpression("joint").upper(0).set(x1, 1).set(x2, 1).set(y1, -10).set(y2, -10);

        TestUtils.assertEquals(1L, GeneratedCutTest.countFlowCover(model, single1));
        TestUtils.assertEquals(1L, GeneratedCutTest.countFlowCover(model, single2));
        TestUtils.assertEquals(0L, GeneratedCutTest.countFlowCover(model, joint));
    }

    /**
     * When the arcs share a binary variable the joint cut is stronger than the cuts for one arc at a time,
     * also with nothing out of the node.
     */
    @Test
    public void testFlowCoverJointCutSharedBinary() {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable x1 = model.newVariable("x1").lower(0);
        Variable x2 = model.newVariable("x2").lower(0);
        Variable y = model.newVariable("y").binary();

        model.newExpression("balance").level(10).set(x1, 1).set(x2, 1);
        model.newExpression("vub1").upper(0).set(x1, 1).set(y, -100);
        model.newExpression("vub2").upper(0).set(x2, 1).set(y, -100);

        GeneratedCutTest.separateFlowCover(model, Result.of(0.0, Optimisation.State.OPTIMAL, 5, 5, 0.05));

        Expression joint = model.newExpression("joint").upper(0).set(x1, 1).set(x2, 1).set(y, -10);
        TestUtils.assertEquals(1L, GeneratedCutTest.countFlowCover(model, joint));
    }

    @Test
    public void testFlowCoverMisc05() {

        ExpressionsBasedModel model = ModelFileTest.makeModel("MIPLIB", "misc05.mps", false);
        FlowCoverSeparator sep = new FlowCoverSeparator();

        TestUtils.assertEquals(52, sep.countVUBNodes(model));
    }

    /**
     * Every arc is in 2 flow-conservation equalities. Which one the separator finds first must not matter.
     * The source has a supply, and that limits its outflows the same way as a demand limits the inflows.
     */
    @Test
    public void testFlowCoverNetworkDetection() {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable[] flows = new Variable[3];
        for (int i = 0; i < flows.length; i++) {
            flows[i] = model.newVariable("x" + i).lower(0);
            Variable open = model.newVariable("y" + i).binary();
            model.newExpression("vub" + i).upper(0).set(flows[i], 1).set(open, -100);
        }
        Variable sourceToA = flows[0];
        Variable sourceToB = flows[1];
        Variable fromAtoB = flows[2];

        model.newExpression("source").level(-15).set(sourceToA, -1).set(sourceToB, -1);
        model.newExpression("A").level(5).set(sourceToA, 1).set(fromAtoB, -1);
        model.newExpression("B").level(10).set(sourceToB, 1).set(fromAtoB, 1);

        // 2 out of the source, 1 into A and 2 into B
        TestUtils.assertEquals(5, new FlowCoverSeparator().countVUBNodes(model));
    }

    /**
     * No cut may exclude any feasible solution, whichever LP solution it is separated from. The arcs have
     * their own binary variables, share one, or have several each – then the flow of an arc must not be
     * counted once for each of them.
     */
    @Test
    public void testFlowCoverValidity() {

        // Per VUB constraint, the index of the flow and of the binary variable
        int[][][] cases = { { { 0, 0 }, { 1, 1 }, { 2, 2 } }, { { 0, 0 }, { 1, 0 }, { 2, 1 } }, { { 0, 0 }, { 0, 1 }, { 1, 1 }, { 1, 2 }, { 2, 2 } } };

        int nbFlows = 3;
        int nbBinaries = 3;
        Random random = new Random(58);

        for (int[][] vubs : cases) {

            int nbCuts = 0;

            for (int trial = 0; trial < 20; trial++) {

                ExpressionsBasedModel model = new ExpressionsBasedModel();

                Variable[] flows = new Variable[nbFlows];
                for (int i = 0; i < nbFlows; i++) {
                    flows[i] = model.newVariable("x" + i).lower(0).upper(50);
                }
                Variable out = model.newVariable("out").lower(0).upper(30);
                Variable[] binaries = new Variable[nbBinaries];
                for (int i = 0; i < nbBinaries; i++) {
                    binaries[i] = model.newVariable("y" + i).binary();
                }

                Expression balance = model.newExpression("balance").level(10).set(out, -1);
                for (Variable flow : flows) {
                    balance.set(flow, 1);
                }
                for (int[] vub : vubs) {
                    model.newExpression("vub" + vub[0] + vub[1]).upper(0).set(flows[vub[0]], 1).set(binaries[vub[1]], -50);
                }
                ExpressionsBasedModel original = model.copy();

                double[] solution = new double[nbFlows + 1 + nbBinaries];
                for (int i = 0; i < nbFlows; i++) {
                    solution[i] = 10.0 * random.nextDouble();
                }
                for (int i = 0; i < nbBinaries; i++) {
                    solution[nbFlows + 1 + i] = 0.5 * random.nextDouble();
                }
                solution[nbFlows] = random.nextDouble();

                GeneratedCutTest.separateFlowCover(model, Result.of(0.0, Optimisation.State.OPTIMAL, solution));

                for (Expression cut : model.getExpressions()) {
                    if (GeneratedCutTest.isFlowCover(cut)) {
                        GeneratedCutTest.assertValid(original, binaries, cut);
                        nbCuts++;
                    }
                }
            }

            TestUtils.assertTrue("Should generate cuts", nbCuts > 0);
        }
    }

    /**
     * Full MIP solve of pp08a — previously timed out, should now solve with flow cover cuts.
     */
    @Tag("slow")
    @Test
    public void testFlowCoverPp08a() {

        ExpressionsBasedModel model = ModelFileTest.makeModel("MIPLIB", "pp08a.mps", false);

        model.options.time_suffice = 120_000L;
        model.options.time_abort = 300_000L;

        Result result = model.minimise();

        TestUtils.assertTrue("pp08a should reach a feasible solution", result.getState().isFeasible());

        if (result.getState().isOptimal()) {
            TestUtils.assertEquals(7350.0, result.getValue(), ACCURACY);
        }
    }

    /**
     * GitHub issue #682: A feasible binary model is incorrectly reported as INFEASIBLE when GMI root cuts are
     * active. The model has four binary variables and three constraints. The known optimal solution for
     * maximisation is {alternative=0, first=1, second=1, active=1} with objective 10.
     * <p>
     * The LP relaxation optimum is at a vertex where the only fractional integer variable generates a GMI cut
     * that incorrectly eliminates the feasible region. Disabling GMI cuts produces the correct result.
     */
    @Test
    public void testGitHub682() {

        OptimisationCase testCase = TestBasicMIP.caseGitHub682();

        GeneratedCutTest.doTest(testCase.model, null, testCase.result);
    }

    /**
     * Same model as {@link #testGitHub682()} but with GMI cuts disabled. This verifies that the solver
     * produces the correct result through branching alone (equivalent to v57.0.0 behaviour).
     */
    @Test
    public void testGitHub682NoCuts() {

        OptimisationCase testCase = TestBasicMIP.caseGitHub682();

        testCase.model.options.integer(IntegerStrategy.DEFAULT.withCutConfiguration(IntegerStrategy.DEFAULT.getCutConfiguration().withTypes()));

        GeneratedCutTest.doTest(testCase.model, null, testCase.result);
    }

    /**
     * Verify cut generation with a model that has variables with non-zero lower bounds. The GomorySolver
     * always uses cuts rather than branching, so it reliably exercises the cut generation path. Combined with
     * non-zero lower bounds this verifies that shift handling in cut generation is correct.
     */
    @Test
    public void testGomoryCutsWithShiftedBounds() {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable x1 = model.newVariable("x1").integer(true).lower(1).weight(-6);
        Variable x2 = model.newVariable("x2").integer(true).lower(1).weight(-5);

        model.addExpression().upper(11).set(x1, 3).set(x2, 1);
        model.addExpression().upper(5).set(x1, -1).set(x2, 2);

        Result expected = Result.of(-28, Optimisation.State.OPTIMAL, 3, 2);

        GomorySolver solver = new GomorySolver(model);
        Result result = solver.solve();
        TestUtils.assertStateAndSolution(expected, result, NumberContext.of(11));
    }

    @Test
    public void testGr4x6() {

        String minStr = "OPTIMAL 202.35 @ { 20, 0, 25, 0, 0, 0, 0, 30, 0, 0, 0, 5, 15, 0, 0, 0, 5, 0, 0, 0, 0, 15, 0, 0, 1, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 1, 1, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0 }";
        Optimisation.Result minSolution = Optimisation.Result.parse(minStr);
        Optimisation.Result maxSolution = null;

        ExpressionsBasedModel model = ModelFileTest.makeModel("MIPLIB", "gr4x6.mps", false);

        GeneratedCutTest.doTest(model, minSolution, maxSolution);
    }

    @Test
    public void testKnapsackCase0() {

        OptimisationCase testCase = KnapsackTest.makeCase0();

        GeneratedCutTest.doTest(testCase.model, null, testCase.result);
    }

    @Test
    public void testKnapsackCase1() {

        OptimisationCase testCase = KnapsackTest.makeCase1();

        GeneratedCutTest.doTest(testCase.model, null, testCase.result);
    }

    @Test
    public void testKnapsackCase2() {

        OptimisationCase testCase = KnapsackTest.makeCase2();

        GeneratedCutTest.doTest(testCase.model, null, testCase.result);
    }

    @Test
    public void testKnapsackCase3() {

        OptimisationCase testCase = KnapsackTest.makeCase3();

        GeneratedCutTest.doTest(testCase.model, null, testCase.result);
    }

    @Test
    public void testKnapsackCase4() {

        OptimisationCase testCase = KnapsackTest.makeCase4();

        GeneratedCutTest.doTest(testCase.model, null, testCase.result);
    }

    /**
     * Presolver must not falsely declare infeasibility when fractional-coefficient constraints produce
     * near-integer bounds during bound propagation on integer variables.
     */
    @Test
    public void testPresolverWithFractionalConstraints() {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable x1 = model.newVariable("x1").integer(true).lower(1).weight(-6);
        Variable x2 = model.newVariable("x2").integer(true).lower(1).weight(-5);

        model.addExpression().upper(11).set(x1, 3).set(x2, 1);
        model.addExpression().upper(5).set(x1, -1).set(x2, 2);

        ExpressionsBasedModel simplified = model.simplify();

        simplified.newExpression("CUT_GMI_1_1").set(1, -1.4).lower(-4.2);
        simplified.newExpression("CUT_GMI_0_2").set(0, -1.75).set(1, -1.16666666666).lower(-7.58333333334);

        ExpressionsBasedModel snapshot = simplified.snapshot();
        snapshot.getVariable(0).lower(3).upper(3);
        snapshot.options.linear().dual();

        NodeSolver nodeSolver = snapshot.prepare(Optimisation.Sense.MIN, NodeSolver::new);
        Result result = nodeSolver.solve(null);

        TestUtils.assertStateNotLessThanFeasible(result);
    }

}
