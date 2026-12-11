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

import static org.ojalgo.function.constant.PrimitiveMath.*;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map.Entry;
import java.util.function.Consumer;

import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Optimisation.Result;
import org.ojalgo.optimisation.Optimisation.Sense;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.type.context.NumberContext;

/**
 * This base class contains some model/problem specific data required by the {@link IntegerSolver}. The
 * "strategies" are implemented in subclasses. If you plan to implement a custom strategy it may be helpful to
 * extend {@link ModelStrategy.AbstractStrategy} instead.
 *
 * @author apete
 */
public abstract class ModelStrategy implements IntegerStrategy {

    /**
     * When implementing your own {@link ModelStrategy} extending this abstract class is a good starting
     * point. Every hook forwards to the default implementation, so override only what you want to change, and
     * call {@code super} (e.g. {@code super.scoreBranch(...)}) where you want the default behaviour.
     * <p>
     * Use {@code super} rather than {@link #delegate} – the hooks are protected, so outside this package they
     * can't be called on the delegate.
     *
     * @author apete
     */
    public static abstract class AbstractStrategy extends ModelStrategy {

        /**
         * The default implementation that all hooks forward to.
         */
        protected final ModelStrategy delegate;

        protected AbstractStrategy(final ExpressionsBasedModel model, final IntegerStrategy strategy) {

            super(model, strategy);

            delegate = new DefaultStrategy(model, strategy);
        }

        @Override
        protected void initialise() {
            delegate.initialise();
        }

        @Override
        protected boolean isCutRatherThanBranch(final NodeKey nodeKey, final int branchIntegerIndex, final double variableValue, final double nodeValue,
                final Optimisation.Result bestResultSoFar) {
            return delegate.isCutRatherThanBranch(nodeKey, branchIntegerIndex, variableValue, nodeValue, bestResultSoFar);
        }

        @Override
        protected void markInfeasible(final NodeKey key, final boolean found, final double incumbentValue) {
            delegate.markInfeasible(key, found, incumbentValue);
        }

        @Override
        protected void observeBranch(final int idx, final boolean upper, final double observation) {
            delegate.observeBranch(idx, upper, observation);
        }

        @Override
        protected void onCutFailure() {
            delegate.onCutFailure();
        }

        @Override
        protected void onCutSuccess(final NodeKey nodeKey) {
            delegate.onCutSuccess(nodeKey);
        }

        @Override
        protected void onNodeSolved(final NodeKey key, final Optimisation.Result child, final double childObj, final boolean minimisation) {
            delegate.onNodeSolved(key, child, childObj, minimisation);
        }

        @Override
        protected double scoreBranch(final int idx, final double distanceDown, final double distanceUp, final boolean found) {
            return delegate.scoreBranch(idx, distanceDown, distanceUp, found);
        }

    }

    static final class DefaultStrategy extends ModelStrategy {

        /**
         * The latest attempt, by one worker thread, to generate cuts at a node.
         */
        private static final class CutAttempt {

            /**
             * Cuts were added, and the node is about to be solved again
             */
            boolean added = false;
            /**
             * The LP bound of the node, before the cuts
             */
            double bound = ZERO;
            /**
             * The sequence number of the node
             */
            long node = -1L;

        }

        /**
         * Never skip more opportunities than this, see {@link #isCutRatherThanBranch}.
         */
        private static final int CUT_INTERVAL_LIMIT = 1024;
        private static final double DEFAULT_INFEASIBLE_PENALTY = TEN;
        private static final int RELIABILITY_MIN = 2;
        private static final NumberContext ROUGHLY = NumberContext.of(2);

        private static double productScore(final double wDown, final double wUp, final double distDn, final double distUp) {
            // Clamp pseudo-costs to avoid zero scores
            double u = wUp > NodeKey.MINIMUM_DISPLACEMENT ? wUp : NodeKey.MINIMUM_DISPLACEMENT;
            double d = wDown > NodeKey.MINIMUM_DISPLACEMENT ? wDown : NodeKey.MINIMUM_DISPLACEMENT;
            return (u * distUp) * (d * distDn);
        }

        private final ThreadLocal<CutAttempt> myCutAttempt = ThreadLocal.withInitial(CutAttempt::new);
        /**
         * Attempt to generate cuts at every this many opportunities, see {@link #isCutRatherThanBranch}
         */
        private int myCutInterval = 1;
        /**
         * Opportunities to skip before the next attempt to generate cuts
         */
        private int myCutSkips = 0;
        private final int[] myLowerCount;
        /**
         * Pseudo-costs when down
         */
        private final double[] myLowerPseudoWeight;
        /**
         * Per-integer-variable seed copied into the pseudo-cost weights at every {@link #initialise()}.
         * Derived once at construction from each integer variable's own
         * {@link Variable#getContributionWeight() contribution weight} (normalised to {@code [0, 1]} by the
         * largest magnitude). Variables without a non-zero contribution weight — or models whose objective is
         * built via objective-marked expressions rather than per-variable weights — fall back to a uniform
         * {@link NodeKey#MINIMUM_DISPLACEMENT} seed; the search-time {@code observeBranch} adapts
         * pseudo-costs from there.
         */
        private final double[] mySeed;
        private final int[] myUpperCount;
        /**
         * Pseudo-costs when up
         */
        private final double[] myUpperPseudoWeight;

        DefaultStrategy(final ExpressionsBasedModel model, final IntegerStrategy strategy) {

            super(model, strategy);

            List<Variable> integerVariables = model.getIntegerVariables();
            int nbIntegers = integerVariables.size();

            myUpperPseudoWeight = new double[nbIntegers];
            myLowerPseudoWeight = new double[nbIntegers];
            myUpperCount = new int[nbIntegers];
            myLowerCount = new int[nbIntegers];

            mySeed = new double[nbIntegers];
            double largest = ZERO;
            for (int i = 0; i < nbIntegers; i++) {
                BigDecimal weight = integerVariables.get(i).getContributionWeight();
                if (weight != null && weight.signum() != 0) {
                    double abs = Math.abs(weight.doubleValue());
                    mySeed[i] = abs;
                    if (abs > largest) {
                        largest = abs;
                    }
                }
            }
            if (!ROUGHLY.isZero(largest)) {
                for (int i = 0; i < nbIntegers; i++) {
                    mySeed[i] = Math.max(mySeed[i] / largest, NodeKey.MINIMUM_DISPLACEMENT);
                }
            } else {
                Arrays.fill(mySeed, NodeKey.MINIMUM_DISPLACEMENT);
            }
        }

        /**
         * If cuts were just added to this node, by this thread, were they useful?
         *
         * @param bound The LP bound of the node now, with the cuts
         */
        private void concludeCutAttempt(final NodeKey key, final double bound) {

            CutAttempt attempt = myCutAttempt.get();

            if (attempt.added) {

                attempt.added = false;

                if (attempt.node == key.sequence) {
                    double improvement = this.isMinimisation() ? bound - attempt.bound : attempt.bound - bound;
                    this.markCutAttempt(improvement > CUT_IMPROVEMENT * Math.max(ONE, Math.abs(attempt.bound)));
                }
            }
        }

        /**
         * Is it time to attempt to generate cuts?
         */
        private synchronized boolean isCutDue() {

            if (myCutSkips > 0) {
                myCutSkips--;
                return false;
            }

            return true;
        }

        private synchronized void markCutAttempt(final boolean useful) {
            myCutInterval = useful ? 1 : Math.min(CUT_INTERVAL_LIMIT, 2 * myCutInterval);
            myCutSkips = myCutInterval - 1;
        }

        private void updatePseudo(final int idx, final boolean upper, final double observation) {

            if (upper) {

                synchronized (myUpperPseudoWeight) {

                    int n = myUpperCount[idx];
                    double mean = myUpperPseudoWeight[idx];
                    myUpperPseudoWeight[idx] = (mean * n + observation) / (n + 1);
                    myUpperCount[idx] = n + 1;
                }

            } else {

                synchronized (myLowerPseudoWeight) {

                    int n = myLowerCount[idx];
                    double mean = myLowerPseudoWeight[idx];
                    myLowerPseudoWeight[idx] = (mean * n + observation) / (n + 1);
                    myLowerCount[idx] = n + 1;
                }
            }
        }

        /**
         * Reset per-solve state. The pseudo-cost weights are restored to the constructor-time seed (derived
         * from each integer variable's objective contribution weight); the observation counts are zeroed. Cut
         * generation starts over, with an attempt at every opportunity.
         */
        @Override
        protected synchronized void initialise() {
            myCutInterval = 1;
            myCutSkips = 0;
            Arrays.fill(myUpperCount, 0);
            Arrays.fill(myLowerCount, 0);
            System.arraycopy(mySeed, 0, myUpperPseudoWeight, 0, mySeed.length);
            System.arraycopy(mySeed, 0, myLowerPseudoWeight, 0, mySeed.length);
        }

        /**
         * Attempt to generate cuts at every opportunity (a node not pruned and not integer, until a round of
         * cuts has been added in the dive, see {@link NodeSolver#isCutRoundDone()}), and back off when it's
         * not useful: after each attempt that doesn't move the LP bound of the node the interval between
         * attempts is doubled (from 1, up to {@link #CUT_INTERVAL_LIMIT} opportunities), and it's back to 1
         * after one that does (or that shows the node to be infeasible). Adding cuts is not enough. It is
         * never turned off for good.
         * <p>
         * Measured on 37 MIPLIB models, each in 7 random orderings of variables and constraints (2026-11-24),
         * against the earlier rule (off for good after 3 rounds without cuts): 14% fewer nodes; the time is
         * the same within the noise, 1.00 with one worker and 0.99 with 6. No variant tried (other initial
         * intervals, halving the interval instead of resetting it, judging by whether any cut was added) was
         * clearly better.
         */
        @Override
        protected boolean isCutRatherThanBranch(final NodeKey nodeKey, final int branchIntegerIndex, final double variableValue, final double nodeValue,
                final Optimisation.Result bestResultSoFar) {

            if (!cutting || !this.isCutDue()) {
                return false;
            }

            CutAttempt attempt = myCutAttempt.get();
            attempt.added = false;
            attempt.bound = nodeValue;
            attempt.node = nodeKey.sequence;

            return true;
        }

        /**
         * scale-aware infeasible update using any available cutoff (incumbent or best bound)
         */
        @Override
        protected void markInfeasible(final NodeKey key, final boolean found, final double incumbentValue) {

            this.concludeCutAttempt(key, this.isMinimisation() ? POSITIVE_INFINITY : NEGATIVE_INFINITY);

            int index = key.index;
            if (index >= 0) {
                double dist = key.displacement;
                double obs;
                if (Double.isFinite(incumbentValue) && Double.isFinite(key.objective)) {
                    double gap = this.isMinimisation() ? (incumbentValue - key.objective) : (key.objective - incumbentValue);
                    if (gap < ZERO) {
                        gap = ZERO;
                    }
                    obs = (gap <= NodeKey.MINIMUM_DISPLACEMENT ? DEFAULT_INFEASIBLE_PENALTY : gap) / dist;
                } else {
                    obs = DEFAULT_INFEASIBLE_PENALTY / dist;
                }
                this.updatePseudo(index, key.isUpperBranch(), obs);
            }
        }

        @Override
        protected void observeBranch(final int idx, final boolean upper, final double observation) {
            this.updatePseudo(idx, upper, observation);
        }

        @Override
        protected void onCutFailure() {
            this.markCutAttempt(false);
        }

        /**
         * Cuts were added. If they're useful is known when the node has been solved again.
         */
        @Override
        protected void onCutSuccess(final NodeKey nodeKey) {
            CutAttempt attempt = myCutAttempt.get();
            attempt.added = attempt.node == nodeKey.sequence;
        }

        @Override
        protected void onNodeSolved(final NodeKey key, final Optimisation.Result result, final double objective, final boolean minimisation) {

            this.concludeCutAttempt(key, objective);

            int index = key.index;

            if (index >= 0) {

                // only count degradation, not improvements
                double deg = Math.max(ZERO, minimisation ? (objective - key.objective) : (key.objective - objective));

                double dist = key.displacement;

                double obs = deg / dist;

                this.updatePseudo(index, key.isUpperBranch(), obs);
            }
        }

        @Override
        protected double scoreBranch(final int idx, final double distanceDown, final double distanceUp, final boolean found) {

            int nbDn = myLowerCount[idx];
            int nbUp = myUpperCount[idx];

            boolean reliable = Math.min(nbUp, nbDn) >= RELIABILITY_MIN;
            double base = distanceDown * distanceUp;
            double prod = DefaultStrategy.productScore(myLowerPseudoWeight[idx], myUpperPseudoWeight[idx], distanceDown, distanceUp);

            if (!reliable || !found) {
                return prod;
            }

            double alpha = reliable ? ONE - TENTH : Math.min(ONE, (nbUp + nbDn) / (TWO * RELIABILITY_MIN));

            return alpha * prod + (ONE - alpha) * base;
        }

    }

    /**
     * Cuts are useful if they move the LP bound of the node by more than this, relative to the bound (at
     * least 1).
     */
    static final double CUT_IMPROVEMENT = 1.0E-4;
    /**
     * Absolute tolerance, as a fraction of the lattice unit, when rounding objective values to the lattice.
     */
    private static final double LATTICE_EPS = 1.0E-6;
    /**
     * Absolute tolerance for LP noise in objective values, independent of the lattice unit.
     */
    private static final double LATTICE_NOISE_ABS = 1.0E-7;
    /**
     * Relative (to the objective value) tolerance for LP noise in objective values.
     */
    private static final double LATTICE_NOISE_REL = 1.0E-9;

    /**
     * The spacing between the objective values the best solution of any subtree can have, or null if there is
     * none. With integer variables only, that is {@link Expression#getIntegerStep()} of the objective.
     * <p>
     * A continuous objective variable is accepted if it is implied integer at the optimum: improving the
     * objective moves it towards limits that are integral whenever the integer variables are. Its own bound
     * on that side must be integral, and so must the limit every constraint puts on it on that side, see
     * {@link #isIntegralLimit(ExpressionsBasedModel, Expression, int, BigDecimal, BigDecimal, Access1D)}.
     * Constraints that limit it only on the other side do not matter. Moving every such variable to its
     * nearest limit keeps a feasible solution feasible (only constraints on the other side change, and they
     * become slacker), does not make it worse, and puts its objective value on the lattice. So the best value
     * in any subtree is on the lattice, which is all that pruning and proving optimality need, even though
     * other solutions are not.
     * <p>
     * Typical is a makespan or maximum variable, minimised, that appears only in rows x ≥ (integer
     * expression).
     */
    private static BigDecimal getObjectiveStep(final ExpressionsBasedModel model, final Expression objective, final Access1D<BigDecimal> origin) {

        BigDecimal step = objective.getIntegerStep();
        if (step != null || objective.isAnyQuadraticFactorNonZero()) {
            return step;
        }

        boolean minimisation = model.getOptimisationSense() != Optimisation.Sense.MAX;
        byte[] improving = new byte[model.countVariables()];
        boolean continuous = false;
        int scale = Integer.MIN_VALUE;

        for (Entry<IntIndex, BigDecimal> entry : objective.getLinearEntrySet()) {
            int index = entry.getKey().index;
            BigDecimal weight = entry.getValue();
            if (weight.signum() != 0) {
                scale = Math.max(scale, weight.stripTrailingZeros().scale());
                Variable variable = model.getVariable(index);
                if (!variable.isInteger()) {
                    boolean increase = weight.signum() < 0 == minimisation;
                    BigDecimal bound = increase ? variable.getUpperLimit() : variable.getLowerLimit();
                    if (bound != null && !ModelStrategy.isIntegral(bound)) {
                        return null;
                    }
                    improving[index] = increase ? (byte) 1 : (byte) -1;
                    continuous = true;
                }
            }
        }

        if (!continuous || scale > 8) {
            return null;
        }

        BigInteger gcd = BigInteger.ZERO;
        for (Entry<IntIndex, BigDecimal> entry : objective.getLinearEntrySet()) {
            BigDecimal weight = entry.getValue();
            if (weight.signum() != 0) {
                gcd = gcd.gcd(weight.setScale(scale, RoundingMode.UNNECESSARY).unscaledValue());
            }
        }
        if (gcd.equals(BigInteger.ONE) && scale > 0) {
            return null;
        }

        if (!model.constraints().allMatch(constraint -> ModelStrategy.isLimitingIntegrally(model, constraint, improving, origin))) {
            return null;
        }

        return new BigDecimal(gcd, scale);
    }

    /**
     * Is the value this constraint limits the continuous variable {@code index} to integral whenever the
     * integer variables are? With {@code a} its coefficient and {@code b} the limit (less any constant), the
     * constraint must be linear, every other variable in it integer with a coefficient that is a multiple of
     * {@code a}, and {@code b} a multiple of {@code a}.
     */
    private static boolean isIntegralLimit(final ExpressionsBasedModel model, final Expression constraint, final int index, final BigDecimal coefficient,
            final BigDecimal limit, final Access1D<BigDecimal> origin) {

        if (constraint.isAnyQuadraticFactorNonZero()) {
            return false;
        }

        if (limit.subtract(constraint.evaluate(origin)).remainder(coefficient).signum() != 0) {
            return false;
        }

        for (Entry<IntIndex, BigDecimal> entry : constraint.getLinearEntrySet()) {
            int other = entry.getKey().index;
            BigDecimal value = entry.getValue();
            if (other != index && value.signum() != 0 && (!model.getVariable(other).isInteger() || value.remainder(coefficient).signum() != 0)) {
                return false;
            }
        }

        return true;
    }

    private static boolean isIntegral(final BigDecimal value) {
        return value.signum() == 0 || value.stripTrailingZeros().scale() <= 0;
    }

    /**
     * Does this constraint limit each continuous objective variable in it, on the side the objective pushes
     * it ({@code improving}: 1 up, -1 down, 0 not such a variable), to a value that is integral whenever the
     * integer variables are? A constraint without a limit on that side does not limit it at all.
     */
    private static boolean isLimitingIntegrally(final ExpressionsBasedModel model, final Expression constraint, final byte[] improving,
            final Access1D<BigDecimal> origin) {

        for (Entry<IntIndex, BigDecimal> entry : constraint.getLinearEntrySet()) {
            int index = entry.getKey().index;
            BigDecimal coefficient = entry.getValue();
            if (improving[index] != 0 && coefficient.signum() != 0) {
                boolean upper = improving[index] > 0 == coefficient.signum() > 0;
                BigDecimal limit = upper ? constraint.getUpperLimit() : constraint.getLowerLimit();
                if (limit != null && !ModelStrategy.isIntegralLimit(model, constraint, index, coefficient, limit, origin)) {
                    return false;
                }
            }
        }

        return true;
    }

    private Consumer<Optimisation.Result> myIncumbentListener = null;
    /**
     * One entry per integer variable, the entry is the global index of that integer variable
     */
    private final int[] myIndices;
    /**
     * The best objective value of any subtree is {@code myObjectiveOffset + k * myObjectiveUnit} for some
     * integer {@code k}; {@code myObjectiveUnit == 0} means the objective is not integral. See
     * {@link #getObjectiveStep(ExpressionsBasedModel, Expression, Access1D)}.
     */
    private final double myObjectiveOffset;
    private final double myObjectiveUnit;
    private final Optimisation.Sense myOptimisationSense;
    private final IntegerStrategy myStrategy;

    /**
     * Indicates if cut generation is turned on, or not. On by default. Algorithms can turn off when/if no
     * longer useful.
     */
    protected boolean cutting = true;

    protected ModelStrategy(final ExpressionsBasedModel model, final IntegerStrategy strategy) {

        myOptimisationSense = model.getOptimisationSense();

        myStrategy = strategy;

        List<Variable> integerVariables = model.getIntegerVariables();

        int nbIntegers = integerVariables.size();

        myIndices = new int[nbIntegers];
        for (int i = 0; i < nbIntegers; i++) {
            int globalIndex = model.indexOf(integerVariables.get(i));
            myIndices[i] = globalIndex;
        }

        Expression objective = model.objective();
        BigDecimal[] zeros = new BigDecimal[model.countVariables()];
        Arrays.fill(zeros, BigDecimal.ZERO);
        Access1D<BigDecimal> origin = Access1D.wrap(zeros);
        BigDecimal step = ModelStrategy.getObjectiveStep(model, objective, origin);
        if (step != null) {
            myObjectiveUnit = step.doubleValue();
            myObjectiveOffset = objective.evaluate(origin).doubleValue();
        } else {
            myObjectiveUnit = ZERO;
            myObjectiveOffset = ZERO;
        }
    }

    @Override
    public int countUniqueStrategies() {
        return myStrategy.countUniqueStrategies();
    }

    @Override
    public CutConfiguration getCutConfiguration() {
        return myStrategy.getCutConfiguration();
    }

    @Override
    public NumberContext getGapTolerance() {
        return myStrategy.getGapTolerance();
    }

    @Override
    public NumberContext getIntegralityTolerance() {
        return myStrategy.getIntegralityTolerance();
    }

    @Override
    public List<Comparator<NodeKey>> getWorkerPriorities(final int parallelism) {

        List<Comparator<NodeKey>> retVal = myStrategy.getWorkerPriorities(parallelism);

        for (int i = 0; i < retVal.size(); i++) {
            Comparator<NodeKey> prio = retVal.get(i);
            if (prio == NodeKey.MIN_OBJECTIVE || prio == NodeKey.MAX_OBJECTIVE) {
                if (myOptimisationSense == Optimisation.Sense.MIN) {
                    retVal.set(i, NodeKey.MIN_OBJECTIVE);
                } else if (myOptimisationSense == Optimisation.Sense.MAX) {
                    retVal.set(i, NodeKey.MAX_OBJECTIVE);
                }
            }
        }

        return retVal;
    }

    @Override
    public ModelStrategy newModelStrategy(final ExpressionsBasedModel model) {
        return myStrategy.newModelStrategy(model);
    }

    @Override
    public final String toString() {
        return Arrays.toString(myIndices);
    }

    /**
     * Absolute tolerance used when comparing an objective value to the lattice. Larger tolerances only make
     * the lattice rules more conservative (less pruning), never invalid.
     */
    private double latticeTolerance(final double value) {
        return Math.max(LATTICE_EPS * myObjectiveUnit, Math.max(LATTICE_NOISE_ABS, LATTICE_NOISE_REL * Math.abs(value)));
    }

    protected int countIntegerVariables() {
        return myIndices.length;
    }

    protected int getIndex(final int idx) {
        return myIndices[idx];
    }

    /**
     * Reset per-solve state. Called once per {@link IntegerSolver#solve(Optimisation.Result)} invocation,
     * before any node is processed. Any model-static state (e.g. per-variable seeds derived from the
     * objective) is established at construction; this hook is just for clearing observation counters and
     * restoring those seeds.
     */
    protected abstract void initialise();

    /**
     * Decide if cuts should be attempted at this node.
     */
    protected abstract boolean isCutRatherThanBranch(NodeKey nodeKey, int branchIntegerIndex, double variableValue, double nodeValue,
            Optimisation.Result bestResultSoFar);

    protected boolean isGoodEnough(final Result bestResultSoFar, final double relaxedNodeValue) {

        if (bestResultSoFar == null) {
            return true;
        }

        if (!Double.isFinite(relaxedNodeValue)) {
            return false;
        }

        double bestIntegerValue = bestResultSoFar.getValue();

        if (myObjectiveUnit > ZERO) {
            // No integer solution in this subtree can be strictly better than the incumbent
            double bound = this.toLatticeBound(relaxedNodeValue);
            double incumbent = this.toLatticeValue(bestIntegerValue);
            double tolerance = this.latticeTolerance(bestIntegerValue);
            if (myOptimisationSense == Sense.MAX ? bound <= incumbent + tolerance : bound >= incumbent - tolerance) {
                return false;
            }
        }

        if (!myStrategy.getGapTolerance().isDifferent(bestIntegerValue, relaxedNodeValue)) {
            return false;
        }

        if (myOptimisationSense == Sense.MIN && relaxedNodeValue < bestIntegerValue
                || myOptimisationSense == Sense.MAX && relaxedNodeValue > bestIntegerValue) {
            return true;
        }

        return false;
    }

    protected abstract void markInfeasible(NodeKey key, boolean found, double incumbentValue);

    /**
     * Called with each new incumbent – an integer solution better than any found before – one call at a time.
     * The key is the node it was found at, or null for a start solution (the variables' values when the solve
     * began). By default it passes the solution on to the incumbent listener, if there is one (see
     * {@link IntegerStrategy.ConfigurableStrategy#withIncumbentListener(Consumer)}); the pseudo-costs are
     * updated as nodes are solved, not here.
     */
    protected void markInteger(final NodeKey key, final Optimisation.Result result) {
        if (myIncumbentListener != null) {
            myIncumbentListener.accept(result);
        }
    }

    /**
     * Inject a pseudo-cost observation (e.g. from root strong-branching probes). Default: no-op, so custom
     * strategies are unaffected.
     *
     * @param idx         integer-variable index (same indexing as {@link #scoreBranch})
     * @param upper       true for up-branch (lower bound tightened), false for down-branch
     * @param observation degradation per unit displacement, same units as {@link #onNodeSolved}
     */
    protected void observeBranch(final int idx, final boolean upper, final double observation) {}

    /**
     * Called when cut generation produced no cuts.
     */
    protected abstract void onCutFailure();

    /**
     * Called when cut generation added at least one cut. The node is then solved again, with the cuts.
     */
    protected abstract void onCutSuccess(final NodeKey nodeKey);

    /**
     * Hook to update pseudo-costs after a node is solved.
     */
    protected abstract void onNodeSolved(NodeKey key, Optimisation.Result child, double childObj, boolean minimisation);

    protected abstract double scoreBranch(int idx, double distanceDown, double distanceUp, boolean found);

    /**
     * The spacing between attainable objective values when {@link #isObjectiveIntegral()}, otherwise 0.
     */
    double getObjectiveLatticeUnit() {
        return myObjectiveUnit;
    }

    /**
     * With an integral objective: true if no attainable objective value lies strictly between the dual bound
     * and the incumbent, so that the incumbent is proven optimal. Always false otherwise.
     */
    boolean isLatticeGapClosed(final double incumbentValue, final double dualBound) {

        if (myObjectiveUnit <= ZERO || !Double.isFinite(dualBound) || !Double.isFinite(incumbentValue)) {
            return false;
        }

        double bound = this.toLatticeBound(dualBound);
        double incumbent = this.toLatticeValue(incumbentValue);
        double gap = myOptimisationSense == Sense.MAX ? bound - incumbent : incumbent - bound;

        return gap < myObjectiveUnit - this.latticeTolerance(incumbentValue);
    }

    boolean isMinimisation() {
        return myOptimisationSense == Optimisation.Sense.MIN;
    }

    /**
     * @return true if the best objective value of every subtree lies on a known lattice: the objective is
     *         linear in integer variables and continuous variables that are implied integer at the optimum,
     *         see {@link #getObjectiveStep(ExpressionsBasedModel, Expression, Access1D)}
     */
    boolean isObjectiveIntegral() {
        return myObjectiveUnit > ZERO;
    }

    /**
     * Set by {@link IntegerStrategy.ConfigurableStrategy#newModelStrategy(ExpressionsBasedModel)}, see
     * {@link IntegerStrategy.ConfigurableStrategy#withIncumbentListener(Consumer)}.
     */
    void setIncumbentListener(final Consumer<Optimisation.Result> listener) {
        myIncumbentListener = listener;
    }

    /**
     * The best objective value an integer solution can attain given a relaxation bound: the relaxation value
     * rounded to the lattice, away from the incumbent's side (up when minimising, down when maximising).
     * Returns the input unchanged when the objective is not integral or the value is not finite.
     */
    double toLatticeBound(final double relaxedValue) {

        if (myObjectiveUnit <= ZERO || !Double.isFinite(relaxedValue)) {
            return relaxedValue;
        }

        double tolerance = this.latticeTolerance(relaxedValue);
        double rounded;
        if (myOptimisationSense == Sense.MAX) {
            rounded = Math.floor((relaxedValue + tolerance - myObjectiveOffset) / myObjectiveUnit);
        } else {
            rounded = Math.ceil((relaxedValue - tolerance - myObjectiveOffset) / myObjectiveUnit);
        }

        return rounded * myObjectiveUnit + myObjectiveOffset;
    }

    /**
     * An (incumbent) objective value, which carries LP noise, snapped to the nearest lattice point. Returns
     * the input unchanged when the objective is not integral or the value is not finite.
     */
    double toLatticeValue(final double value) {

        if (myObjectiveUnit <= ZERO || !Double.isFinite(value)) {
            return value;
        }

        return Math.rint((value - myObjectiveOffset) / myObjectiveUnit) * myObjectiveUnit + myObjectiveOffset;
    }

}
