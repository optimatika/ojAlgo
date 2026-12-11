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

import static org.ojalgo.function.constant.BigMath.*;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.Map.Entry;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.ojalgo.ProgrammingError;
import org.ojalgo.array.Array1D;
import org.ojalgo.array.ArrayR064;
import org.ojalgo.array.DenseArray;
import org.ojalgo.function.constant.BigMath;
import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.function.multiary.AffineFunction;
import org.ojalgo.function.multiary.MultiaryFunction;
import org.ojalgo.function.multiary.MultiaryFunction.Quadratic;
import org.ojalgo.function.multiary.QuadraticFunction;
import org.ojalgo.function.special.MissingMath;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.netio.BasicJson;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.netio.InMemoryFile;
import org.ojalgo.netio.ToFileWriter;
import org.ojalgo.optimisation.Optimisation.Integration;
import org.ojalgo.optimisation.convex.ConvexSolver;
import org.ojalgo.optimisation.integer.IntegerSolver;
import org.ojalgo.optimisation.integer.IntegerStrategy;
import org.ojalgo.optimisation.linear.LinearSolver;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Primitive1D;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.structure.Structure2D.IntRowColumn;
import org.ojalgo.type.EnumBitSet;
import org.ojalgo.type.context.NumberContext;
import org.ojalgo.type.keyvalue.EntryPair;
import org.ojalgo.type.keyvalue.EntryPair.KeyedPrimitive;

/**
 * Construct optimisation problems by combining {@link Variable}s and {@link Expression}s. Each model entity
 * becomes a constraint when lower/upper limits are set, and contributes to the objective function when a
 * weight is set.
 * <p>
 * Typical workflow:
 * <ol>
 * <li>Create a model
 * <li>Add variables via {@link #newRealVariable(String)}, {@link #newIntegerVariable(String)} or
 * {@link #newBinaryVariable(String)}, with bounds
 * <li>Add constraints via {@link #newConstraint(String)}, with coefficients and bounds
 * <li>Write the objective function in {@link #getObjective()} – or as weights on variables and expressions
 * <li>Solve with {@link #minimise()} or {@link #maximise()}
 * </ol>
 * {@snippet class = org.ojalgo.optimisation.ExpressionsBasedModelSnippets region = introduction}
 * <p>
 * The model automatically selects and configures a suitable solver, applies presolve simplifications, and
 * scales parameters for numerical stability.
 * <p>
 * Each model is associated with an {@link Optimisation.Environment} that holds solver integrations,
 * presolvers, and variable/expression factories. The no-arg constructor uses a default environment. To
 * isolate configuration (e.g. different solver integrations for different model types) create a separate
 * environment and use {@link Optimisation.Environment#newModel()} as the factory.
 *
 * @see Optimisation.Environment
 * @author apete
 */
public final class ExpressionsBasedModel implements Optimisation.Model {

    /**
     * Counts of different kinds of model entities.
     *
     * @author apete
     */
    public static final class Description implements ProblemStructure {

        public final int nbEqualityBounds;
        public final int nbEqualityConstraints;
        public final int nbIntegerVariables;
        public final int nbLowerBounds;
        public final int nbLowerConstraints;
        public final int nbNegativeVariables;
        public final int nbPositiveVariables;
        public final int nbUpperBounds;
        public final int nbUpperConstraints;
        public final int nbVariables;

        Description(final int varTotal, final int varPositive, final int varNegative, final int varInteger, final int nbLoBound, final int nbUpBound,
                final int nbEqBound, final int nbLoCnstr, final int nbUpCnstr, final int nbEqCnstr) {

            super();

            nbLowerBounds = nbLoBound;
            nbUpperBounds = nbUpBound;
            nbEqualityBounds = nbEqBound;

            nbLowerConstraints = nbLoCnstr;
            nbUpperConstraints = nbUpCnstr;
            nbEqualityConstraints = nbEqCnstr;

            nbIntegerVariables = varInteger;
            nbNegativeVariables = varNegative;
            nbPositiveVariables = varPositive;
            nbVariables = varTotal;
        }

        @Override
        public int countAdditionalConstraints() {
            return 0;
        }

        @Override
        public int countConstraints() {
            return nbEqualityConstraints + nbLowerConstraints + nbUpperConstraints;
        }

        @Override
        public int countEqualityConstraints() {
            return nbEqualityBounds;
        }

        @Override
        public int countInequalityConstraints() {
            return nbLowerConstraints + nbUpperConstraints;
        }

        @Override
        public int countVariables() {
            return nbVariables;
        }

        @Override
        public String toString() {
            return "Description [nbEqualityBounds=" + nbEqualityBounds + ", nbEqualityConstraints=" + nbEqualityConstraints + ", nbIntegerVariables="
                    + nbIntegerVariables + ", nbLowerBounds=" + nbLowerBounds + ", nbLowerConstraints=" + nbLowerConstraints + ", nbNegativeVariables="
                    + nbNegativeVariables + ", nbPositiveVariables=" + nbPositiveVariables + ", nbUpperBounds=" + nbUpperBounds + ", nbUpperConstraints="
                    + nbUpperConstraints + ", nbVariables=" + nbVariables + "]";
        }

    }

    /**
     * Connects solver constraints and variables back to model entities. Used for 2 things:
     * <ol>
     * <li>Solvers that manipulate models (like the {@link IntegerSolver}) need this to map between model
     * entities and solver indices.
     * <li>Simplifies implementation of
     * {@link ExpressionsBasedModel.Integration#toModelState(org.ojalgo.optimisation.Optimisation.Result, ExpressionsBasedModel)}.
     * </ol>
     */
    public interface EntityMap extends ProblemStructure {

        static boolean isIntegerValued(final BigDecimal limit) {
            return limit == null || limit.stripTrailingZeros().scale() <= 0;
        }

        /**
         * The number of variables, in the solver, that directly correspond to a model variable. (Not slack or
         * artificial variables.)
         * <p>
         * This defines the range of the indices that can be used with the {@link #indexOf(int)} and
         * {@link #isNegated(int)} methods.
         */
        int countModelVariables();

        /**
         * The number of slack variables.
         * <p>
         * This defines the range of the indices that can be used with the {@link #getSlack(int)} method.
         */
        int countSlackVariables();

        EntryPair<ModelEntity<?>, ConstraintType> getConstraint(int idc);

        /**
         * Returns which model entity, and constraint type, that corresponds to the slack variable at the
         * supplied index.
         *
         * @param ids Index of solver slack variable (If there are 3 slack variables this input argument
         *            should be in the range [0.2].)
         */
        EntryPair<ModelEntity<?>, ConstraintType> getSlack(int ids);

        /**
         * Converts from a solver specific variable index to the corresponding index of the variable in the
         * model. Note that not all model variables are necessarily represented in the solver, and a model
         * variable may result in multiple solver variables. Further, slack variables, artificial variables
         * and such are typically not represented in the model.
         *
         * @param solverIndex Index of solver variable
         * @return Index of model variable (negative if no map)
         */
        int indexOf(int solverIndex);

        /**
         * Build an internal integer-variable mask matching the solver's variable ordering.
         * <p>
         * Given an {@link ExpressionsBasedModel} and this {@link EntityMap}, this method inspects the model's
         * variables and the slack entities to determine which internal variables are subject to integrality
         * restrictions. The result is typically passed to
         * {@link UpdatableSolver#generateCutCandidates(boolean[], IntegerStrategy.CutConfiguration)} and used
         * by integer algorithms (for example {@link IntegerSolver} and
         * {@link org.ojalgo.optimisation.integer.NodeSolver}) to interpret the solver state.
         *
         * @param model the model that this solver instance is (or will be) solving
         * @return a boolean array where {@code true} marks an internal variable that must take integer
         *         values; the array length equals the sum of model and slack variables in this
         *         {@link EntityMap}
         */
        default boolean[] integers(final ExpressionsBasedModel model) {

            int nbProblVars = this.countModelVariables();
            int nbSlackVars = this.countSlackVariables();

            boolean[] integers = new boolean[nbProblVars + nbSlackVars];

            for (int i = 0; i < nbProblVars; i++) {
                int indexInModel = this.indexOf(i);
                Variable variable = model.getVariable(indexInModel);
                if (variable.isInteger()) {
                    integers[i] = true;
                }
            }

            for (int i = 0; i < nbSlackVars; i++) {
                EntryPair<ModelEntity<?>, ConstraintType> slack = this.getSlack(i);
                ModelEntity<?> entity = slack.getKey();
                // The slack of an integer row (integer coefficients on integer variables) is integer valued
                // only if the limit it measures the distance to is integer as well
                if (entity.isInteger() && EntityMap.isIntegerValued(entity.getLowerLimit()) && EntityMap.isIntegerValued(entity.getUpperLimit())) {
                    integers[nbProblVars + i] = true;
                }
            }

            return integers;
        }

        /**
         * Is this solver variable negated relative to the corresponding model variable?
         *
         * @param solverIndex Index of solver variable
         * @return true if this solver variable represents a negated model variable
         */
        boolean isNegated(int solverIndex);

        /**
         * Was the constraint row of this slack variable built from its entity's adjusted (scaled) parameters?
         * If so, the solver's slack is the model's slack scaled by the entity's adjustment factor, see
         * {@link ModelEntity#adjust(BigDecimal)}.
         *
         * @param ids Index of solver slack variable, as with {@link #getSlack(int)}
         */
        default boolean isSlackAdjusted(final int ids) {
            return true;
        }

    }

    public static abstract class ExpressionAnalyser extends Simplifier<Expression, ExpressionAnalyser> {

        protected ExpressionAnalyser(final int executionOrder) {
            super(executionOrder);
        }

        public abstract void simplify(Expression target, ExpressionsBasedModel model);

    }

    /**
     * Supported file formats
     */
    public enum FileFormat {

        /**
         * Native to ojAlgo and {@link ExpressionsBasedModel}
         */
        EBM,
        /**
         * FlatZinc – what the MiniZinc compiler gives a solver. Only reading is supported, and only linear
         * constraints, such as MiniZinc's linear library (the one used for MIP solvers) leaves in a model.
         */
        FZN,
        /**
         * CPLEX' LP format. Contrary to what the name suggests it's not just for LP. It can describe a
         * variety of problem types.
         * <p>
         * There are also Xpress and lp_solve LP formats. The CPLEX and Xpress formats are supposedly similar.
         * If possible to support both variants in one implementation, we'll do that. With any kind of
         * conflict we follow the CPLEX format. The lp_solve LP format is different and not supported.
         */
        LP,
        /**
         * Mathematical Programming System
         * <p>
         * There has been various extensions to the MPS format. When extended to support quadratic programming
         * (QP) the format is sometimes referred to as QPS. ojAlgo recognise these extensions as part of MPS.
         * <p>
         * Indicator constraints, an INDICATORS section, are read as constraints with a big-M derived from the
         * limits of the variables. The indicator variables are made binary.
         * <p>
         * SIF (Standard Input Format) is a superset of MPS. ojAlgo treats these files the same as MPS.
         */
        MPS;

        static FileFormat detect(final String fileName) {

            String lowerCasePath = fileName.toLowerCase();

            if (lowerCasePath.endsWith("mps") || lowerCasePath.endsWith("sif") || lowerCasePath.endsWith("qps")) {
                return FileFormat.MPS;
            }

            if (lowerCasePath.endsWith("ebm")) {
                return FileFormat.EBM;
            }

            if (lowerCasePath.endsWith("fzn")) {
                return FileFormat.FZN;
            }

            if (lowerCasePath.endsWith("lp")) {
                return FileFormat.LP;
            }

            return null;
        }
    }

    /**
     * Simplifies creating {@link Integration}s by providing some default implementations and helper methods
     * for common cases.
     * <p>
     * The defaults assume that the solver state and model state (variable indices) are identical.
     * <p>
     * The helper methods are for the very common case when the solver only works with free (not eliminated by
     * the pre-solver) variables, and need to map between the solver state and the full model state.
     */
    public static abstract class Integration<S extends Optimisation.Solver> implements Optimisation.Integration<ExpressionsBasedModel, S> {

        private static void updateDecimals(final Expression expression, final List<Variable> variables, final int[] decimals) {

            int exprDecimals = Math.max(MissingMath.decimalsOf(expression.getLowerLimit()), MissingMath.decimalsOf(expression.getUpperLimit()));

            for (Entry<IntIndex, BigDecimal> entry : expression.getLinearEntrySet()) {
                exprDecimals = Math.max(exprDecimals, MissingMath.decimalsOf(entry.getValue()));
            }

            for (Entry<IntIndex, BigDecimal> entry : expression.getLinearEntrySet()) {
                int index = entry.getKey().index;

                if (!variables.get(index).isInteger()) {
                    decimals[index] = Math.max(decimals[index], exprDecimals);
                }
            }
        }

        /**
         * @deprecated v58 Use
         *             {@link #computeReducedCostFromMultipliers(ExpressionsBasedModel, int, Result, Access1D)}
         *             instead. This version evaluates the objective's gradient at the origin, and so only
         *             includes the objective's linear part.
         */
        @Deprecated
        protected static double computeReducedCostFromMultipliers(final ExpressionsBasedModel model, final int variableIndex, final Result solverState) {
            return ExpressionsBasedModel.Integration.computeReducedCostFromMultipliers(model, variableIndex, solverState,
                    Primitive1D.of(new double[model.countVariables()]));
        }

        /**
         * Reconstructs a model-level reduced cost from first principles, using the gradient of the objective
         * function at {@code modelSolution} and the dual values reported on {@code modelState} (see
         * {@link Result#getDualValues()}): {@code rc_v = ∂f/∂x_v - Σ y_i a_iv}, with {@code f} the objective
         * as it is stated in the model. The result is in the model's optimisation sense. If the state is
         * {@link State#INFEASIBLE} the dual values are an infeasibility certificate, and the objective plays
         * no part. Useful for variables that the solver doesn't see (eliminated by presolve), and for solver
         * paths whose internal index space prevents direct pass-through of the rc.
         *
         * @param modelState    Must have the model's dual values, see
         *                      {@link #toModelDuals(Result, ExpressionsBasedModel, Optimisation.Sense)}
         * @param modelSolution The solution in model space (all variables, including the fixed ones), where
         *                      the gradient of a quadratic objective is evaluated
         */
        protected static double computeReducedCostFromMultipliers(final ExpressionsBasedModel model, final int variableIndex, final Result modelState,
                final Access1D<?> modelSolution) {

            IntIndex key = new IntIndex(variableIndex);

            double rc = PrimitiveMath.ZERO;

            if (modelState.getState() != State.INFEASIBLE) {
                Expression objective = model.objective();
                rc = objective.doubleValue(key, false);
                if (objective.isAnyQuadraticFactorNonZero()) {
                    for (IntRowColumn quadratic : objective.getQuadraticKeySet()) {
                        double factor = objective.doubleValue(quadratic, false);
                        if (quadratic.row == variableIndex) {
                            rc += factor * modelSolution.doubleValue(quadratic.column);
                        }
                        if (quadratic.column == variableIndex) {
                            rc += factor * modelSolution.doubleValue(quadratic.row);
                        }
                    }
                }
            }

            for (EntryPair.KeyedPrimitive<EntryPair<ModelEntity<?>, ConstraintType>> kp : modelState.getDualValues()) {
                ModelEntity<?> entity = kp.getKey().getKey();
                if ((entity instanceof Expression expression) && expression.getLinearKeySet().contains(key)) {
                    rc -= expression.doubleValue(key, false) * kp.doubleValue();
                }
            }

            return rc;
        }

        /**
         * Computes the scaling exponent for this particular {@link Expression} taking in to account how the
         * variables are already scaled.
         */
        protected static int deduceExpressionScale(final Expression expression, final int[] variableScales) {

            int lowerScale = MissingMath.decimalsOf(expression.getLowerLimit());
            int upperScale = MissingMath.decimalsOf(expression.getUpperLimit());
            int retVal = Math.max(lowerScale, upperScale);

            for (Entry<IntIndex, BigDecimal> entry : expression.getLinearEntrySet()) {
                IntIndex key = entry.getKey();
                BigDecimal value = entry.getValue();
                int index = key.index;
                int scale = variableScales[index];

                if (scale > 0) {
                    value = value.scaleByPowerOfTen(-scale);
                }

                retVal = Math.max(retVal, MissingMath.decimalsOf(value));
            }

            return retVal;
        }

        /**
         * Computes per-variable scaling exponents for representing continuous variables as scaled integers.
         * The logic looks at variable bounds as well as the variables' coefficients in the expressions
         * (constraints and objective). The returned array matches the total number of variables in the model,
         * but integer variables always have scale 0.
         */
        protected static int[] deduceVariableScales(final ExpressionsBasedModel model) {

            List<Variable> variables = model.getVariables();

            int nbVars = variables.size();
            int[] scales = new int[nbVars];

            boolean mixed = false;

            for (int i = 0; i < nbVars; i++) {
                Variable variable = variables.get(i);
                if (!variable.isInteger()) {
                    int lowerScale = MissingMath.decimalsOf(variable.getLowerLimit());
                    int upperScale = MissingMath.decimalsOf(variable.getUpperLimit());
                    scales[i] = Math.max(lowerScale, upperScale);
                    mixed = true;
                }
            }

            if (mixed) {

                model.constraints().forEach(constraint -> {
                    ExpressionsBasedModel.Integration.updateDecimals(constraint, variables, scales);
                });

                ExpressionsBasedModel.Integration.updateDecimals(model.objective(), variables, scales);
            }

            return scales;
        }

        /**
         * @deprecated v58 Use
         *             {@link #expandFreeToFull(Optimisation.Result, ExpressionsBasedModel, DenseArray.Factory, Optional, Optimisation.Sense)}
         *             instead. This version assumes the solver minimises, so the value of a solver that
         *             maximises natively would be negated.
         */
        @Deprecated
        protected static Result expandFreeToFull(final Result solverState, final ExpressionsBasedModel model, final DenseArray.Factory<?, ?> factory) {
            return ExpressionsBasedModel.Integration.expandFreeToFull(solverState, model, factory, Optional.empty(), Optimisation.Sense.MIN);
        }

        /**
         * @deprecated v58 Use
         *             {@link #expandFreeToFull(Optimisation.Result, ExpressionsBasedModel, DenseArray.Factory, Optional, Optimisation.Sense)}
         *             instead. This version assumes the solver minimises, so the value and reduced gradient
         *             of a solver that maximises natively would be negated.
         */
        @Deprecated
        protected static Result expandFreeToFull(final Result solverState, final ExpressionsBasedModel model, final DenseArray.Factory<?, ?> factory,
                final Optional<Supplier<Access1D<?>>> reducedGradient) {
            return ExpressionsBasedModel.Integration.expandFreeToFull(solverState, model, factory, reducedGradient, Optimisation.Sense.MIN);
        }

        /**
         * Maps the result of a solver that only works with the free (not presolve-fixed) variables to the
         * full model: the solution, the objective function value (adding
         * {@link #getObjectiveAdjustment(ExpressionsBasedModel)}, the objective constant and the contribution
         * of the fixed variables) and the reduced gradient (reconstructing it, from first principles, for the
         * fixed variables the solver does not see). The solver's value and reduced gradient must already be
         * in model units, with any objective scaling undone, and its dual values must already be the model's,
         * see {@link #toModelDuals(Result, ExpressionsBasedModel, Optimisation.Sense)}.
         *
         * @param solverSense the {@link Optimisation.Sense} the solver internally optimises in (usually fixed
         *                    per solver — most simplex/QP solvers minimise), or null if it optimises in the
         *                    model's own sense. If this differs from the model's
         *                    {@link ExpressionsBasedModel#getOptimisationSense() optimisation sense}, the
         *                    value and the reduced gradient are negated when mapped back to the model so that
         *                    callers always see them in the model's sense – but not the reduced gradient of
         *                    an infeasibility certificate.
         */
        protected static Result expandFreeToFull(final Result solverState, final ExpressionsBasedModel model, final DenseArray.Factory<?, ?> factory,
                final Optional<Supplier<Access1D<?>>> reducedGradient, final Optimisation.Sense solverSense) {

            List<Variable> freeVariables = model.getFreeVariables();
            Set<IntIndex> fixedVariables = model.getFixedVariables();
            int nbFreeVars = freeVariables.size();
            int nbModelVars = model.countVariables();

            DenseArray<?> modelSolution = factory.make(nbModelVars);

            if (modelSolution.isPrimitive()) {
                for (int i = 0; i < nbFreeVars; i++) {
                    modelSolution.set(model.indexOf(freeVariables.get(i)), solverState.doubleValue(i));
                }
            } else {
                for (int i = 0; i < nbFreeVars; i++) {
                    modelSolution.set(model.indexOf(freeVariables.get(i)), solverState.get(i));
                }
            }

            for (IntIndex fixed : fixedVariables) {
                modelSolution.set(fixed.index, model.getVariable(fixed.index).getValue());
            }

            Optimisation.Sense modelSense = model.getOptimisationSense();
            boolean negate = solverSense != null && modelSense != null && solverSense != modelSense;

            Result retVal = solverState.withSolution(modelSolution);

            if (negate) {
                retVal = retVal.withNegatedValue();
            }
            retVal = retVal.withAdjustedValue(ExpressionsBasedModel.Integration.getObjectiveAdjustment(model));

            if (reducedGradient.isPresent()) {

                boolean negateGradient = negate && solverState.getState() != State.INFEASIBLE;

                Supplier<Access1D<?>> gradientSupplier = () -> {
                    DenseArray<?> fullGradient = factory.make(nbModelVars);
                    Access1D<?> freeGradient = reducedGradient.get().get();
                    for (int i = 0; i < nbFreeVars; i++) {
                        double v = freeGradient.doubleValue(i);
                        fullGradient.set(model.indexOf(freeVariables.get(i)), negateGradient ? -v : v);
                    }
                    for (IntIndex fixed : fixedVariables) {
                        fullGradient.set(fixed.index,
                                ExpressionsBasedModel.Integration.computeReducedCostFromMultipliers(model, fixed.index, solverState, modelSolution));
                    }
                    return fullGradient;
                };

                retVal = retVal.withReducedGradient(gradientSupplier);
            }

            return retVal;
        }

        protected static int getIndexOfFreeInSolver(final ExpressionsBasedModel model, final Variable variable) {
            return model.indexOfFreeVariable(variable);
        }

        /**
         * The objective constant plus the contribution of the presolve-fixed variables, in model units and
         * the model's sense, as stashed when the model's objective is compensated for the fixed variables
         * (see {@link Expression#compensate(Set)}). This is what an integration that only passes the free
         * variables to its solver needs to add to the solver's objective function value. Returns 0 if nothing
         * has been stashed.
         */
        protected static double getObjectiveAdjustment(final ExpressionsBasedModel model) {
            return model.getObjectiveAdjustment().doubleValue();
        }

        /**
         * The model's objective constant, in model units and the model's sense. This is what an integration
         * that passes all the model's variables (none eliminated) to its solver needs to add to the solver's
         * objective function value.
         */
        protected static double getObjectiveConstant(final ExpressionsBasedModel model) {
            return model.getObjectiveConstant().doubleValue();
        }

        protected final static boolean isSwitch(final ExpressionsBasedModel model, final IntegrationProperty property) {
            return model.isIntegrationSwitch(property);
        }

        protected static Result reduceFullToFree(final Result modelState, final ExpressionsBasedModel model, final DenseArray.Factory<?, ?> factory) {

            List<Variable> freeVariables = model.getFreeVariables();
            int nbFreeVars = freeVariables.size();

            DenseArray<?> solverSolution = factory.make(nbFreeVars);

            for (int i = 0; i < nbFreeVars; i++) {
                Variable variable = freeVariables.get(i);
                int modelIndex = model.indexOf(variable);
                solverSolution.set(i, modelState.doubleValue(modelIndex));
            }

            return modelState.withSolution(solverSolution);
        }

        protected final static void setSwitch(final ExpressionsBasedModel model, final IntegrationProperty property, final boolean value) {
            model.setIntegrationSwitch(property, value);
        }

        /**
         * Completes an INFEASIBLE result that has the dual values of an infeasibility certificate (see
         * {@link Result#getDualSolution()}): attaches its reduced gradient, {@code -Σ y ∇g(x)}, after
         * verifying the certificate against the model. The constraints combined, {@code Σ y g(x)}, are at
         * least {@code Σ y} times the limits used, and the certificate holds if that is more than the
         * combination can be within the variable bounds. A combination of a variable's coefficients that is
         * small, relative to the terms it combines, is taken to be 0 – noise in an approximate certificate.
         * If the certificate does not hold, or a quadratic constraint is part of it, the result is returned
         * without dual values.
         *
         * @param noise Relative to the magnitude of the terms combined, this small is 0
         */
        protected static Result toInfeasibilityCertificate(final Result infeasible, final ExpressionsBasedModel model, final double noise) {

            List<KeyedPrimitive<EntryPair<ModelEntity<?>, ConstraintType>>> duals = infeasible.getDualValues();

            Result withoutCertificate = new Result(State.INFEASIBLE, infeasible);

            double largest = PrimitiveMath.ZERO;
            for (KeyedPrimitive<EntryPair<ModelEntity<?>, ConstraintType>> dual : duals) {
                largest = Math.max(largest, Math.abs(dual.doubleValue()));
            }
            if (largest <= PrimitiveMath.ZERO) {
                return withoutCertificate;
            }

            int nbVars = model.countVariables();
            double[] combined = new double[nbVars];
            double[] magnitudes = new double[nbVars];

            double limits = PrimitiveMath.ZERO;
            double scale = largest;

            for (KeyedPrimitive<EntryPair<ModelEntity<?>, ConstraintType>> dual : duals) {

                ModelEntity<?> entity = dual.getKey().left();
                double value = dual.doubleValue();

                if (!(entity instanceof Expression expression) || Math.abs(value) <= noise * largest) {
                    continue;
                }

                if (expression.isAnyQuadraticFactorNonZero()) {
                    return withoutCertificate;
                }

                for (IntIndex key : expression.getLinearKeySet()) {
                    double term = expression.doubleValue(key, false) * value;
                    combined[key.index] += term;
                    magnitudes[key.index] += Math.abs(term);
                }

                BigDecimal limit = value > PrimitiveMath.ZERO ? expression.getLowerLimit() : expression.getUpperLimit();
                if (limit == null) {
                    return withoutCertificate;
                }
                limits += value * limit.doubleValue();
                scale += Math.abs(value * limit.doubleValue());
            }

            double largestCombination = PrimitiveMath.ZERO;

            for (int j = 0; j < nbVars; j++) {

                if (Math.abs(combined[j]) <= noise * magnitudes[j]) {
                    combined[j] = PrimitiveMath.ZERO;
                    continue;
                }

                Variable variable = model.getVariable(j);
                BigDecimal bound = combined[j] > PrimitiveMath.ZERO ? variable.getUpperLimit() : variable.getLowerLimit();
                if (bound == null) {
                    return withoutCertificate;
                }
                largestCombination += combined[j] * bound.doubleValue();
                scale += Math.abs(combined[j] * bound.doubleValue());
            }

            if (limits - largestCombination <= noise * scale) {
                return withoutCertificate;
            }

            for (int j = 0; j < nbVars; j++) {
                combined[j] = -combined[j];
            }

            return infeasible.withReducedGradient(() -> ArrayR064.wrap(combined));
        }

        /**
         * Converts the dual values of ojAlgo's own solvers to those of the model, see
         * {@link Result#getDualSolution()}. Those solvers minimise, and return the multipliers of inequality
         * constraints non-negative, with LOWER constraints entering the Lagrangian with a minus sign (or as
         * signed rows, see {@link ConstraintsMetaData#setSignedRows(boolean)}). Changes, and returns,
         * {@code solverState}.
         *
         * @param solverSense The sense the solver optimises in. If it differs from the model's (a
         *                    maximisation solved as a minimisation of the negated objective), the dual values
         *                    are negated – but not those of an infeasibility certificate, which does not
         *                    depend on the sense.
         */
        protected static Result toModelDuals(final Result solverState, final ExpressionsBasedModel model, final Optimisation.Sense solverSense) {

            Optimisation.Sense modelSense = model.getOptimisationSense();
            boolean negate = solverState.getState() != State.INFEASIBLE && solverSense != null && modelSense != null && solverSense != modelSense;

            return solverState.withModelDuals(negate);
        }

        /**
         * @deprecated v57 Not needed. Use
         *             {@link #prepareSolverCandidate(org.ojalgo.optimisation.Optimisation.Result, ExpressionsBasedModel)}
         *             instead
         */
        @Deprecated
        @Override
        public final Result extractSolverState(final ExpressionsBasedModel model) {
            return this.toSolverState(model.getVariableValues(), model);
        }

        /**
         * Preserves the historical kick-starter behaviour: when no candidate is supplied one is derived
         * (cheaply) from the model, then converted to solver state. Solvers that ignore the kick-starter
         * should override this to always return {@code null}.
         */
        @Override
        public Result prepareSolverCandidate(final Result candidateModelState, final ExpressionsBasedModel model) {
            Result modelState = candidateModelState != null ? candidateModelState : model.getVariableValues();
            return this.toSolverState(modelState, model);
        }

        /**
         * The reverse of {@link #toSolverState(Optimisation.Result, ExpressionsBasedModel)}.
         *
         * @see #reduceFullToFree(Optimisation.Result, ExpressionsBasedModel, DenseArray.Factory)
         * @see #expandFreeToFull(Optimisation.Result, ExpressionsBasedModel, DenseArray.Factory, Optional)
         */
        @Override
        public Result toModelState(final Result solverState, final ExpressionsBasedModel model) {
            return solverState;
        }

        /**
         * This default implementation assumes the solver state and model state are identical, and simply
         * returns the supplied model state.
         * <p>
         * In any case where the set of variables present in the solver does not match what's in the model
         * one-to-one, this method and its reciprocal
         * {@link #toModelState(Optimisation.Result, ExpressionsBasedModel)} needs to be overridden with
         * custom mapping implementations.
         * <p>
         * A very common case is when the solver only works with free (not eliminated by the pre-solver)
         * variables. There are helper methods to do just that.
         *
         * @see #reduceFullToFree(Optimisation.Result, ExpressionsBasedModel, DenseArray.Factory)
         * @see #expandFreeToFull(Optimisation.Result, ExpressionsBasedModel, DenseArray.Factory, Optional)
         */
        @Override
        public Result toSolverState(final Result modelState, final ExpressionsBasedModel model) {
            return modelState;
        }

        /**
         * Use this to limit the cases where this {@link Integration} would be used.
         * <p>
         * Returns a new Integration instance where the supplied {@link Predicate} needs to test true in
         * addition to the underlying {@link #isCapable(Optimisation.Model)}.
         */
        public final ExpressionsBasedModel.Integration<S> withCapabilityPredicate(final Predicate<ExpressionsBasedModel> capabilityPredicate) {
            return new ConfiguredIntegration<>(this, capabilityPredicate, null);
        }

        /**
         * Intercept and modify the {@link Optimisation.Options} instance before building the solver.
         */
        public final ExpressionsBasedModel.Integration<S> withOptionsModifier(final Consumer<Optimisation.Options> optionsModifier) {
            return new ConfiguredIntegration<>(this, null, optionsModifier);
        }

        /**
         * This implementation returns the index of the variable in the model. Override if you need something
         * else. The utility {@link #getIndexOfFreeInSolver(ExpressionsBasedModel, Variable)} can be used if
         * the solver only works with free variables.
         *
         * @return The index with which one can reference parameters related to this variable in the solver.
         */
        protected int getIndexInSolver(final ExpressionsBasedModel model, final Variable variable) {
            return variable.getIndex().index;
        }

        /**
         * Some solvers are hard-wired to solve either min or max problems. (Typically ojAlgo's built-in
         * solvers are implemented that way.) If that's the case this method should indicate what the
         * convention is. Returning null indicates there is no convention/hard-wire, and the solver will
         * either min or max depending what's specified.
         * <p>
         * When the solver's sense is hard-wired some things, like the sign of the optimal value or the
         * reduced costs, may have to be adjusted.
         * <p>
         * Since this was a late addition to this class a default implementation was needed, and null is
         * commonly the correct return value for 3:d party solvers.
         */
        protected Optimisation.Sense getSolverSense() {
            return null;
        }

        /**
         * The objective function over the columns, as the model has it (the sense is not part of it), with
         * the coefficients and the constant scaled by the objective's adjustment factor if
         * {@link #ADJUSTED_OBJECTIVE}.
         */
        protected MultiaryFunction.TwiceDifferentiable<Double> toFunction(final Expression expression, final int arity, final ExpressionsBasedModel model,
                final boolean adjusted) {

            BigDecimal constant = expression.getConstant();
            if (adjusted) {
                constant = constant.multiply(BigDecimal.valueOf(expression.getAdjustmentFactor()));
            }

            if (expression.isAnyQuadraticFactorNonZero()) {

                QuadraticFunction<Double> retVal = QuadraticFunction.factory(R064Store.FACTORY).make(arity);

                for (IntRowColumn key : expression.getQuadraticKeySet()) {
                    int row = model.indexOfFreeVariable(key.row);
                    int col = model.indexOfFreeVariable(key.column);
                    retVal.quadratic().set(row, col, expression.doubleValue(key, adjusted));
                }

                for (IntIndex key : expression.getLinearKeySet()) {
                    retVal.linear().set(model.indexOfFreeVariable(key), expression.doubleValue(key, adjusted));
                }

                retVal.setConstant(constant);

                return retVal;

            } else {

                AffineFunction<Double> retVal = AffineFunction.factory(R064Store.FACTORY).make(arity);

                for (IntIndex key : expression.getLinearKeySet()) {
                    retVal.linear().set(model.indexOfFreeVariable(key), expression.doubleValue(key, adjusted));
                }

                retVal.setConstant(constant);

                return retVal;
            }
        }

    }

    /**
     * Various switches that can be set by solver integrations to control its own behaviour. Typically used
     * when a single integration is a facade delegating to a set of (switching between a pair of) other
     * integrations.
     * <p>
     * The various properties are here for very specific use cases, but have been given generic names to
     * encourage reuse.
     * <p>
     * Solver integrations are (absolutely have to be) stateless. If they contain logic that cause them to
     * take different paths, information about that needs to be stored in the model (or solver) instance.
     * That's what these properties are for.
     *
     * @see ExpressionsBasedModel.Integration#setSwitch(ExpressionsBasedModel, IntegrationProperty, boolean)
     * @see ExpressionsBasedModel.Integration#isSwitch(ExpressionsBasedModel, IntegrationProperty)
     */
    public enum IntegrationProperty {

        /**
         * Any integration that can switch between an active-set method and an ADMM method.
         * <p>
         * ACTIVE_SET==false, ADMM==true
         */
        ACTIVE_SET_OR_ADMM,
        /**
         * Any integration that can switch between Java and native code solvers.
         * <p>
         * JAVA==false, NATIVE==true
         */
        JAVA_OR_NATIVE_CODE,
        /**
         * Any integration that can handle both linear (LC) and quadratic (QC) constraints.
         * <p>
         * LC==false, QC==true
         */
        LC_OR_QC,
        /**
         * Any integration that can handle both LP and QP models.
         * <p>
         * LP==false, QP==true
         */
        LP_OR_QP,
        /**
         * Any LP solver integration that can switch between primal and dual algorithm implementations.
         * <p>
         * PRIMAL==false, DUAL==true
         */
        PRIMAL_OR_DUAL_LP,
        /**
         * Set by {@link IntermediateSolver} while it generates a solver that will be given bounds the model
         * does not have, see {@link IntermediateSolver#update(int, double, double)}. The solver must accept
         * those, so an integration must not reduce the model based on its variables' bounds.
         */
        SOLVER_ONLY_BOUNDS,
        /**
         * Something temporary or experimental that does not yet have a specific constant.
         */
        TEMPORARY;

    }

    public static abstract class Presolver extends Simplifier<Expression, Presolver> {

        protected Presolver(final int executionOrder) {
            super(executionOrder);
        }

        /**
         * @return True if any model entity was modified so that a re-run of the presolvers is necessary -
         *         typically when/if a variable was fixed.
         */
        public abstract boolean simplify(Expression expression, Set<IntIndex> remaining, BigDecimal lower, BigDecimal upper, NumberContext precision);

        @Override
        protected boolean isApplicable(final Expression target) {
            return target.isConstraint() && !target.isInfeasible() && !target.isRedundant() && target.countQuadraticFactors() == 0;
        }

    }

    public static abstract class Simplifier<ME extends ModelEntity<?>, S extends Simplifier<?, ?>> implements Comparable<S> {

        protected static final void fix(final Variable variable, final BigDecimal value) {
            variable.setFixed(value);
        }

        protected static final void markDegenerate(final Expression expression) {
            expression.setDegenerate();
        }

        protected static final void markInfeasible(final Expression expression) {
            expression.setInfeasible();
        }

        protected static final void markRedundant(final Expression expression) {
            expression.setRedundant();
        }

        protected static final Variable resolve(final Expression expression, final IntIndex index) {
            return expression.resolve(index);
        }

        protected static final boolean validate(final Variable variable, final BigDecimal value, final NumberContext context) {
            return variable.validate(value, context, null);
        }

        private final int myExecutionOrder;

        private final UUID myUUID = UUID.randomUUID();

        Simplifier(final int executionOrder) {
            super();
            myExecutionOrder = executionOrder;
        }

        @Override
        public final int compareTo(final S reference) {
            return Integer.compare(myExecutionOrder, reference.getExecutionOrder());
        }

        @Override
        public final boolean equals(final Object obj) {
            if (this == obj) {
                return true;
            }
            if (obj == null || !(obj instanceof Simplifier)) {
                return false;
            }
            final Simplifier<?, ?> other = (Simplifier<?, ?>) obj;
            if (myUUID == null) {
                if (other.myUUID != null) {
                    return false;
                }
            } else if (!myUUID.equals(other.myUUID)) {
                return false;
            }
            return true;
        }

        @Override
        public final int hashCode() {
            final int prime = 31;
            int result = 1;
            return prime * result + (myUUID == null ? 0 : myUUID.hashCode());
        }

        protected abstract boolean isApplicable(final ME target);

        final int getExecutionOrder() {
            return myExecutionOrder;
        }

    }

    public static abstract class VariableAnalyser extends Simplifier<Variable, VariableAnalyser> {

        protected VariableAnalyser(final int executionOrder) {
            super(executionOrder);
        }

        public abstract void simplify(Variable target, ExpressionsBasedModel model);

    }

    static final class DefaultIntermediate extends IntermediateSolver {

        DefaultIntermediate(final ExpressionsBasedModel model) {
            super(model);
        }

    }

    static final class IntegrationWrapper extends ExpressionsBasedModel.Integration<Optimisation.Solver> {

        private final Optimisation.Integration<ExpressionsBasedModel, ?> myDelegate;

        IntegrationWrapper(final Optimisation.Integration<ExpressionsBasedModel, ?> delegate) {
            super();
            myDelegate = delegate;
        }

        @Override
        public Solver build(final ExpressionsBasedModel model) {
            return myDelegate.build(model);
        }

        @Override
        public boolean isCapable(final ExpressionsBasedModel model) {
            return myDelegate.isCapable(model);
        }

        @Override
        public Result prepareSolverCandidate(final Result candidateModelState, final ExpressionsBasedModel model) {
            return myDelegate.prepareSolverCandidate(candidateModelState, model);
        }

        @Override
        public Result toModelState(final Result solverState, final ExpressionsBasedModel model) {
            return myDelegate.toModelState(solverState, model);
        }

        @Override
        public Result toSolverState(final Result modelState, final ExpressionsBasedModel model) {
            return myDelegate.toSolverState(modelState, model);
        }

        @Override
        protected Sense getSolverSense() {
            return null;
        }

    }

    static final class VariablesCategorisation {

        private transient int[] myFreeIndices = null;
        private final List<Variable> myFreeVariables = new ArrayList<>();
        private transient int[] myIntegerIndices = null;
        private final List<Variable> myIntegerVariables = new ArrayList<>();
        private transient int[] myNegativeIndices = null;
        private final List<Variable> myNegativeVariables = new ArrayList<>();
        private transient int[] myPositiveIndices = null;
        private final List<Variable> myPositiveVariables = new ArrayList<>();

        private void free(final ArrayList<Variable> variables) {
            if (myFreeIndices == null || myFreeIndices.length != variables.size()) {
                this.update(variables);
            }
        }

        private void integer(final ArrayList<Variable> variables) {
            if (myIntegerIndices == null || myIntegerIndices.length != variables.size()) {
                this.update(variables);
            }
        }

        private void negative(final ArrayList<Variable> variables) {
            if (myNegativeIndices == null || myNegativeIndices.length != variables.size()) {
                this.update(variables);
            }
        }

        private void positive(final ArrayList<Variable> variables) {
            if (myPositiveIndices == null || myPositiveIndices.length != variables.size()) {
                this.update(variables);
            }
        }

        List<Variable> getFreeVariables(final ArrayList<Variable> variables) {
            this.free(variables);
            return myFreeVariables;
        }

        List<Variable> getIntegerVariables(final ArrayList<Variable> variables) {
            this.integer(variables);
            return myIntegerVariables;
        }

        List<Variable> getNegativeVariables(final ArrayList<Variable> variables) {
            this.negative(variables);
            return myNegativeVariables;
        }

        List<Variable> getPositiveVariables(final ArrayList<Variable> variables) {
            this.positive(variables);
            return myPositiveVariables;
        }

        int indexOfFreeVariable(final int globalIndex, final ArrayList<Variable> variables) {
            this.free(variables);
            return myFreeIndices[globalIndex];
        }

        int indexOfIntegerVariable(final int globalIndex, final ArrayList<Variable> variables) {
            this.integer(variables);
            return myIntegerIndices[globalIndex];
        }

        int indexOfNegativeVariable(final int globalIndex, final ArrayList<Variable> variables) {
            this.negative(variables);
            return myNegativeIndices[globalIndex];
        }

        int indexOfPositiveVariable(final int globalIndex, final ArrayList<Variable> variables) {
            this.positive(variables);
            return myPositiveIndices[globalIndex];
        }

        void reset() {

            myFreeVariables.clear();
            myFreeIndices = null;

            myPositiveVariables.clear();
            myPositiveIndices = null;

            myNegativeVariables.clear();
            myNegativeIndices = null;

            myIntegerVariables.clear();
            myIntegerIndices = null;
        }

        void update(final ArrayList<Variable> variables) {

            int nbVariables = variables.size();

            myFreeVariables.clear();
            myFreeIndices = new int[nbVariables];
            Arrays.fill(myFreeIndices, -1);

            myPositiveVariables.clear();
            myPositiveIndices = new int[nbVariables];
            Arrays.fill(myPositiveIndices, -1);

            myNegativeVariables.clear();
            myNegativeIndices = new int[nbVariables];
            Arrays.fill(myNegativeIndices, -1);

            myIntegerVariables.clear();
            myIntegerIndices = new int[nbVariables];
            Arrays.fill(myIntegerIndices, -1);

            for (int i = 0; i < nbVariables; i++) {

                Variable tmpVariable = variables.get(i);

                if (!tmpVariable.isFixed()) {

                    myFreeVariables.add(tmpVariable);
                    myFreeIndices[i] = myFreeVariables.size() - 1;

                    if (!tmpVariable.isUpperLimitSet() || tmpVariable.getUpperLimit().signum() == 1) {
                        myPositiveVariables.add(tmpVariable);
                        myPositiveIndices[i] = myPositiveVariables.size() - 1;
                    }

                    if (!tmpVariable.isLowerLimitSet() || tmpVariable.getLowerLimit().signum() == -1) {
                        myNegativeVariables.add(tmpVariable);
                        myNegativeIndices[i] = myNegativeVariables.size() - 1;
                    }

                    if (tmpVariable.isInteger()) {
                        myIntegerVariables.add(tmpVariable);
                        myIntegerIndices[i] = myIntegerVariables.size() - 1;
                    }
                }
            }
        }
    }

    /**
     * The default optimisation environment.
     */
    private static final Optimisation.Environment ENVIRONMENT = new Optimisation.Environment();
    private static final String NEW_LINE = "\n";
    private static final String OBJ_FUNC_AS_CONSTR_KEY = UUID.randomUUID().toString();
    private static final String START_END = "############################################\n";
    static final String OBJECTIVE = "Generated/Aggregated Objective";
    /**
     * The name of the expression {@link #getObjective()} returns, and the objective function's name in the
     * file formats when it has none of its own – as CPLEX names it.
     */
    static final String OBJECTIVE_EXPRESSION = "obj";

    /**
     * Register a solver integration with the default environment. Models created with the no-arg constructor
     * will use this integration. For isolated configuration, register integrations on a separate
     * {@link Optimisation.Environment} instead.
     *
     * @see Optimisation.Environment#addIntegration(Integration)
     */
    public static boolean addIntegration(final Optimisation.Integration<ExpressionsBasedModel, ?> integration) {
        if (integration instanceof ExpressionsBasedModel.Integration<?>) {
            return ENVIRONMENT.addIntegration((ExpressionsBasedModel.Integration<?>) integration);
        } else {
            return ENVIRONMENT.addIntegration(new IntegrationWrapper(integration));
        }
    }

    /**
     * Delegates to the default environment. For isolated configuration use a separate
     * {@link Optimisation.Environment}.
     *
     * @see Optimisation.Environment#addPresolver(Presolver)
     */
    public static boolean addPresolver(final ExpressionsBasedModel.Simplifier<?, ?> presolver) {
        return ENVIRONMENT.addPresolver(presolver);
    }

    /**
     * Delegates to the default environment.
     *
     * @see Optimisation.Environment#clearIntegrations()
     */
    public static void clearIntegrations() {
        ENVIRONMENT.clearIntegrations();
    }

    /**
     * Delegates to the default environment.
     *
     * @see Optimisation.Environment#clearPresolvers()
     */
    public static void clearPresolvers() {
        ENVIRONMENT.clearPresolvers();
    }

    /**
     * Internal heuristic for solver selection. Not intended for external use.
     */
    public static boolean isNative(final ExpressionsBasedModel model) {

        boolean mip = model.isAnyVariableInteger();

        boolean qp = model.isAnyExpressionQuadratic();

        if (mip) {
            if (qp) {
                return false;
            } else {
                return model.countVariables() > 50 || model.countExpressions() > 40;
            }
        } else if (qp) {
            return model.countVariables() > 200 || model.countExpressions() > 200;
        } else {
            return model.countVariables() > 500 || model.countExpressions() > 400;
        }
    }

    /**
     * Apart from the "native" EBM file format, currently only supports the MPS file format, but with some of
     * the various extensions. In particular it is possible to parse QP models using QUADOBJ or QMATRIX file
     * sections.
     */
    public static ExpressionsBasedModel parse(final File file) {
        return ENVIRONMENT.parse(file);
    }

    public static ExpressionsBasedModel parse(final InputStream input, final FileFormat format) {
        return ENVIRONMENT.parse(input, format);
    }

    /**
     * Delegates to the default environment.
     *
     * @see Optimisation.Environment#removeIntegration(Integration)
     */
    public static boolean removeIntegration(final Integration<?> integration) {
        return ENVIRONMENT.removeIntegration(integration);
    }

    /**
     * Delegates to the default environment.
     *
     * @see Optimisation.Environment#removePresolver(Presolver)
     */
    public static boolean removePresolver(final Presolver presolver) {
        return ENVIRONMENT.removePresolver(presolver);
    }

    /**
     * Resets the default environment's presolvers to the built-in set, removing any previously registered
     * presolvers.
     */
    public static void resetPresolvers() {
        ENVIRONMENT.resetPresolvers();
    }

    /**
     * Delegates to the default environment.
     *
     * @see Optimisation.Environment#setConfigurator(Object)
     */
    public static void setConfigurator(final Object configurator) {
        ENVIRONMENT.setConfigurator(configurator);
    }

    public final Optimisation.Options options;

    private final Optimisation.Environment myEnvironment;
    private final Map<String, Expression> myExpressions = new HashMap<>();
    private final Set<IntIndex> myFixedVariables = new HashSet<>();
    private transient ExpressionsBasedModel.Integration<?> myForcedIntegration = null;
    private transient boolean myInfeasible = false;
    private final EnumBitSet<IntegrationProperty> myIntegrationProperties = new EnumBitSet<>();
    /**
     * Additive offset (in model sense) that an {@link Integration} can stash so that
     * {@link #toModelState(Optimisation.Result, ExpressionsBasedModel) toModelState} can add it back to the
     * solver-reported objective value. Use cases include the {@link #getObjectiveConstant() objective
     * constant} and the contribution of presolve-fixed variables to the objective — both of which most
     * solvers drop when they only see the reduced/free problem.
     */
    private BigDecimal myObjectiveAdjustment = BigMath.ZERO;
    private BigDecimal myObjectiveConstant = BigMath.ZERO;
    private Optimisation.Sense myOptimisationSense = null;
    private final Set<IntIndex> myReferences;
    private boolean myRelaxed;
    private boolean myScalingWarned = false;
    /**
     * A shallow copy may share complex/large data structures with other models - typically the Maps holding
     * Expression parameters.
     */
    private final boolean myShallowCopy;
    /**
     * Temporary storage for some expression specific subset of variables
     */
    private final Set<IntIndex> myTemporary = new HashSet<>();
    private final ArrayList<Variable> myVariables = new ArrayList<>();
    private final VariablesCategorisation myVariablesCategorisation = new VariablesCategorisation();

    /**
     * Creates a model using the default environment and default {@link Optimisation.Options}. For isolated
     * configuration use {@link Optimisation.Environment#newModel()}.
     */
    public ExpressionsBasedModel() {
        this(ENVIRONMENT, new Optimisation.Options());
    }

    /**
     * Creates a model using the default environment with the supplied options. For isolated configuration use
     * {@link Optimisation.Environment#newModel(Optimisation.Options)}.
     */
    public ExpressionsBasedModel(final Optimisation.Options optimisationOptions) {
        this(ENVIRONMENT, optimisationOptions);
    }

    ExpressionsBasedModel(final ExpressionsBasedModel modelToCopy, final boolean shallow, final boolean prune) {

        super();

        myEnvironment = modelToCopy.getEnvironment();
        options = modelToCopy.options;

        this.setOptimisationSense(modelToCopy.getOptimisationSense());
        this.addObjectiveConstant(modelToCopy.getObjectiveConstant());

        for (Variable tmpVar : modelToCopy.getVariables()) {
            myVariables.add(tmpVar.copy());
        }

        Set<IntIndex> fixedVariables = modelToCopy.getFixedVariables();

        myReferences = modelToCopy.getReferences();

        myShallowCopy = shallow || modelToCopy.isShallowCopy();
        myRelaxed = modelToCopy.isRelaxed();

        for (Expression tmpExpr : modelToCopy.getExpressions()) {
            if (shallow) {
                if (prune) {
                    if (tmpExpr.isObjective() || tmpExpr.isConstraint() && (!tmpExpr.isRedundant() || tmpExpr.isInfeasible())) {
                        myExpressions.put(tmpExpr.getName(), tmpExpr.copy(this, false));
                    }
                } else {
                    myExpressions.put(tmpExpr.getName(), tmpExpr.copy(this, false));
                }
            } else {
                if (prune) {
                    if (tmpExpr.isObjective() || tmpExpr.isConstraint() && (!tmpExpr.isRedundant() || tmpExpr.isInfeasible())) {
                        myExpressions.put(tmpExpr.getName(), tmpExpr.copy(this, true).compensate(fixedVariables));
                    }
                } else {
                    myExpressions.put(tmpExpr.getName(), tmpExpr.copy(this, true));
                }
            }
        }
    }

    ExpressionsBasedModel(final Optimisation.Environment optimisationEnvironment, final Optimisation.Options optimisationOptions) {

        super();

        myEnvironment = optimisationEnvironment;

        options = optimisationOptions;

        myReferences = new HashSet<>();

        myShallowCopy = false;
        myRelaxed = false;
    }

    public Expression addExpression() {
        int suffix = myExpressions.size();
        String name = "EXPR" + suffix;
        while (myExpressions.containsKey(name)) {
            name = "EXPR" + ++suffix;
        }
        return this.newExpression(name);
    }

    public Expression addExpression(final String name) {
        return this.newExpression(name);
    }

    public Variable addVariable() {
        return this.newVariable("X" + myVariables.size());
    }

    public Variable addVariable(final String name) {
        return this.newVariable(name);
    }

    /**
     * @return A prefiltered stream of variables that are constraints and not fixed
     */
    public Stream<Variable> bounds() {
        return this.variables().filter(v -> v.isConstraint() && !v.isFixed());
    }

    /**
     * See {@link Presolvers#checkSimilarity(Collection, Expression)}.
     */
    public boolean checkSimilarity(final Expression potential) {
        return Presolvers.checkSimilarity(myExpressions.values(), potential);
    }

    /**
     * Returns a prefiltered stream of expressions that are constraints and have not been marked as redundant.
     */
    public Stream<Expression> constraints() {
        return myExpressions.values().stream().filter(c -> c.isConstraint() && !c.isRedundant());
    }

    public ExpressionsBasedModel copy() {
        return new ExpressionsBasedModel(this, false, false);
    }

    public ExpressionsBasedModel copy(final boolean relax) {
        ExpressionsBasedModel copy = new ExpressionsBasedModel(this, false, false);
        if (relax) {
            copy.relax(false);
        }
        return copy;
    }

    public ExpressionsBasedModel copy(final boolean shallow, final boolean prune) {
        return new ExpressionsBasedModel(this, shallow, prune);
    }

    public int countExpressions() {
        return myExpressions.size();
    }

    public int countVariables() {
        return myVariables.size();
    }

    /**
     * If any any {@link Expression} has a {@link Quadratic} term this method returns the density of the
     * generated/aggregated objective function. Otherwise it returns the average density of the the constraint
     * {@link Expression}s.
     */
    public double density() {

        if (this.isAnyExpressionQuadratic()) {

            return this.objective().density();

        } else {

            return this.constraints().mapToDouble(Expression::density).average().orElse(PrimitiveMath.ZERO);
        }
    }

    /**
     * Counts variables and expressions of different categories.
     */
    public Description describe() {

        int nbUpCnstr = 0;
        int nbUpBound = 0;
        int nbLoCnstr = 0;
        int nbLoBound = 0;
        int nbEqCnstr = 0;
        int nbEqBound = 0;

        for (Variable variable : myVariables) {
            if (variable.isLowerConstraint()) {
                nbLoBound++;
            }
            if (variable.isUpperConstraint()) {
                nbUpBound++;
            }
            if (variable.isEqualityConstraint()) {
                nbEqBound++;
            }
        }

        for (Expression expression : myExpressions.values()) {
            if (expression.isLowerConstraint()) {
                nbLoCnstr++;
            }
            if (expression.isUpperConstraint()) {
                nbUpCnstr++;
            }
            if (expression.isEqualityConstraint()) {
                nbEqCnstr++;
            }
        }

        VariablesCategorisation variablesCategorisation = new VariablesCategorisation();
        int nbTotVars = myVariables.size();
        int nbIntVars = variablesCategorisation.getIntegerVariables(myVariables).size();
        int nbPosVars = variablesCategorisation.getPositiveVariables(myVariables).size();
        int nbNegVars = variablesCategorisation.getNegativeVariables(myVariables).size();

        return new Description(nbTotVars, nbPosVars, nbNegVars, nbIntVars, nbLoBound, nbUpBound, nbEqBound, nbLoCnstr, nbUpCnstr, nbEqCnstr);
    }

    @Override
    public void dispose() {

        for (final Expression tmpExprerssion : myExpressions.values()) {
            tmpExprerssion.destroy();
        }
        myExpressions.clear();

        for (final Variable tmpVariable : myVariables) {
            tmpVariable.destroy();
        }
        myVariables.clear();

        myFixedVariables.clear();

        myVariablesCategorisation.reset();
    }

    /**
     * See {@link Presolvers#findSimilar(Collection, Expression)}.
     */
    public EntryPair<Expression, BigDecimal> findSimilar(final Expression potential) {
        return Presolvers.findSimilar(myExpressions.values(), potential);
    }

    /**
     * Returns a configurator, registered with this model's {@link Optimisation.Environment}, that is an
     * instance of {@code type} – the type itself, a subclass or an implementation of an interface. Intended
     * for {@link Integration}s to look up their (3rd party solver specific) configurator.
     *
     * @see Optimisation.Environment#setConfigurator(Object)
     */
    public <T> Optional<T> getConfigurator(final Class<T> type) {
        return myEnvironment.getConfigurator(type);
    }

    /**
     * Returns a configurator that is of the same type as {@code defaultValue} or a subclass thereof. If no
     * such configurator exists, returns {@code defaultValue}.
     * <p>
     * The lookup type is the runtime class of {@code defaultValue}. If that is not the intended type – the
     * configurator type is an interface, or the default is an anonymous subclass or lambda – use
     * {@link #getConfigurator(Class)} instead.
     */
    public <T> T getConfigurator(final T defaultValue) {
        ProgrammingError.throwIfNull(defaultValue);
        Class<T> type = (Class<T>) defaultValue.getClass();
        return this.getConfigurator(type).orElse(defaultValue);
    }

    public Expression getExpression(final String name) {
        return myExpressions.get(name);
    }

    public Collection<Expression> getExpressions() {
        return Collections.unmodifiableCollection(myExpressions.values());
    }

    public Set<IntIndex> getFixedVariables() {
        myFixedVariables.clear();
        for (Variable tmpVar : myVariables) {
            if (tmpVar.isFixed()) {
                myFixedVariables.add(tmpVar.getIndex());
            }
        }
        return Collections.unmodifiableSet(myFixedVariables);
    }

    /**
     * @return A list of the variables that are not fixed at a specific value
     */
    public List<Variable> getFreeVariables() {
        return Collections.unmodifiableList(myVariablesCategorisation.getFreeVariables(myVariables));
    }

    /**
     * @return A list of the variables that are not fixed at a specific value and are marked as integer
     *         variables
     */
    public List<Variable> getIntegerVariables() {
        return Collections.unmodifiableList(myVariablesCategorisation.getIntegerVariables(myVariables));
    }

    /**
     * @return A list of the variables that are not fixed at a specific value and whose range includes
     *         negative values
     */
    public List<Variable> getNegativeVariables() {
        return Collections.unmodifiableList(myVariablesCategorisation.getNegativeVariables(myVariables));
    }

    /**
     * The expression named {@code "obj"}, created with a contribution weight of 1 the first time it is asked
     * for. A way to write the objective function in one place:
     * {@code model.getObjective().set(x, 3).set(y, 5)}, then {@link #maximise()} or {@link #minimise()}.
     * <p>
     * It complements weights rather than replacing them. Like any expression with a weight, it contributes to
     * the objective function, together with every other weighted variable and expression. An expression named
     * {@code "obj"} that already exists – read from a file, say – is returned as it is, whatever its weight.
     * <p>
     * Not to be confused with {@link #objective()}, which generates the complete objective function from all
     * the weights, this expression's included, and is not to be modified.
     * <p>
     * Redundant by design: the same as {@code newExpression("obj").weight(1)}, the first time. It writes the
     * objective as the Optimisation Service client's {@code OptModel} does, and as many expect, so that a
     * model reads the same in both.
     *
     * @return The expression to write the objective function in
     */
    public Expression getObjective() {
        return this.getObjective(OBJECTIVE_EXPRESSION);
    }

    /**
     * The optimisation sense – may be null.
     * <ol>
     * <li>If this model was read from a file, and that file contained information about being a minimisation
     * or maximisation model, that sense is present here.
     * <li>Otherwise it is null until either {@link #minimise()} or {@link #maximise()} is called.
     * <li>Once one of those methods has been called, the sense reflects that call – it overwrites any sense
     * read from a file.
     * </ol>
     *
     * @return {@link Optimisation.Sense#MIN}, {@link Optimisation.Sense#MAX} or null
     */
    public Optimisation.Sense getOptimisationSense() {
        return myOptimisationSense;
    }

    /**
     * @return A list of the variables that are not fixed at a specific value and whose range includes
     *         positive values and/or zero
     */
    public List<Variable> getPositiveVariables() {
        return Collections.unmodifiableList(myVariablesCategorisation.getPositiveVariables(myVariables));
    }

    public Variable getVariable(final int index) {
        return myVariables.get(index);
    }

    public Variable getVariable(final IntIndex index) {
        return myVariables.get(index.index);
    }

    public List<Variable> getVariables() {
        return Collections.unmodifiableList(myVariables);
    }

    /**
     * Cheaply extract the current variable values (null replaced by a sensible bound/derived value). Does NOT
     * validate against the constraints and does NOT evaluate the objective — the returned state is always
     * {@link State#UNEXPLORED} and the value {@code NaN}. Use {@link #getVariableValuesValidated()} (or
     * {@link #getVariableValues(NumberContext)}) when the feasibility state / objective value matter.
     */
    public Optimisation.Result getVariableValues() {

        int nbVars = myVariables.size();

        State retState = State.UNEXPLORED;
        double retValue = Double.NaN;
        final Array1D<BigDecimal> retSolution = Array1D.R256.make(nbVars);

        boolean allVarsSomeInfo = true;

        for (int i = 0; i < nbVars; i++) {
            Variable variable = myVariables.get(i);

            if (variable.getValue() != null) {
                retSolution.set(i, variable.getValue());
            } else if (variable.isEqualityConstraint()) {
                retSolution.set(i, variable.getLowerLimit());
            } else if (variable.isLowerLimitSet() && variable.isUpperLimitSet()) {
                retSolution.set(i, BigMath.DIVIDE.invoke(variable.getLowerLimit().add(variable.getUpperLimit()), TWO));
            } else if (variable.isLowerLimitSet()) {
                retSolution.set(i, variable.getLowerLimit());
            } else if (variable.isUpperLimitSet()) {
                retSolution.set(i, variable.getUpperLimit());
            } else {
                retSolution.set(i, ZERO);
                allVarsSomeInfo = false; // This variable no info
            }
        }

        if (allVarsSomeInfo) {
            retState = State.APPROXIMATE;
        } else {
            retState = State.UNEXPLORED;
        }

        return new Optimisation.Result(retState, retValue, retSolution);
    }

    /**
     * Null variable values are replaced with 0.0. If any variable value is null the state is set to
     * INFEASIBLE even if zero would actually be a feasible value. The objective function value is not
     * calculated for infeasible variable values.
     */
    public Optimisation.Result getVariableValues(final NumberContext validationContext) {

        Optimisation.Result result = this.getVariableValues();
        boolean approximate = result.getState().isApproximate();

        if (approximate) {
            if (this.validate(result, validationContext, BasicLogger.NULL)) {
                return result.withState(State.FEASIBLE).withValue(this.objective().evaluate(result).doubleValue());
            } else {
                return result.withState(State.APPROXIMATE);
            }
        } else {
            return result.withState(State.INFEASIBLE);
        }
    }

    /**
     * The validated counterpart of {@link #getVariableValues()}: derives the values, then validates them
     * against the constraints and evaluates the objective, returning the corresponding FEASIBLE / APPROXIMATE
     * / INFEASIBLE state and objective value. This is the behaviour {@code getVariableValues()} had before it
     * was split into a cheap extractor and this validated variant.
     */
    public Optimisation.Result getVariableValuesValidated() {
        return this.getVariableValues(options.feasibility);
    }

    public int indexOf(final Variable variable) {
        return variable.getIndex().index;
    }

    /**
     * @param globalIndex General, global, variable index
     * @return Local index among the free variables. -1 indicates the variable is not a free variable.
     */
    public int indexOfFreeVariable(final int globalIndex) {
        return myVariablesCategorisation.indexOfFreeVariable(globalIndex, myVariables);
    }

    public int indexOfFreeVariable(final IntIndex variableIndex) {
        return this.indexOfFreeVariable(variableIndex.index);
    }

    public int indexOfFreeVariable(final Variable variable) {
        return this.indexOfFreeVariable(this.indexOf(variable));
    }

    /**
     * @param globalIndex General, global, variable index
     * @return Local index among the integer variables. -1 indicates the variable is not an integer variable.
     */
    public int indexOfIntegerVariable(final int globalIndex) {
        return myVariablesCategorisation.indexOfIntegerVariable(globalIndex, myVariables);
    }

    public int indexOfIntegerVariable(final IntIndex variableIndex) {
        return this.indexOfIntegerVariable(variableIndex.index);
    }

    public int indexOfIntegerVariable(final Variable variable) {
        return this.indexOfIntegerVariable(variable.getIndex().index);
    }

    /**
     * @param globalIndex General, global, variable index
     * @return Local index among the negative variables. -1 indicates the variable is not a negative variable.
     */
    public int indexOfNegativeVariable(final int globalIndex) {
        return myVariablesCategorisation.indexOfNegativeVariable(globalIndex, myVariables);
    }

    public int indexOfNegativeVariable(final IntIndex variableIndex) {
        return this.indexOfNegativeVariable(variableIndex.index);
    }

    public int indexOfNegativeVariable(final Variable variable) {
        return this.indexOfNegativeVariable(this.indexOf(variable));
    }

    /**
     * @param globalIndex General, global, variable index
     * @return Local index among the positive variables. -1 indicates the variable is not a positive variable.
     */
    public int indexOfPositiveVariable(final int globalIndex) {
        return myVariablesCategorisation.indexOfPositiveVariable(globalIndex, myVariables);
    }

    public int indexOfPositiveVariable(final IntIndex variableIndex) {
        return this.indexOfPositiveVariable(variableIndex.index);
    }

    public int indexOfPositiveVariable(final Variable variable) {
        return this.indexOfPositiveVariable(this.indexOf(variable));
    }

    public boolean isAnyConstraintQuadratic() {

        boolean retVal = false;

        for (Expression expr : myExpressions.values()) {
            retVal |= expr.isConstraint() && !expr.isRedundant() && expr.isAnyQuadraticFactorNonZero();
        }

        return retVal;
    }

    /**
     * Objective or any constraint has quadratic part.
     */
    public boolean isAnyExpressionQuadratic() {

        boolean retVal = false;

        for (Expression expr : myExpressions.values()) {
            retVal |= expr.isAnyQuadraticFactorNonZero() && (expr.isObjective() || expr.isConstraint() && !expr.isRedundant());
        }

        return retVal;
    }

    public boolean isAnyObjectiveQuadratic() {

        boolean retVal = false;

        for (Expression expr : myExpressions.values()) {
            retVal |= expr.isObjective() && expr.isAnyQuadraticFactorNonZero();
        }

        return retVal;
    }

    /**
     * Return true if any variable is (was originally) declared integer. When/if the model relaxes the integer
     * constraints, this will still return true.
     */
    public boolean isAnyVariableDeclaredInteger() {

        boolean retVal = false;

        for (int i = 0, limit = myVariables.size(); !retVal && i < limit; i++) {
            Variable variable = myVariables.get(i);
            retVal |= variable.isInteger() && !variable.isFixed();
        }

        return retVal;
    }

    public boolean isAnyVariableFixed() {
        return myVariables.stream().anyMatch(Variable::isFixed);
    }

    /**
     * If the model has relaxed the integer constraints this will return false, otherwise the same as
     * {@link #isAnyVariableDeclaredInteger()}.
     */
    public boolean isAnyVariableInteger() {

        if (myRelaxed) {
            return false;
        } else {
            return this.isAnyVariableDeclaredInteger();
        }
    }

    public Expression limitObjective(final BigDecimal lower, final BigDecimal upper) {

        Expression constrExpr = myExpressions.get(OBJ_FUNC_AS_CONSTR_KEY);

        if (constrExpr == null) {
            Expression objExpr = this.objective();
            if (!objExpr.isAnyQuadraticFactorNonZero()) {
                constrExpr = objExpr.copy(this, false);
                myExpressions.put(OBJ_FUNC_AS_CONSTR_KEY, constrExpr);
            }
        }

        if (constrExpr != null) {
            constrExpr.lower(lower).upper(upper);
            constrExpr.tighten();
        }

        return constrExpr != null ? constrExpr : this.objective();
    }

    @Override
    public Optimisation.Result maximise() {
        return this.optimise(Optimisation.Sense.MAX, null);
    }

    public <S extends Optimisation.Solver> Optimisation.Result maximise(final Integration<S> forcedIntegration) {
        return this.optimise(Optimisation.Sense.MAX, forcedIntegration);
    }

    @Override
    public Optimisation.Result minimise() {
        return this.optimise(Optimisation.Sense.MIN, null);
    }

    public <S extends Optimisation.Solver> Optimisation.Result minimise(final Integration<S> forcedIntegration) {
        return this.optimise(Optimisation.Sense.MIN, forcedIntegration);
    }

    /**
     * A binary variable: integer, and between 0 and 1. The same as {@code newVariable(name).binary()}.
     * <p>
     * Redundant by design: named as in the Optimisation Service client's {@code OptModel}, so that a model
     * reads the same in both.
     */
    public Variable newBinaryVariable(final String name) {
        return this.newVariable(name).binary();
    }

    /**
     * An expression meant as a constraint: give it a lower and/or upper limit. The same as
     * {@link #newExpression(String)}.
     * <p>
     * Redundant by design: named as in the Optimisation Service client's {@code OptModel}, so that a model
     * reads the same in both.
     *
     * @throws IllegalArgumentException if the model already contains an expression with that name
     */
    public Expression newConstraint(final String name) {
        return this.newExpression(name);
    }

    /**
     * @throws IllegalArgumentException if the model already contains an expression with that name
     */
    public Expression newExpression(final String name) {
        return this.newExpression(name, myEnvironment.getExpressionFactory());
    }

    /**
     * @throws IllegalArgumentException if the model already contains an expression with that name
     */
    public <E extends Expression> E newExpression(final String name, final Expression.Factory<E> factory) {

        if (myExpressions.containsKey(name)) {
            throw new IllegalArgumentException("This model already contains an expression named \"" + name + "\"!");
        }

        E retVal = factory.make(name, this);

        myExpressions.put(name, retVal);

        return retVal;
    }

    /**
     * An integer variable, free – no lower and no upper bound – until it is given some. The same as
     * {@code newVariable(name).integer()}.
     * <p>
     * Redundant by design: named as in the Optimisation Service client's {@code OptModel}, so that a model
     * reads the same in both.
     */
    public Variable newIntegerVariable(final String name) {
        return this.newVariable(name).integer();
    }

    /**
     * A real (continuous) variable, free – no lower and no upper bound – until it is given some. The same as
     * {@link #newVariable(String)}.
     * <p>
     * Redundant by design: named as in the Optimisation Service client's {@code OptModel}, so that a model
     * reads the same in both.
     */
    public Variable newRealVariable(final String name) {
        return this.newVariable(name);
    }

    public Variable newVariable(final String name) {
        return this.newVariable(name, myEnvironment.getVariableFactory());
    }

    public <V extends Variable> V newVariable(final String name, final Variable.Factory<V> factory) {

        if (myShallowCopy) {
            throw new IllegalStateException("This model is a work copy - its set of variables cannot be modified!");
        }

        V retVal = factory.make(name, myVariables.size());
        myVariables.add(retVal);
        return retVal;
    }

    /**
     * This is generated on demand – you should not cache this. More specifically, modifications made to this
     * expression will not be part of the optimisation model. You define the objective by setting the
     * {@link Variable#weight(Comparable)}/{@link Expression#weight(Comparable)} on one or more variables
     * and/or expressions, or by writing it in the expression {@link #getObjective()} returns – which is one
     * of those weighted expressions.
     *
     * @return The generated/aggregated objective function
     */
    public Expression objective() {

        Expression retVal = new Expression(OBJECTIVE, this);

        Variable tmpVariable;
        for (int i = 0; i < myVariables.size(); i++) {
            tmpVariable = myVariables.get(i);

            if (tmpVariable.isObjective()) {
                retVal.set(i, tmpVariable.getContributionWeight());
            }
        }

        retVal.setConstant(this.getObjectiveConstant());

        for (Expression tmpExpression : myExpressions.values()) {
            if (tmpExpression.isObjective()) {
                retVal.addContribution(tmpExpression);
            }
        }

        return retVal;
    }

    /**
     * @deprecated v57 Use {@link #prepare(org.ojalgo.optimisation.Optimisation.Sense, Function)} instead.
     */
    @Deprecated
    public <T extends IntermediateSolver> T prepare(final Function<ExpressionsBasedModel, T> factory) {
        return this.prepare(myOptimisationSense, factory);
    }

    /**
     * The general recommendation is to NOT call this method directly. Instead you should use/call
     * {@link #maximise()} or {@link #minimise()}.
     * <p>
     * The primary use case for this method is as a callback method for solvers that iteratively modifies the
     * model and solves at each iteration point.
     * <p>
     * With direct usage of this method:
     * <ul>
     * <li>Maximisation/Minimisation is undefined (you don't know which it is)
     * <li>The solution is not written back to the model
     * <li>The solution is not validated by the model
     * </ul>
     */
    public <T extends IntermediateSolver> T prepare(final Optimisation.Sense sense, final Function<ExpressionsBasedModel, T> factory) {
        myOptimisationSense = sense;
        return factory.apply(this);
    }

    /**
     * Will try to identify constraints with equal variable sets, and check if those can be combined or not.
     * This is a relatively slow process with small chance to actually achieve anything. Therefore it is not
     * part of the default pre-solve and {@link #simplify()} functionality.
     * <p>
     * This is an in-place operation. The returned model is the same as this – just to allow chained
     * invocation.
     *
     * @see Presolvers#reduce(Collection)
     */
    public ExpressionsBasedModel reduce() {

        List<Expression> compensated = this.constraints().map(expr -> expr.compensate(this.getFixedVariables())).collect(Collectors.toList());

        if (Presolvers.reduce(compensated)) {
            for (Expression compensatedExpression : compensated) {
                if (compensatedExpression.isRedundant()) {
                    myExpressions.get(compensatedExpression.getName()).setRedundant();
                }
            }
        }

        return this;
    }

    public void relax() {
        this.relax(false);
    }

    /**
     * @param soft If true the integer variables are still identified as such, but the model is flagged as
     *             non-integer (will not use the {@link IntegerSolver}, but presolve and validation may still
     *             recognise the variables' integer property). If false the integer property of any/all
     *             variables are removed.
     */
    public void relax(final boolean soft) {
        if (soft) {
            myRelaxed = true;
        } else {
            for (Variable variable : myVariables) {
                variable.relax();
            }
        }
    }

    public void removeExpression(final String name) {
        myExpressions.remove(name);
    }

    /**
     * Will perform pre-solve and then create a copy removing redundant constraint expressions, and pruning
     * the remaining ones to no longer include fixed variables.
     * <p>
     * Note that the fixed variables themselves are not removed. They are still present, but fixed, and not
     * used in any expression.
     */
    public ExpressionsBasedModel simplify() {

        this.scanEntities();

        this.presolve();

        return new ExpressionsBasedModel(this, true, true);
    }

    /**
     * Will create a shallow copy flagged as relaxed.
     */
    public ExpressionsBasedModel snapshot() {
        ExpressionsBasedModel shallowCopy = this.copy(true, false);
        shallowCopy.relax(true);
        return shallowCopy;
    }

    /**
     * Solves this model with the environment's remote solver – see
     * {@link Optimisation.Environment#setRemoteSolver(Optimisation.ModelSubmitter, Optimisation.ResultPoller)}
     * – or, without one, locally. Unlike {@link #minimise()} and {@link #maximise()}, it returns at once.
     * <p>
     * When the solve is done, its solution is written into the variables, as {@link #minimise()} and
     * {@link #maximise()} do, and the {@link Future} completes. So the model is not to be changed while it is
     * solved. A solve that ended without a result – it was aborted, say – completes the {@link Future} with a
     * {@link Optimisation.State#FAILED} result. Cancelling the {@link Future} stops the waiting, not the
     * remote solve.
     */
    public Future<Optimisation.Result> submit(final Optimisation.Sense sense) {
        return this.submit(sense, myEnvironment.getModelSubmitter(), myEnvironment.getResultPoller());
    }

    @Override
    public String toString() {

        StringBuilder retVal = new StringBuilder(START_END);

        for (Variable variable : myVariables) {
            variable.appendToString(retVal, options.print);
            retVal.append(NEW_LINE);
        }

        Result solution = this.getVariableValues();
        for (Expression expression : myExpressions.values()) {
            expression.appendToString(retVal, solution, options.print);
            retVal.append(NEW_LINE);
        }

        return retVal.append(START_END).toString();
    }

    /**
     * Validates model construction only. The other validate(...) methods validate the solution.
     *
     * @see Optimisation.Model#validate()
     */
    @Override
    public boolean validate() {

        final BasicLogger appender = options.logger_detailed ? options.logger_appender : BasicLogger.NULL;

        boolean retVal = true;

        for (final Variable tmpVariable : myVariables) {
            retVal &= tmpVariable.validate(appender);
        }

        for (final Expression tmpExpression : myExpressions.values()) {
            retVal &= tmpExpression.validate(appender);
        }

        return retVal;
    }

    public boolean validate(final Access1D<BigDecimal> solution) {
        NumberContext context = options.feasibility;
        BasicLogger appender = options.logger_detailed && options.logger_appender != null ? options.logger_appender : BasicLogger.NULL;
        return this.validate(solution, context, appender);
    }

    public boolean validate(final Access1D<BigDecimal> solution, final BasicLogger appender) {
        NumberContext context = options.feasibility;
        return this.validate(solution, context, appender);
    }

    public boolean validate(final Access1D<BigDecimal> solution, final NumberContext context) {
        BasicLogger appender = options.logger_detailed && options.logger_appender != null ? options.logger_appender : BasicLogger.NULL;
        return this.validate(solution, context, appender);
    }

    public boolean validate(final Access1D<BigDecimal> solution, final NumberContext context, final BasicLogger appender) {

        ProgrammingError.throwIfNull(solution, context);

        int size = myVariables.size();

        boolean retVal = size == solution.count();

        for (int i = 0; retVal && i < size; i++) {
            Variable tmpVariable = myVariables.get(i);
            BigDecimal value = solution.get(i);
            retVal &= tmpVariable.validate(value, context, appender, myRelaxed);
        }

        if (retVal) {
            for (Expression tmpExpression : myExpressions.values()) {
                BigDecimal value = tmpExpression.evaluate(solution);
                retVal &= tmpExpression.validate(value, context, appender);
            }
        }

        return retVal;
    }

    public boolean validate(final BasicLogger appender) {
        final NumberContext context = options.feasibility;
        final Result solution = this.getVariableValues(context);
        return this.validate(solution, context, appender);
    }

    public boolean validate(final NumberContext context) {
        Result solution = this.getVariableValues(context);
        BasicLogger appender = options.logger_detailed && options.logger_appender != null ? options.logger_appender : BasicLogger.NULL;
        return this.validate(solution, context, appender);
    }

    public boolean validate(final NumberContext context, final BasicLogger appender) {
        final Access1D<BigDecimal> solution = this.getVariableValues(context);
        return this.validate(solution, context, appender);
    }

    /**
     * Returns a stream of variables that are not fixed.
     */
    public Stream<Variable> variables() {
        return myVariables.stream().filter(v -> !v.isEqualityConstraint());
    }

    /**
     * The format is derived from the file name ending. If the format cannot be detected, defaults to EBM and
     * appends ".ebm" to the file name. Directories are created as needed.
     */
    public void writeTo(final File file) {

        FileFormat format = FileFormat.detect(file.toString());

        File actual;
        if (format != null) {
            actual = file;
        } else {
            format = FileFormat.EBM;
            actual = new File(file.getPath() + ".ebm");
        }

        ToFileWriter.mkdirs(actual.getParentFile());

        try (OutputStream output = new FileOutputStream(actual)) {
            this.write(format, output);
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * The format is derived from the file name ending, if present. Otherwise defaults to EBM.
     */
    public void writeTo(final InMemoryFile file) {

        FileFormat format = file.getName().map(FileFormat::detect).orElse(FileFormat.EBM);

        try (OutputStream output = file.newOutputStream()) {
            this.write(format, output);
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * The format is derived from the file name ending. If the format cannot be detected, defaults to EBM and
     * appends ".ebm" to the file name. Directories are created as needed.
     */
    public void writeTo(final Path path) {

        FileFormat format = FileFormat.detect(path.toString());

        Path actual;
        if (format != null) {
            actual = path;
        } else {
            format = FileFormat.EBM;
            actual = path.resolveSibling(path.getFileName() + ".ebm");
        }

        ToFileWriter.mkdirs(actual.getParent());

        try (OutputStream output = Files.newOutputStream(actual)) {
            this.write(format, output);
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * What {@link #minimise()}, {@link #maximise()} and {@link #submit(Optimisation.Sense)} hand back, from
     * the result of a solve: when it has a solution, that is written into the (non-fixed) variables, and the
     * result then carries the variables' values. A solution that does not match the variables – the model was
     * changed while it was solved – is not written. The objective function value is the result's own; only
     * when that is NaN is it the objective function's value at the variables' values.
     */
    private Optimisation.Result handleResult(final Optimisation.Result result) {

        if (result.getState().isApproximate() && result.size() == myVariables.size()) {
            for (int i = 0, limit = myVariables.size(); i < limit; i++) {
                Variable tmpVariable = myVariables.get(i);
                if (!tmpVariable.isFixed()) {
                    tmpVariable.setValue(options.solution.enforce(result.get(i)));
                }
            }
        }

        Optimisation.Result retSolution = this.getVariableValues();

        double retValue = result.getValue();

        if (Double.isNaN(retValue)) {
            retValue = this.objective().evaluate(retSolution).doubleValue();
        }

        return result.withSolution(retSolution).withValue(retValue);
    }

    private Optimisation.Result optimise(final Optimisation.Sense sense, final Integration<?> forcedIntegration) {

        myForcedIntegration = forcedIntegration;

        if (!myShallowCopy && myEnvironment.countPresolvers() > 0) {
            this.scanEntities();
        }

        DefaultIntermediate prepared = this.prepare(sense, DefaultIntermediate::new);

        Optimisation.Result result = prepared.solve(null);

        Optimisation.Result retVal = this.handleResult(result);

        prepared.dispose();

        return retVal;
    }

    private void scanEntities() {

        boolean mip = this.isAnyVariableInteger();

        if (mip) {
            for (Variable tmpVar : myVariables) {
                if (tmpVar.isInteger() && tmpVar.isConstraint()) {
                    tmpVar.doIntegerRounding();
                }
            }
        }

        Set<IntIndex> fixedVariables = this.getFixedVariables();

        for (Simplifier<?, ?> simplifier : myEnvironment.getPresolvers()) {

            switch (simplifier) {
                case VariableAnalyser analyser   -> {
                    for (Variable tmpVar : myVariables) {
                        if (analyser.isApplicable(tmpVar)) {
                            analyser.simplify(tmpVar, this);
                        }
                    }
                }
                case ExpressionAnalyser analyser -> {
                    for (Expression tmpExpr : myExpressions.values()) {
                        if (analyser.isApplicable(tmpExpr)) {
                            analyser.simplify(tmpExpr, this);
                        }
                    }
                }
                case Presolver presolver         -> {
                    for (Expression tmpExpr : myExpressions.values()) {
                        if (tmpExpr.isSafeToPresolve() && presolver.isApplicable(tmpExpr)) {

                            BigDecimal setValue = tmpExpr.calculateSetValue(fixedVariables);

                            BigDecimal lower = tmpExpr.getCompensatedLowerLimit(setValue);
                            BigDecimal upper = tmpExpr.getCompensatedUpperLimit(setValue);

                            myTemporary.clear();
                            myTemporary.addAll(tmpExpr.getLinearKeySet());
                            myTemporary.removeAll(fixedVariables);
                            if (tmpExpr.isDegenerate()) {
                                myTemporary.removeIf(index -> options.degeneracy.isZero(tmpExpr.get(index)));
                            }

                            presolver.simplify(tmpExpr, myTemporary, lower, upper, options.feasibility);

                            myTemporary.clear();
                        }
                    }
                }
                case null, default               -> throw new ProgrammingError("Unknown simplifier type: " + simplifier.getClass().getName());
            }
        }

        if (mip) {
            for (Expression tmpExpr : myExpressions.values()) {
                tmpExpr.isInteger();
            }
        }
    }

    private Future<Optimisation.Result> submit(final Optimisation.Sense sense, final Optimisation.ModelSubmitter submitter,
            final Optimisation.ResultPoller poller) {

        byte[] data;
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            FileFormatEBM.write(this, baos);
            data = baos.toByteArray();
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }

        boolean maximize = sense == Optimisation.Sense.MAX;

        CompletableFuture<Optimisation.Result> future = new CompletableFuture<>();

        Thread thread = new Thread(() -> {
            try {
                Map<String, ?> response = BasicJson.parseObject(submitter.submit(data, "EBM", maximize));
                String key = (String) response.get("key");
                String status = (String) response.get("status");

                long counter = 0L;
                while ("PENDING".equals(status)) {
                    Thread.sleep(Math.min(10_000L, 100L * counter++));
                    response = BasicJson.parseObject(poller.poll(key));
                    status = (String) response.get("status");
                }

                // DONE without a result: the solve was aborted, or stopped before it had one.
                String resultString = (String) response.get("result");
                Optimisation.Result result = resultString != null ? Optimisation.Result.parse(resultString) : Optimisation.Result.of(Optimisation.State.FAILED);

                // The value is evaluated with this model: the EBM file has no objective constant
                if (!future.isCancelled()) {
                    future.complete(this.handleResult(result.withValue(Double.NaN)));
                }
            } catch (Exception cause) {
                future.completeExceptionally(cause);
            }
        });
        thread.setDaemon(true);
        thread.start();

        return future;
    }

    private void write(final FileFormat format, final OutputStream output) {

        switch (format) {
            case MPS -> FileFormatMPS.write(this, output);
            case LP  -> FileFormatLP.write(this, output);
            case FZN -> throw new UnsupportedOperationException("Writing FlatZinc is not supported");
            default  -> FileFormatEBM.write(this, output);
        }
    }

    void addObjectiveConstant(final BigDecimal addition) {
        if (addition != null && addition.signum() != 0) {
            myObjectiveConstant = myObjectiveConstant.add(addition);
        }
    }

    void addReference(final IntIndex index) {
        myReferences.add(index);
    }

    int deriveAdjustmentRange(final Expression expression) {

        int retVal = 0;

        for (IntIndex linear : expression.getLinearKeySet()) {
            retVal = Math.max(retVal, Math.abs(myVariables.get(linear.index).getAdjustmentExponent()));
        }

        for (IntRowColumn quadratic : expression.getQuadraticKeySet()) {
            retVal = Math.max(retVal, Math.abs(myVariables.get(quadratic.row).getAdjustmentExponent()));
            retVal = Math.max(retVal, Math.abs(myVariables.get(quadratic.column).getAdjustmentExponent()));
        }

        return retVal;
    }

    Stream<Expression> expressions() {
        return myExpressions.values().stream();
    }

    Optimisation.Environment getEnvironment() {
        return myEnvironment;
    }

    ExpressionsBasedModel.Integration<?> getIntegration() {

        ExpressionsBasedModel.Integration<?> retVal = myForcedIntegration;

        if (retVal == null) {
            for (ExpressionsBasedModel.Integration<?> preferred : myEnvironment.getIntegrations()) {
                if (preferred.isCapable(this)) {
                    retVal = preferred;
                    break;
                }
            }
        }

        if (retVal == null) {
            if (this.isAnyVariableInteger()) {
                if (IntegerSolver.INTEGRATION.isCapable(this)) {
                    retVal = IntegerSolver.INTEGRATION;
                }
            } else if (ConvexSolver.INTEGRATION.isCapable(this)) {
                retVal = ConvexSolver.INTEGRATION;
            } else if (LinearSolver.INTEGRATION.isCapable(this)) {
                retVal = LinearSolver.INTEGRATION;
            }
        }

        if (retVal == null) {
            throw new ProgrammingError("No solver integration available that can handle this model!");
        }

        return retVal;
    }

    /**
     * As {@link #getObjective()}, with a name of your choice instead of {@code "obj"}: the expression with
     * that name, created with a contribution weight of 1 the first time it is asked for, and returned as it
     * is after that. The file formats give the objective function the name its file has for it, and keep it
     * when a model is written – also in another format.
     *
     * @param name The objective function's name
     * @return The expression to write the objective function in
     */
    Expression getObjective(final String name) {

        Expression retVal = myExpressions.get(name);

        if (retVal == null) {
            retVal = this.newExpression(name).weight(ONE);
        }

        return retVal;
    }

    BigDecimal getObjectiveAdjustment() {
        return myObjectiveAdjustment;
    }

    BigDecimal getObjectiveConstant() {
        return myObjectiveConstant;
    }

    /**
     * The objective function's own name, for the file formats to write: the name of the one expression that
     * is the objective, when that expression is nothing else – no variable carries a weight of its own, and
     * the expression is not also a constraint.
     *
     * @return The name, or null when the objective has none of its own
     */
    String getObjectiveName() {

        for (Variable variable : myVariables) {
            if (variable.isObjective()) {
                return null;
            }
        }

        Expression retVal = null;
        for (Expression expression : myExpressions.values()) {
            if (expression.isObjective()) {
                if (retVal != null) {
                    return null;
                }
                retVal = expression;
            }
        }

        return retVal != null && !retVal.isConstraint() ? retVal.getName() : null;
    }

    Set<IntIndex> getReferences() {
        return myReferences;
    }

    boolean isFixed() {
        return myVariables.stream().allMatch(Variable::isFixed);
    }

    boolean isInfeasible() {
        if (myInfeasible) {
            return true;
        }
        for (Expression expression : myExpressions.values()) {
            if (expression.isInfeasible()) {
                return myInfeasible = true;
            }
        }
        for (Variable variable : myVariables) {
            if (variable.isInfeasible()) {
                return myInfeasible = true;
            }
        }
        return false;
    }

    boolean isInteger(final Set<IntIndex> variables) {

        if (variables.size() <= 0) {
            return false;
        }

        for (IntIndex index : variables) {
            if (!myVariables.get(index.index).isInteger()) {
                return false;
            }
        }

        return true;
    }

    boolean isIntegrationSwitch(final IntegrationProperty property) {
        return myIntegrationProperties.get(property);
    }

    boolean isReferenced(final Variable variable) {
        return myReferences.contains(variable.getIndex());
    }

    boolean isRelaxed() {
        return myRelaxed;
    }

    /**
     * True until a scaling warning has been printed for this model. Shallow copies, such as the node models
     * of the integer solver, never print it.
     */
    boolean isScalingWarningPending() {
        return !myShallowCopy && !myScalingWarned;
    }

    boolean isShallowCopy() {
        return myShallowCopy;
    }

    boolean isUnbounded() {
        return myVariables.stream().anyMatch(Variable::isUnbounded);
    }

    void presolve() {

        if (myEnvironment.containsPresolver(Presolvers.ZERO_ONE_TWO)) {

            boolean needToRepeat;

            do {

                needToRepeat = false;

                for (Expression expr : myExpressions.values()) {

                    if (expr.isConstraint() && expr.isSafeToPresolve() && expr.countQuadraticFactors() == 0) {

                        // Which variables are fixed is checked for each expression, as the previous ones may have
                        // fixed more of them. Then there's no need to start over when that happens, just to repeat
                        // until there's a pass that doesn't fix anything.

                        boolean degenerate = expr.isDegenerate();
                        BigDecimal fixedValue = ZERO;

                        myTemporary.clear();
                        for (Entry<IntIndex, BigDecimal> entry : expr.getLinearEntrySet()) {
                            Variable variable = myVariables.get(entry.getKey().index);
                            if (variable.isFixed()) {
                                fixedValue = fixedValue.add(entry.getValue().multiply(variable.getValue()));
                            } else if (!degenerate || !options.degeneracy.isZero(entry.getValue())) {
                                myTemporary.add(entry.getKey());
                            }
                        }

                        BigDecimal compensatedLowerLimit = expr.getCompensatedLowerLimit(fixedValue);
                        BigDecimal compensatedUpperLimit = expr.getCompensatedUpperLimit(fixedValue);

                        needToRepeat |= Presolvers.ZERO_ONE_TWO.simplify(expr, myTemporary, compensatedLowerLimit, compensatedUpperLimit, options.feasibility);

                        if (expr.isInfeasible()) {
                            needToRepeat = false;
                            break;
                        }
                    }
                }
            } while (needToRepeat);
        }

        // Used to be additional code here to specifically check that constraints that have been determined redundant
        // are not infeasible - as that would hide the infeasibility.  Believe this is now handled elsewhere.

        myVariablesCategorisation.update(myVariables);
    }

    void setInfeasible() {
        myInfeasible = true;
    }

    void setIntegrationSwitch(final IntegrationProperty property, final boolean value) {
        myIntegrationProperties.set(property, value);
    }

    void setObjectiveAdjustment(final BigDecimal objectiveAdjustment) {
        myObjectiveAdjustment = objectiveAdjustment;
    }

    void setOptimisationSense(final Optimisation.Sense optimisationSense) {
        myOptimisationSense = optimisationSense;
    }

    IntIndex toIntIndex(final int index) {
        return myVariables.get(index).getIndex();
    }

    IntRowColumn toIntRowColumn(final int row, final int column) {
        return new IntRowColumn(myVariables.get(row).getIndex(), myVariables.get(column).getIndex());
    }

    /**
     * Prints the message to standard error, unless a scaling warning is no longer pending for this model.
     *
     * @see #isScalingWarningPending()
     */
    void warnScaling(final String messagePattern, final Object... arguments) {
        if (this.isScalingWarningPending()) {
            myScalingWarned = true;
            BasicLogger.error(messagePattern, arguments);
        }
    }

}
