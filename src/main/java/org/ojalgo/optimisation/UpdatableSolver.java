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
package org.ojalgo.optimisation;

import java.util.Collection;
import java.util.Collections;
import java.util.Optional;

import org.ojalgo.equation.Equation;
import org.ojalgo.optimisation.ExpressionsBasedModel.EntityMap;
import org.ojalgo.optimisation.convex.ConvexSolver;
import org.ojalgo.optimisation.integer.IntegerStrategy;
import org.ojalgo.optimisation.integer.IntegerStrategy.CutConfiguration;
import org.ojalgo.optimisation.linear.LinearSolver;

/**
 * A solver that can be updated in-place between solves — primarily used by branch-and-bound to avoid
 * rebuilding the continuous relaxation at every node.
 * <p>
 * All update operations are optional; returning {@code false} or an empty collection signals that the caller
 * should fall back to rebuilding the solver.
 */
public interface UpdatableSolver extends Optimisation.Solver {

    /**
     * Add constraints, already added to the model this solver was built from, to the solver as well – the
     * cuts of a cut round. They may refer to model variables that are not in the solver (fixed when it was
     * built). All or nothing: if any can't be added, none is.
     * <p>
     * The next solve continues from where the last one ended.
     *
     * @param constraints linear constraints of the model, with limits
     * @return {@code true} if successfully applied
     */
    default boolean addConstraints(final Collection<Expression> constraints) {
        return false;
    }

    /**
     * Fix a solver variable to a single value (sets both lower and upper bound).
     *
     * @param index solver-internal variable index (as defined by {@link EntityMap})
     * @param value the value to fix the variable to
     * @return {@code true} if successfully applied
     */
    default boolean fixVariable(final int index, final double value) {
        return false;
    }

    /**
     * Generate candidate GMI cutting planes that separate the current fractional solution from the
     * integer-feasible region.
     *
     * @param integer       mask aligned with solver-internal indices; {@code true} for integer-constrained
     *                      variables
     * @param configuration various tunable parameters for the algorithm
     * @return valid inequalities to add, or an empty collection if none are generated
     */
    default Collection<Equation> generateCutCandidates(final boolean[] integer, final CutConfiguration configuration) {
        return Collections.emptySet();
    }

    /**
     * Generate candidate cutting planes that separate the current fractional solution from the
     * integer-feasible region.
     *
     * @param fractionality measure of how fractional the current solution is (0 = nearly integral, 0.5 =
     *                      highly fractional)
     * @param integer       mask aligned with solver-internal indices; {@code true} for integer-constrained
     *                      variables
     * @return valid inequalities to add, or an empty collection if none are generated
     * @deprecated v58 Use {@link #generateCutCandidates(boolean[], CutConfiguration)} instead
     */
    @Deprecated
    default Collection<Equation> generateCutCandidates(final double fractionality, final boolean[] integer) {
        return this.generateCutCandidates(integer, IntegerStrategy.DEFAULT.getCutConfiguration().withFractionality(fractionality));
    }

    /**
     * The dual variable (Lagrange multiplier) associated with constraint {@code index}. This is the rate of
     * change of the optimal objective value per unit relaxation of that constraint.
     *
     * @param index solver-internal constraint index
     * @return the dual variable value at the current solution
     */
    double getDualMultiplier(int index);

    /**
     * The mapping between this solver's internal variable indices and the owning
     * {@link ExpressionsBasedModel}. This is needed when the solver was built from a model and there is no
     * 1-to-1 correspondence between model and solver variables.
     * <p>
     * When the solver was built from a {@link LinearSolver.Builder} or {@link ConvexSolver.Builder} the
     * mapping is typically 1-to-1 and no {@link EntityMap} is available.
     *
     * @return the {@link EntityMap} if available; {@link Optional#empty()} otherwise
     */
    default Optional<ExpressionsBasedModel.EntityMap> getEntityMap() {
        return Optional.empty();
    }

    /**
     * The reduced gradient of variable {@code index} — the rate of change of the objective if this variable
     * were to move from its current bound, accounting for the dual variables. For LP this is a constant per
     * variable at a given basis; for convex problems it is point-dependent.
     * <p>
     * It is that of the latest solve. When the solver is updated it may no longer be available, until it has
     * been solved again.
     *
     * @param index solver-internal variable index (as defined by {@link EntityMap})
     * @return the reduced gradient at the current solution
     * @throws UnsupportedOperationException if the solver does not provide the reduced gradient
     */
    double getReducedGradient(int index);

    /**
     * Set the range, the lower and upper bounds, of a solver variable. It replaces the previous range, and
     * may be tighter or looser than that. Generalises {@link #fixVariable(int, double)} (fixing ≡
     * {@code updateRange(index, value, value)}).
     *
     * @param index solver-internal variable index (as defined by {@link EntityMap})
     * @param lower new lower bound, {@link Double#NEGATIVE_INFINITY} if there is none
     * @param upper new upper bound, {@link Double#POSITIVE_INFINITY} if there is none
     * @return {@code true} if successfully applied
     */
    default boolean updateRange(final int index, final double lower, final double upper) {
        return false;
    }

}
