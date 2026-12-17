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
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Predicate;

import org.ojalgo.concurrent.MultiviewSet;
import org.ojalgo.concurrent.ProcessingService;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.netio.CharacterRing;
import org.ojalgo.netio.CharacterRing.RingLogger;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.GenericSolver;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.optimisation.integer.IntegerStrategy.CutConfiguration;
import org.ojalgo.optimisation.integer.IntegerStrategy.RootCut;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.structure.Structure2D.IntRowColumn;
import org.ojalgo.type.CalendarDateDuration;
import org.ojalgo.type.TypeUtils;
import org.ojalgo.type.context.NumberContext;

public final class IntegerSolver extends GenericSolver {

    public static final class ModelIntegration extends ExpressionsBasedModel.Integration<IntegerSolver> {

        @Override
        public IntegerSolver build(final ExpressionsBasedModel model) {
            return IntegerSolver.make(model);
        }

        @Override
        public boolean isCapable(final ExpressionsBasedModel model) {
            return !model.isAnyConstraintQuadratic();
        }

        @Override
        protected Optimisation.Sense getSolverSense() {
            return null;
        }

    }

    /**
     * When a node is determined to be a leaf - no further branching - what was the reason?
     *
     * @author apete
     */
    static final class NodeStatistics {

        private final LongAdder myAbandoned = new LongAdder();
        /**
         * Not a leaf category: how many nodes were branched without being solved, see {@link #branched()}.
         */
        private final LongAdder myBranched = new LongAdder();
        private final LongAdder myExhausted = new LongAdder();
        private final LongAdder myInfeasible = new LongAdder();
        private final LongAdder myInteger = new LongAdder();
        /**
         * Not a leaf category: how many node problems were solved again from scratch, see {@link #retried()}.
         */
        private final LongAdder myRetried = new LongAdder();
        private final LongAdder myUnresolved = new LongAdder();

        @Override
        public String toString() {
            StringBuilder builder = new StringBuilder();
            builder.append("NodeStatistics [I=");
            builder.append(myInteger);
            builder.append(", E=");
            builder.append(myExhausted);
            builder.append(", S=");
            builder.append(myInfeasible);
            builder.append(", U=");
            builder.append(myUnresolved);
            builder.append(", A=");
            builder.append(myAbandoned);
            builder.append("; R=");
            builder.append(myRetried);
            builder.append(", B=");
            builder.append(myBranched);
            builder.append("]");
            return builder.toString();
        }

        /**
         * Node was created, and deferred, but then abandoned and never evaluated (sub/node problem never
         * solved).
         */
        boolean abandoned() {
            myAbandoned.increment();
            return true;
        }

        /**
         * Node problem could not be solved, but the node was branched anyway. Not a leaf: its subtree is
         * explored.
         */
        boolean branched() {
            myBranched.increment();
            return true;
        }

        long countBranchedNodes() {
            return myBranched.longValue();
        }

        long countEvaluatedNodes() {
            return myInteger.longValue() + myInfeasible.longValue() + myExhausted.longValue() + myUnresolved.longValue();
        }

        int countIntegerSolutions() {
            return myInteger.intValue();
        }

        long countRetriedNodes() {
            return myRetried.longValue();
        }

        long countSkippedNodes() {
            return myAbandoned.longValue();
        }

        long countTotalNodes() {
            return this.countEvaluatedNodes() + this.countSkippedNodes();
        }

        long countUnresolvedNodes() {
            return myUnresolved.longValue();
        }

        /**
         * Node evaluated, and solution not integer, but estimate NOT possible to find better integer
         * solution.
         */
        boolean exhausted() {
            myExhausted.increment();
            return true;
        }

        /**
         * Something that stops the whole search – such as an unbounded root problem.
         */
        boolean failed() {
            return false;
        }

        /**
         * Node problem infeasible
         */
        boolean infeasible() {
            myInfeasible.increment();
            return true;
        }

        /**
         * Integer solution found
         */
        boolean integer() {
            myInteger.increment();
            return true;
        }

        /**
         * Node problem neither optimal nor infeasible, and solved again from scratch – whatever the outcome
         * of that. Not a leaf: the node is then counted as whatever it turned out to be. A sign of trouble in
         * the LP solver, or with how it is used.
         */
        void retried() {
            myRetried.increment();
        }

        /**
         * Node problem could not be solved – neither optimal nor infeasible, also not when solved again from
         * scratch – and the node was not branched without a solution either, or a solved node could not be
         * branched. Its subtree is left unexplored, and the search continues with the other nodes.
         */
        boolean unresolved() {
            myUnresolved.increment();
            return true;
        }

    }

    public static final ModelIntegration INTEGRATION = new ModelIntegration();

    /**
     * Tolerance for accepting a node LP solution as an integer solution, and with which, if
     * {@link Optimisation.Options#validate}, the node LP solutions are validated (a node whose solution fails
     * that is pruned as infeasible), see
     * {@link #isFeasible(ExpressionsBasedModel, Access1D, boolean, BasicLogger)}: 8 significant digits,
     * absolute 0.5e-8 near zero, roughly the accuracy of the LP solutions. The default feasibility context
     * (12 digits) is tighter than that, so a returned solution can carry noise it would not accept; an LP
     * polish of the continuous part would remove it.
     */
    private static final NumberContext CANDIDATE_FEASIBILITY = NumberContext.of(8);
    /**
     * How long, in nanoseconds, a worker that found no node waits before it polls again, while other workers
     * are processing nodes.
     */
    private static final long IDLE_WAIT_NANOS = 50_000L;
    private static final int STRONG_BRANCH_CANDIDATES = 16;
    private static final double STRONG_BRANCH_INFEASIBLE_PENALTY = 10.0;
    /**
     * Nodes that could not be solved are branched anyway, but not if there are too many: at most 100, plus 1
     * for every 100 leaf nodes. If the LP solver fails for most node problems, branching them would end up
     * enumerating the integer solutions.
     */
    private static final long UNSOLVED_BRANCH_LIMIT = 100L;

    public static IntegerSolver make(final ExpressionsBasedModel model) {
        return new IntegerSolver(model);
    }

    public static IntegerSolver newSolver(final ExpressionsBasedModel model) {
        return INTEGRATION.build(model);
    }

    /**
     * {@code ceil(v)} bumped to {@code floor+1} for borderline values like {@code 1.0 - 1e-15} where
     * {@code Math.floor} and {@code Math.ceil} return the same integer.
     */
    private static long branchCeil(final double v, final long floor) {
        long c = (long) Math.ceil(v);
        return c == floor ? floor + 1 : c;
    }

    private static long branchFloor(final double v) {
        return (long) Math.floor(v);
    }

    /**
     * Disposes a node key, created during a dive, when it's no longer needed. Not the key the dive started
     * with – that is for the caller to dispose.
     */
    private static void disposeUnlessSame(final NodeKey nodeKey, final NodeKey inputKey) {
        if (nodeKey != inputKey) {
            nodeKey.dispose();
        }
    }

    /**
     * The node problem was neither solved to optimality nor shown infeasible: FEASIBLE, APPROXIMATE... or the
     * LP failed (FAILED, such as on a singular basis, UNBOUNDED while the root problem is not, or the root
     * problem not even valid). An unbounded root problem is not "unsolved" – it makes the model unbounded or
     * infeasible.
     */
    private static boolean isUnsolved(final Optimisation.Result nodeResult, final NodeKey nodeKey) {

        State state = nodeResult.getState();

        if (state.isOptimal() || state == State.UNBOUNDED && nodeKey.sequence == 0) {
            return false;
        }

        return !state.isFailure() || state == State.FAILED || state == State.UNBOUNDED || nodeKey.sequence == 0 && !state.isValid();
    }

    static void flush(final RingLogger buffer, final BasicLogger receiver) {
        if (buffer != null && receiver != null) {
            buffer.flush(receiver);
        }
    }

    private volatile Optimisation.Result myBestResultSoFar = null;
    /**
     * Set during solve() for logProgress to read; null otherwise.
     */
    private MultiviewSet<NodeKey>.PrioritisedView myBoundView = null;
    /**
     * Relaxation bound of the node each worker currently has checked out of {@link #myDeferredNodes} (or a
     * pessimistic placeholder while it is polling). Together with the deferred frontier this is the set of
     * open subtrees the global dual bound must cover.
     */
    private final ConcurrentHashMap<Thread, Double> myCheckedOutBounds = new ConcurrentHashMap<>();
    private final CutStatistics myCutStatistics;
    private final MultiviewSet<NodeKey> myDeferredNodes = new MultiviewSet<>();
    /**
     * Gap tolerance cached during solve() for logProgress; null otherwise.
     */
    private final NumberContext myGapTolerance;
    private final ExpressionsBasedModel myIntegerModel;
    /**
     * The best relaxation bound of the nodes that were being worked on when the search stopped – they're not
     * among the deferred nodes. See {@link #markInterrupted(double)}.
     */
    private volatile double myInterruptedBound;
    private final NodeStatistics myNodeStatistics = new NodeStatistics();
    private volatile boolean myOptimalityProven = false;
    private BoundPropagator myPropagator = null;
    /**
     * Set when the root problem, the LP relaxation, is unbounded. Then the model is either infeasible or
     * unbounded, see {@link #resolveUnboundedRelaxation(Optimisation.Result)}.
     */
    private volatile boolean myRelaxationUnbounded = false;
    private final Optimisation.Sense mySense;
    private final ModelStrategy myStrategy;
    /**
     * The best relaxation bound of the subtrees left unexplored because their node could not be solved, see
     * {@link #markUnresolved(double)}: positive infinity (when minimising) while there are none, negative
     * infinity if one of them had no bound. Part of the global dual bound.
     */
    private volatile double myUnresolvedBound;

    IntegerSolver(final ExpressionsBasedModel model) {

        super(model.options);

        myIntegerModel = model.simplify();
        mySense = myIntegerModel.getOptimisationSense();
        myUnresolvedBound = mySense == Optimisation.Sense.MIN ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;
        myInterruptedBound = myUnresolvedBound;
        myCutStatistics = new CutStatistics(mySense);
        myStrategy = options.integer().newModelStrategy(myIntegerModel);
        myGapTolerance = myStrategy.getGapTolerance();
    }

    @Override
    public String toString() {
        return TypeUtils.format("Solutions={} Nodes/Iterations={} {}", myNodeStatistics.countIntegerSolutions(), this.countIterations(),
                this.getBestResultSoFar());
    }

    /**
     * If {@code probeResult} happens to be integer-feasible (one bound tightening was enough to round the
     * relaxation to an integer point) and valid for the original model, accept it as a free incumbent. No-op
     * otherwise.
     */
    private void acceptIfIntegerFeasible(final Optimisation.Result probeResult, final double probeValue, final NodeKey rootNode) {
        if (this.identifyNonIntegerVariable(probeResult, rootNode, myStrategy) != -1) {
            return;
        }
        Optimisation.Result candidate = this.validIntegerCandidate(probeResult, myStrategy);
        if (candidate == null) {
            return;
        }
        Optimisation.Result integerResult = new Optimisation.Result(Optimisation.State.FEASIBLE, probeValue, candidate);
        this.markInteger(rootNode, integerResult, myStrategy);
    }

    /**
     * Adds the cuts of the root node that {@link CutConfiguration#inherited} accepts to the integer model, so
     * that all nodes (created from it later) have them. The others stay in the root's model, used only in its
     * dive. The propagator does not propagate them.
     */
    private void addToAllNodes(final List<RootCut> cuts) {
        Predicate<RootCut> inherited = myStrategy.getCutConfiguration().inherited;
        for (RootCut cut : cuts) {
            if (inherited.test(cut)) {
                Expression expression = cut.expression;
                Expression constraint = myIntegerModel.addExpression(expression.getName());
                expression.addTo(constraint, BigDecimal.ONE);
                constraint.lower(expression.getLowerLimit()).upper(expression.getUpperLimit());
            }
        }
    }

    /**
     * The best of two bounds on the objective value, the lowest when minimising. A bound that isn't known,
     * NaN, could be anything: the best possible.
     */
    private double bestBound(final double bound1, final double bound2) {
        if (Double.isNaN(bound1) || Double.isNaN(bound2)) {
            return mySense == Optimisation.Sense.MIN ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        }
        return mySense == Optimisation.Sense.MIN ? Math.min(bound1, bound2) : Math.max(bound1, bound2);
    }

    /**
     * The node problem could not be solved, so there is no solution to choose what to branch on from. The
     * node is branched anyway: on the variable with the smallest range, in the middle of it. The node
     * problems of the branches are different, and can most likely be solved. Both branches are deferred, with
     * the bound of this node. That way its subtree is explored, and optimality can still be proven.
     *
     * @return false if the node was not branched: the root, all integer variables are fixed (or unbounded),
     *         or it has been done too many times, see {@link #UNSOLVED_BRANCH_LIMIT}
     */
    private boolean branchUnsolved(final NodeKey nodeKey, final ModelStrategy strategy, final BoundPropagator propagator) {

        if (!Double.isFinite(nodeKey.objective)
                || myNodeStatistics.countBranchedNodes() >= UNSOLVED_BRANCH_LIMIT + myNodeStatistics.countTotalNodes() / UNSOLVED_BRANCH_LIMIT) {
            return false;
        }

        int branchIntegerIndex = -1;
        double smallestRange = Double.POSITIVE_INFINITY;
        for (int i = 0, limit = strategy.countIntegerVariables(); i < limit; i++) {
            double range = nodeKey.getUpperBound(i) - nodeKey.getLowerBound(i);
            if (range > ZERO && range < smallestRange) {
                branchIntegerIndex = i;
                smallestRange = range;
            }
        }

        if (branchIntegerIndex < 0) {
            return false;
        }

        double middle = Math.floor((nodeKey.getLowerBound(branchIntegerIndex) + nodeKey.getUpperBound(branchIntegerIndex)) / TWO) + HALF;

        NodeKey lowerBranch = this.dropIfInfeasible(nodeKey.createLowerBranch(branchIntegerIndex, middle, nodeKey.objective, propagator, null), strategy);
        NodeKey upperBranch = this.dropIfInfeasible(nodeKey.createUpperBranch(branchIntegerIndex, middle, nodeKey.objective, propagator, null), strategy);

        if (lowerBranch != null) {
            myDeferredNodes.add(lowerBranch);
        }
        if (upperBranch != null) {
            myDeferredNodes.add(upperBranch);
        }

        return myNodeStatistics.branched();
    }

    /**
     * A branch that the bound propagation found infeasible is not evaluated, or deferred. Otherwise it's as
     * any other infeasible node – the strategy needs to know about it to choose what to branch on.
     *
     * @return The branch, or null if it was dropped
     */
    private NodeKey dropIfInfeasible(final NodeKey branch, final ModelStrategy strategy) {

        if (branch.isFeasible()) {
            return branch;
        }

        Optimisation.Result incumbent = myBestResultSoFar;
        strategy.markInfeasible(branch, incumbent != null, incumbent != null ? incumbent.getValue() : Double.NaN);
        myNodeStatistics.infeasible();
        branch.dispose();

        return null;
    }

    /**
     * The dual bound when the search has ended: of the nodes waiting to be evaluated, those interrupted when
     * the search stopped, and those that could not be solved – with an integral objective rounded to the next
     * attainable value. Never better than the incumbent, which is the bound when the search was completed
     * (apart from what's pruned within the gap tolerance).
     */
    private double finalDualBound() {

        double[] retVal = { this.bestBound(myUnresolvedBound, myInterruptedBound) };

        myDeferredNodes.forEach(node -> retVal[0] = this.bestBound(retVal[0], node.objective));

        double bound = myStrategy.toLatticeBound(retVal[0]);
        Optimisation.Result incumbent = myBestResultSoFar;

        return incumbent != null ? this.bestBound(bound, incumbent.getValue()) : bound;
    }

    /**
     * Valid bound on the optimal integer objective: best relaxation bound over all open subtrees (deferred
     * frontier head + nodes currently checked out by workers + subtrees left unexplored because their node
     * could not be solved). A non-finite contribution could hide an arbitrarily good solution, so it
     * collapses the bound to the pessimistic value — we never declare optimality on incomplete information.
     * Without a view ordered by objective value, null when no worker uses one, the frontier is not known and
     * the bound is the pessimistic value.
     */
    private double globalDualBound(final MultiviewSet<NodeKey>.PrioritisedView boundView) {

        double pessimistic = mySense == Optimisation.Sense.MIN ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        double bound = mySense == Optimisation.Sense.MIN ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;

        if (boundView == null) {
            return pessimistic;
        }

        NodeKey head = boundView.peek();
        if (head != null) {
            if (!Double.isFinite(head.objective)) {
                return pessimistic;
            }
            bound = mySense == Optimisation.Sense.MIN ? Math.min(bound, head.objective) : Math.max(bound, head.objective);
        }

        for (Double checkedOut : myCheckedOutBounds.values()) {
            double value = checkedOut.doubleValue();
            if (!Double.isFinite(value)) {
                return pessimistic;
            }
            bound = mySense == Optimisation.Sense.MIN ? Math.min(bound, value) : Math.max(bound, value);
        }

        double unresolved = myUnresolvedBound;
        if (unresolved == pessimistic) {
            return pessimistic;
        }
        return mySense == Optimisation.Sense.MIN ? Math.min(bound, unresolved) : Math.max(bound, unresolved);
    }

    private boolean isOptimalityProven() {

        Optimisation.Result incumbent = myBestResultSoFar;
        if (incumbent == null) {
            return false;
        }

        double bound = this.globalDualBound(myBoundView);
        if (!Double.isFinite(bound)) {
            return false;
        }

        double incumbentValue = incumbent.getValue();

        if (myStrategy.isObjectiveIntegral()) {
            // With an integral objective the bound can be rounded to the next attainable value, and
            // optimality is proven as soon as no attainable value lies strictly between bound and incumbent
            if (myStrategy.isLatticeGapClosed(incumbentValue, bound)) {
                return true;
            }
            bound = myStrategy.toLatticeBound(bound);
            incumbentValue = myStrategy.toLatticeValue(incumbentValue);
        }

        double gap = Math.max(ZERO, mySense == Optimisation.Sense.MIN ? incumbentValue - bound : bound - incumbentValue);

        return gap <= myGapTolerance.error(incumbentValue);
    }

    /**
     * Could any of the subtrees left unexplored, because their node could not be solved, contain a better
     * solution than the incumbent? If so, the search is not complete.
     */
    private boolean isUnresolvedSubtreeOpen() {

        if (myNodeStatistics.countUnresolvedNodes() == 0L) {
            return false;
        }

        double bound = myUnresolvedBound;

        return !Double.isFinite(bound) || myStrategy.isGoodEnough(myBestResultSoFar, bound);
    }

    private void logBounds(final double bound) {
        if (myBestResultSoFar != null && Double.isFinite(bound)) {
            double inc = myBestResultSoFar.getValue();
            double absGap = Math.max(ZERO, mySense == Optimisation.Sense.MIN ? inc - bound : bound - inc);
            double relGap = Math.abs(inc) > ZERO ? absGap / Math.abs(inc) : absGap;
            this.log("\tincumbent={}, dualBound={}, absGap={}, relGap={}, tol={}", inc, bound, absGap, relGap, myGapTolerance.error(inc));
        } else {
            this.log("\tincumbent={}, dualBound={} (not closable yet)", myBestResultSoFar != null ? myBestResultSoFar.getValue() : "none",
                    Double.isFinite(bound) ? bound : "n/a");
        }
    }

    /**
     * The search stopped while this node, or one of its descendants, was being worked on. It's not among the
     * deferred nodes, but its subtree is not explored – the bound is remembered, for the final dual bound.
     *
     * @param bound The relaxation bound of the node, NaN if unknown
     */
    private synchronized void markInterrupted(final double bound) {
        myInterruptedBound = this.bestBound(myInterruptedBound, bound);
    }

    /**
     * A node that could not be solved (or branched): its subtree is left unexplored, but the search
     * continues. The bound is remembered, so that optimality is not claimed if that subtree could contain a
     * better solution.
     *
     * @param bound The best objective value the subtree could have: the node's relaxation bound, NaN if
     *              unknown
     */
    private synchronized boolean markUnresolved(final double bound) {
        myUnresolvedBound = this.bestBound(myUnresolvedBound, bound);
        return myNodeStatistics.unresolved();
    }

    private RingLogger newPrinter() {
        return options.validate || this.isLogProgress() ? CharacterRing.newRingLogger() : null;
    }

    /**
     * Process the root node before workers start. Solves the root LP, runs the strong-branching probe pass to
     * seed pseudo-costs, then delegates to {@link #compute} for the normal B&B flow.
     */
    private boolean processRoot(final NodeKey originalRootNode, final NodeSolver rootSolver, final RingLogger rootPrinter) {

        NodeKey rootNode = originalRootNode;

        try {

            Optimisation.Result rootResult = rootSolver.solve(this.getBestEstimate());

            if (rootResult.getState().isOptimal()) {
                Optimisation.Result rootResultWithCuts = rootSolver.generateCuts(myStrategy, myCutStatistics, true);
                if (rootResultWithCuts != null) {
                    rootResult = rootResultWithCuts;
                }
            }

            if (rootResult.getState().isOptimal() && rootSolver.isInPlaceBoundUpdateSafe()) {

                double rootValue = rootResult.getValue();

                int nbIntegers = myStrategy.countIntegerVariables();
                int[] candidates = new int[nbIntegers];
                double[] fract = new double[nbIntegers];
                int count = 0;
                for (int i = 0; i < nbIntegers; i++) {
                    double v = rootResult.doubleValue(myStrategy.getIndex(i));
                    double dn = v - Math.floor(v);
                    double disp = Math.min(dn, ONE - dn);
                    if (!myStrategy.getIntegralityTolerance().isZero(disp) && NodeKey.isBranchable(v)) {
                        candidates[count] = i;
                        fract[count] = disp;
                        count++;
                    }
                }

                if (count >= 2 * STRONG_BRANCH_CANDIDATES) {

                    // Partial selection sort: pull the K largest fractionalities to the front.
                    int K = Math.min(count, STRONG_BRANCH_CANDIDATES);
                    for (int k = 0; k < K; k++) {
                        int best = k;
                        for (int j = k + 1; j < count; j++) {
                            if (fract[j] > fract[best]) {
                                best = j;
                            }
                        }
                        if (best != k) {
                            int ti = candidates[k];
                            candidates[k] = candidates[best];
                            candidates[best] = ti;
                            double tf = fract[k];
                            fract[k] = fract[best];
                            fract[best] = tf;
                        }
                    }

                    for (int k = 0; k < K; k++) {

                        if (!this.isIterationAllowed()) {
                            break;
                        }

                        int ii = candidates[k];
                        int gi = myStrategy.getIndex(ii);
                        double v = rootResult.doubleValue(gi);

                        if (v < rootNode.getLowerBound(ii) || v > rootNode.getUpperBound(ii)) {
                            // Excluded by what an earlier probe implied
                            continue;
                        }

                        Variable variable = rootSolver.getVariable(gi);
                        double origLower = variable.getLowerLimit(false, NEGATIVE_INFINITY);
                        double origUpper = variable.getUpperLimit(false, POSITIVE_INFINITY);

                        long floorVal = IntegerSolver.branchFloor(v);
                        long ceilVal = IntegerSolver.branchCeil(v, floorVal);
                        double downDisp = Math.max(v - floorVal, NodeKey.MINIMUM_DISPLACEMENT);
                        double upDisp = Math.max(ceilVal - v, NodeKey.MINIMUM_DISPLACEMENT);

                        // Down probe: tighten upper to floor(v)
                        rootSolver.update(gi, origLower, floorVal);
                        Optimisation.Result downResult = rootSolver.solve(null);
                        boolean downOK = downResult.getState().isOptimal();
                        boolean downInfeasible = downResult.getState().isFailure() && downResult.getState() != State.FAILED
                                && downResult.getState() != State.UNBOUNDED;
                        if (downOK) {
                            double downLP = downResult.getValue();
                            double deg = Math.max(ZERO, mySense == Optimisation.Sense.MIN ? downLP - rootValue : rootValue - downLP);
                            myStrategy.observeBranch(ii, false, Math.max(deg, NodeKey.MINIMUM_DISPLACEMENT) / downDisp);
                            this.acceptIfIntegerFeasible(downResult, downLP, rootNode);
                        } else if (downInfeasible) {
                            myStrategy.observeBranch(ii, false, STRONG_BRANCH_INFEASIBLE_PENALTY / downDisp);
                        }

                        // Restore, then up probe: tighten lower to ceil(v)
                        rootSolver.update(gi, origLower, origUpper);
                        rootSolver.update(gi, ceilVal, origUpper);
                        Optimisation.Result upResult = rootSolver.solve(null);
                        boolean upOK = upResult.getState().isOptimal();
                        boolean upInfeasible = upResult.getState().isFailure() && upResult.getState() != State.FAILED && upResult.getState() != State.UNBOUNDED;
                        if (upOK) {
                            double upLP = upResult.getValue();
                            double deg = Math.max(ZERO, mySense == Optimisation.Sense.MIN ? upLP - rootValue : rootValue - upLP);
                            myStrategy.observeBranch(ii, true, Math.max(deg, NodeKey.MINIMUM_DISPLACEMENT) / upDisp);
                            this.acceptIfIntegerFeasible(upResult, upLP, rootNode);
                        } else if (upInfeasible) {
                            myStrategy.observeBranch(ii, true, STRONG_BRANCH_INFEASIBLE_PENALTY / upDisp);
                        }

                        // Restore root bounds in the solver
                        rootSolver.update(gi, origLower, origUpper);

                        // A probe that is neither optimal nor infeasible (FAILED, UNBOUNDED, APPROXIMATE...) proves
                        // nothing
                        if (downInfeasible && upInfeasible) {
                            rootSolver.dispose();
                            return myNodeStatistics.infeasible();
                        }

                        if (downInfeasible || upInfeasible) {

                            int[] lowerBounds = rootNode.copyLowerBounds();
                            int[] upperBounds = rootNode.copyUpperBounds();
                            if (downInfeasible) {
                                lowerBounds[ii] = Math.max(lowerBounds[ii], (int) ceilVal);
                            } else {
                                upperBounds[ii] = Math.min(upperBounds[ii], (int) floorVal);
                            }

                            NodeKey tightened = rootNode.withTightened(lowerBounds, upperBounds, myPropagator);

                            if (tightened == null) {
                                rootSolver.dispose();
                                return myNodeStatistics.infeasible();
                            }

                            if (tightened != rootNode) {
                                tightened.enforceBounds(rootSolver, rootNode, myStrategy);
                                IntegerSolver.disposeUnlessSame(rootNode, originalRootNode);
                                rootNode = tightened;
                            }
                        }
                    }

                    // Re-establish the root LP basis so the upcoming compute() call warm-starts cleanly.
                    rootResult = rootSolver.solve(null);
                }
            }

            this.addToAllNodes(rootSolver.getRootCuts(rootResult));

            return this.compute(rootNode, rootSolver, rootPrinter, myStrategy, myPropagator);

        } finally {
            if (rootNode != originalRootNode) {
                rootNode.dispose();
            }
        }
    }

    /**
     * With an unbounded LP relaxation the model is either infeasible or unbounded: it is unbounded if there
     * is an integer solution. If none has been found, a copy of the model without objective function is
     * solved to find one.
     *
     * @return UNBOUNDED with an integer solution, INFEASIBLE if there is none, or FAILED if that could not be
     *         determined
     */
    private Optimisation.Result resolveUnboundedRelaxation(final Optimisation.Result bestSolutionFound) {

        if (bestSolutionFound.getState().isFeasible()) {
            return bestSolutionFound.withState(State.UNBOUNDED);
        }

        Expression objective = myIntegerModel.objective();

        if (!objective.isAnyLinearFactorNonZero() && !objective.isAnyQuadraticFactorNonZero()) {
            return bestSolutionFound.withState(State.FAILED);
        }

        ExpressionsBasedModel feasibility = myIntegerModel.copy();
        for (Variable variable : feasibility.getVariables()) {
            variable.weight(null);
        }
        for (Expression expression : feasibility.getExpressions()) {
            expression.weight(null);
        }

        Optimisation.Result feasible = feasibility.minimise();

        if (feasible.getState().isFeasible()) {
            return new Optimisation.Result(State.UNBOUNDED, objective.evaluate(feasible).doubleValue(), feasible);
        } else if (feasible.getState() == State.INFEASIBLE) {
            return bestSolutionFound.withState(State.INFEASIBLE);
        } else {
            return bestSolutionFound.withState(State.FAILED);
        }
    }

    private Optimisation.Result snapIntegers(final Optimisation.Result relaxed, final ModelStrategy strategy) {

        int nbVars = relaxed.size();
        BigDecimal[] snapped = new BigDecimal[nbVars];

        for (int i = 0, limit = strategy.countIntegerVariables(); i < limit; i++) {
            int globalIndex = strategy.getIndex(i);
            snapped[globalIndex] = new BigDecimal(Math.rint(relaxed.doubleValue(globalIndex))); // Exact, and scale 0
        }

        for (int j = 0; j < nbVars; j++) {
            if (snapped[j] == null) {
                snapped[j] = BigDecimal.valueOf(relaxed.doubleValue(j));
            }
        }

        return relaxed.withSolution(Access1D.wrap(snapped));
    }

    /**
     * Is the violation of the limits too large, with {@link #CANDIDATE_FEASIBILITY}?
     *
     * @param value     The value compared to the limits
     * @param lower     The lower limit, negative infinity if none
     * @param upper     The upper limit, positive infinity if none
     * @param magnitude The size of what the value was computed from, the absolute sum of its terms, so that
     *                  the noise of computing it is tolerated
     */
    private static boolean isViolated(final double value, final double lower, final double upper, final double magnitude) {

        double scale = Math.max(magnitude, Math.abs(value));

        if (value < lower) {
            return lower - value > CANDIDATE_FEASIBILITY.error(Math.max(scale, Math.abs(lower)));
        } else if (value > upper) {
            return value - upper > CANDIDATE_FEASIBILITY.error(Math.max(scale, Math.abs(upper)));
        } else {
            return !Double.isFinite(value);
        }
    }

    /**
     * Does the point satisfy the model's variable limits, integrality and constraints, with
     * {@link #CANDIDATE_FEASIBILITY}? The error of a row is relative to the magnitude of the terms its value
     * is computed from, not only to its limit and value: a row with limit 0 is no more accurate than any
     * other. (Relative to the limit, as
     * {@link ExpressionsBasedModel#validate(Access1D, NumberContext, BasicLogger)}, a limit of 0 tolerates
     * only the absolute 0.5e-8. enigma has an equality to 0 with coefficients up to 8e5, and an activity of
     * -6.6e-9 made an integer solution of the optimal value an infeasible leaf; the solver then returned a
     * worse solution as optimal.) Never stricter than that validation.
     *
     * @param integral Whether the integer variables must have integer values – not for a node LP solution
     * @param appender Where the first violation found is described, or null
     */
    static boolean isFeasible(final ExpressionsBasedModel model, final Access1D<BigDecimal> point, final boolean integral, final BasicLogger appender) {

        List<Variable> variables = model.getVariables();

        if (point.count() != variables.size()) {
            if (appender != null) {
                appender.println("{} values for {} variables", point.count(), variables.size());
            }
            return false;
        }

        for (int i = 0, limit = variables.size(); i < limit; i++) {

            Variable variable = variables.get(i);
            double value = point.doubleValue(i);

            if (IntegerSolver.isViolated(value, variable.getLowerLimit(false, NEGATIVE_INFINITY), variable.getUpperLimit(false, POSITIVE_INFINITY), ZERO)) {
                if (appender != null) {
                    appender.println("{} ! {}", value, variable);
                }
                return false;
            }

            if (integral && variable.isInteger() && Math.abs(value - Math.rint(value)) > CANDIDATE_FEASIBILITY.error(value)) {
                if (appender != null) {
                    appender.println("{} ! Integer: {}", value, variable.getName());
                }
                return false;
            }
        }

        for (Expression expression : model.getExpressions()) {

            if (!expression.isConstraint()) {
                continue;
            }

            double magnitude = ZERO;

            for (Entry<IntIndex, BigDecimal> entry : expression.getLinearEntrySet()) {
                magnitude += Math.abs(entry.getValue().doubleValue() * point.doubleValue(entry.getKey().index));
            }

            for (Entry<IntRowColumn, BigDecimal> entry : expression.getQuadraticEntrySet()) {
                IntRowColumn key = entry.getKey();
                magnitude += Math.abs(entry.getValue().doubleValue() * point.doubleValue(key.row) * point.doubleValue(key.column));
            }

            double value = expression.evaluate(point).doubleValue();

            if (IntegerSolver.isViolated(value, expression.getLowerLimit(false, NEGATIVE_INFINITY), expression.getUpperLimit(false, POSITIVE_INFINITY),
                    magnitude)) {
                if (appender != null) {
                    appender.println("{} ! {}", value, expression);
                }
                return false;
            }
        }

        return true;
    }

    /**
     * A relaxation solution that passed the integrality test still carries LP-level noise (integer variables
     * at {@code 1.0000000000107}, row activities off their limits by 1e-11). The model's own feasibility
     * context ({@code options.feasibility}, 12 significant digits) is a relative 1e-11 test near a limit and
     * would discard genuine integer solutions for that noise, which turns the node into an infeasible leaf
     * and loses its subtree (22433, p0291). Candidates are therefore validated with
     * {@link #isFeasible(ExpressionsBasedModel, Access1D, boolean, BasicLogger)}, consistent with what the LP
     * delivers.
     * <p>
     * The point with its integer variables snapped to integers is tried first, and kept if it validates. It
     * is the cleaner point, and may validate when the relaxation solution does not.
     *
     * @return The validated candidate, or null if neither point is feasible
     */
    private Optimisation.Result validIntegerCandidate(final Optimisation.Result relaxed, final ModelStrategy strategy) {

        Optimisation.Result snapped = this.snapIntegers(relaxed, strategy);

        if (IntegerSolver.isFeasible(myIntegerModel, snapped, true, null)) {
            return snapped;
        }

        if (IntegerSolver.isFeasible(myIntegerModel, relaxed, true, null)) {
            return relaxed;
        }

        return null;
    }

    @Override
    protected Result doSolve(final Result kickStarter) {

        Result point = kickStarter != null ? kickStarter : myIntegerModel.getVariableValues();

        myStrategy.initialise();

        // Pre-warm the "objective as constraint" expression on myIntegerModel before workers spawn.
        // limitObjective(...) is called concurrently from compute() during search (for bound-objective
        // pruning); the first such call lazily mutates myExpressions, which races with concurrent
        // model.validate() iterations across other workers. Forcing creation here, single-threaded,
        // makes those later calls pure updates and removes the race.
        myIntegerModel.limitObjective(null, null);

        myPropagator = BoundPropagator.of(myIntegerModel, myStrategy);

        if (point != null && point.getState().isApproximate() && myIntegerModel.validate(point)) {
            // Must verify that it actually is an integer solution
            // The kickStarter may be user-supplied
            double value = myIntegerModel.objective().evaluate(point).doubleValue();
            if (Double.isFinite(value)) {
                this.markInteger(null, point.withState(Optimisation.State.FEASIBLE).withValue(value), myStrategy);
            }
        }

        NodeKey rootNode = NodeKey.newRoot(myIntegerModel, myPropagator);
        AtomicBoolean solverNormalExit;

        if (rootNode == null) {

            solverNormalExit = new AtomicBoolean(myNodeStatistics.infeasible());

        } else {

            ExpressionsBasedModel rootModel = myIntegerModel.snapshot();
            rootNode.setNodeState(rootModel, myStrategy);

            RingLogger rootPrinter = this.newPrinter();

            NodeSolver rootSolver = rootModel.prepare(mySense, NodeSolver::new);
            solverNormalExit = new AtomicBoolean(this.processRoot(rootNode, rootSolver, rootPrinter));

            rootNode.dispose();
        }

        Map<Comparator<NodeKey>, MultiviewSet<NodeKey>.PrioritisedView> views = new ConcurrentHashMap<>();

        List<Comparator<NodeKey>> workerPriorities = myStrategy.getWorkerPriorities(options.getParallelism());
        for (Comparator<NodeKey> workerPriority : workerPriorities) {
            MultiviewSet<NodeKey>.PrioritisedView view = views.computeIfAbsent(workerPriority, myDeferredNodes::newView);
            if (mySense == Optimisation.Sense.MIN && workerPriority == NodeKey.MIN_OBJECTIVE) {
                myBoundView = view;
            } else if (mySense == Optimisation.Sense.MAX && workerPriority == NodeKey.MAX_OBJECTIVE) {
                myBoundView = view;
            }
        }

        ProcessingService.INSTANCE.process(workerPriorities, workerPriority -> {

            boolean workerNormalExit = solverNormalExit.get();

            MultiviewSet<NodeKey>.PrioritisedView view = views.get(workerPriority);

            RingLogger nodePrinter = this.newPrinter();
            BoundPropagator propagator = myPropagator.newInstance();

            Thread worker = Thread.currentThread();
            Double pessimistic = Double.valueOf(mySense == Optimisation.Sense.MIN ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY);

            NodeKey node = null;
            try {
                // A worker that finds the queue empty keeps polling while other workers are processing nodes,
                // as those may add more
                while (workerNormalExit && solverNormalExit.get() && !myOptimalityProven && (!myDeferredNodes.isEmpty() || !myCheckedOutBounds.isEmpty())) {

                    // Registered as pessimistic before polling, so that no other worker can prove optimality
                    // in the window between this node leaving the queue and its bound being recorded.
                    myCheckedOutBounds.put(worker, pessimistic);

                    if ((node = view.poll()) != null) {

                        myCheckedOutBounds.put(worker, Double.valueOf(node.objective));

                        if (!this.isIterationAllowed()) {
                            this.markInterrupted(node.objective);
                            workerNormalExit = false;
                        } else if (this.isOptimalityProven()) {
                            this.markInterrupted(node.objective);
                            myOptimalityProven = true;
                        } else if (!myStrategy.isGoodEnough(myBestResultSoFar, node.objective)) {
                            workerNormalExit = myNodeStatistics.abandoned();
                        } else {
                            ExpressionsBasedModel nodeModel = myIntegerModel.snapshot();
                            node.setNodeState(nodeModel, myStrategy);
                            NodeSolver nodeSolver = nodeModel.prepare(mySense, NodeSolver::new);
                            workerNormalExit &= this.compute(node, nodeSolver, nodePrinter, myStrategy, propagator);
                        }

                        node.dispose();
                    }

                    myCheckedOutBounds.remove(worker);

                    if (node == null) {
                        LockSupport.parkNanos(IDLE_WAIT_NANOS);
                    }

                    if (!workerNormalExit) {
                        solverNormalExit.set(workerNormalExit);
                    }
                }
            } finally {
                myCheckedOutBounds.remove(worker);
            }
        });

        // The bound includes the deferred nodes
        double dualBound = this.finalDualBound();

        views.clear();
        myDeferredNodes.clear();
        myBoundView = null;

        if (this.isLogProgress()) {
            if (myOptimalityProven) {
                this.log("Incumbent proven optimal within gap tolerance - stopped early.");
            }
            this.logProgress(this.countIterations(), this.getClassSimpleName(), this.getDuration());
            this.logBounds(dualBound);
        }

        Optimisation.Result bestSolutionFound = this.getBestResultSoFar();

        if (myRelaxationUnbounded) {
            return this.resolveUnboundedRelaxation(bestSolutionFound);
        }

        // Complete: all subtrees explored or pruned, apart from any that could not be solved and might
        // contain a better solution (the early optimality proof already takes those into account)
        boolean complete = solverNormalExit.get() && (myOptimalityProven || !this.isUnresolvedSubtreeOpen());

        if (bestSolutionFound.getState().isFeasible()) {
            if (complete) {
                return bestSolutionFound.withState(State.OPTIMAL);
            } else {
                return bestSolutionFound.withState(State.FEASIBLE);
            }
        } else if (complete) {
            return bestSolutionFound.withState(State.INFEASIBLE);
        } else {
            return bestSolutionFound.withState(State.FAILED);
        }
    }

    protected Optimisation.Result getBestEstimate() {
        return new Optimisation.Result(Optimisation.State.APPROXIMATE, this.getBestResultSoFar());
    }

    protected Optimisation.Result getBestResultSoFar() {

        Result currentlyTheBest = myBestResultSoFar;

        if (currentlyTheBest != null) {
            return currentlyTheBest;
        }

        State tmpSate = State.INVALID;
        double tmpValue = mySense == Optimisation.Sense.MIN ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;
        MatrixStore<Double> tmpSolution = R064Store.FACTORY.makeZero(myIntegerModel.countVariables(), 1);

        return new Optimisation.Result(tmpSate, tmpValue, tmpSolution);
    }

    protected boolean isIterationNecessary() {

        if (myBestResultSoFar == null) {
            return true;
        }

        return this.countTime() < options.time_suffice && this.countIterations() < options.iterations_suffice;
    }

    @Override
    protected void logProgress(final int iterationsDone, final String classSimpleName, final CalendarDateDuration duration) {

        this.log("Done {} {} iterations in {} with {}", iterationsDone, classSimpleName, duration, myNodeStatistics);
        this.log("Cuts {}", myCutStatistics);
        if (myPropagator != null) {
            this.log("Propagation {}", myPropagator);
        }

        if (myBoundView != null) {
            this.logBounds(this.globalDualBound(myBoundView));
        }
    }

    protected synchronized void markInteger(final NodeKey key, final Optimisation.Result result, final ModelStrategy strategy) {

        if (this.isLogProgress()) {

            double low = Double.NEGATIVE_INFINITY;
            double high = Double.POSITIVE_INFINITY;

            if (key != null) {
                if (mySense == Optimisation.Sense.MIN) {
                    low = Math.max(low, key.objective);
                } else {
                    high = Math.min(high, key.objective);
                }
            }

            if (myBestResultSoFar != null) {
                if (mySense == Optimisation.Sense.MIN) {
                    high = Math.min(high, myBestResultSoFar.getValue());
                } else {
                    low = Math.max(low, myBestResultSoFar.getValue());
                }
            }

            this.log("[{}, {}] -> {}", low, high, result.toString());
            if (key != null) {
                this.log("\t @ {}", key);
            }
        }

        Optimisation.Result previouslyTheBest = myBestResultSoFar;

        if (previouslyTheBest == null) {
            myBestResultSoFar = result;
            state = Optimisation.State.FEASIBLE;
        } else if (mySense == Optimisation.Sense.MIN ? result.getValue() < previouslyTheBest.getValue() : result.getValue() > previouslyTheBest.getValue()) {
            myBestResultSoFar = result;
        }

        if (myBestResultSoFar != previouslyTheBest) {
            strategy.markInteger(key, myBestResultSoFar);
        }

        double bestValue = myBestResultSoFar.getValue();

        // Strict-improvement cutoff: any subsequent incumbent must improve by at least one ULP.
        // Tying the cutoff to the gap tolerance (incumbent ± myGapTolerance.error(incumbent)) was
        // observed to clamp branching-node LP relaxations near the incumbent, which then made
        // isOptimalityProven fire by construction rather than via genuine bound convergence. Gap-
        // aware early-stop is left entirely to isOptimalityProven; the cutoff just enforces
        // strict-improvement-via-LP-infeasibility. (No-op for QP MIPs - limitObjective doesn't
        // install constraints for quadratic objectives.)
        double nudge = Math.max(Math.ulp(bestValue), 1.0e-12);

        if (strategy.isObjectiveIntegral()) {
            // The next attainable objective value is a whole lattice unit away. (When the row is an integer
            // expression limitObjective's tightening rounds the limit to the lattice anyway; the slack
            // keeps that rounding from landing on the wrong side because of noise in bestValue. With
            // implied integer objective variables the row is not rounded, and the slack is negligible.)
            bestValue = strategy.toLatticeValue(bestValue);
            nudge = strategy.getObjectiveLatticeUnit() * (ONE - 1.0E-6);
        }

        if (mySense != Optimisation.Sense.MAX) {
            double limit = bestValue - nudge;
            if (Double.isFinite(limit)) {
                myPropagator.setObjectiveLimit(myIntegerModel.limitObjective(null, BigDecimal.valueOf(limit)));
            }
        } else {
            double limit = bestValue + nudge;
            if (Double.isFinite(limit)) {
                myPropagator.setObjectiveLimit(myIntegerModel.limitObjective(BigDecimal.valueOf(limit), null));
            }
        }
    }

    /**
     * Should validate the solver data/input/structue. Even "expensive" validation can be performed as the
     * method should only be called if {@linkplain org.ojalgo.optimisation.Optimisation.Options#validate} is
     * set to true. In addition to returning true or false the implementation should set the state to either
     * {@linkplain org.ojalgo.optimisation.Optimisation.State#VALID} or
     * {@linkplain org.ojalgo.optimisation.Optimisation.State#INVALID} (or possibly
     * {@linkplain org.ojalgo.optimisation.Optimisation.State#FAILED}). Typically the method should be called
     * at the very beginning of the solve-method.
     *
     * @return Is the solver instance valid?
     */
    protected boolean validate() {

        boolean retVal = true;
        state = State.VALID;

        try {

            if (!(retVal = myIntegerModel.validate())) {
                retVal = false;
                state = State.INVALID;
            }

        } catch (Exception cause) {

            retVal = false;
            state = State.FAILED;
        }

        return retVal;
    }

    /**
     * Evaluates a node and, as long as it's worthwhile, continues with one of its two branches – a dive. The
     * other branch is deferred, added to the nodes waiting to be evaluated. All nodes of the dive are solved
     * with the same node solver, which is updated from one to the next, and disposed when the dive ends.
     *
     * @param inputKey The first node of the dive, disposed by the caller. (The others are created, and
     *                 disposed, here.)
     * @return true unless the search should stop
     */
    boolean compute(final NodeKey inputKey, final NodeSolver nodeSolver, final RingLogger nodePrinter, final ModelStrategy strategy,
            final BoundPropagator propagator) {

        NodeKey nodeKey = inputKey;
        Optimisation.Result resultWithCuts = null; // When the node has just been solved again, with cuts

        try {

            for (boolean first = true;; first = false) {

                if (!first && !this.isIterationAllowed()) {
                    this.markInterrupted(nodeKey.objective);
                    nodeSolver.dispose();
                    return false;
                }

                if (myOptimalityProven) {
                    this.markInterrupted(nodeKey.objective);
                    nodeSolver.dispose();
                    return myNodeStatistics.abandoned();
                }

                if (nodePrinter != null && this.isLogDebug()) {
                    nodePrinter.println();
                    nodePrinter.println("Branch&Bound Node");
                    nodePrinter.println(nodeKey.toString());
                    nodePrinter.println(this.toString());
                }

                Optimisation.Result bestEstimate = this.getBestEstimate();
                Optimisation.Result nodeResult;

                if (resultWithCuts != null) {
                    nodeResult = resultWithCuts;
                    resultWithCuts = null;
                } else {
                    nodeResult = nodeSolver.solve(bestEstimate);
                }

                this.incrementIterationsCount();

                if (nodePrinter != null && this.isLogDebug()) {
                    nodePrinter.println("Node Result: {}", nodeResult);
                }

                if (IntegerSolver.isUnsolved(nodeResult, nodeKey)) {
                    // Before giving up on the node, solve it again from scratch: the solver rebuilt (from the
                    // node model, with its bounds and cuts) and solved cold
                    myNodeStatistics.retried();
                    nodeSolver.reset();
                    nodeResult = nodeSolver.solve(bestEstimate);

                    if (nodePrinter != null && this.isLogDebug()) {
                        nodePrinter.println("Node Result, solved again from scratch: {}", nodeResult);
                    }
                }

                if (nodeResult.getState() == State.UNBOUNDED && nodeKey.sequence == 0) {
                    if (nodePrinter != null && this.isLogDebug()) {
                        nodePrinter.println("Node problem unbounded - stop the search!");
                        IntegerSolver.flush(nodePrinter, myIntegerModel.options.logger_appender);
                    }

                    // Not all solvers return a solution when the state is UNBOUNDED
                    boolean anySolution = nodeResult.size() == myIntegerModel.countVariables();

                    if (anySolution && this.identifyNonIntegerVariable(nodeResult, nodeKey, strategy) < 0) {
                        Optimisation.Result integerCandidate = this.validIntegerCandidate(nodeResult, strategy);
                        if (integerCandidate != null) {
                            this.markInteger(nodeKey, new Optimisation.Result(State.FEASIBLE, nodeResult.getValue(), integerCandidate), strategy);
                        }
                    }

                    myRelaxationUnbounded = true;
                    nodeSolver.dispose();
                    return myNodeStatistics.failed();
                }

                if (!nodeResult.getState().isOptimal()) {
                    if (nodePrinter != null && this.isLogDebug()) {
                        nodePrinter.println("Failed to solve node problem - stop this branch!");
                        IntegerSolver.flush(nodePrinter, myIntegerModel.options.logger_appender);
                    }

                    nodeSolver.dispose();
                    if (IntegerSolver.isUnsolved(nodeResult, nodeKey)) {
                        // Not solved, also not from scratch: the node can neither be bounded nor pruned. Branch it
                        // without a solution or, if that's not possible, leave its subtree unexplored, with the
                        // node's bound remembered. Then continue with the other nodes.
                        return this.branchUnsolved(nodeKey, strategy, propagator) || this.markUnresolved(nodeKey.objective);
                    }
                    double incumbentValue = myBestResultSoFar != null ? myBestResultSoFar.getValue() : Double.NaN;
                    strategy.markInfeasible(nodeKey, myBestResultSoFar != null, incumbentValue);
                    return myNodeStatistics.infeasible();
                }

                if (nodePrinter != null && this.isLogDebug()) {
                    nodePrinter.println("Node solved to optimality!");
                }

                if (options.validate && !nodeSolver.isFeasible(nodeResult, nodePrinter)) {
                    // This should not be possible. There is a bug somewhere.
                    if (nodePrinter != null) {
                        nodePrinter.println("Node solution marked as OPTIMAL, but is actually INVALID/INFEASIBLE/FAILED. Stop this branch!");
                        nodePrinter.println("Integer indices: {}", strategy);
                        nodePrinter.println("Lower bounds: {}", Arrays.toString(nodeKey.copyLowerBounds()));
                        nodePrinter.println("Upper bounds: {}", Arrays.toString(nodeKey.copyUpperBounds()));
                    }

                    IntegerSolver.flush(nodePrinter, myIntegerModel.options.logger_appender);

                    /*
                     * Used to mark this as a failure since it happened because of problems with the linear
                     * solver, but now could be just that the updated solver instance did not recognise that
                     * it had become infeasible due to integer rounding on the constraints. (The LP solver
                     * simply doesn't know it's actually solving a MIP.) Something model pre-solving would
                     * probably have caught. Marking as failure will stop the overall solver process, which is
                     * not what we want (if this is just an infeasible node). Therefore we'll mark it as
                     * infeasible.
                     */
                    return myNodeStatistics.infeasible();
                }

                // The solver now reports the objective value in model space (un-scaled, with the objective constant
                // and presolve-fixed contributions folded in), so the node value can be read directly rather than
                // re-evaluating the model objective at the solution.
                double nodeValue = nodeResult.getValue();
                strategy.onNodeSolved(nodeKey, nodeResult, nodeValue, mySense == Optimisation.Sense.MIN);

                // The node's reduced costs as a row, propagated when its branches are derived – in addition to
                // fixing (and propagating) the node itself, see fixByReducedCost(..). Now, while the reduced costs
                // are those of this solve: fixing by reduced cost updates the node solver.
                BoundPropagator.Cutoff reducedCost = nodeSolver.isInPlaceBoundUpdateSafe()
                        ? this.newReducedCostCutoff(nodeSolver, nodeResult, nodeValue, propagator)
                        : null;

                if (nodeSolver.isInPlaceBoundUpdateSafe()) {
                    if (myBestResultSoFar != null) {
                        NodeKey tightened = this.fixByReducedCost(nodeKey, nodeSolver, nodeResult, nodeValue, strategy, propagator);
                        if (tightened == null) {
                            if (nodePrinter != null && this.isLogDebug()) {
                                nodePrinter.println("No better solutions, by reduced cost - stop this branch!");
                                IntegerSolver.flush(nodePrinter, myIntegerModel.options.logger_appender);
                            }
                            nodeSolver.dispose();
                            return myNodeStatistics.exhausted();
                        }
                        if (tightened != nodeKey) {
                            tightened.enforceBounds(nodeSolver, nodeKey, strategy);
                            IntegerSolver.disposeUnlessSame(nodeKey, inputKey);
                            nodeKey = tightened;
                            if (!nodeKey.isWithinBounds(nodeResult, strategy)) {
                                if (nodePrinter != null && this.isLogDebug()) {
                                    nodePrinter.println("Node solution excluded, by reduced cost - solve it again!");
                                }
                                continue;
                            }
                        }
                    } else {
                        this.tryRounding(nodeKey, nodeResult, strategy);
                    }
                }

                int branchIntegerIndex = this.identifyNonIntegerVariable(nodeResult, nodeKey, strategy);

                if (branchIntegerIndex == -1) {
                    if (nodePrinter != null && this.isLogDebug()) {
                        nodePrinter.println("Integer solution! Store it among the others, and stop this branch!");
                    }

                    Optimisation.Result integerCandidate = this.validIntegerCandidate(nodeResult, strategy);

                    if (integerCandidate == null) {
                        if (nodePrinter != null && this.isLogDebug()) {
                            nodePrinter.println("Candidate integer solution is infeasible for the original model. Discarding.");
                            IntegerSolver.flush(nodePrinter, myIntegerModel.options.logger_appender);
                        }
                        double incumbentValue = myBestResultSoFar != null ? myBestResultSoFar.getValue() : Double.NaN;
                        strategy.markInfeasible(nodeKey, myBestResultSoFar != null, incumbentValue);
                        nodeSolver.dispose();
                        return myNodeStatistics.infeasible();
                    }

                    Optimisation.Result tmpIntegerSolutionResult = new Optimisation.Result(Optimisation.State.FEASIBLE, nodeValue, integerCandidate);

                    this.markInteger(nodeKey, tmpIntegerSolutionResult, strategy);

                    if (nodePrinter != null && this.isLogDebug()) {
                        nodePrinter.println(this.getBestResultSoFar().toString());
                        BasicLogger.debug();
                        BasicLogger.debug(this.toString());
                        // BasicLogger.debug(DaemonPoolExecutor.INSTANCE.toString());
                        IntegerSolver.flush(nodePrinter, myIntegerModel.options.logger_appender);
                    }

                    nodeSolver.dispose();
                    return myNodeStatistics.integer();

                }
                if (nodePrinter != null && this.isLogDebug()) {
                    nodePrinter.println("Not an Integer Solution: " + nodeValue);
                }

                double variableValue = nodeResult.doubleValue(strategy.getIndex(branchIntegerIndex));

                if (!strategy.isGoodEnough(myBestResultSoFar, nodeValue)) {
                    if (nodePrinter != null && this.isLogDebug()) {
                        nodePrinter.println("Can't find better integer solutions - stop this branch!");
                        IntegerSolver.flush(nodePrinter, myIntegerModel.options.logger_appender);
                    }

                    nodeSolver.dispose();
                    return myNodeStatistics.exhausted();
                }
                if (nodePrinter != null && this.isLogDebug()) {
                    nodePrinter.println("Still hope, branching on {} @ {} >>> {}", branchIntegerIndex, variableValue,
                            nodeSolver.getVariable(strategy.getIndex(branchIntegerIndex)));
                    IntegerSolver.flush(nodePrinter, myIntegerModel.options.logger_appender);
                }

                if (!nodeSolver.isCutRoundDone() && strategy.isCutRatherThanBranch(nodeKey, branchIntegerIndex, variableValue, nodeValue, myBestResultSoFar)) {
                    resultWithCuts = nodeSolver.generateCuts(strategy, myCutStatistics, nodeKey.depth == 0);
                    if (resultWithCuts != null) {
                        strategy.onCutSuccess(nodeKey);
                        continue; // Evaluate it again, with the cuts
                    } else {
                        strategy.onCutFailure();
                    }
                }

                // A variable that is fixed should have that value. Then the solver doesn't respect the bounds, and
                // branching would make no difference.
                boolean fixed = nodeKey.getLowerBound(branchIntegerIndex) >= nodeKey.getUpperBound(branchIntegerIndex);

                if (fixed || !NodeKey.isBranchable(variableValue)) {
                    if (nodePrinter != null && this.isLogDebug()) {
                        nodePrinter.println("Can't branch on {} @ {} - fixed, or outside the int range. Stop this branch!", branchIntegerIndex, variableValue);
                        IntegerSolver.flush(nodePrinter, myIntegerModel.options.logger_appender);
                    }
                    nodeSolver.dispose();
                    return this.markUnresolved(nodeValue);
                }

                NodeKey lowerBranch = this.dropIfInfeasible(nodeKey.createLowerBranch(branchIntegerIndex, variableValue, nodeValue, propagator, reducedCost),
                        strategy);
                NodeKey upperBranch = this.dropIfInfeasible(nodeKey.createUpperBranch(branchIntegerIndex, variableValue, nodeValue, propagator, reducedCost),
                        strategy);

                NodeKey continued;
                NodeKey deferred;
                if (upperBranch == null || lowerBranch != null && lowerBranch.displacement < upperBranch.displacement) {
                    continued = lowerBranch;
                    deferred = upperBranch;
                } else {
                    continued = upperBranch;
                    deferred = lowerBranch;
                }

                if (deferred != null) {
                    myDeferredNodes.add(deferred);
                }

                if (continued == null) {
                    if (nodePrinter != null && this.isLogDebug()) {
                        nodePrinter.println("Neither branch has a solution - stop this branch!");
                        IntegerSolver.flush(nodePrinter, myIntegerModel.options.logger_appender);
                    }
                    nodeSolver.dispose();
                    return true;
                }

                continued.enforceBounds(nodeSolver, nodeKey, strategy);

                IntegerSolver.disposeUnlessSame(nodeKey, inputKey);
                nodeKey = continued;
            }

        } finally {
            IntegerSolver.disposeUnlessSame(nodeKey, inputKey);
        }
    }

    /**
     * With the reduced costs and the incumbent: in any better solution a variable can't be too far from the
     * bound it has in the relaxed solution. What that implies for the other variables is propagated. That may
     * exclude the relaxed solution, then the node needs to be solved again.
     *
     * @return The same node, with tighter bounds if any was found, or null if there is no better solution
     */
    NodeKey fixByReducedCost(final NodeKey nodeKey, final NodeSolver nodeSolver, final Optimisation.Result nodeResult, final double nodeValue,
            final ModelStrategy strategy, final BoundPropagator propagator) {

        double incumbentValue = myBestResultSoFar.getValue();
        double gap = mySense == Optimisation.Sense.MIN ? incumbentValue - nodeValue : nodeValue - incumbentValue;

        if (gap <= ZERO) {
            return nodeKey;
        }

        int[] lowerBounds = nodeKey.copyLowerBounds();
        int[] upperBounds = nodeKey.copyUpperBounds();

        for (int i = 0, limit = strategy.countIntegerVariables(); i < limit; i++) {

            double lower = nodeKey.getLowerBound(i);
            double upper = nodeKey.getUpperBound(i);

            if (lower < upper) {

                int globalIndex = strategy.getIndex(i);
                double absRC = Math.abs(nodeSolver.getReducedGradient(globalIndex));

                if (absRC > ZERO) {

                    double value = nodeResult.doubleValue(globalIndex);
                    double maxSteps = Math.floor(gap / absRC);

                    if (maxSteps < upper - lower) {
                        if (Math.abs(value - lower) < HALF) {
                            if (lower + maxSteps < upperBounds[i]) {
                                upperBounds[i] = (int) (lower + maxSteps);
                            }
                        } else if ((Math.abs(value - upper) < HALF) && (upper - maxSteps > lowerBounds[i])) {
                            lowerBounds[i] = (int) (upper - maxSteps);
                        }
                    }
                }
            }
        }

        return nodeKey.withTightened(lowerBounds, upperBounds, propagator);
    }

    CutStatistics getCutStatistics() {
        return myCutStatistics;
    }

    /**
     * Should return the index of the (best) integer variable to branch on. Returning a negative index means
     * an integer solution has been found (no further branching). Does NOT return a global variable index -
     * it's the index among the integer variable. A variable with a value that can not be branched on (see
     * {@link NodeKey#isBranchable(double)}) is returned only if there is no other candidate.
     */
    int identifyNonIntegerVariable(final Optimisation.Result nodeResult, final NodeKey nodeKey, final ModelStrategy strategy) {

        int retVal = -1;
        int notBranchable = -1;

        double comparableScore = ZERO;
        double maxComparable = ZERO;

        for (int i = 0, limit = strategy.countIntegerVariables(); i < limit; i++) {

            int globalIndex = strategy.getIndex(i);

            double value = nodeResult.doubleValue(globalIndex);

            double distanceDown = value - Math.floor(value); // in [0,1)
            double distanceUp = ONE - distanceDown; // in [0,1)
            double displacement = Math.min(distanceDown, distanceUp); // [0,0.5]

            if (strategy.getIntegralityTolerance().isZero(displacement)) {
                continue;
            }

            if (!NodeKey.isBranchable(value)) {
                notBranchable = i;
                continue;
            }

            comparableScore = strategy.scoreBranch(i, distanceDown, distanceUp, myBestResultSoFar != null);

            if (comparableScore > maxComparable) {
                retVal = i;
                maxComparable = comparableScore;
            }
        }

        return retVal >= 0 ? retVal : notBranchable;
    }

    /**
     * The node's reduced cost row, to be propagated when its branches are derived. Should be called before
     * the node solver is updated (the reduced costs are those of the latest solve).
     *
     * @return null if there is no incumbent, or no row
     */
    BoundPropagator.Cutoff newReducedCostCutoff(final NodeSolver nodeSolver, final Optimisation.Result nodeResult, final double nodeValue,
            final BoundPropagator propagator) {

        Optimisation.Result incumbent = myBestResultSoFar;

        if (incumbent == null) {
            return null;
        }

        double incumbentValue = incumbent.getValue();
        double gap = mySense == Optimisation.Sense.MIN ? incumbentValue - nodeValue : nodeValue - incumbentValue;

        if ((gap <= ZERO)) {
            return null;
        }

        return propagator.newReducedCostCutoff(j -> nodeSolver.getReducedGradient(j), j -> nodeResult.doubleValue(j), gap);
    }

    void tryRounding(final NodeKey nodeKey, final Optimisation.Result nodeResult, final ModelStrategy strategy) {

        int nbVars = nodeResult.size();
        int nbInts = strategy.countIntegerVariables();

        BigDecimal[] rounded = new BigDecimal[nbVars];

        for (int i = 0; i < nbInts; i++) {
            int globalIndex = strategy.getIndex(i);
            double value = nodeResult.doubleValue(globalIndex);
            double lower = nodeKey.getLowerBound(i);
            double upper = nodeKey.getUpperBound(i);
            double intValue = Math.min(upper, Math.max(lower, Math.rint(value)));
            double distance = Math.abs(intValue - value);
            if (Double.isNaN(distance) || distance > QUARTER) {
                // Too far, or not a number (a NaN value, or an infinite one with no bound to round it to)
                return;
            }
            rounded[globalIndex] = new BigDecimal(intValue); // Exact, and scale 0
        }

        if (nbVars > nbInts) {
            for (int j = 0; j < nbVars; j++) {
                if (rounded[j] == null) {
                    double value = nodeResult.doubleValue(j);
                    if (!Double.isFinite(value)) {
                        return;
                    }
                    rounded[j] = BigDecimal.valueOf(value);
                }
            }
        }

        Access1D<BigDecimal> candidate = nodeResult.withSolution(Access1D.wrap(rounded));

        if (myIntegerModel.validate(candidate)) {
            double objectiveValue = myIntegerModel.objective().evaluate(candidate).doubleValue();
            Optimisation.Result integerResult = new Optimisation.Result(Optimisation.State.FEASIBLE, objectiveValue, candidate);
            this.markInteger(nodeKey, integerResult, strategy);
        }
    }
}
