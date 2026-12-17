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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.equation.Equation;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Optimisation.Result;
import org.ojalgo.optimisation.UpdatableSolver;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.optimisation.integer.IntegerStrategy.CutConfiguration;
import org.ojalgo.optimisation.integer.NodeSolver.CutRound;
import org.ojalgo.optimisation.linear.LinearSolver;
import org.ojalgo.type.context.NumberContext;

/**
 * Tests GMI cut generation with non-basic integer variables at their upper bounds.
 * <p>
 * Model: max 5*x1 + 4*x2 + 3*x3 subject to 2*x1 + 3*x2 + x3 <= 4, all binary.
 * <p>
 * LP relaxation optimal: x1=1 (at UB), x2=2/3 (fractional, basic), x3=1 (at UB). MIP optimal: x1=1, x2=0,
 * x3=1, obj=8.
 * <p>
 * The GMI cut from x2's fractional value involves non-basic variables x1 and x3 at their upper bounds. Before
 * the fix, RevisedStore used {@code uppers[j] <= 0} for negVar determination, which is wrong for unshifted
 * variables (binary UB=1 gives negVar=false when the variable IS at its upper bound).
 */
public class GMICutDiagnosticTest extends OptimisationIntegerTests {

    private static final NumberContext ACCURACY = NumberContext.of(8);

    /**
     * Gives the cut candidates of another solver, with one element replaced
     */
    private static final class CorruptingSolver implements UpdatableSolver {

        private final LinearSolver myDelegate;
        private final int myIndex;
        private final double myValue;

        /**
         * @param index of the element to replace, -1 for the right-hand side
         */
        CorruptingSolver(final LinearSolver delegate, final int index, final double value) {
            super();
            myDelegate = delegate;
            myIndex = index;
            myValue = value;
        }

        @Override
        public Collection<Equation> generateCutCandidates(final boolean[] integer, final CutConfiguration configuration) {
            List<Equation> retVal = new ArrayList<>();
            for (Equation candidate : myDelegate.generateCutCandidates(integer, configuration)) {
                double[] body = candidate.toRawCopy1D();
                double rhs = candidate.getRHS();
                if (myIndex < 0) {
                    rhs = myValue;
                } else {
                    body[myIndex] = myValue;
                }
                retVal.add(Equation.of(rhs, candidate.index, body));
            }
            return retVal;
        }

        @Override
        public double getDualMultiplier(final int index) {
            return myDelegate.getDualMultiplier(index);
        }

        @Override
        public Optional<ExpressionsBasedModel.EntityMap> getEntityMap() {
            return myDelegate.getEntityMap();
        }

        @Override
        public double getReducedGradient(final int index) {
            return myDelegate.getReducedGradient(index);
        }

        @Override
        public Result solve(final Result kickStarter) {
            return myDelegate.solve(kickStarter);
        }

    }

    private static void doTest(final ExpressionsBasedModel model) {

        Result expected = Result.of(8.0, Optimisation.State.OPTIMAL, 1, 0, 1);

        model.options.validate = true;

        Result result = model.maximise();

        TestUtils.assertStateNotLessThanOptimal(result);
        TestUtils.assertResult(expected, result, ACCURACY);
    }

    /**
     * @param value to replace one element of the candidates with, or null to leave them as they are
     * @return the number of GMI cuts generated at the LP solution
     */
    private static int separate(final int index, final Double value) {

        ExpressionsBasedModel model = GMICutDiagnosticTest.makeModel();

        ExpressionsBasedModel relaxed = model.copy();
        relaxed.relax(true);
        for (Variable variable : relaxed.getVariables()) {
            // The solver minimises
            variable.weight(variable.getContributionWeight().negate());
        }
        LinearSolver solver = LinearSolver.INTEGRATION.build(relaxed);
        Result lpResult = solver.solve();
        TestUtils.assertStateNotLessThanOptimal(lpResult);

        UpdatableSolver source = value != null ? new CorruptingSolver(solver, index, value.doubleValue()) : solver;

        return new GMISeparator().generateCuts(new CutRound(model, source, lpResult, IntegerStrategy.DEFAULT.getCutConfiguration(), new HashMap<>(),
                new CutStatistics(Optimisation.Sense.MAX)));
    }

    static ExpressionsBasedModel makeModel() {

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        Variable x1 = model.newVariable("x1").binary().weight(5);
        Variable x2 = model.newVariable("x2").binary().weight(4);
        Variable x3 = model.newVariable("x3").binary().weight(3);

        model.addExpression("c1").upper(4).set(x1, 2).set(x2, 3).set(x3, 1);

        return model;
    }

    @Test
    public void testDualDense() {
        ExpressionsBasedModel model = GMICutDiagnosticTest.makeModel();
        model.options.linear().dual();
        model.options.sparse = Boolean.FALSE;
        GMICutDiagnosticTest.doTest(model);
    }

    @Test
    public void testDualSparse() {
        ExpressionsBasedModel model = GMICutDiagnosticTest.makeModel();
        model.options.linear().dual();
        model.options.sparse = Boolean.TRUE;
        GMICutDiagnosticTest.doTest(model);
    }

    @Test
    public void testPrimalDense() {
        ExpressionsBasedModel model = GMICutDiagnosticTest.makeModel();
        model.options.linear().primal();
        model.options.sparse = Boolean.FALSE;
        GMICutDiagnosticTest.doTest(model);
    }

    @Test
    public void testPrimalSparse() {
        ExpressionsBasedModel model = GMICutDiagnosticTest.makeModel();
        model.options.linear().primal();
        model.options.sparse = Boolean.TRUE;
        GMICutDiagnosticTest.doTest(model);
    }

    /**
     * If the LP solver has numerical problems, cut candidates with NaN or infinite elements are skipped. They
     * used to stop the solver with an exception, or have the element taken to be 0 (or some large number).
     */
    @Test
    public void testNotFiniteCandidates() {

        // All of the model variables, then the slack
        int nbElements = 4;

        TestUtils.assertEquals(1, GMICutDiagnosticTest.separate(0, null));

        for (double value : new double[] { Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY }) {
            for (int index = -1; index < nbElements; index++) {
                TestUtils.assertEquals("Index " + index + ": " + value, 0, GMICutDiagnosticTest.separate(index, value));
            }
        }
    }

}
