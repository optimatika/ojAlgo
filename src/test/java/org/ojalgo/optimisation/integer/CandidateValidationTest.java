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

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.netio.CharacterRing;
import org.ojalgo.netio.CharacterRing.RingLogger;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.ModelFileTest;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.structure.Access1D;
import org.ojalgo.type.context.NumberContext;

/**
 * An integer candidate carrying LP noise (integer variables at 1 + 1e-11, rows off their limits by 1e-11)
 * must not be discarded by the feasibility validation. With cut rounds at every node the LP noise grows, and
 * on 22433 the optimal candidate (LP value 21477) was rejected, the node closed, and 21561 returned.
 */
public class CandidateValidationTest extends OptimisationIntegerTests {

    /**
     * Cuts at every node down to depth 20, regardless of empty rounds. Deterministically reproduced the
     * discarded optimum before the fix.
     */
    static final class CutEverywhere extends ModelStrategy.AbstractStrategy {

        CutEverywhere(final ExpressionsBasedModel model, final IntegerStrategy strategy) {
            super(model, strategy);
        }

        @Override
        protected boolean isCutRatherThanBranch(final NodeKey nodeKey, final int branchIntegerIndex, final double variableValue, final double nodeValue,
                final Optimisation.Result bestResultSoFar) {
            return nodeKey.depth <= 20;
        }

    }

    /**
     * x1, x2 binary, y1, y2 in [0,10], {@code balance: 800000 x1 - 800000 x2 + y1 - y2 = 0} (as enigma's
     * BILANCIO: an equality to 0 with large coefficients) and {@code cap: y1 + y2 <= 15}.
     */
    private static ExpressionsBasedModel makeZeroLimitModel() {
        ExpressionsBasedModel model = new ExpressionsBasedModel();
        Variable x1 = model.newVariable("x1").binary();
        Variable x2 = model.newVariable("x2").binary();
        Variable y1 = model.newVariable("y1").lower(0).upper(10);
        Variable y2 = model.newVariable("y2").lower(0).upper(10);
        model.newExpression("balance").set(x1, 800000).set(x2, -800000).set(y1, 1).set(y2, -1).level(0);
        model.newExpression("cap").set(y1, 1).set(y2, 1).upper(15);
        return model;
    }

    private static Access1D<BigDecimal> point(final double x1, final double x2, final double y1, final double y2) {
        return Access1D.wrap(new BigDecimal[] { BigDecimal.valueOf(x1), BigDecimal.valueOf(x2), BigDecimal.valueOf(y1), BigDecimal.valueOf(y2) });
    }

    /**
     * Violations are still rejected: of a row, also where the row's terms are small, of a variable limit
     * (also 6e-9 below a limit of 0, as before), of integrality, and a point of the wrong size.
     */
    @Test
    public void testCandidateViolations() {

        ExpressionsBasedModel model = CandidateValidationTest.makeZeroLimitModel();

        TestUtils.assertTrue(IntegerSolver.isFeasible(model, CandidateValidationTest.point(1.0, 1.0, 5.0, 5.0), true, null));

        TestUtils.assertFalse(IntegerSolver.isFeasible(model, CandidateValidationTest.point(1.0, 0.0, 10.0, 0.0), true, null));
        TestUtils.assertFalse(IntegerSolver.isFeasible(model, CandidateValidationTest.point(0.0, 0.0, 7.50001, 7.5), true, null));
        TestUtils.assertFalse(IntegerSolver.isFeasible(model, CandidateValidationTest.point(0.0, 0.0, -1.0E-5, -1.0E-5), true, null));
        TestUtils.assertFalse(IntegerSolver.isFeasible(model, CandidateValidationTest.point(0.0, 0.0, -6.0E-9, 0.0), true, null));
        TestUtils.assertFalse(IntegerSolver.isFeasible(model, CandidateValidationTest.point(0.5, 0.5, 5.0, 5.0), true, null));
        TestUtils.assertFalse(IntegerSolver.isFeasible(model, Access1D.wrap(new BigDecimal[] { BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE }), true, null));
    }

    /**
     * LP noise in a row with limit 0 is accepted: the error is relative to the magnitude of the row's terms,
     * not only to the limit. Validated relative to the limit, as the model does, both points are rejected.
     * The row's activity is -6.6e-9 in both, and its terms are
     * <ol>
     * <li>1.6e6 (as enigma)
     * <li>10
     * </ol>
     */
    @Test
    public void testCandidateZeroLimitNoise() {

        ExpressionsBasedModel model = CandidateValidationTest.makeZeroLimitModel();
        NumberContext relativeToLimit = NumberContext.of(8);

        Access1D<BigDecimal> largeTerms = CandidateValidationTest.point(1.0, 1.0, 5.0 - 6.6E-9, 5.0);
        TestUtils.assertFalse(model.validate(largeTerms, relativeToLimit, BasicLogger.NULL));
        TestUtils.assertTrue(IntegerSolver.isFeasible(model, largeTerms, true, null));

        Access1D<BigDecimal> smallTerms = CandidateValidationTest.point(0.0, 0.0, 5.0 - 6.6E-9, 5.0);
        TestUtils.assertFalse(model.validate(smallTerms, relativeToLimit, BasicLogger.NULL));
        TestUtils.assertTrue(IntegerSolver.isFeasible(model, smallTerms, true, null));
    }

    /**
     * A node LP solution is validated without integrality, and the first violation found is described.
     */
    @Test
    public void testNodeSolution() {

        ExpressionsBasedModel model = CandidateValidationTest.makeZeroLimitModel();

        Access1D<BigDecimal> fractional = CandidateValidationTest.point(0.5, 0.5, 5.0 - 6.6E-9, 5.0);
        TestUtils.assertTrue(IntegerSolver.isFeasible(model, fractional, false, null));
        TestUtils.assertFalse(IntegerSolver.isFeasible(model, fractional, true, null));

        RingLogger appender = CharacterRing.newRingLogger();
        TestUtils.assertFalse(IntegerSolver.isFeasible(model, CandidateValidationTest.point(0.5, 0.5, 7.50001, 7.5), false, appender));
        StringBuilder described = new StringBuilder();
        appender.flush(described);
        TestUtils.assertTrue(described.toString(), described.toString().contains(" ! "));
    }

    @Test
    public void test22433CutEverywhere() {

        ExpressionsBasedModel model = ModelFileTest.makeModel("MIPLIB", "22433.mps", false);

        model.options.integer(IntegerStrategy.DEFAULT.withModelStrategyFactory(CutEverywhere::new));

        Optimisation.Result result = model.minimise();

        TestUtils.assertTrue(result.getState().isOptimal());
        TestUtils.assertEquals(21477.0, result.getValue(), NumberContext.of(7));
        // The returned point carries LP noise (1e-11); the model's default feasibility context (12 significant
        // digits) is stricter than that, so validate to the accuracy the LP actually delivers
        TestUtils.assertTrue(model.validate(result, NumberContext.of(8), BasicLogger.NULL));
    }

}
