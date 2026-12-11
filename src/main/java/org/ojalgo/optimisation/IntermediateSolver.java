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

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.optimisation.integer.IntegerSolver;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Structure1D.IntIndex;

/**
 * A {@link Optimisation.Solver} implementation that wraps an {@link ExpressionsBasedModel}. Intended to be
 * used when implementing solvers that iteratively modify a model instance and delegate to other solvers. The
 * {@link IntegerSolver} makes use of this.
 *
 * @author apete
 */
public abstract class IntermediateSolver implements Optimisation.Solver {

    private boolean myInPlaceUpdatesOK = true;
    private transient ExpressionsBasedModel.Integration<?> myIntegration = null;
    private final ExpressionsBasedModel myModel;
    private transient Optimisation.Result myResult = null;
    private transient Optimisation.Solver mySolver = null;
    /**
     * Bounds pushed to the solver only (not the model) via {@link #update(int, double, double)}, keyed by
     * global variable index. Kept so that they can be re-applied when the solver is regenerated for reasons
     * other than {@link #reset()}.
     */
    private final Map<IntIndex, double[]> mySolverOnlyBounds = new HashMap<>();

    protected IntermediateSolver(final ExpressionsBasedModel model) {
        super();
        myModel = model;
        myIntegration = null;
        mySolver = null;
        myResult = null;
    }

    @Override
    public void dispose() {

        this.reset();

        Solver.super.dispose();
    }

    public Variable getVariable(final int globalModelIndex) {
        return myModel.getVariable(globalModelIndex);
    }

    /**
     * Force re-generation of cached/transient data
     */
    public void reset() {

        myResult = null;
        mySolverOnlyBounds.clear();

        if (mySolver != null) {
            mySolver.dispose();
            mySolver = null;
        }
    }

    @Override
    public final Optimisation.Result solve(final Optimisation.Result candidate) {

        // Cold = first solve (or after reset()): the solver is (re)generated here. Only then do the
        // O(model) presolve + degenerate-model pre-checks. On a warm re-solve (bound-only updates
        // pushed via update()) the wrapped solver itself reports INFEASIBLE / UNBOUNDED, and
        // toModelState carries that state back, so re-scanning the model every call is pure overhead.
        boolean cold = mySolver == null;

        if (cold) {

            if (myModel.getEnvironment().countPresolvers() > 0) {
                myModel.presolve();
            }

            if (myModel.isInfeasible()) {

                Optimisation.Result solution = candidate != null ? candidate : myModel.getVariableValues();

                return new Optimisation.Result(State.INFEASIBLE, solution);

            } else if (myModel.isUnbounded()) {

                if (candidate != null && myModel.validate(candidate)) {

                    return new Optimisation.Result(State.UNBOUNDED, candidate);

                } else {

                    Optimisation.Result derivedSolution = myModel.getVariableValuesValidated();

                    if (derivedSolution.getState().isFeasible()) {
                        return new Optimisation.Result(State.UNBOUNDED, derivedSolution);
                    }
                }

            } else if (myModel.isFixed()) {

                Optimisation.Result derivedSolution = myModel.getVariableValuesValidated();

                if (derivedSolution.getState().isFeasible()) {

                    return new Optimisation.Result(State.DISTINCT, derivedSolution);

                } else {

                    return new Optimisation.Result(State.INVALID, derivedSolution);
                }
            }
        }

        ExpressionsBasedModel.Integration<?> integration = this.getIntegration();
        Optimisation.Solver solver = this.getSolver();

        Optimisation.Result retVal = integration.prepareSolverCandidate(candidate, myModel);
        retVal = solver.solve(retVal);
        retVal = integration.toModelState(retVal, myModel);

        myResult = retVal;

        return retVal;
    }

    @Override
    public String toString() {
        return myModel.toString();
    }

    /**
     * @see #update(IntIndex, double, double)
     */
    public void update(final int globalIndex, final double lowerBound, final double upperBound) {
        this.update(IntIndex.of(globalIndex), lowerBound, upperBound);
    }

    /**
     * As {@link #update(Variable)}, but takes the variable's global (model) index and new bounds directly -
     * no {@link Variable} or {@code BigDecimal} instances needed. The model {@link Variable} itself is not
     * modified, only the solver.
     * <p>
     * Kind of the same thing as {@link #update(Variable)} but whole idea here is that we do not update/modify
     * the model variable declarations. With this call the model and solver are no longer in sync.
     * Regenerating the solver (calling {@link #reset()}) will loose any changes.
     */
    public void update(final IntIndex globalIndex, final double lowerBound, final double upperBound) {

        // Remembered so that the bounds survive a solver rebuild (until reset() is called)
        mySolverOnlyBounds.put(globalIndex, new double[] { lowerBound, upperBound });

        if (myInPlaceUpdatesOK && mySolver instanceof UpdatableSolver updatableSolver) {

            int indexInSolver = this.getIndexInSolver(globalIndex.index);
            if (indexInSolver >= 0 && updatableSolver.updateRange(indexInSolver, lowerBound, upperBound)) {
                // Solver updated in-place
                return;
            }

            if (indexInSolver >= 0 && myResult != null && myResult.getState().isFailure()) {
                // The solver refused because it cannot warm start from a failed (INFEASIBLE/UNBOUNDED...)
                // run. That is a property of the current state, not of the solver: rebuild this time, and
                // keep updating in place later.
            } else {
                myInPlaceUpdatesOK = false;
            }
        }

        // Solver will be re-generated (the remembered solver-only bounds are re-applied then)
        mySolver = null;
    }

    /**
     * The {@link Variable} instance should come from the enclosed {@link ExpressionsBasedModel} instance. It
     * is assumed that it has been modified (the model is already updated) and this call will update the
     * solver.
     */
    public void update(final Variable variable) {

        // The model now carries the bounds, any solver-only override is obsolete
        mySolverOnlyBounds.remove(Integer.valueOf(myModel.indexOf(variable)));

        if (myInPlaceUpdatesOK && mySolver instanceof UpdatableSolver updatableSolver) {
            int indexInSolver = this.getIntegration().getIndexInSolver(myModel, variable);
            if (indexInSolver >= 0) {
                if (variable.isFixed()) {

                    double fixedValue = variable.getValue().doubleValue();

                    if (updatableSolver.fixVariable(indexInSolver, fixedValue)) {
                        // Solver updated in-place
                        return;
                    }

                } else {

                    double lowerBound = variable.getLowerLimit(false, PrimitiveMath.NEGATIVE_INFINITY);
                    double upperBound = variable.getUpperLimit(false, PrimitiveMath.POSITIVE_INFINITY);

                    if (updatableSolver.updateRange(indexInSolver, lowerBound, upperBound)) {
                        // Solver updated in-place
                        return;
                    }
                }

                if (myResult != null && myResult.getState().isFailure()) {
                    // Refused only because the solver cannot warm start from a failed run; rebuild this
                    // time and keep updating in place later.
                    mySolver = null;
                    return;
                }
            }

            myInPlaceUpdatesOK = false;
        }

        // Solver will be re-generated
        mySolver = null;
    }

    /**
     * Always performs validation directly using
     * {@link ExpressionsBasedModel#validate(Access1D, BasicLogger)}.
     */
    public boolean validate(final Access1D<BigDecimal> solution, final BasicLogger appender) {
        return myModel.validate(solution, appender);
    }

    /**
     * Re-apply the bounds set via {@link #update(int, double, double)} to a freshly generated solver. Bounds
     * of variables that are not present in the solver (eliminated by presolve) cannot be applied and are
     * dropped. While generating it the model is flagged with
     * {@link ExpressionsBasedModel.IntegrationProperty#SOLVER_ONLY_BOUNDS}, so that the solver accepts them.
     */
    private void applySolverOnlyBounds() {

        if (mySolverOnlyBounds.isEmpty() || !(mySolver instanceof UpdatableSolver updatableSolver)) {
            return;
        }

        for (Map.Entry<IntIndex, double[]> entry : mySolverOnlyBounds.entrySet()) {
            int indexInSolver = this.getIndexInSolver(entry.getKey().index);
            if (indexInSolver >= 0) {
                double[] bounds = entry.getValue();
                updatableSolver.updateRange(indexInSolver, bounds[0], bounds[1]);
            }
        }
    }

    /**
     * The constraints have been added to the model. If the solver is solved, and can add them as well (see
     * {@link UpdatableSolver#addConstraints(Collection)}), it is updated in place, and the next solve
     * continues from where the last one ended. Otherwise nothing is changed, and the caller should
     * {@link #reset()}.
     *
     * @return true if the solver was updated in place
     */
    protected boolean addConstraints(final Collection<Expression> constraints) {

        if (this.isSolved() && mySolver instanceof UpdatableSolver updatable && updatable.addConstraints(constraints)) {
            myResult = null;
            return true;
        }

        return false;
    }

    protected Optimisation.Solver generateSolver(final ExpressionsBasedModel model) {
        return this.getIntegration().build(model);
    }

    protected int getIndexInSolver(final int globalModelIndex) {
        Variable variable = myModel.getVariable(globalModelIndex);
        return this.getIntegration().getIndexInSolver(myModel, variable);
    }

    protected ExpressionsBasedModel.Integration<?> getIntegration() {
        if (myIntegration == null) {
            myIntegration = myModel.getIntegration();
        }
        return myIntegration;
    }

    protected final ExpressionsBasedModel getModel() {
        return myModel;
    }

    protected Optimisation.Result getResult() {
        if (myResult == null) {
            myResult = this.solve();
        }
        return myResult;
    }

    protected final Optimisation.Solver getSolver() {
        if (mySolver == null) {
            myModel.setIntegrationSwitch(ExpressionsBasedModel.IntegrationProperty.SOLVER_ONLY_BOUNDS, !mySolverOnlyBounds.isEmpty());
            try {
                mySolver = this.generateSolver(myModel);
            } finally {
                myModel.setIntegrationSwitch(ExpressionsBasedModel.IntegrationProperty.SOLVER_ONLY_BOUNDS, false);
            }
            this.applySolverOnlyBounds();
        }
        return mySolver;
    }

    protected boolean isSolved() {
        return mySolver != null && myResult != null;
    }

}
