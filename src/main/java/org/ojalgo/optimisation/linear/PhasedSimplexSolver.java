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

import static org.ojalgo.function.constant.PrimitiveMath.*;

import org.ojalgo.structure.Mutate1D;

/**
 * Two-phase revised simplex. Phase 1 makes the starting point dual feasible and then runs dual simplex
 * iterations to achieve primal feasibility. Each variable starts at the bound its cost points to (a zero cost
 * points to either bound). A variable that cannot, with one finite bound and a cost that points to the other,
 * starts at a provisional bound there, far away, see
 * {@link SimplexSolver#placeAtProvisionalBound(int, double)} – unless its cost is so large that that would
 * overflow, then it starts at its finite bound with a modified cost. A free variable is non-basic at 0, with
 * phase 1 cost 0. All other variables keep their costs. Phase 2 restores the original costs and runs primal
 * simplex iterations (maintaining primal feasibility) to reach optimality. If those leave some basic
 * variables outside their bounds, dual simplex iterations restore primal feasibility. Finally the provisional
 * bounds are removed, see {@link SimplexSolver#releaseProvisionalBounds(IterDescr)}, which may need more
 * iterations or show that the problem is unbounded. If an infeasibility certificate depends on a provisional
 * bound, phase 1 is redone for the variables at them, at their finite bounds with modified costs.
 * <p>
 * A warm start, after variable ranges were updated in place, skips phase 1. It runs dual simplex iterations
 * from the previous basis, which is still dual feasible, and then primal simplex iterations if needed.
 * <p>
 * The phase 1 costs are perturbed from the start. If phase 2 dual iterations stall, the costs are perturbed
 * until they are done.
 * <p>
 * This is the most general {@link SimplexSolver} subclass and the one normally instantiated by
 * {@link LinearSolver.Builder} and the {@link LinearSolver.ModelIntegration}. It handles explicit finite
 * lower and upper bounds on variables natively and does not require the initial basis to be feasible.
 * <p>
 * The other subclasses ({@link DualSimplexSolver}, {@link PrimalSimplexSolver}) run only one of the two
 * phases and impose stronger preconditions; they exist primarily for testing and specialised use cases.
 */
final class PhasedSimplexSolver extends SimplexSolver {

    PhasedSimplexSolver(final Options solverOptions, final SimplexStore simplexStore) {
        super(solverOptions, simplexStore);
    }

    @Override
    protected Result doSolve(final Result kickStarter) {

        if (this.isInfeasibleByCrossedBounds()) {
            return this.extractResult();
        }

        if (state == State.APPROXIMATE) {
            // Warm start after variable range update

            IterDescr iteration = this.prepareToIterate(false);

            this.iterateToOptimal(iteration, false);

        } else {
            // Normal cold start optimisation

            IterDescr iteration = this.prepareToIterate(true);

            do {

                this.doDualIterations(iteration, true);

                this.switchToPhase2();

                this.doPrimalIterations(iteration, true);

                // Optimal, but the primal iterations may have left some basic variables outside their bounds.
                // The basis is dual feasible, so continue as after a warm start. The same if they stopped
                // because the basis is singular. The dual iterations repair it, and make it dual feasible.
                if (this.isPrimalStoppedBySingularBasis() || state.isOptimal() && (!this.verifyPrimalFeasibility() || this.isRecomputedInfeasible())) {
                    state = State.APPROXIMATE;
                    this.iterateToOptimal(iteration, true);
                }

            } while (this.releaseProvisionalBounds(iteration));
        }

        Result result = this.extractResult();

        this.removeProvisionalBounds();

        return result;
    }

    @Override
    void setup(final SimplexStore simplex) {

        Mutate1D phase1 = simplex.phase1();

        int[] excluded = simplex.excluded;
        for (int je = 0, limit = excluded.length; je < limit; je++) {
            int j = excluded[je];

            double rc = simplex.getCost(j);
            double lb = simplex.getLowerBound(j);
            double ub = simplex.getUpperBound(j);

            if (lb > ub) {
                throw new IllegalStateException();
            }

            if (rc >= ZERO && Double.isFinite(lb)) {
                simplex.setToLower(j);
                phase1.set(j, rc);
            } else if (rc <= ZERO && Double.isFinite(ub)) {
                simplex.setToUpper(j);
                phase1.set(j, rc);
            } else if (!Double.isFinite(lb) && !Double.isFinite(ub)) {
                simplex.unbounded(j);
                phase1.set(j, ZERO);
            } else if (this.placeAtProvisionalBound(j, rc)) {
                phase1.set(j, rc);
            } else if (Double.isFinite(lb)) {
                simplex.setToLower(j);
                phase1.set(j, Math.max(ONE, rc));
            } else {
                simplex.setToUpper(j);
                phase1.set(j, Math.min(NEG, rc));
            }
        }
    }

}
