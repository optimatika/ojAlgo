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
import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.ojalgo.function.constant.BigMath;
import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.integer.ModelStrategy.DefaultStrategy;
import org.ojalgo.type.context.NumberContext;

public interface IntegerStrategy {

    /**
     * Apart from being able to configure various standard properties, you can also provide your own
     * {@link ModelStrategy} factory.
     */
    final class ConfigurableStrategy implements IntegerStrategy {

        private final CutConfiguration myCutConfiguration;
        private final BiFunction<ExpressionsBasedModel, IntegerStrategy, ModelStrategy> myFactory;
        private final NumberContext myGapTolerance;
        private final Consumer<Optimisation.Result> myIncumbentListener;
        private final NumberContext myIntegralityTolerance;
        private final Comparator<NodeKey>[] myPriorityDefinitions;

        ConfigurableStrategy(final Comparator<NodeKey>[] definitions, final NumberContext integrality, final NumberContext gap,
                final BiFunction<ExpressionsBasedModel, IntegerStrategy, ModelStrategy> factory, final CutConfiguration cutConfiguration,
                final Consumer<Optimisation.Result> incumbentListener) {

            super();

            myPriorityDefinitions = definitions;
            myIntegralityTolerance = integrality;
            myGapTolerance = gap;
            myFactory = factory;
            myCutConfiguration = cutConfiguration;
            myIncumbentListener = incumbentListener;
        }

        /**
         * Retains any existing definitions, but adds these to be used rather than the existing. If there are
         * enough threads both these additional and the previously existing definitions will be used.
         */
        public ConfigurableStrategy addPriorityDefinitions(final Comparator<NodeKey>... additionalDefinitions) {

            Comparator<NodeKey>[] totalDefinitions = (Comparator<NodeKey>[]) new Comparator<?>[additionalDefinitions.length + myPriorityDefinitions.length];

            for (int i = 0; i < additionalDefinitions.length; i++) {
                totalDefinitions[i] = additionalDefinitions[i];
            }

            for (int i = 0; i < myPriorityDefinitions.length; i++) {
                totalDefinitions[additionalDefinitions.length + i] = myPriorityDefinitions[i];
            }

            return new ConfigurableStrategy(totalDefinitions, myIntegralityTolerance, myGapTolerance, myFactory, myCutConfiguration, myIncumbentListener);
        }

        @Override
        public int countUniqueStrategies() {
            return myPriorityDefinitions.length;
        }

        @Override
        public CutConfiguration getCutConfiguration() {
            return myCutConfiguration;
        }

        @Override
        public NumberContext getGapTolerance() {
            return myGapTolerance;
        }

        @Override
        public NumberContext getIntegralityTolerance() {
            return myIntegralityTolerance;
        }

        @Override
        public List<Comparator<NodeKey>> getWorkerPriorities(final int parallelism) {

            int nbWorkers = Math.max(1, parallelism);
            int nbDefinitions = myPriorityDefinitions.length;

            List<Comparator<NodeKey>> retVal = new ArrayList<>(nbWorkers);

            for (int w = 0; w < nbWorkers; w++) {
                retVal.add(myPriorityDefinitions[w % nbDefinitions]);
            }

            return retVal;
        }

        @Override
        public ModelStrategy newModelStrategy(final ExpressionsBasedModel model) {
            ModelStrategy retVal = myFactory.apply(model, this);
            retVal.setIncumbentListener(myIncumbentListener);
            return retVal;
        }

        /**
         * Configure cut generation: which cut types to use, and the quality filters that apply to all of
         * them. To turn cut generation off entirely, use a configuration with no cut types
         * ({@link CutConfiguration#withTypes(CutType...)} with no arguments).
         */
        public ConfigurableStrategy withCutConfiguration(final CutConfiguration newConfiguration) {
            return new ConfigurableStrategy(myPriorityDefinitions, myIntegralityTolerance, myGapTolerance, myFactory, newConfiguration, myIncumbentListener);
        }

        /**
         * Change the MIP gap
         */
        public ConfigurableStrategy withGapTolerance(final NumberContext newTolerance) {
            return new ConfigurableStrategy(myPriorityDefinitions, myIntegralityTolerance, newTolerance, myFactory, myCutConfiguration, myIncumbentListener);
        }

        /**
         * To be told about each new best solution (the incumbent) the {@link IntegerSolver} finds, as it
         * finds it – to report progress, or to use a solution before the solver is done. Each is better than
         * the one before. The listener is called with the solution in the model's variables, from the
         * solver's worker threads, one call at a time; it should return quickly, as the search waits for it.
         * It is {@link ModelStrategy#markInteger(NodeKey, Optimisation.Result)} that calls it, so a custom
         * {@link ModelStrategy} overriding that should call {@code super}. Default null, no listener.
         */
        public ConfigurableStrategy withIncumbentListener(final Consumer<Optimisation.Result> newListener) {
            return new ConfigurableStrategy(myPriorityDefinitions, myIntegralityTolerance, myGapTolerance, myFactory, myCutConfiguration, newListener);
        }

        /**
         * Create a sub-class of {@link ModelStrategy} and provide a factory method for it here.
         */
        public ConfigurableStrategy withModelStrategyFactory(final BiFunction<ExpressionsBasedModel, IntegerStrategy, ModelStrategy> newFactory) {
            return new ConfigurableStrategy(myPriorityDefinitions, myIntegralityTolerance, myGapTolerance, newFactory, myCutConfiguration, myIncumbentListener);
        }

        /**
         * Replace the priority definitions with these ones.
         */
        public ConfigurableStrategy withPriorityDefinitions(final Comparator<NodeKey>... newDefinitions) {
            return new ConfigurableStrategy(newDefinitions, myIntegralityTolerance, myGapTolerance, myFactory, myCutConfiguration, myIncumbentListener);
        }

    }

    /**
     * Configuration of cut generation: which cut types are used, how many rounds are attempted at a node, and
     * the quality filters (efficacy, dynamism, density, count) that every accepted cut must pass. The filters
     * are common to all cut types. {@link #fractionality}, {@link #relaxation} and {@link #violation} only
     * affect the cut types that derive cuts from a fractional basis: GMI and MIR.
     */
    public static final class CutConfiguration {

        /**
         * The types in the given order, each only once (at its first position)
         */
        private static List<CutType> distinct(final CutType... types) {
            List<CutType> list = new ArrayList<>();
            for (CutType type : types) {
                if (!list.contains(type)) {
                    list.add(type);
                }
            }
            return List.copyOf(list);
        }

        /**
         * Rows of the simplex tableau, and constraint coefficients, that differ from each other in magnitude
         * by more than this are considered too badly scaled, and any cut derived from them is discarded.
         */
        public final NumberContext dynamism;
        /**
         * Minimum cut violation at the current LP solution. A cut that violates the LP point by less than
         * this amount is too weak to be useful and is discarded.
         */
        public final NumberContext efficacy;
        /**
         * The minimum fractionality of the integer variable used to generate the cut. Less than this, and the
         * (potential) cut is never generated.
         */
        public final double fractionality;
        /**
         * Decides which of the cuts found at the root are inherited by all other nodes: added to the model
         * that every node's model is a copy of. The others are only used in the root's own dive. Cuts found
         * at other nodes are never inherited by all nodes (they are only valid in that node's subtree); they
         * stay for the rest of that node's dive.
         * <p>
         * The root's cuts are valid for the whole tree, so this only affects performance, never the result.
         * Called once per solve, at the root, and shared by every solve that uses this configuration: it
         * should not have state.
         */
        public final Predicate<RootCut> inherited;
        /**
         * The maximum number of separation rounds at one node. Each round calls every enabled separator once
         * and then re-solves the relaxation. Rounds stop early when no separator produces a cut. At the root
         * there can be up to 3 times as many rounds, as long as they improve the bound.
         */
        public final int iterations;
        /**
         * The cut types to use at all other nodes than the root, in the order they are attempted within a
         * round (see {@link #rootTypes}). An empty list turns cut generation at those nodes off.
         */
        public final List<CutType> nodeTypes;
        /**
         * Whether to apply a relaxation when generating the cut. The exact meaning depends on the separator.
         * For GMI (Gomory Mixed Integer) cuts derived from the simplex tableau, and for the MIR (Mixed
         * Integer Rounding) separator, positive continuous variable coefficients are dropped (set to zero).
         * This produces weaker but numerically more stable cuts, which allows using a lower
         * {@link #fractionality} threshold. Other separator types ignore this flag.
         */
        public final boolean relaxation;
        /**
         * The cut types to use at the root node, in the order they are attempted within a round. The order
         * matters: the separators that scan the model's rows also see the cuts added earlier in the same
         * round, and when two separators find the same cut the one that runs second looks unproductive and is
         * switched off first. An empty list turns cut generation at the root off.
         */
        public final List<CutType> rootTypes;

        /**
         * After the cut is generated it is transformed to be expressed in the original model variables. In
         * this process the RHS of the cut inequality changes. This parameter controls how much the RHS is
         * allowed to grow in magnitude. If it grows/expands to much the cut is discarded.
         * <p>
         * The cut/constraint violation is always exactly 1 (due to how the cut is generated). That means the
         * magnitude of the RHS becomes a measure of the relative cut violation. Allowing large RHS values is
         * equivalent to accepting small relative cut violations. The number you specify here is the inverse
         * of the relative cut violation (the absolute value of the max RHS allowed).
         */
        public final BigDecimal violation;
        private final int myMaxCutsCeiling;
        private final int myMaxCutsDivisor;
        private final int myMaxCutsFloor;
        private final int myMaxElementsCeiling;
        private final int myMaxElementsDivisor;

        private final int myMaxElementsFloor;

        /**
         * All cut types at the root, all but implied bounds at the other nodes, the root's implied bound cuts
         * not inherited by the other nodes, 3 rounds, and the default filters. The types are ordered cheap,
         * sparse and exactly scaled first (implied bounds, clique, knapsack cover, flow cover) and dense or
         * fractional last (MIR, then GMI), so that MIR never derives from GMI cuts added in the same round.
         * <p>
         * Implied bound cuts are only used at the root, and in its dive. Generated at the other nodes, they
         * made the search trees of the MIPLIB mik-250-20-75 models 2–3 times larger (2026-11), and inherited
         * from the root, they made 4 of those 5 models 3–4 times slower (2026-12), while the root cuts of the
         * other types are needed by the other nodes (pp08a 5 times slower without them).
         */
        public CutConfiguration() {
            this(List.of(CutType.IMPLIED_BOUNDS, CutType.CLIQUE, CutType.KNAPSACK_COVER, CutType.FLOW_COVER, CutType.MIXED_INTEGER_ROUNDING,
                    CutType.GOMORY_MIXED_INTEGER),
                    List.of(CutType.CLIQUE, CutType.KNAPSACK_COVER, CutType.FLOW_COVER, CutType.MIXED_INTEGER_ROUNDING, CutType.GOMORY_MIXED_INTEGER),
                    cut -> cut.type != CutType.IMPLIED_BOUNDS, NumberContext.of(7), NumberContext.of(6), PrimitiveMath.ELEVENTH, false, BigMath.TWELVE, 10, 3,
                    100, 10, 10, 100, 3);
        }

        private CutConfiguration(final List<CutType> newRootTypes, final List<CutType> newNodeTypes, final Predicate<RootCut> newInherited,
                final NumberContext newDynamism, final NumberContext newEfficacy, final double newAway, final boolean newRelaxation,
                final BigDecimal newExpansion, final int newMaxCutsFloor, final int newMaxCutsDivisor, final int newMaxCutsCeiling,
                final int newMaxElementsFloor, final int newMaxElementsDivisor, final int newMaxElementsCeiling, final int newIterations) {

            super();

            rootTypes = newRootTypes;
            nodeTypes = newNodeTypes;
            inherited = newInherited;
            dynamism = newDynamism;
            efficacy = newEfficacy;
            fractionality = newAway;
            relaxation = newRelaxation;
            violation = newExpansion;
            iterations = newIterations;

            myMaxCutsFloor = newMaxCutsFloor;
            myMaxCutsDivisor = newMaxCutsDivisor;
            myMaxCutsCeiling = newMaxCutsCeiling;

            myMaxElementsFloor = newMaxElementsFloor;
            myMaxElementsDivisor = newMaxElementsDivisor;
            myMaxElementsCeiling = newMaxElementsCeiling;
        }

        /**
         * The maximum number of cuts one separator may keep per round, for a model of the given size.
         */
        public int getMaxCuts(final int nbVariables) {
            return Math.max(myMaxCutsFloor, Math.min(nbVariables / myMaxCutsDivisor, myMaxCutsCeiling));
        }

        /**
         * The maximum number of non-zero coefficients in a cut, for a model of the given size.
         */
        public int getMaxElements(final int nbVariables) {
            return Math.max(myMaxElementsFloor, Math.min(nbVariables / myMaxElementsDivisor, myMaxElementsCeiling));
        }

        /**
         * True if the type is used at the root or at the other nodes
         */
        public boolean isEnabled(final CutType type) {
            return rootTypes.contains(type) || nodeTypes.contains(type);
        }

        public CutConfiguration withDynamism(final NumberContext newDynamism) {
            return new CutConfiguration(rootTypes, nodeTypes, inherited, newDynamism, efficacy, fractionality, relaxation, violation, myMaxCutsFloor,
                    myMaxCutsDivisor, myMaxCutsCeiling, myMaxElementsFloor, myMaxElementsDivisor, myMaxElementsCeiling, iterations);
        }

        public CutConfiguration withEfficacy(final NumberContext newEfficacy) {
            return new CutConfiguration(rootTypes, nodeTypes, inherited, dynamism, newEfficacy, fractionality, relaxation, violation, myMaxCutsFloor,
                    myMaxCutsDivisor, myMaxCutsCeiling, myMaxElementsFloor, myMaxElementsDivisor, myMaxElementsCeiling, iterations);
        }

        public CutConfiguration withFractionality(final double newFractionality) {
            return new CutConfiguration(rootTypes, nodeTypes, inherited, dynamism, efficacy, Math.min(Math.abs(newFractionality), 0.5), relaxation, violation,
                    myMaxCutsFloor, myMaxCutsDivisor, myMaxCutsCeiling, myMaxElementsFloor, myMaxElementsDivisor, myMaxElementsCeiling, iterations);
        }

        /**
         * Replace the predicate that decides which root cuts the other nodes inherit, see {@link #inherited}.
         * {@code cut -> true} inherits all of them, {@code cut -> false} none.
         */
        public CutConfiguration withInherited(final Predicate<RootCut> newInherited) {
            return new CutConfiguration(rootTypes, nodeTypes, newInherited, dynamism, efficacy, fractionality, relaxation, violation, myMaxCutsFloor,
                    myMaxCutsDivisor, myMaxCutsCeiling, myMaxElementsFloor, myMaxElementsDivisor, myMaxElementsCeiling, iterations);
        }

        public CutConfiguration withIterations(final int newIterations) {
            return new CutConfiguration(rootTypes, nodeTypes, inherited, dynamism, efficacy, fractionality, relaxation, violation, myMaxCutsFloor,
                    myMaxCutsDivisor, myMaxCutsCeiling, myMaxElementsFloor, myMaxElementsDivisor, myMaxElementsCeiling, Math.max(0, newIterations));
        }

        /**
         * @param floor   minimum number of cuts accepted regardless of problem size
         * @param divisor accepted cuts scale as {@code nbVariables / divisor}
         * @param ceiling absolute maximum number of cuts accepted
         */
        public CutConfiguration withMaxCuts(final int floor, final int divisor, final int ceiling) {
            return new CutConfiguration(rootTypes, nodeTypes, inherited, dynamism, efficacy, fractionality, relaxation, violation, Math.max(1, floor),
                    Math.max(1, divisor), Math.max(1, ceiling), myMaxElementsFloor, myMaxElementsDivisor, myMaxElementsCeiling, iterations);
        }

        /**
         * @param floor   minimum number of non-zero coefficients allowed regardless of problem size
         * @param divisor density limit scales as {@code nbVariables / divisor}
         * @param ceiling absolute maximum number of non-zero coefficients allowed
         */
        public CutConfiguration withMaxElements(final int floor, final int divisor, final int ceiling) {
            return new CutConfiguration(rootTypes, nodeTypes, inherited, dynamism, efficacy, fractionality, relaxation, violation, myMaxCutsFloor,
                    myMaxCutsDivisor, myMaxCutsCeiling, Math.max(1, floor), Math.max(1, divisor), Math.max(1, ceiling), iterations);
        }

        /**
         * Use only these cut types at the other nodes than the root, see {@link #withTypes(CutType...)}
         */
        public CutConfiguration withNodeTypes(final CutType... newTypes) {
            return new CutConfiguration(rootTypes, CutConfiguration.distinct(newTypes), inherited, dynamism, efficacy, fractionality, relaxation, violation,
                    myMaxCutsFloor, myMaxCutsDivisor, myMaxCutsCeiling, myMaxElementsFloor, myMaxElementsDivisor, myMaxElementsCeiling, iterations);
        }

        public CutConfiguration withRelaxation(final boolean newRelaxation) {
            return new CutConfiguration(rootTypes, nodeTypes, inherited, dynamism, efficacy, fractionality, newRelaxation, violation, myMaxCutsFloor,
                    myMaxCutsDivisor, myMaxCutsCeiling, myMaxElementsFloor, myMaxElementsDivisor, myMaxElementsCeiling, iterations);
        }

        /**
         * Use only these cut types at the root, see {@link #withTypes(CutType...)}
         */
        public CutConfiguration withRootTypes(final CutType... newTypes) {
            return new CutConfiguration(CutConfiguration.distinct(newTypes), nodeTypes, inherited, dynamism, efficacy, fractionality, relaxation, violation,
                    myMaxCutsFloor, myMaxCutsDivisor, myMaxCutsCeiling, myMaxElementsFloor, myMaxElementsDivisor, myMaxElementsCeiling, iterations);
        }

        /**
         * Use only these cut types, at the root and at the other nodes, attempted in this order within a
         * round. A type listed more than once keeps its first position. No arguments means no cuts at all.
         */
        public CutConfiguration withTypes(final CutType... newTypes) {
            List<CutType> list = CutConfiguration.distinct(newTypes);
            return new CutConfiguration(list, list, inherited, dynamism, efficacy, fractionality, relaxation, violation, myMaxCutsFloor, myMaxCutsDivisor,
                    myMaxCutsCeiling, myMaxElementsFloor, myMaxElementsDivisor, myMaxElementsCeiling, iterations);
        }

        public CutConfiguration withViolation(final BigDecimal newViolation) {
            return new CutConfiguration(rootTypes, nodeTypes, inherited, dynamism, efficacy, fractionality, relaxation, newViolation.abs(), myMaxCutsFloor,
                    myMaxCutsDivisor, myMaxCutsCeiling, myMaxElementsFloor, myMaxElementsDivisor, myMaxElementsCeiling, iterations);
        }

    }

    /**
     * The cut types the {@link IntegerSolver} can generate. Within a separation round they are attempted in
     * the order given by {@link CutConfiguration#rootTypes} or {@link CutConfiguration#nodeTypes}.
     */
    enum CutType {

        CLIQUE("CL"), FLOW_COVER("FC"), GOMORY_MIXED_INTEGER("GM"), IMPLIED_BOUNDS("IB"), KNAPSACK_COVER("KC"), MIXED_INTEGER_ROUNDING("MR");

        /**
         * 2-character identifier, used in the names of generated cuts and in the solver's cut statistics.
         */
        public final String code;

        CutType(final String code) {
            this.code = code;
        }

    }

    /**
     * A cut found at the root node, as offered to {@link CutConfiguration#inherited} when the root has been
     * solved: the cut itself and what is known about it.
     */
    public static final class RootCut {

        /**
         * By how much the LP solution it was separated from violates it, divided by the euclidean norm of its
         * coefficients
         */
        public final double efficacy;
        /**
         * The cut, a constraint of the root's model. Not to be modified.
         */
        public final Expression expression;
        /**
         * The separation round that added it, 0 for the first
         */
        public final int round;
        /**
         * The distance, at the final LP solution of the root, from the cut's value to its nearest limit,
         * relative to that limit (if larger than 1). About 0 when the cut is binding.
         */
        public final double slack;
        public final CutType type;

        RootCut(final double efficacy, final Expression expression, final int round, final double slack, final CutType type) {
            super();
            this.efficacy = efficacy;
            this.expression = expression;
            this.round = round;
            this.slack = slack;
            this.type = type;
        }

    }

    ConfigurableStrategy DEFAULT = IntegerStrategy.newConfigurable();

    /**
     * The worker priorities are handed out in the order defined here, cycled over the workers. Measured on
     * the MIPLIB easy set (2026-09): a single worker must be best-bound (depth-first alone is 3 to 10 times
     * slower, and never proves bell3b), while with many workers the mix of all three is best and a
     * depth-first-heavy mix explodes the tree.
     */
    static ConfigurableStrategy newConfigurable() {

        Comparator<NodeKey>[] definitions = (Comparator<NodeKey>[]) new Comparator<?>[] { NodeKey.BEST_BOUND_SEARCH, NodeKey.DEPTH_FIRST_SEARCH,
                NodeKey.BREADTH_FIRST_SEARCH };

        NumberContext integrality = NumberContext.of(12, 8);
        NumberContext gap = NumberContext.of(5, 7);

        return new ConfigurableStrategy(definitions, integrality, gap, DefaultStrategy::new, new CutConfiguration(), null);
    }

    int countUniqueStrategies();

    /**
     * Cut generation configuration, common to all cut types. Never null.
     */
    CutConfiguration getCutConfiguration();

    /**
     * The MIP gap is the difference between the best integer solution found so far and a node's relaxed
     * non-integer solution. The relative MIP gap is that difference divided by the optimal value
     * (approximated by the currently best integer solution). If the gap (absolute or relative) is too small,
     * then the corresponding branch is terminated as it is deemed unlikely or too "expensive" to find better
     * integer solutions there.
     *
     * @return The tolerance context used to determine if the gap is too small or not
     */
    NumberContext getGapTolerance();

    /**
     * Used to determine if a variable value is integer or not
     */
    NumberContext getIntegralityTolerance();

    /**
     * There will be 1 worker thread per item in the returned {@link List}. The {@link Comparator} instances
     * need not be unique. Used to prioritise among the nodes waiting to be evaluated.
     *
     * @param parallelism The number of worker threads to use
     */
    List<Comparator<NodeKey>> getWorkerPriorities(int parallelism);

    ModelStrategy newModelStrategy(final ExpressionsBasedModel model);

}
