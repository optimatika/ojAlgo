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

import static org.ojalgo.function.constant.PrimitiveMath.NaN;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.ojalgo.ProgrammingError;
import org.ojalgo.array.operation.COPY;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.structure.Access1D;
import org.ojalgo.type.ObjectPool;
import org.ojalgo.type.context.NumberContext;

public final class NodeKey implements Comparable<NodeKey> {

    static final class IntArrayPool extends ObjectPool<int[]> {

        private final int myArrayLength;

        IntArrayPool(final int arrayLength) {
            super();
            myArrayLength = arrayLength;
        }

        @Override
        protected int[] newObject() {
            return new int[myArrayLength];
        }

        @Override
        protected void reset(final int[] object) {
            // No need to do anything. All values explicitly set when reused.
        }

    }

    /**
     * At run time this will be replaced by either {@link NodeKey#MIN_OBJECTIVE} or
     * {@link NodeKey#MAX_OBJECTIVE} depending on the sense.
     */
    public static final Comparator<NodeKey> BEST_BOUND_SEARCH = (key1, key2) -> {
        ProgrammingError.throwForIllegalInvocation();
        return 0;
    };

    public static final Comparator<NodeKey> BREADTH_FIRST_SEARCH = Comparator.comparingInt((final NodeKey nk) -> nk.depth).thenComparingLong(nk -> nk.sequence);

    public static final Comparator<NodeKey> DEPTH_FIRST_SEARCH = Comparator.comparingInt((final NodeKey nk) -> -nk.depth).thenComparingLong(nk -> -nk.sequence);

    public static final Comparator<NodeKey> FIFO_SEQUENCE = Comparator.comparingLong((final NodeKey nk) -> nk.sequence);

    public static final Comparator<NodeKey> LARGE_DISPLACEMENT = Comparator.comparingDouble((final NodeKey nk) -> -nk.displacement);

    public static final Comparator<NodeKey> LIFO_SEQUENCE = Comparator.comparingLong((final NodeKey nk) -> -nk.sequence);

    /**
     * Largest (parent node) objective function value first, then the smallest depth, then the largest
     * displacement, then the smallest sequence number.
     */
    public static final Comparator<NodeKey> MAX_OBJECTIVE = Comparator.comparingDouble((final NodeKey nk) -> -nk.objective).thenComparingInt(nk -> nk.depth)
            .thenComparingDouble(nk -> -nk.displacement).thenComparingLong(nk -> nk.sequence);

    /**
     * Smallest (parent node) objective function value first, then the smallest depth, then the largest
     * displacement, then the smallest sequence number.
     */
    public static final Comparator<NodeKey> MIN_OBJECTIVE = Comparator.comparingDouble((final NodeKey nk) -> nk.objective).thenComparingInt(nk -> nk.depth)
            .thenComparingDouble(nk -> -nk.displacement).thenComparingLong(nk -> nk.sequence);

    public static final Comparator<NodeKey> SMALL_DISPLACEMENT = Comparator.comparingDouble((final NodeKey nk) -> nk.displacement);

    /**
     * How far outside this node's bounds a value of the relaxed solution may be, and still count as within
     * them, see {@link #isWithinBounds(Access1D, ModelStrategy)}.
     */
    private static final double BOUND_TOLERANCE = 1E-6;
    /**
     * Used for one thing only - to validate (log problems with) node solver results. Does not effect the
     * algorithm.
     */
    private static final NumberContext FEASIBILITY = NumberContext.of(8, 6);

    private static final BigDecimal INT_MAX = BigDecimal.valueOf(Integer.MAX_VALUE);

    private static final BigDecimal INT_MIN = BigDecimal.valueOf(Integer.MIN_VALUE);

    static final double MINIMUM_DISPLACEMENT = 1E-9;

    /**
     * Apply this node's bounds to a model variable, but only ever tightening: the node model may already
     * carry tighter bounds derived by presolve (together with rows marked redundant and variables fixed on
     * the strength of those bounds). Overwriting them with the node's looser bounds would leave the model
     * inconsistent, and the LP built from it would be missing constraints.
     *
     * @return true if any bound was changed
     */
    private static boolean tightenBounds(final Variable variable, final BigDecimal lower, final BigDecimal upper) {

        BigDecimal currentLower = variable.getLowerLimit();
        BigDecimal currentUpper = variable.getUpperLimit();

        boolean retVal = false;

        if (lower != null && (currentLower == null || lower.compareTo(currentLower) > 0)) {
            variable.lower(lower);
            retVal = true;
        }
        if (upper != null && (currentUpper == null || upper.compareTo(currentUpper) < 0)) {
            variable.upper(upper);
            retVal = true;
        }

        BigDecimal value = variable.getValue();
        if (value != null) {
            // Re-setting will ensure the new bounds are not violated
            variable.setValue(value);
        }

        return retVal;
    }

    /**
     * The node lower bound for a variable lower limit: {@link Integer#MIN_VALUE} (unbounded) when there is no
     * limit, or when it is not greater than {@link Integer#MIN_VALUE} or greater than
     * {@link Integer#MAX_VALUE}. The variable itself keeps its limit, node bounds only ever tighten it.
     */
    private static int toLowerBound(final BigDecimal limit) {
        if (limit != null && limit.compareTo(INT_MIN) > 0 && limit.compareTo(INT_MAX) <= 0) {
            return limit.intValue();
        } else {
            return Integer.MIN_VALUE;
        }
    }

    /**
     * The node upper bound for a variable upper limit: {@link Integer#MAX_VALUE} (unbounded) when there is no
     * limit, or when it is less than {@link Integer#MIN_VALUE} or not less than {@link Integer#MAX_VALUE}.
     * The variable itself keeps its limit, node bounds only ever tighten it.
     */
    private static int toUpperBound(final BigDecimal limit) {
        if (limit != null && limit.compareTo(INT_MIN) >= 0 && limit.compareTo(INT_MAX) < 0) {
            return limit.intValue();
        } else {
            return Integer.MAX_VALUE;
        }
    }

    /**
     * Branching on a variable at this value creates the bounds floor(value) and ceil(value). That is only
     * possible when both fit the node bounds, strictly between {@link Integer#MIN_VALUE} and
     * {@link Integer#MAX_VALUE}.
     */
    static boolean isBranchable(final double value) {
        return Integer.MIN_VALUE < value && value < Integer.MAX_VALUE;
    }

    /**
     * The root node, with the variables fixed that all constraints together imply can have only one value.
     *
     * @return null if there is no solution
     */
    static NodeKey newRoot(final ExpressionsBasedModel integerModel, final BoundPropagator propagator) {
        NodeKey retVal = new NodeKey(integerModel);
        return propagator.propagateRoot(retVal.myLowerBounds, retVal.myUpperBounds) ? retVal : null;
    }

    /**
     * How far have we branched from the root
     */
    public final int depth;
    /**
     * How much the branched on variable must be displaced because of the new constraint introduced with this
     * node (each node introduces precisely 1 new upper or lower bound).
     */
    public final double displacement;
    /**
     * The index of the branched on variable.
     */
    public final int index;
    /**
     * The objective function value of the parent node.
     */
    public final double objective;
    /**
     * Parent node sequence number.
     */
    public final long parent;
    /**
     * Node sequence number to keep track of in which order the nodes were created: 0 for the root, then 1, 2,
     * 3... within each solve.
     */
    public final long sequence;

    private final boolean myFeasible;
    private final IntArrayPool myIntArrayPool;
    private final int[] myLowerBounds;
    /**
     * Shared by all nodes of one solve (created with the root), not static, so that the sequence numbers –
     * and with them the hash codes – do not depend on what was solved before in the same JVM.
     */
    private final AtomicLong mySequenceGenerator;
    private final int[] myUpperBounds;
    private final boolean myUpperBranch;

    private NodeKey(final int[] lowerBounds, final int[] upperBounds, final long parentSequenceNumber, final int parentDepth, final int integerIndexBranchedOn,
            final double branchVariableDisplacement, final double parentObjectiveFunctionValue, final boolean upperBranch, final boolean feasible,
            final IntArrayPool pool, final AtomicLong sequenceGenerator) {

        super();

        sequence = sequenceGenerator.incrementAndGet();
        mySequenceGenerator = sequenceGenerator;

        myLowerBounds = lowerBounds;
        myUpperBounds = upperBounds;

        parent = parentSequenceNumber;
        depth = parentDepth + 1;
        index = integerIndexBranchedOn;
        displacement = Math.max(branchVariableDisplacement, MINIMUM_DISPLACEMENT);
        objective = parentObjectiveFunctionValue;

        myUpperBranch = upperBranch;
        myFeasible = feasible;

        myIntArrayPool = pool;
    }

    private NodeKey(final NodeKey source, final int[] lowerBounds, final int[] upperBounds) {

        super();

        sequence = source.sequence;

        myLowerBounds = lowerBounds;
        myUpperBounds = upperBounds;

        parent = source.parent;
        depth = source.depth;
        index = source.index;
        displacement = source.displacement;
        objective = source.objective;

        myUpperBranch = source.myUpperBranch;
        myFeasible = source.myFeasible;

        myIntArrayPool = source.myIntArrayPool;
        mySequenceGenerator = source.mySequenceGenerator;
    }

    NodeKey(final ExpressionsBasedModel integerModel) {

        super();

        sequence = 0L;
        mySequenceGenerator = new AtomicLong();

        List<Variable> integerVariables = integerModel.getIntegerVariables();
        int nbIntegerVariables = integerVariables.size();

        myIntArrayPool = new IntArrayPool(nbIntegerVariables);

        myLowerBounds = myIntArrayPool.borrow();
        myUpperBounds = myIntArrayPool.borrow();

        for (int i = 0; i < nbIntegerVariables; i++) {
            Variable variable = integerVariables.get(i);
            myLowerBounds[i] = NodeKey.toLowerBound(variable.getLowerLimit());
            myUpperBounds[i] = NodeKey.toUpperBound(variable.getUpperLimit());
        }

        parent = sequence;
        depth = 0;
        index = -1;
        displacement = NaN;
        objective = NaN;

        myUpperBranch = false;
        myFeasible = true;
    }

    @Override
    public int compareTo(final NodeKey ref) {
        return Long.compare(sequence, ref.sequence);
    }

    @Override
    public boolean equals(final Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof NodeKey other) || (sequence != other.sequence)) {
            return false;
        }
        return true;
    }

    @Override
    public int hashCode() {
        final int prime = 31;
        int result = 1;
        return prime * result + (int) (sequence ^ sequence >>> 32);
    }

    @Override
    public String toString() {

        StringBuilder retVal = new StringBuilder();

        retVal.append(sequence);
        retVal.append(' ');
        retVal.append('(');
        retVal.append(parent);
        retVal.append(')');
        retVal.append(' ');
        retVal.append(index);
        retVal.append('=');
        retVal.append(displacement);
        retVal.append(' ');
        retVal.append(objective);
        retVal.append(' ');
        retVal.append('[');

        if (myLowerBounds.length <= 100) {

            if (myLowerBounds.length > 0) {
                this.append(retVal, 0);
            }

            for (int i = 1; i < myLowerBounds.length; i++) {
                retVal.append(',');
                retVal.append(' ');
                this.append(retVal, i);
            }

        } else {

            retVal.append('.');
            retVal.append('.');
            retVal.append('.');
        }

        return retVal.append(']').toString();
    }

    private void append(final StringBuilder builder, final int idx) {
        builder.append(idx);
        builder.append('=');
        builder.append(myLowerBounds[idx]);
        builder.append('<');
        builder.append(myUpperBounds[idx]);
    }

    private NodeKey createBranch(final int[] lowerBounds, final int[] upperBounds, final int branchIntegerIndex, final double branchDisplacement,
            final double objVal, final boolean upperBranch, final BoundPropagator propagator, final BoundPropagator.Cutoff reducedCost) {

        boolean feasible = propagator.propagate(lowerBounds, upperBounds, branchIntegerIndex, reducedCost);

        return new NodeKey(lowerBounds, upperBounds, sequence, depth, branchIntegerIndex, branchDisplacement, objVal, upperBranch, feasible, myIntArrayPool,
                mySequenceGenerator);
    }

    private double feasible(final int idx, final double value, final boolean validate) {

        double feasibilityAdjusted = Math.min(Math.max(myLowerBounds[idx], value), myUpperBounds[idx]);

        if (validate && FEASIBILITY.isDifferent(feasibilityAdjusted, value)) {
            BasicLogger.error("Obviously infeasible value {}: {} <= {} <= {} @ {}", idx, myLowerBounds[idx], value, myUpperBounds[idx], this);
        }

        return feasibilityAdjusted;
    }

    long calculateTreeSize() {

        long retVal = 1L;

        for (int i = 0, limit = myLowerBounds.length; i < limit; i++) {
            retVal *= 1L + (myUpperBounds[i] - myLowerBounds[i]);
        }

        return retVal;
    }

    int[] copyLowerBounds() {
        return COPY.invoke(myLowerBounds, myIntArrayPool.borrow());
    }

    int[] copyUpperBounds() {
        return COPY.invoke(myUpperBounds, myIntArrayPool.borrow());
    }

    /**
     * The branch where the variable is at most its (fractional) value, rounded down. That's a new upper bound
     * for one variable, and whatever bounds that implies for the others – or that there is no solution, see
     * {@link #isFeasible()}.
     *
     * @param reducedCost This node's reduced cost row, propagated too, or null if there is none, see
     *                    {@link BoundPropagator#newReducedCostCutoff(java.util.function.IntToDoubleFunction, java.util.function.IntToDoubleFunction, double)}
     */
    NodeKey createLowerBranch(final int branchIntegerIndex, final double value, final double objVal, final BoundPropagator propagator,
            final BoundPropagator.Cutoff reducedCost) {

        int[] tmpLBs = this.copyLowerBounds();
        int[] tmpUBs = this.copyUpperBounds();

        int floorValue = (int) Math.floor(this.feasible(branchIntegerIndex, value, false));

        if (floorValue >= tmpUBs[branchIntegerIndex] && floorValue > tmpLBs[branchIntegerIndex]) {
            tmpUBs[branchIntegerIndex] = floorValue - 1;
        } else {
            tmpUBs[branchIntegerIndex] = floorValue;
        }

        return this.createBranch(tmpLBs, tmpUBs, branchIntegerIndex, value - floorValue, objVal, false, propagator, reducedCost);
    }

    /**
     * The branch where the variable is at least its (fractional) value, rounded up. That's a new lower bound
     * for one variable, and whatever bounds that implies for the others – or that there is no solution, see
     * {@link #isFeasible()}.
     *
     * @param reducedCost This node's reduced cost row, propagated too, or null if there is none, see
     *                    {@link BoundPropagator#newReducedCostCutoff(java.util.function.IntToDoubleFunction, java.util.function.IntToDoubleFunction, double)}
     */
    NodeKey createUpperBranch(final int branchIntegerIndex, final double value, final double objVal, final BoundPropagator propagator,
            final BoundPropagator.Cutoff reducedCost) {

        int[] tmpLBs = this.copyLowerBounds();
        int[] tmpUBs = this.copyUpperBounds();

        int ceilValue = (int) Math.ceil(this.feasible(branchIntegerIndex, value, false));

        if (ceilValue <= tmpLBs[branchIntegerIndex] && ceilValue < tmpUBs[branchIntegerIndex]) {
            tmpLBs[branchIntegerIndex] = ceilValue + 1;
        } else {
            tmpLBs[branchIntegerIndex] = ceilValue;
        }

        return this.createBranch(tmpLBs, tmpUBs, branchIntegerIndex, ceilValue - value, objVal, true, propagator, reducedCost);
    }

    void dispose() {
        myIntArrayPool.giveBack(myLowerBounds);
        myIntArrayPool.giveBack(myUpperBounds);
    }

    /**
     * Apply this node's bounds, of the variable at {@code idx}, to the model variable and the solver. A
     * variable that presolve has fixed is not in the solver, so an update would cause the solver to be
     * rebuilt. That's only done if the bounds of the model variable were changed.
     */
    void enforceBounds(final NodeSolver nodeSolver, final int idx, final ModelStrategy strategy) {

        int globalIndex = strategy.getIndex(idx);
        Variable variable = nodeSolver.getVariable(globalIndex);

        boolean changed = NodeKey.tightenBounds(variable, this.getLower(idx), this.getUpper(idx));

        if (!nodeSolver.isInPlaceBoundUpdateSafe()) {
            nodeSolver.reset();
        } else if (changed || nodeSolver.isInSolver(globalIndex)) {
            nodeSolver.update(variable);
        }
    }

    /**
     * Apply all of this node's bounds that differ from those of the other node, its parent
     */
    void enforceBounds(final NodeSolver nodeSolver, final NodeKey other, final ModelStrategy strategy) {
        for (int idx = 0, limit = myLowerBounds.length; idx < limit; idx++) {
            if (myLowerBounds[idx] != other.myLowerBounds[idx] || myUpperBounds[idx] != other.myUpperBounds[idx]) {
                this.enforceBounds(nodeSolver, idx, strategy);
            }
        }
    }

    boolean equals(final int[] lowerBounds, final int[] upperBounds) {
        if (!Arrays.equals(myLowerBounds, lowerBounds) || !Arrays.equals(myUpperBounds, upperBounds)) {
            return false;
        }
        return true;
    }

    BigDecimal getLower(final int idx) {

        int bound = myLowerBounds[idx];

        if (bound != Integer.MIN_VALUE) {
            return BigDecimal.valueOf(bound);
        } else {
            return null;
        }
    }

    /**
     * Lower bound on the integer variable at {@code idx} (integer-local index), as a double. The
     * {@link Integer#MIN_VALUE} sentinel for "unbounded" is mapped to {@link Double#NEGATIVE_INFINITY}.
     */
    double getLowerBound(final int idx) {
        int bound = myLowerBounds[idx];
        return bound != Integer.MIN_VALUE ? bound : Double.NEGATIVE_INFINITY;
    }

    double getMinimumDisplacement(final int idx, final double value) {

        double feasibleValue = this.feasible(idx, value, true);

        return Math.abs(feasibleValue - Math.rint(feasibleValue));
    }

    BigDecimal getUpper(final int idx) {

        int bound = myUpperBounds[idx];

        if (bound != Integer.MAX_VALUE) {
            return BigDecimal.valueOf(bound);
        } else {
            return null;
        }
    }

    /**
     * Upper bound on the integer variable at {@code idx} (integer-local index), as a double. The
     * {@link Integer#MAX_VALUE} sentinel for "unbounded" is mapped to {@link Double#POSITIVE_INFINITY}.
     */
    double getUpperBound(final int idx) {
        int bound = myUpperBounds[idx];
        return bound != Integer.MAX_VALUE ? bound : Double.POSITIVE_INFINITY;
    }

    /**
     * If not, the bound propagation found that there is no solution when this branch was created. It should
     * not be evaluated, and its bounds should not be used.
     */
    boolean isFeasible() {
        return myFeasible;
    }

    boolean isLowerBranch() {
        return !myUpperBranch;
    }

    boolean isUpperBranch() {
        return myUpperBranch;
    }

    /**
     * Are the integer variables within the bounds of this node? If it's the relaxed solution of the same node
     * before its bounds were tightened, it is then still that.
     */
    boolean isWithinBounds(final Access1D<?> solution, final ModelStrategy strategy) {
        for (int idx = 0; idx < myLowerBounds.length; idx++) {
            double value = solution.doubleValue(strategy.getIndex(idx));
            if (value < this.getLowerBound(idx) - BOUND_TOLERANCE || value > this.getUpperBound(idx) + BOUND_TOLERANCE) {
                return false;
            }
        }
        return true;
    }

    void setNodeState(final ExpressionsBasedModel model, final ModelStrategy strategy) {

        for (int idx = 0; idx < strategy.countIntegerVariables(); idx++) {

            BigDecimal lowerBound = this.getLower(idx);
            BigDecimal upperBound = this.getUpper(idx);

            NodeKey.tightenBounds(model.getVariable(strategy.getIndex(idx)), lowerBound, upperBound);
        }
    }

    /**
     * The same node with tighter bounds, and whatever bounds those imply for the other variables.
     *
     * @param lowerBounds Of the integer variables, what {@link #copyLowerBounds()} returned with some of them
     *                    tighter. Not to be used after this call.
     * @param upperBounds Of the integer variables, what {@link #copyUpperBounds()} returned with some of them
     *                    tighter. Not to be used after this call.
     * @return This node if no bound is tighter, null if there is no solution
     */
    NodeKey withTightened(final int[] lowerBounds, final int[] upperBounds, final BoundPropagator propagator) {

        boolean unchanged = this.equals(lowerBounds, upperBounds);

        if (unchanged || !propagator.propagate(lowerBounds, upperBounds, myLowerBounds, myUpperBounds)) {
            myIntArrayPool.giveBack(lowerBounds);
            myIntArrayPool.giveBack(upperBounds);
            return unchanged ? this : null;
        }

        return new NodeKey(this, lowerBounds, upperBounds);
    }

}
