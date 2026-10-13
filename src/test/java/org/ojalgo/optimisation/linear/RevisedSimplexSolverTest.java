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
import java.util.Arrays;
import java.util.Random;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.ModelFileTest;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Optimisation.Result;
import org.ojalgo.optimisation.Optimisation.State;
import org.ojalgo.optimisation.OptimisationCase;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.optimisation.integer.IntegerStrategy;
import org.ojalgo.optimisation.integer.IntegerStrategy.CutConfiguration;

public class RevisedSimplexSolverTest extends OptimisationLinearTests {

    static void assertEquals(final Result expected, final Result actual) {

        TestUtils.assertEquals(expected.getState(), actual.getState());

        if (expected.getState().isFeasible()) {
            for (int i = 0; i < expected.size(); i++) {
                TestUtils.assertEquals(expected.doubleValue(i), actual.doubleValue(i));
            }
        }

        if (Double.isFinite(expected.getValue())) {
            // The solver now reports the objective value in model space (already un-scaled by the
            // objective adjustment factor), so no compensation is needed here.
            TestUtils.assertEquals(expected.getValue(), actual.getValue());
        }
    }

    static void doTestDualVariants(final ExpressionsBasedModel model, final Result expected) {

        ExpressionsBasedModel simplified = model.simplify();

        Optimisation.Options options = new Optimisation.Options();

        if (DEBUG) {
            options.debug(LinearSolver.class);
        }

        for (Function<LinearStructure, SimplexStore> factory : OptimisationLinearTests.STORE_FACTORIES) {
            SimplexStore simplex = SimplexSolver.build(simplified, factory);
            DualSimplexSolver solver = simplex.newDualSimplexSolver(options);
            RevisedSimplexSolverTest.doTestOneVariant(model, expected, solver, simplex.getClass());
        }
    }

    static void doTestDualVariants(final LinearSolver.Builder builder, final Result expected, final int... basis) {

        Optimisation.Options options = new Optimisation.Options();

        if (DEBUG) {
            options.debug(LinearSolver.class);
        }

        for (Function<LinearStructure, SimplexStore> factory : OptimisationLinearTests.STORE_FACTORIES) {
            SimplexStore simplex = builder.newSimplexStore(factory, basis);
            DualSimplexSolver solver = simplex.newDualSimplexSolver(options, basis);
            RevisedSimplexSolverTest.doTestOneVariant(expected, solver, simplex.getClass());
        }
    }

    static void doTestOneVariant(final ExpressionsBasedModel model, final Result expected, final SimplexSolver solver,
            final Class<? extends SimplexStore> simplexType) {

        String solverName = solver.getClass().getSimpleName() + "-" + simplexType.getSimpleName();

        if (DEBUG) {
            BasicLogger.debug();
            BasicLogger.debug("==================================================");
            BasicLogger.debug(solverName);
            BasicLogger.debug("==================================================");
            BasicLogger.debug();
        }

        Result actual = solver.solve();

        if (DEBUG) {
            BasicLogger.debug();
            BasicLogger.debug(solverName + ": " + actual);
            BasicLogger.debug();
        }

        if (model != null) {
            TestUtils.assertSolutionValid(model, expected);
        }

        RevisedSimplexSolverTest.assertEquals(expected, actual);
    }

    static void doTestOneVariant(final Result expected, final SimplexSolver solver, final Class<? extends SimplexStore> simplexType) {
        RevisedSimplexSolverTest.doTestOneVariant(null, expected, solver, simplexType);
    }

    static void doTestPhasedVariants(final ExpressionsBasedModel model, final Result expected) {

        ExpressionsBasedModel simplified = model.simplify();

        Optimisation.Options options = new Optimisation.Options();

        if (DEBUG) {
            options.debug(LinearSolver.class);
        }

        for (Function<LinearStructure, SimplexStore> factory : OptimisationLinearTests.STORE_FACTORIES) {
            SimplexStore simplex = SimplexSolver.build(simplified, factory);
            PhasedSimplexSolver solver = simplex.newPhasedSimplexSolver(options);
            RevisedSimplexSolverTest.doTestOneVariant(model, expected, solver, simplex.getClass());
        }

        //        for (Function<LinearStructure, SimplexStore> factory : OptimisationLinearTests.STORE_FACTORIES) {
        //            SimplexStore simplex = SimplexSolver.build(simplified, factory);
        //             ClassicSimplexSolver solver = simplex.newClassicSimplexSolver(options);
        //            RevisedSimplexSolverTest.doTestOneVariant(model, expected, solver, simplex.getClass());
        //        }
    }

    static void doTestPhasedVariants(final LinearSolver.Builder builder, final Result expected) {

        Optimisation.Options options = new Optimisation.Options();

        if (DEBUG) {
            options.debug(LinearSolver.class);
        }

        for (Function<LinearStructure, SimplexStore> factory : OptimisationLinearTests.STORE_FACTORIES) {
            SimplexStore simplex = builder.newSimplexStore(factory);
            PhasedSimplexSolver solver = simplex.newPhasedSimplexSolver(options);
            RevisedSimplexSolverTest.doTestOneVariant(expected, solver, simplex.getClass());
        }

        //        for (Function<LinearStructure, SimplexStore> factory : OptimisationLinearTests.STORE_FACTORIES) {
        //            SimplexStore simplex = builder.newSimplexStore(factory);
        //            ClassicSimplexSolver solver = simplex.newClassicSimplexSolver(options);
        //            RevisedSimplexSolverTest.doTestOneVariant(expected, solver, simplex.getClass());
        //        }
    }

    static void doTestPrimalVariants(final ExpressionsBasedModel model, final Result expected) {

        ExpressionsBasedModel simplified = model.simplify();

        Optimisation.Options options = new Optimisation.Options();

        if (DEBUG) {
            options.debug(LinearSolver.class);
        }
        for (Function<LinearStructure, SimplexStore> factory : OptimisationLinearTests.STORE_FACTORIES) {
            SimplexStore simplex = SimplexSolver.build(simplified, factory);
            PrimalSimplexSolver solver = simplex.newPrimalSimplexSolver(options);
            RevisedSimplexSolverTest.doTestOneVariant(model, expected, solver, simplex.getClass());
        }
    }

    static void doTestPrimalVariants(final LinearSolver.Builder builder, final Result expected, final int... basis) {

        Optimisation.Options options = new Optimisation.Options();

        if (DEBUG) {
            options.debug(LinearSolver.class);
        }

        for (Function<LinearStructure, SimplexStore> factory : OptimisationLinearTests.STORE_FACTORIES) {
            SimplexStore simplex = builder.newSimplexStore(factory, basis);
            PrimalSimplexSolver solver = simplex.newPrimalSimplexSolver(options, basis);
            RevisedSimplexSolverTest.doTestOneVariant(expected, solver, simplex.getClass());
        }
    }

    @Test
    public void testCaseFromChat() {

        Optimisation.Result expected = Optimisation.Result.of(9, Optimisation.State.OPTIMAL, 3, 0);

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable x1 = model.addVariable("x1").lower(0).weight(3);
        Variable x2 = model.addVariable("x2").lower(0).weight(2);

        model.addExpression().set(x1, -1).set(x2, 2).upper(4);
        model.addExpression().set(x1, 2).set(x2, 1).lower(6);
        model.addExpression().set(x1, 1).set(x2, 1).level(3);

        RevisedSimplexSolverTest.doTestDualVariants(model, expected);

        RevisedSimplexSolverTest.doTestPhasedVariants(model, expected);
    }

    /**
     * https://people.math.carleton.ca/~kcheung/math/notes/MATH5801/06/6_3_revised_dual_simplex.html
     */
    @Test
    public void testDualCarletonKcheungInfeasible() {

        LinearSolver.Builder builder = LinearSolver.newBuilder(-4, -2, 0, 1, 3).equality(0, 2, -1, 1, 2, 0).equality(-1, 1, 1, -1, -2, 0).equality(5, 1, 2, 0,
                0, 1);

        Optimisation.Result expected = Result.of(State.INFEASIBLE);

        RevisedSimplexSolverTest.doTestDualVariants(builder, expected, 0, 1, 2);

        RevisedSimplexSolverTest.doTestPhasedVariants(builder, expected);
    }

    /**
     * https://people.math.carleton.ca/~kcheung/math/notes/MATH5801/06/6_3_revised_dual_simplex.html
     * <p>
     * The example states that {0,1} should be a dual feasible basis, but since those columns do not make out
     * an identity matrix it cannot be used as a starting basis here.
     */
    @Test
    public void testDualCarletonKcheungWE1() {

        LinearSolver.Builder builder = LinearSolver.newBuilder(0, 0, 0).equality(2, 1, 1, -1).equality(3, 1, -1, 2);

        Optimisation.Result expected = Result.of(0.0, State.OPTIMAL, 7.0 / 3.0, 0.0, 1.0 / 3.0);

        RevisedSimplexSolverTest.doTestDualVariants(builder, expected);

        RevisedSimplexSolverTest.doTestPhasedVariants(builder, expected);
    }

    /**
     * https://people.math.carleton.ca/~kcheung/math/notes/MATH5801/06/6_3_revised_dual_simplex.html
     */
    @Test
    public void testDualCarletonKcheungWE2() {

        LinearSolver.Builder builder = LinearSolver.newBuilder(4, 3, 0, -1).equality(1, 3, -1, -1, 0).equality(3, -1, 2, 1, -1);

        Optimisation.Result expected = Result.of(State.OPTIMAL, 2.0, 0.0, 5.0, 0.0);

        RevisedSimplexSolverTest.doTestDualVariants(builder, expected, 2, 3);

        RevisedSimplexSolverTest.doTestPhasedVariants(builder, expected);
    }

    /**
     * https://people.math.carleton.ca/~kcheung/math/notes/MATH5801/06/6_3_revised_dual_simplex.html
     */
    @Test
    public void testDualCarletonKcheungWE3() {

        LinearSolver.Builder builder = LinearSolver.newBuilder(-3, -4, 0, 0, 0, 0).equality(6, 1, 1, 0, 1, 0, 0).equality(10, 2, 1, 1, 0, 0, 0)
                .equality(4, -1, 1, 0, 0, 1, 0).equality(5, 1, 1, 0, 0, 0, 1);

        Optimisation.Result expected = Result.of(State.OPTIMAL, 0.5, 4.5, 4.5, 1.0, 0.0, 0.0);

        RevisedSimplexSolverTest.doTestDualVariants(builder, expected, 0, 1, 2, 5);

        RevisedSimplexSolverTest.doTestPhasedVariants(builder, expected);
    }

    /**
     * https://faculty.math.illinois.edu/~mlavrov/docs/482-fall-2019/lecture14.pdf
     */
    @Test
    public void testDualIllinoisMlavrov() {

        LinearSolver.Builder builder = LinearSolver.newBuilder(1, 1).inequality(-6, -2, -1).inequality(-7, -3, -1).inequality(-8, -1, -3);

        Optimisation.Result expected = Result.of(State.OPTIMAL, 2.0, 2.0);

        RevisedSimplexSolverTest.doTestDualVariants(builder, expected);

        RevisedSimplexSolverTest.doTestPhasedVariants(builder, expected);
    }

    /**
     * https://personal.math.ubc.ca/~israel/m340/dualrev.pdf
     * <p>
     * Bad example. The solution given is: 0.0, 0.0, 3.0, 0.5, 0.0, 0.0, 2.0
     * <p>
     * 0.0, 0.0, 3.0, 1.5, 0.0, 4.0, 0.0 is also feasible, and has the same objective function value.
     */
    @Test
    public void testDualIsraelM340() {

        LinearSolver.Builder builder = LinearSolver.newBuilder(1, 2, 1, 0).inequality(-3, 3, -1, -1, 0).inequality(-2, 1, 0, 0, -4).inequality(6, -3, 2, 1, 2);

        Optimisation.Result expected = Result.of(State.OPTIMAL, 0.0, 0.0, 3.0, 0.5);

        RevisedSimplexSolverTest.doTestDualVariants(builder, expected);

        RevisedSimplexSolverTest.doTestPhasedVariants(builder, expected);
    }

    /**
     * Somewhat larger model. This MIP is a previously existing test case that failed with the new LP solver
     * implementation, when just about everything else worked. There is a problem with GMI cut generation.
     * This test is just to verify that all variants of the new LP solver works.
     */
    @Test
    public void testGr4x6() {

        OptimisationCase testCase = LinearDesignTestCases.makeRelaxedGr4x6();

        RevisedSimplexSolverTest.doTestDualVariants(testCase.model, testCase.result);

        RevisedSimplexSolverTest.doTestPhasedVariants(testCase.model, testCase.result);
    }

    /**
     * Unbounded variables, multiple optimal solutions, and optimal solution with negative values
     *
     * @see CommonsMathSimplexSolverTest#testMath434NegativeVariable()
     */
    @Test
    public void testMath434NegativeVariable() {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable v0 = model.addVariable();
        Variable v1 = model.addVariable();
        Variable v2 = model.addVariable().weight(1);

        model.addExpression().add(v0, 1).add(v1, 1).level(5);
        model.addExpression().add(v2, 1).lower(-10);

        // 5, 0, -10 and 0, 5, -10 (or any linear combination) are both optimal
        Optimisation.Result expected = Optimisation.Result.of(-10, State.OPTIMAL, 5, 0, -10);

        RevisedSimplexSolverTest.doTestPhasedVariants(model, expected);

        LinearSolver.Builder builder = LinearSolver.newBuilder(0.0, 0.0, 1.0);
        builder.equality(5, 1, 1, 0).inequality(10, 0, 0, -1).lower(Double.NEGATIVE_INFINITY);
        // Set up with all variables unbounded and then an inequality to limit "lower(-10)"
        // That's different from what the EBM would result in.

        RevisedSimplexSolverTest.doTestPhasedVariants(builder, expected);
    }

    /**
     * A node LP from the branch-and-bound search of the MIPLIB model misc07: the binaries fixed (or not) as
     * at that node, and the objective limited by the optimal value. It is infeasible. The revised (sparse)
     * dual simplex came to a basic variable 100 outside its bound, with a pivot row of zeros. Refactorising
     * the basis turned the zeros into rounding errors, about 1e-14, some of them in columns with an infinite
     * range. Together those were thought to reach the bound, so the row was not taken as proof of
     * infeasibility, and one of them entered the basis instead: a singular basis and state FAILED.
     */
    @Test
    public void testMisc07Node() {

        int[] fixedAtOne = { 11, 29, 244 };
        int[] notFixed = { 59, 60, 61, 63, 66, 67, 69, 79, 87, 89, 90, 91, 97, 101, 102, 114, 115, 120, 121, 130, 142, 144, 145, 150, 151, 153, 160, 167, 171,
                172, 174, 175, 177, 180, 181, 196, 198, 201, 205, 207, 211, 235, 240, 241, 246, 248, 250 };

        for (Boolean sparse : new Boolean[] { Boolean.TRUE, Boolean.FALSE }) {

            ExpressionsBasedModel model = ModelFileTest.makeModel("MIPLIB", "misc07.mps", false).simplify();

            for (Variable variable : model.getVariables()) {
                if (variable.isInteger()) {
                    int index = model.indexOf(variable);
                    int lower = Arrays.binarySearch(fixedAtOne, index) >= 0 ? 1 : 0;
                    int upper = lower == 1 || Arrays.binarySearch(notFixed, index) >= 0 ? 1 : 0;
                    variable.lower(lower).upper(upper);
                    variable.relax();
                }
            }

            model.limitObjective(null, BigDecimal.valueOf(2810));

            if (DEBUG) {
                model.options.debug(LinearSolver.class);
            }
            model.options.linear().dual();
            model.options.sparse = sparse;

            TestUtils.assertEquals(State.INFEASIBLE, model.minimise().getState());
        }
    }

    /**
     * Copy / reimplementation of {@link LinearDesignTestCases#testP20130409b()}. The implementation of the
     * primal solver had problems with this.
     */
    @Test
    public void testP20130409b() {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable x1 = model.newVariable("x1");
        Variable x2013 = model.newVariable("x2013");
        Variable x2014 = model.newVariable("x2014");
        Variable x2015 = model.newVariable("x2015");

        x2013.lower(1245L);
        x2014.lower(1269L);

        Expression obj = model.addExpression("obj");
        obj.set(x1, 1);
        obj.weight(1);

        Expression c1 = model.addExpression("c1");
        c1.set(x1, 1);
        c1.lower(0);

        Expression c2 = model.addExpression("c2");
        c2.set(x2014, -5000);
        c2.set(x2013, 5100);
        c2.set(x1, -1);
        c2.upper(0);

        Expression c3 = model.addExpression("c3");
        c3.set(x2014, -5000);
        c3.set(x2013, 5100);
        c3.set(x1, 1);
        c3.lower(0);

        Expression c4 = model.addExpression("c4");
        c4.set(x2014, 150);
        c4.set(x2013, 5100);
        c4.set(x2015, -5000);
        c4.set(x1, -1);
        c4.upper(0);

        Expression c5 = model.addExpression("c5");
        c5.set(x2014, 150);
        c5.set(x2013, 5100);
        c5.set(x2015, -5000);
        c5.set(x1, 1);
        c5.lower(0);

        Expression c6 = model.addExpression("c6");
        c6.set(x2015, 5000);
        c6.set(x2014, 5000);
        c6.set(x2013, 5000);
        c6.level(19105000);

        Result expected = Result.of(4850, State.OPTIMAL, 4850, 1245, 1269, 1307);

        RevisedSimplexSolverTest.doTestPhasedVariants(model, expected);
    }

    /**
     * Variation of {@link #testP20130409b()} without the unbounded variable – split in positive and negative
     * part each with a lower bound of 0.0.
     */
    @Test
    public void testP20130409bMod1() {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable x1 = model.addVariable("x1").lower(0).weight(1);
        Variable x2013 = model.addVariable("x2013").lower(1245);
        Variable x2014 = model.addVariable("x2014").lower(1269);
        Variable x2015p = model.addVariable("x2015p").lower(0);
        Variable x2015n = model.addVariable("x2015n").lower(0);

        Expression c2 = model.addExpression("c2");
        c2.set(x1, -1);
        c2.set(x2013, 5100);
        c2.set(x2014, -5000);
        c2.upper(0);

        Expression c3 = model.addExpression("c3");
        c3.set(x1, 1);
        c3.set(x2013, 5100);
        c3.set(x2014, -5000);
        c3.lower(0);

        Expression c4 = model.addExpression("c4");
        c4.set(x1, -1);
        c4.set(x2013, 5100);
        c4.set(x2014, 150);
        c4.set(x2015p, -5000);
        c4.set(x2015n, 5000);
        c4.upper(0);

        Expression c5 = model.addExpression("c5");
        c5.set(x1, 1);
        c5.set(x2013, 5100);
        c5.set(x2014, 150);
        c5.set(x2015p, -5000);
        c5.set(x2015n, 5000);
        c5.lower(0);

        Expression c6 = model.addExpression("c6");
        c6.set(x2013, 5000);
        c6.set(x2014, 5000);
        c6.set(x2015p, 5000);
        c6.set(x2015n, -5000);
        c6.level(19105000);

        Result expected = Result.of(4850, State.OPTIMAL, 4850, 1245, 1269, 1307, 0);

        RevisedSimplexSolverTest.doTestPhasedVariants(model, expected);
    }

    /**
     * Further variation of {@link #testP20130409b()} and {@link #testP20130409bMod1()} with all variable
     * lower bounds shifted to be 0.0.
     */
    @Test
    public void testP20130409bMod2() {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable x1 = model.addVariable("x1").lower(0).weight(1);
        Variable x2013 = model.addVariable("x2013").lower(0); // 1245
        Variable x2014 = model.addVariable("x2014").lower(0); // 1269
        Variable x2015p = model.addVariable("x2015p").lower(0);
        Variable x2015n = model.addVariable("x2015n").lower(0);

        Expression c2 = model.addExpression("c2");
        c2.set(x1, -1);
        c2.set(x2013, 5100);
        c2.set(x2014, -5000);
        c2.upper(0 - 5100 * 1245 - -5000 * 1269);

        Expression c3 = model.addExpression("c3");
        c3.set(x1, 1);
        c3.set(x2013, 5100);
        c3.set(x2014, -5000);
        c3.lower(0 - 5100 * 1245 - -5000 * 1269);

        Expression c4 = model.addExpression("c4");
        c4.set(x1, -1);
        c4.set(x2013, 5100);
        c4.set(x2014, 150);
        c4.set(x2015p, -5000);
        c4.set(x2015n, 5000);
        c4.upper(0 - 5100 * 1245 - 150 * 1269);

        Expression c5 = model.addExpression("c5");
        c5.set(x1, 1);
        c5.set(x2013, 5100);
        c5.set(x2014, 150);
        c5.set(x2015p, -5000);
        c5.set(x2015n, 5000);
        c5.lower(0 - 5100 * 1245 - 150 * 1269);

        Expression c6 = model.addExpression("c6");
        c6.set(x2013, 5000);
        c6.set(x2014, 5000);
        c6.set(x2015p, 5000);
        c6.set(x2015n, -5000);
        c6.level(19_105_000 - 5000 * 1245 - 5000 * 1269);

        Result expected = Result.of(4850, State.OPTIMAL, 4850, 0, 0, 1307, 0);

        RevisedSimplexSolverTest.doTestPhasedVariants(model, expected);
    }

    /**
     * https://cs.brown.edu/courses/csci2580/HTML/lecture6-revisedsimplex.pdf
     */
    @Test
    public void testPrimalBrownCsci2580() {

        LinearSolver.Builder builder = LinearSolver.newBuilder(-60, -30, -20).inequality(48, 8, 6, 1).inequality(20, 4, 2, 1.5).inequality(8, 2, 0.5, 0.5);

        Optimisation.Result expected = Optimisation.Result.of(-300, State.OPTIMAL, 3, 4, 0);

        RevisedSimplexSolverTest.doTestPrimalVariants(builder, expected);

        RevisedSimplexSolverTest.doTestPhasedVariants(builder, expected);
    }

    /**
     * https://people.math.carleton.ca/~kcheung/math/notes/MATH5801/05/5_1_simplex.html
     * <p>
     * Every x = (0, t, 2, 2 - t), with t between 0 and 2, is optimal with value 4. The primal variants start
     * from the basis {0, 1} and reach t = 2, as in the notes. The phased variants may reach any of them.
     */
    @Test
    public void testPrimalCarletonKcheung() {

        LinearSolver.Builder builder = LinearSolver.newBuilder(1, 3, -1, 3).equality(4, 1, 1, 1, 1).equality(2, 1, -1, 2, -1);

        Optimisation.Result expected = Result.of(State.OPTIMAL, 0.0, 2.0, 2.0, 0.0);

        for (Function<LinearStructure, SimplexStore> factory : OptimisationLinearTests.STORE_FACTORIES) {

            Result actual = builder.newSimplexStore(factory).newPhasedSimplexSolver(new Optimisation.Options()).solve();

            TestUtils.assertEquals(State.OPTIMAL, actual.getState());
            TestUtils.assertEquals(4.0, actual.getValue());
            TestUtils.assertEquals(0.0, actual.doubleValue(0));
            TestUtils.assertEquals(2.0, actual.doubleValue(1) + actual.doubleValue(3));
            TestUtils.assertEquals(2.0, actual.doubleValue(2));
            TestUtils.assertTrue(actual.doubleValue(1) >= 0.0 && actual.doubleValue(3) >= 0.0);
        }

        RevisedSimplexSolverTest.doTestPrimalVariants(builder, expected, 0, 1);
    }

    /**
     * https://homepages.rpi.edu/~mitchj/handouts/upperbounds/
     */
    @Test
    public void testPrimalMitchellBounds() {

        LinearSolver.Builder builder = LinearSolver.newBuilder(0, 0, -2, -3).equality(4, 1, 0, 1, 1).equality(1, 0, 1, -1, -2).upper(10, 4, 5, 1);

        Optimisation.Result expected = Result.of(State.OPTIMAL, 1.0, 4.0, 3.0, 0.0);

        RevisedSimplexSolverTest.doTestPrimalVariants(builder, expected, 0, 1);

        RevisedSimplexSolverTest.doTestDualVariants(builder, expected, 0, 1);

        RevisedSimplexSolverTest.doTestPhasedVariants(builder, expected);
    }

    /**
     * https://en.wikipedia.org/wiki/Revised_simplex_method
     */
    @Test
    public void testPrimalWikipedia() {

        LinearSolver.Builder builder = LinearSolver.newBuilder().objective(-2, -3, -4).inequality(10, 3, 2, 1).inequality(15, 2, 5, 3);

        Optimisation.Result expected = Result.of(State.OPTIMAL, 0.0, 0.0, 5.0, 5.0, 0.0);

        RevisedSimplexSolverTest.doTestPhasedVariants(builder, expected);
    }

    /**
     * Solves the same model repeatedly while the range of X shifts. The data is random, but seeded, and every
     * shift is feasible: with |a1 - a2| < 2 and |x| ≤ 3, (a1 - a2) x < 6 ≤ b1 - b2, so some y satisfies both
     * constraints for every x. (With unrestricted b1 and b2 some shifts were infeasible, and presolve's
     * conclusions from an infeasible solve then made later, feasible, re-solves of the same model report
     * infeasible too.)
     */
    @Test
    public void testShiftingRange() {

        for (long seed = 0L; seed < 10L; seed++) {

            Random random = new Random(seed);

            ExpressionsBasedModel model = new ExpressionsBasedModel();

            Variable x = model.addVariable("X");
            Variable y = model.addVariable("Y");

            double b1 = 3.0 + 7.0 * random.nextDouble();
            double b2 = -3.0 - 7.0 * random.nextDouble();

            double a1 = 2.0 * random.nextDouble() - 1.0;
            double a2 = 2.0 * random.nextDouble() - 1.0;

            model.addExpression().add(x, a1).add(y, 1.0).upper(b1);
            model.addExpression().add(x, a2).add(y, 1.0).lower(b2);

            for (int i = -2; i <= 2; i++) {

                x.weight(2.0 * (random.nextDouble() - 0.5));
                x.lower(i - 1).upper(i + 1);

                y.weight(2.0 * (random.nextDouble() - 0.5));
                y.lower(null).upper(null);

                Result min = model.minimise();
                Result max = model.maximise();

                TestUtils.assertStateNotLessThanFeasible(min);
                TestUtils.assertStateNotLessThanFeasible(max);

                TestUtils.assertSolutionFeasible(model, min);
                TestUtils.assertSolutionFeasible(model, max);

                TestUtils.assertTrue(max.getValue() > min.getValue());
            }
        }
    }

    /**
     * Problem with "solve unconstrained"
     *
     * @see CommonsMathSimplexSolverTest#testSingleVariableAndConstraint()
     */
    @Test
    public void testSingleVariableAndConstraint() {

        Optimisation.Result expected = Optimisation.Result.of(-30, Optimisation.State.OPTIMAL, 10);

        ExpressionsBasedModel model = new ExpressionsBasedModel();
        Variable variable = model.addVariable().lower(0).weight(-3);
        model.addExpression().set(variable, 1).upper(10);

        RevisedSimplexSolverTest.doTestPhasedVariants(model, expected);

        LinearSolver.Builder builder = LinearSolver.newBuilder(-3);
        builder.inequality(10, 1);

        RevisedSimplexSolverTest.doTestPhasedVariants(builder, expected);

        builder.reset();

        builder.objective(-3).upper(10);

        RevisedSimplexSolverTest.doTestPhasedVariants(builder, expected);
    }

    /**
     * Unbounded variables, and optimal solution with negative values
     *
     * @see CommonsMathSimplexSolverTest#testSolutionWithNegativeDecisionVariable()
     */
    /**
     * Recomputing the solution, when the iterations are done, may refactorise the basis, and reveal that it
     * is singular. Rounding errors in the updates of the factorisation can hide that, here it is forced: x1
     * and x2 have identical columns, and are made the basis of a solver that is otherwise done. The
     * recomputed solution is then feasible, but not optimal, and it used to be accepted. There must be no cut
     * candidates (there were, with NaN elements) and the iterations must continue, with a repaired basis.
     */
    @Test
    public void testSingularOptimalBasis() {

        LinearSolver.Builder builder = LinearSolver.newBuilder(-1.0, -2.0, -3.0);
        builder.inequality(3.5, 1.0, 1.0, 1.0);
        builder.inequality(3.5, 1.0, 1.0, 2.0);
        builder.lower(0.0, 0.0, 0.0);
        builder.upper(10.0, 10.0, 10.0);

        RevisedStore store = builder.newSimplexStore(RevisedStore::new);
        // Does not recompute the solution, that remains to be done
        PrimalSimplexSolver solver = store.newPrimalSimplexSolver(new Optimisation.Options());

        Result result = solver.solve();
        TestUtils.assertStateNotLessThanOptimal(result);
        TestUtils.assertEquals(-7.0, result.getValue());

        boolean[] integer = { true, true, true, false, false };
        CutConfiguration configuration = IntegerStrategy.DEFAULT.getCutConfiguration();
        TestUtils.assertFalse(solver.generateCutCandidates(integer, configuration).isEmpty());

        store.resetBasis(new int[] { 0, 1 });
        TestUtils.assertTrue(store.isBasisSingular());

        TestUtils.assertTrue(solver.isRecomputedInfeasible());
        TestUtils.assertTrue(solver.generateCutCandidates(integer, configuration).isEmpty());

        solver.iterateToOptimal(solver.prepareToIterate(false), true);

        TestUtils.assertFalse(store.isBasisSingular());
        TestUtils.assertEquals(-7.0, store.extractValue());
        TestUtils.assertFalse(solver.generateCutCandidates(integer, configuration).isEmpty());
    }

    /**
     * The basis can become singular in the primal iterations, when rounding errors make a pivot of an element
     * that should be 0. Here it is forced: x1 and x2 have identical columns, and are made the basis. The
     * primal iterations used to fail. Now they stop, and the dual iterations repair the basis and continue –
     * the first 3 times, then they do fail.
     */
    @Test
    public void testSingularBasisInPrimalIterations() {

        LinearSolver.Builder builder = LinearSolver.newBuilder(-1.0, -2.0, -3.0);
        builder.inequality(4.0, 1.0, 1.0, 1.0);
        builder.inequality(6.0, 1.0, 1.0, 2.0);
        builder.lower(0.0, 0.0, 0.0);
        builder.upper(10.0, 10.0, 10.0);

        RevisedStore store = builder.newSimplexStore(RevisedStore::new);
        PhasedSimplexSolver solver = store.newPhasedSimplexSolver(new Optimisation.Options());

        TestUtils.assertStateNotLessThanOptimal(solver.solve());
        TestUtils.assertFalse(solver.isPrimalStoppedBySingularBasis());

        SimplexSolver.IterDescr iteration = solver.prepareToIterate(false);

        for (int i = 0; i < 3; i++) {

            solver.basis(new int[] { 0, 1 });
            TestUtils.assertTrue(store.isBasisSingular());

            solver.doPrimalIterations(iteration, true);

            TestUtils.assertTrue(solver.isPrimalStoppedBySingularBasis());
            TestUtils.assertFalse(solver.isPrimalStoppedBySingularBasis());

            solver.iterateToOptimal(iteration, true);

            TestUtils.assertFalse(store.isBasisSingular());
            TestUtils.assertEquals(-10.0, store.extractValue());
        }

        solver.basis(new int[] { 0, 1 });
        solver.doPrimalIterations(iteration, true);

        TestUtils.assertFalse(solver.isPrimalStoppedBySingularBasis());
    }

    /**
     * Without dual iterations there is nothing that can repair a singular basis, and the result is FAILED.
     */
    @Test
    public void testSingularBasisWithPrimalIterationsOnly() {

        LinearSolver.Builder builder = LinearSolver.newBuilder(-1.0, -2.0, -3.0);
        builder.inequality(4.0, 1.0, 1.0, 1.0);
        builder.inequality(6.0, 1.0, 1.0, 2.0);
        builder.lower(0.0, 0.0, 0.0);
        builder.upper(10.0, 10.0, 10.0);

        RevisedStore store = builder.newSimplexStore(RevisedStore::new);
        PrimalSimplexSolver solver = store.newPrimalSimplexSolver(new Optimisation.Options(), 0, 1);

        TestUtils.assertTrue(store.isBasisSingular());

        Result result = solver.solve();

        TestUtils.assertEquals(Optimisation.State.FAILED, result.getState());
    }

    /**
     * x1 and x2 have identical columns, and both in the starting basis make it singular. The dual iterations
     * repair the basis, see {@link SimplexStore#repairBasis()}, instead of failing. x2 dominates x1 (same
     * column, larger profit), so the optimum, x1 = 0, x2 = 2, x3 = 2, is unique.
     */
    @Test
    public void testSingularStartingBasis() {

        LinearSolver.Builder builder = LinearSolver.newBuilder(-1.0, -2.0, -3.0);
        builder.inequality(4.0, 1.0, 1.0, 1.0);
        builder.inequality(6.0, 1.0, 1.0, 2.0);
        builder.lower(0.0, 0.0, 0.0);
        builder.upper(10.0, 10.0, 10.0);

        RevisedStore store = builder.newSimplexStore(RevisedStore::new);
        PhasedSimplexSolver solver = store.newPhasedSimplexSolver(new Optimisation.Options(), 0, 1);

        TestUtils.assertTrue(store.isBasisSingular());

        Result result = solver.solve();

        TestUtils.assertStateNotLessThanOptimal(result);
        TestUtils.assertEquals(-10.0, result.getValue());
        TestUtils.assertEquals(0.0, result.doubleValue(0));
        TestUtils.assertEquals(2.0, result.doubleValue(1));
        TestUtils.assertEquals(2.0, result.doubleValue(2));
    }

    @Test
    public void testSolutionWithNegativeDecisionVariable() {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable v0 = model.addVariable().weight(2);
        Variable v1 = model.addVariable().weight(-1);

        model.addExpression().add(v0, 1).add(v1, 2).upper(14);
        model.addExpression().add(v0, 1).add(v1, 1).lower(6);

        Result expected = Result.of(-12, State.OPTIMAL, -2, 8);

        RevisedSimplexSolverTest.doTestPhasedVariants(model, expected);
    }

    // TODO Example https://www.uobabylon.edu.iq/eprints/publication_11_20693_31.pdf
    // TODO Example http://faculty.ndhu.edu.tw/~ywan/courses/network/notes/Lect_6_Revised_Simplex_new.pdf
    // TODO Example https://cyberlab.engr.uconn.edu/wp-content/uploads/sites/2576/2018/09/lecture9.pdf
    // TODO Example http://cgm.cs.mcgill.ca/~avis/courses/567/notes/ch10.pdf
    // TODO Example https://faculty.math.illinois.edu/~mlavrov/docs/482-fall-2019/lecture14.pdf
    // TODO Example https://personal.math.ubc.ca/~israel/m340/dualrev.pdf
    // TODO Example http://cgm.cs.mcgill.ca/~avis/courses/567/notes/ch10.pdf
    // TODO https://co-at-work.zib.de/slides/Mittwoch_16.9/Gurobi_LP.pdf

}
