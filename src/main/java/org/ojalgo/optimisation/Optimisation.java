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

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import org.ojalgo.ProgrammingError;
import org.ojalgo.array.ArrayR064;
import org.ojalgo.array.ArrayR256;
import org.ojalgo.concurrent.Parallelism;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.optimisation.ExpressionsBasedModel.FileFormat;
import org.ojalgo.optimisation.convex.ConvexSolver;
import org.ojalgo.optimisation.integer.IntegerSolver;
import org.ojalgo.optimisation.integer.IntegerStrategy;
import org.ojalgo.optimisation.linear.LinearSolver;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.AccessScalar;
import org.ojalgo.structure.Primitive1D;
import org.ojalgo.type.CalendarDateDuration;
import org.ojalgo.type.CalendarDateUnit;
import org.ojalgo.type.NumberDefinition;
import org.ojalgo.type.TypeUtils;
import org.ojalgo.type.context.NumberContext;
import org.ojalgo.type.keyvalue.EntryPair;
import org.ojalgo.type.keyvalue.EntryPair.KeyedPrimitive;

public interface Optimisation {

    /**
     * Constraint
     *
     * @author apete
     */
    public interface Constraint extends Optimisation {

        ConstraintType getConstraintType();

        /**
         * The lower limit/bound - may return null.
         */
        BigDecimal getLowerLimit();

        /**
         * The upper limit/bound - may return null.
         */
        BigDecimal getUpperLimit();

        /**
         * The Constraint has a lower or an upper limit actually set (possibly both) - it actually is
         * constrained.
         */
        boolean isConstraint();

        /**
         * The Constraint has both a lower limit and an upper limit, and they are equal.
         */
        boolean isEqualityConstraint();

        /**
         * The Constraint has a lower limit, and the upper limit (if it exists) is different.
         *
         * @deprecated Use {@link #getConstraintType()} instead.
         */
        @Deprecated
        boolean isLowerConstraint();

        /**
         * The Constraint has an upper limit, and the lower limit (if it exists) is different.
         *
         * @deprecated Use {@link #getConstraintType()} instead.
         */
        @Deprecated
        boolean isUpperConstraint();

    }

    public enum ConstraintType implements Optimisation {

        /**
         * Corresponds to setting {@link ModelEntity#level(Comparable)} and/or checking
         * {@link Constraint#isEqualityConstraint()}.
         */
        EQUALITY,
        /**
         * Corresponds to setting {@link ModelEntity#lower(Comparable)} and/or checking
         * {@link Constraint#isLowerConstraint()}.
         */
        LOWER,
        /**
         * Unconstrained
         */
        NONE,
        /**
         * Corresponds to setting both {@link ModelEntity#lower(Comparable)} and
         * {@link ModelEntity#upper(Comparable)}, but to different values, and/or checking
         * {@link Constraint#getConstraintType()}.
         */
        RANGE,
        /**
         * Corresponds to setting {@link ModelEntity#upper(Comparable)} and/or checking
         * {@link Constraint#isUpperConstraint()}.
         */
        UPPER;

        /**
         * Is there a lower bound? (regardless of upper bound)
         */
        public boolean isLower() {
            return this == LOWER || this == RANGE || this == EQUALITY;
        }

        /**
         * Is there an upper bound? (regardless of lower bound)
         */
        public boolean isUpper() {
            return this == UPPER || this == RANGE || this == EQUALITY;
        }

    }

    /**
     * Holds configuration for {@link ExpressionsBasedModel} instances: solver integrations, presolvers,
     * variable/expression factories, and 3rd party configurators.
     * <p>
     * To isolate configuration for different sets of models, create separate environments via
     * {@link Optimisation#newEnvironment()} and use {@link #newModel()} as the model factory.
     * <p>
     * If you don't explicitly create an instance {@link ExpressionsBasedModel} holds a default instance.
     *
     * @see #newModel()
     * @see #newModel(Optimisation.Options)
     */
    public final class Environment {

        private final Map<Class<?>, Object> myConfigurators = new ConcurrentHashMap<>();
        private Expression.Factory<?> myExpressionFactory = Expression::new;
        private final List<ExpressionsBasedModel.Integration<?>> myIntegrations = new ArrayList<>();
        private Optimisation.ModelSubmitter myModelSubmitter = this::solveLocally;
        private final TreeSet<ExpressionsBasedModel.Simplifier<?, ?>> myPresolvers = new TreeSet<>();
        private Optimisation.ResultPoller myResultPoller = key -> key;
        private Variable.Factory<?> myVariableFactory = Variable::new;

        Environment() {

            super();

            this.resetPresolvers();
        }

        public boolean addIntegration(final ExpressionsBasedModel.Integration<?> integration) {
            return myIntegrations.add(integration);
        }

        public boolean addPresolver(final ExpressionsBasedModel.Simplifier<?, ?> presolver) {
            return myPresolvers.add(presolver);
        }

        public void clearIntegrations() {
            myIntegrations.clear();
        }

        public void clearPresolvers() {
            myPresolvers.clear();
        }

        public <T> Optional<T> getConfigurator(final Class<T> type) {
            ProgrammingError.throwIfNull(type);
            if (myConfigurators.isEmpty()) {
                return Optional.empty();
            }
            Object exact = myConfigurators.get(type);
            if (exact != null && type.isInstance(exact)) {
                return Optional.of(type.cast(exact));
            }
            for (Object configurator : myConfigurators.values()) {
                if (type.isInstance(configurator)) {
                    return Optional.of(type.cast(configurator));
                }
            }
            return Optional.empty();
        }

        /**
         * Creates a new model with configurations and options from this environment.
         */
        public ExpressionsBasedModel newModel() {
            return new ExpressionsBasedModel(this, new Optimisation.Options());
        }

        /**
         * Same as {@link #newModel()} but with the given options instead of the options from this
         * environment.
         */
        public ExpressionsBasedModel newModel(final Optimisation.Options optimisationOptions) {
            return new ExpressionsBasedModel(this, optimisationOptions);
        }

        /**
         * The file format is deduced from the file name ending.
         */
        public ExpressionsBasedModel parse(final File file) {

            FileFormat format = FileFormat.detect(file.toString());

            if (format == null) {
                throw new IllegalArgumentException();
            }

            try (InputStream input = new FileInputStream(file)) {
                return this.parse(input, format);
            } catch (IOException cause) {
                throw new RuntimeException(cause);
            }
        }

        public ExpressionsBasedModel parse(final InputStream input, final FileFormat format) {

            return switch (format) {
                case MPS -> FileFormatMPS.read(input, this::newModel);
                case EBM -> FileFormatEBM.read(input, this::newModel);
                case LP  -> FileFormatLP.read(input, this::newModel);
                case FZN -> FileFormatFZN.read(input, this::newModel);
                default  -> throw new IllegalArgumentException();
            };
        }

        /**
         * The file format is deduced from the file name ending.
         */
        public ExpressionsBasedModel parse(final Path path) {

            FileFormat format = FileFormat.detect(path.toString());

            if (format == null) {
                throw new IllegalArgumentException();
            }

            try (InputStream input = Files.newInputStream(path)) {
                return this.parse(input, format);
            } catch (IOException cause) {
                throw new RuntimeException(cause);
            }
        }

        public boolean removeIntegration(final ExpressionsBasedModel.Integration<?> integration) {
            return myIntegrations.remove(integration);
        }

        public boolean removePresolver(final ExpressionsBasedModel.Simplifier<?, ?> presolver) {
            return myPresolvers.remove(presolver);
        }

        /**
         * Resets the default environment's presolvers to the built-in set, removing any previously registered
         * presolvers.
         */
        public void resetPresolvers() {

            this.clearPresolvers();

            this.addPresolver(Presolvers.DEGENERATE); // -10
            this.addPresolver(Presolvers.UNREFERENCED); // 30
            this.addPresolver(Presolvers.ZERO_ONE_TWO); // 50
            this.addPresolver(Presolvers.INTEGER); // 70
            this.addPresolver(Presolvers.REDUNDANT_CONSTRAINT); // 90
        }

        /**
         * A configurator for 3rd party solvers. Each such solver may define its own configurator type.
         */
        public void setConfigurator(final Object configurator) {
            ProgrammingError.throwIfNull(configurator);
            myConfigurators.put(configurator.getClass(), configurator);
        }

        public void setExpressionFactory(final Expression.Factory<?> expressionFactory) {
            ProgrammingError.throwIfNull(expressionFactory);
            myExpressionFactory = expressionFactory;
        }

        public void setRemoteSolver(final Optimisation.ModelSubmitter submitter, final Optimisation.ResultPoller poller) {
            myModelSubmitter = submitter;
            myResultPoller = poller;
        }

        public void setVariableFactory(final Variable.Factory<?> variableFactory) {
            ProgrammingError.throwIfNull(variableFactory);
            myVariableFactory = variableFactory;
        }

        private String solveLocally(final byte[] data, final String format, final boolean maximize) {
            ExpressionsBasedModel model = this.parse(new ByteArrayInputStream(data), FileFormat.valueOf(format));
            Optimisation.Result result = maximize ? model.maximise() : model.minimise();
            return "{\"key\":\"local\",\"status\":\"DONE\",\"result\":\"" + result + "\"}";
        }

        boolean containsPresolver(final ExpressionsBasedModel.Simplifier<?, ?> presolver) {
            return myPresolvers.contains(presolver);
        }

        int countIntegrations() {
            return myIntegrations.size();
        }

        int countPresolvers() {
            return myPresolvers.size();
        }

        Expression.Factory<?> getExpressionFactory() {
            return myExpressionFactory;
        }

        Iterable<ExpressionsBasedModel.Integration<?>> getIntegrations() {
            return myIntegrations;
        }

        Optimisation.ModelSubmitter getModelSubmitter() {
            return myModelSubmitter;
        }

        TreeSet<ExpressionsBasedModel.Simplifier<?, ?>> getPresolvers() {
            return myPresolvers;
        }

        Optimisation.ResultPoller getResultPoller() {
            return myResultPoller;
        }

        Variable.Factory<?> getVariableFactory() {
            return myVariableFactory;
        }

    }

    /**
     * An {@link Optimisation.Model} implementation should not depend on any specific
     * {@link Optimisation.Solver}, and {@link Optimisation.Solver} implementations should be usable
     * independently of any {@link Optimisation.Model}. For every specific combination of
     * {@link Optimisation.Model} and {@link Optimisation.Solver} (that should function together) there needs
     * to be an {@link Optimisation.Integration}.
     *
     * @author apete
     */
    public interface Integration<M extends Optimisation.Model, S extends Optimisation.Solver> extends Optimisation {

        /**
         * An integration must be able to instantiate a solver that can handle (any) model instance.
         */
        S build(M model);

        /**
         * Extract state from the model and convert it to solver state.
         *
         * @deprecated v57 Not needed
         */
        @Deprecated
        Optimisation.Result extractSolverState(M model);

        /**
         * @return true if this solver (integration) can handle the input model
         */
        boolean isCapable(M model);

        /**
         * Map an optional candidate (kick-starter) from model state to solver state.
         * <p>
         * The input may be {@code null} (the caller supplied no candidate) and the returned value may also be
         * {@code null} – returned when there is nothing useful to hand the solver, in which case the caller
         * should skip both the value extraction and the
         * {@link #toSolverState(Optimisation.Result, Optimisation.Model)} conversion entirely.
         * <p>
         * This default simply converts a supplied candidate and returns {@code null} when none was supplied.
         * Integrations that can derive a useful starting point from the model should override to do so;
         * solvers that ignore the kick-starter (e.g. the linear/simplex solver) should override to always
         * return {@code null}.
         */
        default Optimisation.Result prepareSolverCandidate(final Optimisation.Result candidateModelState, final M model) {
            return candidateModelState != null ? this.toSolverState(candidateModelState, model) : null;
        }

        /**
         * Convert solver state to model state. The returned result is in model terms: the solution indexed as
         * the model's variables, and the objective function value, the dual values and the reduced gradient
         * in model units (any scaling of the objective or the constraints undone) and in the model's
         * optimisation sense. The objective function value includes any objective constant. See
         * {@link Result#getDualSolution()} and {@link Result#getReducedGradient()}.
         * <p>
         * The required behaviour here depends on how {@link #build(Optimisation.Model)} is implemented, and
         * is the reverse mapping of {@link #toSolverState(Optimisation.Result, Optimisation.Model)}.
         */
        Optimisation.Result toModelState(Optimisation.Result solverState, M model);

        /**
         * Convert model state to solver state. Transforming the solution (set of variable values) is the main
         * concern. Adjusting the objective function value (if needed) is best handled elsewhere, and is not
         * required here.
         * <p>
         * The required behaviour here depends on how {@link #build(Optimisation.Model)} is implemented, and
         * is the reverse mapping of {@link #toModelState(Result, Optimisation.Model)}.
         */
        Optimisation.Result toSolverState(Optimisation.Result modelState, M model);

    }

    public interface Model extends Optimisation {

        /**
         * Cleanup when a model instance is no longer needed.
         */
        default void dispose() {
            // The default implementation does nothing.
        }

        Optimisation.Result maximise();

        Optimisation.Result minimise();

        /**
         * @return true If eveything is ok. false The model is structurally ok, but the "value" breaks
         *         constraints - the solution is infeasible.
         */
        boolean validate();

    }

    /**
     * @see ResultPoller
     */
    @FunctionalInterface
    interface ModelSubmitter {

        /**
         * @param data     The model "file" contents
         * @param format   The model "file" format – should match the names of the
         *                 {@link ExpressionsBasedModel.FileFormat} constants.
         * @param maximize true == {@link Optimisation.Sense#MAX} and false == {@link Optimisation.Sense#MIN}
         * @return
         * @throws Exception
         */
        String submit(byte[] data, String format, boolean maximize) throws Exception;

    }

    /**
     * Objective
     *
     * @author apete
     */
    public interface Objective extends Optimisation {

        /**
         * The weight/factor by which this model entity's value contributes to the objective function - may
         * return null.
         */
        BigDecimal getContributionWeight();

        /**
         * @return true if this Objective has a non zero contribution weight - it actually is contributing to
         *         the objective function.
         */
        boolean isObjective();

    }

    public static final class Options implements Optimisation {

        private static final NumberContext DEFAULT_FEASIBILITY = NumberContext.of(12, 8);

        /**
         * Tolerance for detecting degenerate (near-zero) expression coefficients during presolving.
         * Coefficients within this tolerance are treated as zero, and the corresponding variables are
         * excluded from presolve logic. This prevents false infeasibility from floating-point noise in model
         * parameters.
         */
        public NumberContext degeneracy = NumberContext.of(14);

        /**
         * The number of Ruiz-style equilibration (scaling) iterations a solver does before it starts:
         * <ul>
         * <li>{@code null} (default) — each solver's own default. ojAlgo's {@link LinearSolver} does not
         * equilibrate, and the ADMM algorithm of its {@link ConvexSolver} does 5 iterations.
         * External/3rd-party solvers keep their own defaults.
         * <li>{@code 0} — no equilibration.
         * <li>{@code n > 0} — n iterations, or at most n with a solver that stops when it has converged. A
         * 3rd-party solver whose scaling has no iteration count just has it turned on.
         * </ul>
         * Equilibration often helps with badly scaled models, but not always – measure before changing it.
         * External/3rd-party solvers get it with {@link #getConfiguredEquilibration()}.
         */
        private int myEquilibration = -1;

        /**
         * Enables experimental features. Unless you know exactly what this turns on for the specific version
         * you're using, leave it {@code false}.
         */
        public boolean experimental = false;

        /**
         * Tolerance for feasibility checks: are variables within bounds, are constraints satisfied, are
         * variable values integer? Used by presolvers and by {@link ExpressionsBasedModel} to validate solver
         * results. Not used as part of internal solver logic.
         * <p>
         * Presolve fixes a variable when its lower and upper limits are equal at this tolerance, and the
         * range between them is small relative to the limits, or all of it zero at this tolerance's scale. If
         * the range is not negligible when multiplied by the variable's largest constraint or objective
         * coefficient, a warning is printed to standard error, at most once per model.
         */
        public NumberContext feasibility = DEFAULT_FEASIBILITY;

        /**
         * Hard iteration limit. The solver aborts after this many iterations regardless of solution state.
         */
        public int iterations_abort = Integer.MAX_VALUE;

        /**
         * Soft iteration limit. If a feasible solution has been found, the solver may stop after this many
         * iterations. If no feasible solution exists yet, iterations continue until
         * {@link #iterations_abort}. Primarily useful with {@link IntegerSolver}.
         * <p>
         * With the {@link IntegerSolver} the limit also applies to each node relaxation (LP or QP) on its
         * own, counting the relaxation's iterations rather than nodes: a relaxation that needs more
         * iterations than this may stop before it is solved to optimality, and then the search stops – with
         * the best integer solution found so far, or with state {@link Optimisation.State#FAILED} if there is
         * none. Keep the limit well above the number of iterations a single relaxation needs.
         */
        public int iterations_suffice = Integer.MAX_VALUE;

        /**
         * Log output destination. Null (the default) disables all solver logging. Set this together with
         * {@link #logger_solver} to enable logging for a specific solver.
         */
        public BasicLogger logger_appender = null;

        /**
         * If true, emit detailed/debug-level log messages. If false, only progress-level messages are logged.
         */
        public boolean logger_detailed = true;

        /**
         * Restricts logging to a specific solver class (matched via {@code isAssignableFrom}). Null means no
         * solver logs. Only effective when {@link #logger_appender} is set.
         */
        public Class<? extends Optimisation.Solver> logger_solver = null;

        /**
         * Formatting context for display only — used in {@link #toString()} and log message formatting.
         */
        public NumberContext print = ModelEntity.PRINT;

        /**
         * Accuracy used when converting the solver's double-precision solution back to BigDecimal in the
         * model. By default the values are not rounded. A precision or scale set here rounds every variable
         * value accordingly. Also used by some solvers as a convergence threshold.
         */
        public NumberContext solution = NumberContext.of(14).withMode(RoundingMode.HALF_DOWN).withoutPrecision().withoutScale();

        /**
         * Controls sparse/iterative vs dense/direct solver selection:
         * <ul>
         * <li>{@code TRUE} — sparse linear solver and iterative convex solver
         * <li>{@code FALSE} — dense linear solver and direct convex solver
         * <li>{@code null} (default) — ojAlgo chooses automatically
         * </ul>
         */
        public Boolean sparse = null;

        /**
         * Hard time limit in milliseconds. The solver aborts after this duration regardless of solution
         * state.
         */
        public long time_abort = CalendarDateUnit.DAY.toDurationInMillis();

        /**
         * Soft time limit in milliseconds. If a feasible solution has been found, the solver may stop after
         * this duration. If no feasible solution exists yet, execution continues until {@link #time_abort}.
         * Primarily useful with {@link IntegerSolver}.
         * <p>
         * With the {@link IntegerSolver} the limit also applies to each node relaxation (LP or QP) on its
         * own: a relaxation that runs longer than this may stop before it is solved to optimality, and then
         * the search stops – with the best integer solution found so far, or with state
         * {@link Optimisation.State#FAILED} if there is none. Keep the limit well above the time a single
         * relaxation takes.
         */
        public long time_suffice = CalendarDateUnit.HOUR.toDurationInMillis();

        /**
         * Enables internal consistency checks in solvers (tableau state, matrix properties, node solutions).
         * Off by default. Turning it on significantly slows execution.
         */
        public boolean validate = false;

        private ConvexSolver.Configuration myConvexConfiguration = new ConvexSolver.Configuration();

        private IntegerStrategy myIntegerStrategy = IntegerStrategy.DEFAULT;

        private LinearSolver.Configuration myLinearConfiguration = new LinearSolver.Configuration();

        private int myParallelism = Parallelism.CORES.getAsInt();

        public Options() {
            super();
        }

        /**
         * Set the {@link #time_abort} to the given duration. A duration may be constructed this way:
         * {@code CalendarDateUnit.HOUR.newDuration(0.5)}.
         */
        public Options abort(final CalendarDateDuration duration) {
            ProgrammingError.throwIfNull(duration);
            time_abort = duration.toDurationInMillis();
            return this;
        }

        /**
         * Configurations specific to ojAlgo's built-in {@link ConvexSolver}.
         */
        public ConvexSolver.Configuration convex() {
            return myConvexConfiguration;
        }

        public Options convex(final ConvexSolver.Configuration configuration) {
            Objects.requireNonNull(configuration);
            myConvexConfiguration = configuration;
            return this;
        }

        /**
         * Will configure detailed debug logging and validation
         */
        public Options debug(final Class<? extends Optimisation.Solver> solver) {
            logger_solver = solver;
            logger_appender = solver != null ? BasicLogger.DEBUG : null;
            logger_detailed = solver != null;
            validate = solver != null;
            return this;
        }

        public Options equilibration(final int equilibration) {
            myEquilibration = equilibration;
            return this;
        }

        /**
         * The number of {@link #equilibration} iterations, but only if it is configured (not null) – a
         * negative number is 0. External/3rd-party solvers are passed it only then, and otherwise keep their
         * own defaults. ojAlgo's own solvers use {@link #getEquilibration(int)}.
         */
        public OptionalInt getConfiguredEquilibration() {
            if (myEquilibration < 0) {
                return OptionalInt.empty();
            } else {
                return OptionalInt.of(myEquilibration);
            }
        }

        /**
         * The {@link #feasibility} tolerance, but only if it is different from the default.
         * External/3rd-party solvers are passed it only then, as a requirement to achieve - not as internal
         * algorithm thresholds - and otherwise keep their own defaults.
         */
        public Optional<NumberContext> getConfiguredFeasibilityTolerance() {
            if (DEFAULT_FEASIBILITY.equals(feasibility)) {
                return Optional.empty();
            } else {
                return Optional.of(feasibility);
            }
        }

        /**
         * The MIP gap tolerance of the {@link #integer()} strategy, but only if it is different from that of
         * {@link IntegerStrategy#DEFAULT}. External/3rd-party solvers are passed it only then, and otherwise
         * keep their own defaults. Its relative and absolute errors are the relative and absolute gaps – the
         * search may stop when the gap is no larger than either.
         */
        public Optional<NumberContext> getConfiguredGapTolerance() {
            NumberContext gap = myIntegerStrategy.getGapTolerance();
            NumberContext defaultGap = IntegerStrategy.DEFAULT.getGapTolerance();
            if (gap.equals(defaultGap)) {
                return Optional.empty();
            } else {
                return Optional.of(gap);
            }
        }

        /**
         * The number of {@link #equilibration} iterations, if it is configured (a negative number is 0), else
         * the given solver specific default.
         */
        public int getEquilibration(final int solverDefault) {
            return this.getConfiguredEquilibration().orElse(solverDefault);
        }

        /**
         * The level of parallelism (number of threads) to use when solving. This is used by ojAlgo's built-in
         * {@linkplain IntegerSolver} and may also be forwarded to external/3rd-party solvers that support
         * thread configuration. The default is {@linkplain Parallelism#CORES}.
         *
         * @see #parallelism(IntSupplier)
         */
        public int getParallelism() {
            return myParallelism;
        }

        public IntegerStrategy integer() {
            return myIntegerStrategy;
        }

        /**
         * Set the strategy/configuration for the {@link IntegerSolver}. You can either reconfigure the
         * {@link IntegerStrategy#DEFAULT} instance or create an entirely new implementation of the interface.
         */
        public Options integer(final IntegerStrategy strategy) {
            Objects.requireNonNull(strategy);
            myIntegerStrategy = strategy;
            return this;
        }

        public LinearSolver.Configuration linear() {
            return myLinearConfiguration;
        }

        /**
         * Configurations specific to ojAlgo's built-in {@link LinearSolver}.
         */
        public Options linear(final LinearSolver.Configuration configuration) {
            Objects.requireNonNull(configuration);
            myLinearConfiguration = configuration;
            return this;
        }

        public Options parallelism(final int parallelism) {
            myParallelism = parallelism;
            return this;
        }

        public Options parallelism(final IntSupplier parallelism) {
            return this.parallelism(parallelism.getAsInt());
        }

        /**
         * Will configure high level (low volume) progress logging
         */
        public Options progress(final Class<? extends Optimisation.Solver> solver) {
            logger_solver = solver;
            logger_appender = solver != null ? BasicLogger.DEBUG : null;
            logger_detailed = false;
            validate = false;
            return this;
        }

        /**
         * Set the {@link #time_suffice} to the given duration. A duration may be constructed this way:
         * {@code CalendarDateUnit.HOUR.newDuration(0.5)}.
         */
        public Options suffice(final CalendarDateDuration duration) {
            ProgrammingError.throwIfNull(duration);
            time_suffice = duration.toDurationInMillis();
            return this;
        }

    }

    /**
     * Basic description of the size/structure of an optimisation problem.
     */
    public interface ProblemStructure extends Optimisation {

        /**
         * Not included in {@link #countConstraints()} (because they are not simple linear equality or
         * inequality constraints),
         */
        int countAdditionalConstraints();

        default int countConstraints() {
            return this.countEqualityConstraints() + this.countInequalityConstraints();
        }

        int countEqualityConstraints();

        int countInequalityConstraints();

        int countVariables();

    }

    /**
     * The result of a solve: its {@link #getState() state}, the objective function's value – as an
     * {@link NumberDefinition}: {@link #doubleValue()} – and the variables' values – as an {@link Access1D}:
     * {@link #doubleValue(int)}, {@link #get(long)} – in the order the variables were created.
     */
    public static final class Result implements Optimisation, Access1D<BigDecimal>, NumberDefinition, Comparable<Optimisation.Result> {

        public static Result of(final double value, final Optimisation.State state, final double... solution) {
            return new Result(state, value, ArrayR064.wrap(solution));
        }

        public static Result of(final Optimisation.State state, final double... solution) {
            return new Result(state, Double.NaN, Primitive1D.of(solution));
        }

        /**
         * Parse a {@link String}, as produced by the {@link #toString()} method, into a new instance.
         */
        public static Result parse(final String result) {

            int indexOfFirstSpace = result.indexOf(" ");
            int indexOfAtMark = result.indexOf(" @ ");

            String strState = result.substring(0, indexOfFirstSpace);
            String strValue = result.substring(indexOfFirstSpace + 1, indexOfAtMark);

            State state = Optimisation.State.valueOf(strState);
            double value = Double.parseDouble(strValue);

            int solutionBegin = indexOfAtMark + 5;
            int solutionEnd = result.length() - 2;

            if (solutionBegin > solutionEnd) {
                return new Result(state, value, ArrayR256.make(0));
            }

            String[] strSolution = result.substring(solutionBegin, solutionEnd).split(", ");
            ArrayR256 solution = ArrayR256.make(strSolution.length);
            for (int i = 0; i < strSolution.length; i++) {
                solution.set(i, new BigDecimal(strSolution[i]));
            }

            return new Result(state, value, solution);
        }

        public static Result wrap(final Access1D<?> solution) {
            return new Result(State.APPROXIMATE, Double.NaN, solution);
        }

        private ConstraintsMetaData myConstraintsMap = null;
        private Supplier<Access1D<?>> myDualSolution = null;
        private transient List<KeyedPrimitive<EntryPair<ModelEntity<?>, ConstraintType>>> myDualValues = null;
        private Supplier<Access1D<?>> myReducedGradient = null;
        private final Access1D<?> mySolution;
        private final Optimisation.State myState;
        private final double myValue; // Objective Function Value

        public Result(final Optimisation.State state, final Access1D<?> solution) {
            this(state, Double.NaN, solution);
        }

        public Result(final Optimisation.State state, final double value, final Access1D<?> solution) {

            super();

            ProgrammingError.throwIfNull(state, solution);

            myState = state;
            myValue = value;
            mySolution = solution;
        }

        public Result(final Optimisation.State state, final Optimisation.Result result) {
            this(state, result.getValue(), result);
        }

        @Override
        public int compareTo(final Result reference) {
            return NumberContext.compare(myValue, reference.getValue());
        }

        @Override
        public long count() {
            return mySolution.count();
        }

        /**
         * The objective function's value, the same as {@link #getValue()}.
         * <p>
         * Redundant by design: with {@link #get()} it is this result as an {@link AccessScalar}, read as the
         * Optimisation Service client's {@code OptResult} is, so that code reads the same with both.
         */
        @Override
        public double doubleValue() {
            return myValue;
        }

        @Override
        public double doubleValue(final int index) {
            return mySolution.doubleValue(index);
        }

        @Override
        public boolean equals(final Object obj) {
            if (this == obj) {
                return true;
            }
            if (obj == null || this.getClass() != obj.getClass()) {
                return false;
            }
            final Result other = (Result) obj;
            if (myState != other.myState || Double.doubleToLongBits(myValue) != Double.doubleToLongBits(other.myValue)) {
                return false;
            }
            return true;
        }

        @Override
        public BigDecimal get(final long index) {
            return TypeUtils.toBigDecimal(mySolution.get(index));
        }

        /**
         * The dual variable values (Lagrange multipliers) associated with the constraints, in the order and
         * the units of the solver's constraints.
         * <p>
         * With an {@link ExpressionsBasedModel} result a dual value {@code y} is the shadow price of the
         * constraint's active limit: the rate of change of the optimal objective function value per unit
         * increase of that limit, in the model's optimisation sense. When minimising it is therefore
         * non-negative at a lower limit and non-positive at an upper limit; when maximising the reverse. With
         * the reduced gradient {@code d} (see {@link #getReducedGradient()}) they satisfy
         * {@code ∇f(x) - Σ y ∇g(x) = d}, summing over the constraints {@code g(x)} and with the objective
         * function {@code f(x)} as it is stated in the model. A solver used directly, built with its builder,
         * documents what its dual values are, see for instance
         * {@link org.ojalgo.optimisation.linear.LinearSolver#getDualMultiplier(int)}.
         * <p>
         * If the state is {@link State#INFEASIBLE} the dual values may instead be an infeasibility
         * certificate (a Farkas ray): a combination of the constraints that no point within the variable
         * bounds satisfies, see {@link #getReducedGradient()}. With an {@link ExpressionsBasedModel} result
         * it is the same whether the model was minimised or maximised: non-negative where a constraint's
         * lower limit is used and non-positive where its upper limit is (as when minimising), so that for
         * linear constraints {@code Σ y g(x)} is at least {@code Σ y} times the limits used. The scale is
         * arbitrary, and the certificate is only as exact as the solver's tolerances. Without a certificate
         * there are neither dual values nor a reduced gradient.
         * <p>
         * If the {@link Optional} is empty the underlying {@link Solver} or {@link Integration} does not
         * provide the dual variables.
         * <p>
         * If the {@link Optional} is not empty the {@link Supplier} always returns a non-null
         * {@link Access1D} instance. The {@link Supplier} construct is to allow for lazy construction.
         */
        public Optional<Supplier<Access1D<?>>> getDualSolution() {
            return Optional.ofNullable(myDualSolution);
        }

        /**
         * The values of {@link #getDualSolution()} matched to their respective constraints (model entity and
         * constraint type pairs), in model units.
         */
        public List<KeyedPrimitive<EntryPair<ModelEntity<?>, ConstraintType>>> getDualValues() {

            if (myDualValues == null) {
                Access1D<?> duals = myDualSolution != null ? myDualSolution.get() : null;
                if (myConstraintsMap != null && duals != null && myConstraintsMap.isEntityMap() && myConstraintsMap.size() == duals.size()) {
                    myDualValues = myConstraintsMap.match(duals);
                } else {
                    myDualValues = List.of();
                }
            }
            return myDualValues;
        }

        /**
         * The dual variables or Lagrange multipliers, matched to their respective constraints (model entity
         * and constraint type pairs).
         *
         * @deprecated Use {@link #getDualValues()} instead
         */
        @Deprecated
        public List<KeyedPrimitive<EntryPair<ModelEntity<?>, ConstraintType>>> getMatchedMultipliers() {
            return this.getDualValues();
        }

        /**
         * @deprecated v57 Use {@link #getDualSolution()} instead.
         */
        @Deprecated
        public Optional<Access1D<?>> getMultipliers() {
            return this.getDualSolution().map(Supplier::get);
        }

        /**
         * The reduced gradient of the solution: {@code ∇f(x) - Σ y ∇g(x)}, with the dual values {@code y} of
         * {@link #getDualSolution()} – the constraints' terms, not the variable bounds'. It is the rate of
         * change of the optimal objective function value per unit increase of a variable's active bound, in
         * the model's optimisation sense, and at an optimum it is non-zero only for variables at an active
         * bound. When minimising it is non-negative at a lower bound and non-positive at an upper bound; when
         * maximising the reverse. Solvers that model the variable bounds as constraint rows also report those
         * multipliers as dual values, with the variables, and they then add up to the reduced gradient.
         * <p>
         * If the dual values are an infeasibility certificate (see {@link #getDualSolution()}) this is its
         * reduced gradient, {@code d = -Σ y ∇g(x)} – the objective plays no part. Within the variable bounds
         * {@code Σ y g(x)} can not be as large as {@code Σ y} times the limits used: a variable's bounds play
         * no part where {@code d} is 0, its lower bound does where {@code d} is positive and its upper bound
         * where {@code d} is negative.
         * <p>
         * If the {@link Optional} is empty the underlying {@link Solver} or {@link Integration} does not
         * provide the reduced gradient.
         * <p>
         * If the {@link Optional} is not empty the {@link Supplier} always return a non-null {@link Access1D}
         * instance. The {@link Supplier} construct is to allow for lazy construction.
         */
        public Optional<Supplier<Access1D<?>>> getReducedGradient() {
            return Optional.ofNullable(myReducedGradient);
        }

        /**
         * Will round the solution to the given precision
         */
        public Optimisation.Result getSolution(final NumberContext precision) {

            ArrayR256 solution = ArrayR256.make(this.size());
            for (int i = 0, limit = solution.data.length; i < limit; i++) {
                solution.set(i, precision.enforce(this.get(i)));
            }

            return this.withSolution(solution);
        }

        public Optimisation.State getState() {
            return myState;
        }

        /**
         * Objective Function Value
         */
        public double getValue() {
            return myValue;
        }

        @Override
        public int hashCode() {
            final int prime = 31;
            int result = 1;
            result = prime * result + (myState == null ? 0 : myState.hashCode());
            long temp = Double.doubleToLongBits(myValue);
            return prime * result + (int) (temp ^ temp >>> 32);
        }

        /**
         * The same as {@code getState().isFeasible()}.
         * <p>
         * Redundant by design: named as in the Optimisation Service client's {@code OptResult}, so that code
         * reads the same with both.
         */
        public boolean isFeasible() {
            return myState.isFeasible();
        }

        /**
         * The same as {@code getState().isOptimal()}.
         * <p>
         * Redundant by design: named as in the Optimisation Service client's {@code OptResult}, so that code
         * reads the same with both.
         */
        public boolean isOptimal() {
            return myState.isOptimal();
        }

        /**
         * @deprecated v57 Use {@link #withDualSolution(Supplier)} instead.
         */
        @Deprecated
        public Result multipliers(final Access1D<?> multipliers) {
            return this.withDualSolution(() -> multipliers);
        }

        /**
         * @deprecated v57 Use {@link #withDualValues(ConstraintsMetaData, Supplier)} instead.
         */
        @Deprecated
        public Result multipliers(final ConstraintsMetaData constraintsMap, final Access1D<?> multipliers) {
            return this.withDualValues(constraintsMap, () -> multipliers);
        }

        /**
         * @deprecated v57 Use {@link #withDualSolution(Supplier)} instead.
         */
        @Deprecated
        public Result multipliers(final double... multipliers) {
            return this.withDualSolution(() -> ArrayR064.wrap(multipliers));
        }

        @Override
        public int size() {
            return (int) this.count();
        }

        /**
         * May potentially be a very long {@link String} as it must contain all variable values. The
         * {@link String} produced here is (must be) usable by the {@link #parse(String)} method.
         */
        @Override
        public String toString() {
            return myState + " " + myValue + " @ " + Access1D.toString(mySolution);
        }

        public Result withAdjustedValue(final double adjustment) {
            return this.withValue(myValue + adjustment);
        }

        public Result withDualSolution(final Supplier<Access1D<?>> dualSolution) {
            myDualSolution = dualSolution;
            return this;
        }

        public Result withDualValues(final ConstraintsMetaData constraintsMap, final Supplier<Access1D<?>> dualSolution) {
            myConstraintsMap = constraintsMap;
            myDualSolution = dualSolution;
            return this;
        }

        public Result withNegatedValue() {
            return this.withValue(-myValue);
        }

        public Result withReducedGradient(final Supplier<Access1D<?>> reducedGradient) {
            myReducedGradient = reducedGradient;
            return this;
        }

        public Result withSolution(final Access1D<?> solution) {

            Result retVal = new Result(myState, myValue, solution);

            this.multipliers(retVal);

            if (solution.size() == mySolution.size()) {
                retVal = retVal.withReducedGradient(myReducedGradient);
            }

            return retVal;
        }

        public Result withSolutionLength(final int length) {

            ArrayR064 solution = ArrayR064.make(length);

            for (int i = 0, limit = Math.min(solution.size(), mySolution.size()); i < limit; i++) {
                solution.set(i, mySolution.doubleValue(i));
            }

            return this.withSolution(solution);
        }

        public Result withState(final State state) {

            Result retVal = new Result(state, myValue, mySolution);

            this.multipliers(retVal);

            return retVal.withReducedGradient(myReducedGradient);
        }

        public Result withValue(final double value) {

            Result retVal = new Result(myState, value, mySolution);

            this.multipliers(retVal);

            return retVal.withReducedGradient(myReducedGradient);
        }

        private void multipliers(final Result target) {

            Optional<Supplier<Access1D<?>>> dualValues = this.getDualSolution();
            if (dualValues.isPresent()) {
                target.withDualSolution(dualValues.get());
            }

            List<KeyedPrimitive<EntryPair<ModelEntity<?>, ConstraintType>>> matchedMultipliers = this.getDualValues();
            if (matchedMultipliers.size() > 0) {
                target.multipliers(matchedMultipliers);
            }
        }

        Result multipliers(final List<KeyedPrimitive<EntryPair<ModelEntity<?>, ConstraintType>>> matchedMultipliers) {
            myDualValues = matchedMultipliers;
            return this;
        }

        /**
         * @see ExpressionsBasedModel.Integration#toModelDuals(Result, ExpressionsBasedModel, Sense)
         */
        Result withModelDuals(final boolean negate) {

            Supplier<Access1D<?>> solverDuals = myDualSolution;

            if (solverDuals != null) {

                ConstraintsMetaData constraintsMap = myConstraintsMap;

                if (constraintsMap != null) {
                    myDualSolution = () -> ArrayR064.wrap(constraintsMap.toModelDuals(solverDuals.get(), negate));
                    myConstraintsMap = constraintsMap.withoutSignedRows();
                } else {
                    myDualSolution = () -> {
                        Access1D<?> multipliers = solverDuals.get();
                        double[] duals = new double[multipliers.size()];
                        for (int i = 0; i < duals.length; i++) {
                            duals[i] = negate ? multipliers.doubleValue(i) : -multipliers.doubleValue(i);
                        }
                        return ArrayR064.wrap(duals);
                    };
                }

                myDualValues = null;
            }

            return this;
        }

    }

    /**
     * @see ModelSubmitter
     */
    @FunctionalInterface
    interface ResultPoller {

        String poll(String key) throws Exception;

    }

    public enum Sense implements Optimisation {

        MAX, MIN;

        public Optimisation.Result solve(final ExpressionsBasedModel model) {
            return this == MIN ? model.minimise() : model.maximise();
        }

        public Optimisation.Result solve(final ExpressionsBasedModel model, final ExpressionsBasedModel.Integration<?> integration) {
            return this == MIN ? model.minimise(integration) : model.maximise(integration);
        }

    }

    /**
     * An {@linkplain Optimisation.Solver} instance implements a specific optimisation algorithm. Typically
     * each algorithm solves problems of (at least) one problem category. {@linkplain Optimisation.Model}
     * represents a problem category.
     * <p>
     * A solver internally works with primitive double.
     *
     * @author apete
     */
    public interface Solver extends Optimisation {

        /**
         * Cleanup when a solver instance is no longer needed.
         */
        default void dispose() {
            // The default implementation does nothing.
        }

        default Optimisation.Result solve() {
            return this.solve(null);
        }

        Optimisation.Result solve(Optimisation.Result kickStarter);

    }

    public enum State implements Optimisation {

        /**
         * Approximate and/or Intermediate solution - Iteration point Probably infeasible, but still "good"
         */
        APPROXIMATE(8),

        /**
         * Unique (and optimal) solution - there is no other solution that is equal or better
         */
        DISTINCT(256),

        /**
         * Unexpected failure or exception
         */
        FAILED(-1),

        /**
         * Solved - a solution that complies with all constraints
         */
        FEASIBLE(16),

        /**
         * No solution that complies with all constraints exists (found).
         * <p>
         * In practise this often means "infeasible or unbounded". The key thing is that with this state the
         * returned solution is not (known to be) feasible.
         */
        INFEASIBLE(-8),

        /**
         * The problem/model is infeasible, unbounded or otherwise invalid.
         */
        INVALID(-2),

        /**
         * Optimal solution - there is no better
         */
        OPTIMAL(64),

        /**
         * There's an infinite number of feasible solutions and no bound on the objective function value.
         * <p>
         * Note that using this state indicator implies a feasible solution! This is not in line with how many
         * other optimisation tools interpret "unbounded".
         * <p>
         * If a feasible solution has not been found, the correct state indicator to use is
         * {@link #INFEASIBLE} or possibly {@link #INVALID}, {@link #FAILED} or {@link #APPROXIMATE}.
         * <p>
         * If a problem is concluded to be unbounded but a feasible solution has been found, it may still be
         * preferable to us {@link #FEASIBLE} rather than {@link #UNBOUNDED}.
         * <p>
         * There is, unfortunately, no way to convey that a problem is proven to be unbounded without a
         * feasible solution.
         */
        UNBOUNDED(-32),

        /**
         * New/changed problem
         */
        UNEXPLORED(0),

        /**
         * Model entities and solver components (matrices) are valid
         */
        VALID(4);

        private final int myValue;

        State(final int aValue) {
            myValue = aValue;
        }

        public boolean isApproximate() {
            return this == APPROXIMATE || this.isFeasible();
        }

        public boolean isDistinct() {
            return this.absValue() >= DISTINCT.absValue();
        }

        /**
         * FAILED, INVALID, INFEASIBLE or UNBOUNDED
         */
        public boolean isFailure() {
            return myValue < 0;
        }

        public boolean isFeasible() {
            return this.absValue() >= FEASIBLE.absValue();
        }

        public boolean isOptimal() {
            return this.absValue() >= OPTIMAL.absValue();
        }

        /**
         * VALID, APPROXIMATE, FEASIBLE, OPTIMAL or DISTINCT
         */
        public boolean isSuccess() {
            return myValue > 0;
        }

        /**
         * UNEXPLORED
         */
        public boolean isUnexplored() {
            return myValue == 0;
        }

        public boolean isValid() {
            return this.absValue() >= VALID.absValue();
        }

        private int absValue() {
            return Math.abs(myValue);
        }

    }

    /**
     * Create a new optimisation environment. Models created with the no-arg constructor use a default
     * environment; create separate environments if you need different configurations for different (sets of)
     * models and solvers.
     */
    static Environment newEnvironment() {
        return new Environment();
    }

}
