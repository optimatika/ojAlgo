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
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Optimisation.Result;
import org.ojalgo.optimisation.Optimisation.State;
import org.ojalgo.type.context.NumberContext;

/**
 * Phase 1 of {@link PhasedSimplexSolver} places a variable whose cost points to a bound it does not have at a
 * provisional bound there, see {@link SimplexSolver#placeAtProvisionalBound(int, double)}. These problems
 * exercise that, and what happens to the provisional bounds when the iterations are done, see
 * {@link SimplexSolver#releaseProvisionalBounds(SimplexSolver.IterDescr)}, with the dense tableau as well as
 * the revised store.
 */
public class ProvisionalBoundsTest extends OptimisationLinearTests {

    private static final NumberContext ACCURACY = NumberContext.of(7, 6);
    private static final double INF = Double.POSITIVE_INFINITY;

    private static Result solve(final LinearSolver.Builder builder, final Boolean sparse) {

        Optimisation.Options options = new Optimisation.Options();
        options.sparse = sparse;

        Result result = builder.build(options).solve(null);

        if (DEBUG) {
            BasicLogger.debug("sparse={}: {}", sparse, result);
        }

        return result;
    }

    /**
     * Minimise -x subject to 1E9 <= x <= 2E9 (as rows), with x >= 0. The only feasible values are far beyond
     * the provisional upper bound. The infeasibility certificate depends on the provisional bound, so phase 1
     * is redone without it.
     */
    @Test
    public void testFeasibleBeyondProvisionalBound() {

        for (Boolean sparse : new Boolean[] { Boolean.FALSE, Boolean.TRUE }) {

            LinearSolver.Builder builder = LinearSolver.newBuilder(-1.0, 0.0);
            builder.inequality(-1E9, -1.0, 0.0);
            builder.inequality(2E9, 1.0, 0.0);
            builder.inequality(1.0, 0.0, 1.0);
            builder.lower(0.0, 0.0);
            builder.upper(INF, INF);

            Result result = ProvisionalBoundsTest.solve(builder, sparse);

            TestUtils.assertEquals(State.OPTIMAL, result.getState());
            TestUtils.assertEquals(2E9, result.doubleValue(0), ACCURACY);
            TestUtils.assertEquals(-2E9, result.getValue(), ACCURACY);
        }
    }

    /**
     * Minimise -x + 3y subject to x - y <= 0, with x >= 0.3 and y >= 0, and the mirror image of that. x
     * starts at its provisional bound, 0.3 + 1E8, and ends at its finite bound, 0.3. That must be exact, not
     * 0.3 rounded to the precision of 1E8, 0.29999999702. The finite bound is not computed back from the
     * provisional one, and the dense tableau does not keep the rounding of its shifts to and from it.
     * Compared at 12 digits, not 7, so that such an error fails.
     */
    @Test
    public void testFractionalBoundRestored() {

        NumberContext exact = NumberContext.of(12, 12);

        for (Boolean sparse : new Boolean[] { Boolean.FALSE, Boolean.TRUE }) {

            LinearSolver.Builder builder = LinearSolver.newBuilder(-1.0, 3.0);
            builder.inequality(0.0, 1.0, -1.0);
            builder.lower(0.3, 0.0);
            builder.upper(INF, INF);

            Result result = ProvisionalBoundsTest.solve(builder, sparse);

            TestUtils.assertEquals(State.OPTIMAL, result.getState());
            TestUtils.assertEquals(0.3, result.doubleValue(0), exact);
            TestUtils.assertEquals(0.3, result.doubleValue(1), exact);
            TestUtils.assertEquals(0.6, result.getValue(), exact);

            LinearSolver.Builder mirror = LinearSolver.newBuilder(1.0, -3.0);
            mirror.inequality(0.0, -1.0, 1.0);
            mirror.lower(-INF, -INF);
            mirror.upper(-0.3, 0.0);

            Result mirrored = ProvisionalBoundsTest.solve(mirror, sparse);

            TestUtils.assertEquals(State.OPTIMAL, mirrored.getState());
            TestUtils.assertEquals(-0.3, mirrored.doubleValue(0), exact);
            TestUtils.assertEquals(-0.3, mirrored.doubleValue(1), exact);
            TestUtils.assertEquals(0.6, mirrored.getValue(), exact);
        }
    }

    /**
     * Minimise -x - y subject to x + y <= -1, with x, y >= 0. Infeasible, also without the provisional upper
     * bounds.
     */
    @Test
    public void testInfeasible() {

        for (Boolean sparse : new Boolean[] { Boolean.FALSE, Boolean.TRUE }) {

            LinearSolver.Builder builder = LinearSolver.newBuilder(-1.0, -1.0);
            builder.inequality(-1.0, 1.0, 1.0);
            builder.lower(0.0, 0.0);
            builder.upper(INF, INF);

            Result result = ProvisionalBoundsTest.solve(builder, sparse);

            TestUtils.assertEquals(State.INFEASIBLE, result.getState());
        }
    }

    /**
     * Minimise -x subject to x - 1E9 y <= 0, y <= 1, with x, y >= 0. The optimal x, 1E9, is beyond its
     * provisional upper bound. When the iterations are done x is at that bound, with a reduced cost that
     * wants it further out. The provisional bound is reversed and primal iterations take x to the optimum.
     */
    @Test
    public void testOptimalBeyondProvisionalBound() {

        for (Boolean sparse : new Boolean[] { Boolean.FALSE, Boolean.TRUE }) {

            LinearSolver.Builder builder = LinearSolver.newBuilder(-1.0, 0.0);
            builder.inequality(0.0, 1.0, -1E9);
            builder.inequality(1.0, 0.0, 1.0);
            builder.lower(0.0, 0.0);
            builder.upper(INF, INF);

            Result result = ProvisionalBoundsTest.solve(builder, sparse);

            TestUtils.assertEquals(State.OPTIMAL, result.getState());
            TestUtils.assertEquals(1E9, result.doubleValue(0), ACCURACY);
            TestUtils.assertEquals(1.0, result.doubleValue(1), ACCURACY);
            TestUtils.assertEquals(-1E9, result.getValue(), ACCURACY);
        }
    }

    /**
     * Minimise -x - y subject to x - y <= 1, with x, y >= 0. Unbounded: x and y can grow together. The
     * provisional upper bounds hide that until they are reversed. The solution must be feasible.
     */
    @Test
    public void testUnbounded() {

        for (Boolean sparse : new Boolean[] { Boolean.FALSE, Boolean.TRUE }) {

            LinearSolver.Builder builder = LinearSolver.newBuilder(-1.0, -1.0);
            builder.inequality(1.0, 1.0, -1.0);
            builder.lower(0.0, 0.0);
            builder.upper(INF, INF);

            Result result = ProvisionalBoundsTest.solve(builder, sparse);

            TestUtils.assertEquals(State.UNBOUNDED, result.getState());

            double x = result.doubleValue(0);
            double y = result.doubleValue(1);
            TestUtils.assertTrue(x >= -1E-9 && y >= -1E-9);
            TestUtils.assertTrue(x - y <= 1.0 + 1E-9 * (1.0 + Math.abs(x)));
        }
    }

    /**
     * Minimise x + y subject to -x - 2y <= 4 and -3x - y <= 6, with x, y <= 0 (and no lower bounds). Both
     * costs point to the missing lower bounds. The mirror image of {@link #testWrongSignUpper()}.
     */
    @Test
    public void testWrongSignLower() {

        for (Boolean sparse : new Boolean[] { Boolean.FALSE, Boolean.TRUE }) {

            LinearSolver.Builder builder = LinearSolver.newBuilder(1.0, 1.0);
            builder.inequality(4.0, -1.0, -2.0);
            builder.inequality(6.0, -3.0, -1.0);
            builder.lower(-INF, -INF);
            builder.upper(0.0, 0.0);

            Result result = ProvisionalBoundsTest.solve(builder, sparse);

            TestUtils.assertEquals(State.OPTIMAL, result.getState());
            TestUtils.assertEquals(-1.6, result.doubleValue(0), ACCURACY);
            TestUtils.assertEquals(-1.2, result.doubleValue(1), ACCURACY);
            TestUtils.assertEquals(-2.8, result.getValue(), ACCURACY);
        }
    }

    /**
     * Minimise -x - y subject to x + 2y <= 4 and 3x + y <= 6, with x, y >= 0 (and no upper bounds). Both
     * costs point to the missing upper bounds, so both variables start at provisional upper bounds.
     */
    @Test
    public void testWrongSignUpper() {

        for (Boolean sparse : new Boolean[] { Boolean.FALSE, Boolean.TRUE }) {

            LinearSolver.Builder builder = LinearSolver.newBuilder(-1.0, -1.0);
            builder.inequality(4.0, 1.0, 2.0);
            builder.inequality(6.0, 3.0, 1.0);
            builder.lower(0.0, 0.0);
            builder.upper(INF, INF);

            Result result = ProvisionalBoundsTest.solve(builder, sparse);

            TestUtils.assertEquals(State.OPTIMAL, result.getState());
            TestUtils.assertEquals(1.6, result.doubleValue(0), ACCURACY);
            TestUtils.assertEquals(1.2, result.doubleValue(1), ACCURACY);
            TestUtils.assertEquals(-2.8, result.getValue(), ACCURACY);
        }
    }

}
