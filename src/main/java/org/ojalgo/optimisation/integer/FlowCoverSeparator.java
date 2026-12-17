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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.optimisation.integer.IntegerStrategy.CutType;
import org.ojalgo.optimisation.integer.NodeSolver.CutRound;
import org.ojalgo.structure.Structure1D.IntIndex;

/**
 * Generates single-node flow cover cuts for models with variable upper bound (VUB) structure.
 * <p>
 * Detects constraints of the form {@code x - M*y <= 0} where y is binary, and the flow-conservation
 * equalities, with a demand, that the x are part of. The arcs into such a node bring the demand and whatever
 * leaves the node again, and nothing more. That gives inequalities that replace the big-M capacity with the
 * demand – for one arc at a time, and for several arcs into the same node jointly.
 * <p>
 * An arc between two nodes is in the equalities of both. It's an inflow with a demand to cover in one of
 * them, at most, unless the arc goes from a node with a supply to a node with a demand. (A supply is a demand
 * with the direction of the arcs reversed.)
 */
final class FlowCoverSeparator extends NodeSolver.Separator {

    /**
     * A node with a demand: sum(inflows) - sum(outflows) = demand, where the demand is positive and all flows
     * are non-negative.
     */
    static final class DemandNode {

        /**
         * The inflow arcs with a VUB constraint where the big-M is larger than the demand
         */
        final List<VUBArc> arcs;
        final BigDecimal demand;
        /**
         * The same arcs grouped by their binary variable – each flow variable in one group only, also if it
         * has VUB constraints with several binary variables.
         */
        final List<VUBGroup> groups;
        final List<FlowArc> inflows;
        final List<FlowArc> outflows;

        DemandNode(final BigDecimal demand, final List<FlowArc> inflows, final List<FlowArc> outflows, final List<VUBArc> arcs) {

            super();

            this.demand = demand;
            this.inflows = inflows;
            this.outflows = outflows;
            this.arcs = arcs;

            Map<Integer, VUBGroup> groupsByBinary = new LinkedHashMap<>();
            Set<Integer> grouped = new HashSet<>();
            for (VUBArc arc : arcs) {
                if (grouped.add(arc.x)) {
                    groupsByBinary.computeIfAbsent(arc.y, VUBGroup::new).flows.add(arc.x);
                }
            }
            groups = new ArrayList<>(groupsByBinary.values());
        }

    }

    static final class FlowArc {

        /**
         * The absolute value of the coefficient in the flow-conservation equality
         */
        final BigDecimal coefficient;
        final int index;

        FlowArc(final int index, final BigDecimal coefficient) {
            super();
            this.index = index;
            this.coefficient = coefficient;
        }

    }

    /**
     * A detected VUB constraint: x <= M * y
     */
    static final class VUBArc {

        final int x;
        final int y;

        VUBArc(final int x, final int y) {
            super();
            this.x = x;
            this.y = y;
        }

    }

    /**
     * The flows into a node that depend on the same binary variable
     */
    static final class VUBGroup {

        final List<Integer> flows = new ArrayList<>();
        final int y;

        VUBGroup(final int y) {
            super();
            this.y = y;
        }

    }

    /**
     * If the constraint is a VUB, {@code x - M*y <= 0}, then register its big-M – the smallest one if there
     * are several constraints with the same variables.
     */
    private static void detectVUB(final ExpressionsBasedModel model, final Expression constraint, final Map<Integer, Map<Integer, BigDecimal>> bigMs) {

        IntIndex x = null;
        IntIndex y = null;

        for (IntIndex key : constraint.getLinearKeySet()) {
            if (model.getVariable(key.index).isBinary()) {
                y = key;
            } else {
                x = key;
            }
        }

        if (x == null || y == null) {
            return;
        }

        BigDecimal upperLimit = constraint.getUpperLimit();
        if (upperLimit != null && upperLimit.signum() != 0) {
            return;
        }

        BigDecimal bigM = constraint.get(y).negate();
        if (constraint.get(x).compareTo(BigDecimal.ONE) != 0 || bigM.signum() <= 0) {
            return;
        }

        bigMs.computeIfAbsent(x.index, k -> new HashMap<>()).merge(y.index, bigM, BigDecimal::min);
    }

    /**
     * @return null if the equality is not a flow-conservation constraint with a demand, or if no VUB can be
     *         tightened using it
     */
    private static DemandNode newDemandNode(final ExpressionsBasedModel model, final Expression equality, final Map<Integer, Map<Integer, BigDecimal>> bigMs) {

        BigDecimal limit = equality.getLowerLimit();
        int inflowSign = limit.signum();
        if (inflowSign == 0) {
            return null;
        }
        BigDecimal demand = limit.abs();

        List<FlowArc> inflows = new ArrayList<>();
        List<FlowArc> outflows = new ArrayList<>();
        List<VUBArc> arcs = new ArrayList<>();

        for (Entry<IntIndex, BigDecimal> entry : equality.getLinearEntrySet()) {

            int index = entry.getKey().index;
            BigDecimal coefficient = entry.getValue();

            Variable variable = model.getVariable(index);
            if (variable.isInteger() || variable.getLowerLimit() == null || variable.getLowerLimit().signum() < 0) {
                return null;
            }

            FlowArc flow = new FlowArc(index, coefficient.abs());

            if (coefficient.signum() != inflowSign) {
                outflows.add(flow);
                continue;
            }

            inflows.add(flow);

            if (flow.coefficient.compareTo(BigDecimal.ONE) == 0 && bigMs.containsKey(index)) {
                for (Entry<Integer, BigDecimal> bigM : bigMs.get(index).entrySet()) {
                    if (bigM.getValue().compareTo(demand) > 0) {
                        arcs.add(new VUBArc(index, bigM.getKey()));
                    }
                }
            }
        }

        return arcs.isEmpty() ? null : new DemandNode(demand, inflows, outflows, arcs);
    }

    private List<DemandNode> myNodes = null;
    /**
     * The model {@link #myNodes} was detected for
     */
    private ExpressionsBasedModel myStructureModel = null;

    FlowCoverSeparator() {
        super();
    }

    /**
     * Detect VUB + flow-balance structure. Called once per model; the result is cached.
     */
    private void detectStructure(final ExpressionsBasedModel model) {

        if (myNodes != null && myStructureModel == model) {
            return;
        }

        myNodes = new ArrayList<>();
        myStructureModel = model;

        List<Expression> equalities = new ArrayList<>();
        Map<Integer, Map<Integer, BigDecimal>> bigMs = new HashMap<>();

        for (Expression expr : model.getExpressions()) {
            if (!expr.isConstraint() || expr.isAnyQuadraticFactorNonZero()) {
                continue;
            }
            if (expr.isEqualityConstraint()) {
                equalities.add(expr);
            } else if (expr.isUpperConstraint() && expr.getLinearKeySet().size() == 2) {
                FlowCoverSeparator.detectVUB(model, expr, bigMs);
            }
        }

        if (bigMs.isEmpty()) {
            return;
        }

        for (Expression equality : equalities) {
            DemandNode node = FlowCoverSeparator.newDemandNode(model, equality, bigMs);
            if (node != null) {
                myNodes.add(node);
            }
        }
    }

    /**
     * The demand can be brought by the other arcs if this one is not used: sum(other inflows) >= demand * (1
     * - y)
     */
    private void tryDemandCoverage(final CutRound round, final DemandNode node, final VUBArc arc, final double violation, final double squaredNorm) {

        if (violation <= 0.0 || this.isTooWeak(violation / Math.sqrt(squaredNorm))) {
            return;
        }

        Expression cut = this.newCut(round);

        for (FlowArc inflow : node.inflows) {
            if (inflow.index != arc.x) {
                cut.add(inflow.index, inflow.coefficient);
            }
        }
        cut.add(arc.y, node.demand);
        cut.lower(node.demand);

        this.accept(round, cut);
    }

    /**
     * The tightened VUB for several arcs into the same node: sum(x) <= demand * sum(y) + sum(outflows) – each
     * binary variable counted once. If no arc is used there's no flow, and if any of them is they can't,
     * together, bring more than the demand and the outflows.
     * <p>
     * The most violated of these cuts has every group of arcs that contributes to the violation. It is of
     * interest only if that is more than one arc. Unless something leaves the node, or some of the arcs share
     * a binary variable, it's the sum of the cuts for one arc at a time, and adds nothing to them.
     */
    private void tryJointVUB(final CutRound round, final DemandNode node, final double outflow, final double outflowSquaredNorm) {

        Optimisation.Result solution = round.solution;
        double demand = node.demand.doubleValue();

        List<VUBGroup> cover = new ArrayList<>();
        int nbFlows = 0;
        double violation = -outflow;

        for (VUBGroup group : node.groups) {
            double excess = -demand * solution.doubleValue(group.y);
            for (int x : group.flows) {
                excess += solution.doubleValue(x);
            }
            if (excess > 0.0) {
                cover.add(group);
                nbFlows += group.flows.size();
                violation += excess;
            }
        }

        if (node.outflows.isEmpty() && nbFlows == cover.size()) {
            return;
        }

        if (nbFlows < 2 || violation <= 0.0 || this.isTooWeak(violation / Math.sqrt(nbFlows + cover.size() * demand * demand + outflowSquaredNorm))) {
            return;
        }

        Expression cut = this.newCut(round);

        for (VUBGroup group : cover) {
            for (int x : group.flows) {
                cut.add(x, BigDecimal.ONE);
            }
            cut.add(group.y, node.demand.negate());
        }
        for (FlowArc arc : node.outflows) {
            cut.add(arc.index, arc.coefficient.negate());
        }
        cut.upper(BigDecimal.ZERO);

        this.accept(round, cut);
    }

    /**
     * The tightened VUB: x <= demand * y + sum(outflows)
     */
    private void tryVUB(final CutRound round, final DemandNode node, final VUBArc arc, final double violation, final double squaredNorm) {

        if (violation <= 0.0 || this.isTooWeak(violation / Math.sqrt(squaredNorm))) {
            return;
        }

        Expression cut = this.newCut(round);

        cut.add(arc.x, BigDecimal.ONE);
        cut.add(arc.y, node.demand.negate());
        for (FlowArc outflow : node.outflows) {
            cut.add(outflow.index, outflow.coefficient.negate());
        }
        cut.upper(BigDecimal.ZERO);

        this.accept(round, cut);
    }

    /**
     * The number of VUB constraints that can be tightened, counted once for each node where that's possible
     */
    int countVUBNodes(final ExpressionsBasedModel model) {
        this.detectStructure(model);
        int retVal = 0;
        for (DemandNode node : myNodes) {
            retVal += node.arcs.size();
        }
        return retVal;
    }

    /**
     * Generate violated flow cover cuts for the current LP solution.
     */
    @Override
    int generateCuts(final CutRound round) {

        this.beginRound(round);

        Optimisation.Result solution = round.solution;

        this.detectStructure(round.model);

        for (DemandNode node : myNodes) {

            double demand = node.demand.doubleValue();

            double inflow = 0.0;
            double inflowSquaredNorm = 0.0;
            for (FlowArc arc : node.inflows) {
                double coefficient = arc.coefficient.doubleValue();
                inflow += coefficient * solution.doubleValue(arc.index);
                inflowSquaredNorm += coefficient * coefficient;
            }

            double outflow = 0.0;
            double outflowSquaredNorm = 0.0;
            for (FlowArc arc : node.outflows) {
                double coefficient = arc.coefficient.doubleValue();
                outflow += coefficient * solution.doubleValue(arc.index);
                outflowSquaredNorm += coefficient * coefficient;
            }

            for (VUBArc arc : node.arcs) {

                double x = solution.doubleValue(arc.x);
                double y = solution.doubleValue(arc.y);

                this.tryVUB(round, node, arc, x - demand * y - outflow, 1.0 + demand * demand + outflowSquaredNorm);

                this.tryDemandCoverage(round, node, arc, demand * (1.0 - y) - (inflow - x), inflowSquaredNorm - 1.0 + demand * demand);
            }

            this.tryJointVUB(round, node, outflow, outflowSquaredNorm);
        }

        return this.endRound(round);
    }

    /**
     * Flow Cover
     */
    @Override
    CutType type() {
        return CutType.FLOW_COVER;
    }

}
