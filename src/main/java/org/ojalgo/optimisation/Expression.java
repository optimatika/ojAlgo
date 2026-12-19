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

import static org.ojalgo.function.constant.PrimitiveMath.ZERO;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.*;
import java.util.Map.Entry;

import org.ojalgo.ProgrammingError;
import org.ojalgo.function.BinaryFunction;
import org.ojalgo.function.UnaryFunction;
import org.ojalgo.function.aggregator.AggregatorFunction;
import org.ojalgo.function.aggregator.AggregatorSet;
import org.ojalgo.function.aggregator.BigAggregator;
import org.ojalgo.function.constant.BigMath;
import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.function.multiary.AffineFunction;
import org.ojalgo.function.multiary.ConstantFunction;
import org.ojalgo.function.multiary.MultiaryFunction;
import org.ojalgo.function.multiary.PureQuadraticFunction;
import org.ojalgo.function.multiary.QuadraticFunction;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Access2D;
import org.ojalgo.structure.Primitive1D;
import org.ojalgo.structure.Structure1D;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.structure.Structure2D.IntRowColumn;
import org.ojalgo.type.context.NumberContext;

/**
 * A mathematical expression (linear, quadratic, or both) in an {@link ExpressionsBasedModel}. An Expression
 * combines variable coefficients set via {@link #set(Variable, Comparable)} or
 * {@link #add(Variable, Comparable)}, and optionally quadratic terms via
 * {@link #set(Variable, Variable, Comparable)}.
 * <p>
 * As a {@link ModelEntity}, it becomes a constraint when lower/upper limits are set, and contributes to the
 * objective function when a weight is set.
 * {@snippet class = org.ojalgo.optimisation.ExpressionsBasedModelSnippets region = quadratic}
 *
 * @author apete
 */
public class Expression extends ModelEntity<Expression> {

    /**
     * Creates {@link Expression} instances. A custom factory can be set on an
     * {@link Optimisation.Environment} to control expression creation for all models produced by that
     * environment.
     *
     * @see Optimisation.Environment#setExpressionFactory(Factory)
     */
    public interface Factory<E extends Expression> {

        E make(String name, ExpressionsBasedModel model);

    }

    /**
     * Adds the addend to the factor of the key. A sum that is zero removes the factor. A new factor is the
     * same as zero plus the addend: the addend with a scale of at least 0.
     */
    private static <K> void accumulate(final Map<K, BigDecimal> factors, final K key, final BigDecimal addend) {

        BigDecimal previous;
        if (addend.signum() != 0) {
            previous = factors.putIfAbsent(key, addend.scale() < 0 ? addend.setScale(0) : addend);
        } else {
            previous = factors.get(key);
        }

        if (previous != null) {
            BigDecimal sum = previous.add(addend);
            if (sum.signum() != 0) {
                factors.put(key, sum);
            } else {
                factors.remove(key);
            }
        }
    }

    private BigDecimal myConstant = null;
    private transient boolean myDegenerate = false;
    private transient boolean myInfeasible = false;
    private transient Boolean myInteger = null;
    private transient BigDecimal myIntegerStep = null;
    /**
     * Sorted by variable index, so the linear factors are iterated in that order.
     */
    private final Map<IntIndex, BigDecimal> myLinear;
    private final ExpressionsBasedModel myModel;
    /**
     * Set on a compensated copy, see {@link #compensate(Set)}: the model expression it was derived from.
     */
    private Expression myOrigin = null;
    /**
     * Sorted, see {@link IntRowColumn#compareTo(IntRowColumn)}, so the quadratic factors are iterated in that
     * order.
     */
    private Map<IntRowColumn, BigDecimal> myQuadratic;
    private transient boolean myRedundant = false;
    /**
     * A shallow copy (typically created by presolver or integer solver) shares the Maps holding the
     * parameters with other Expressions. They only differ on limits and meta data like redundancy or
     * infeasibility flags.
     */
    private final boolean myShallowCopy;

    protected Expression(final String name, final ExpressionsBasedModel model) {

        super(name);

        ProgrammingError.throwIfNull(name, model);

        myModel = model;

        myShallowCopy = false;

        myLinear = new TreeMap<>();
        myQuadratic = null;
    }

    Expression(final Expression expressionToCopy, final ExpressionsBasedModel destinationModel, final boolean deep) {

        super(expressionToCopy);

        myModel = destinationModel;

        myConstant = expressionToCopy.getConstant();

        if (deep) {

            myShallowCopy = false;

            myLinear = new TreeMap<>(expressionToCopy.getLinear());
            myQuadratic = expressionToCopy.getQuadratic().map(TreeMap::new).orElse(null);

        } else {

            myShallowCopy = true;

            myLinear = expressionToCopy.getLinear();
            myQuadratic = expressionToCopy.getQuadratic().orElse(null);
        }

        if (expressionToCopy.isInteger()) {
            myInteger = Boolean.TRUE;
        } else {
            myInteger = null;
        }
    }

    /**
     * Adds the scaled values from another Expression to this Expression. The lower and upper limits/bounds,
     * of either involved Expression, are not affected. Nor is the objective weight. Only the factors (linear
     * and quadratic) are scaled and added.
     * <P>
     * This allows for constructs like:
     *
     * <pre>{@code
     * Expression expr1 = model.newExpression("Expr1");
     * Expression expr2 = model.newExpression("Expr2");
     * ...
     * model.newConstraint("Expr3").add(2.0, expr1).add(-3.0, expr2).lower(0.0);
     * }</pre>
     */
    public final Expression add(final Comparable<?> scale, final Expression values) {
        return this.doAdd(ModelEntity.toBigDecimal(scale), values);
    }

    /**
     * @see #add(Comparable, Expression)
     */
    public final Expression add(final double scale, final Expression values) {
        return this.doAdd(ModelEntity.toBigDecimal(scale), values);
    }

    /**
     * @see #add(Variable, Comparable)
     */
    public final Expression add(final int index, final Comparable<?> value) {
        return this.doAdd(this.toIntIndex(index), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #add(Variable, Comparable)
     */
    public final Expression add(final int index, final double value) {
        return this.doAdd(this.toIntIndex(index), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #add(Variable, Comparable)
     */
    public final Expression add(final int row, final int column, final Comparable<?> value) {
        return this.doAdd(this.toIntRowColumn(row, column), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #add(Variable, Comparable)
     */
    public final Expression add(final int row, final int column, final double value) {
        return this.doAdd(this.toIntRowColumn(row, column), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #add(Variable, Comparable)
     */
    public final Expression add(final int row, final int column, final long value) {
        return this.doAdd(this.toIntRowColumn(row, column), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #add(Variable, Comparable)
     */
    public final Expression add(final int index, final long value) {
        return this.doAdd(this.toIntIndex(index), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #add(Comparable, Expression)
     */
    public final Expression add(final long scale, final Expression values) {
        return this.doAdd(ModelEntity.toBigDecimal(scale), values);
    }

    /**
     * Will add the value to this variable's factor.
     */
    public final Expression add(final Variable variable, final Comparable<?> value) {
        return this.doAdd(variable.getIndex(), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #add(Variable, Comparable)
     */
    public final Expression add(final Variable variable, final double value) {
        return this.doAdd(variable.getIndex(), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #add(Variable, Comparable)
     */
    public final Expression add(final Variable variable, final long value) {
        return this.doAdd(variable.getIndex(), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #add(Variable, Comparable)
     */
    public final Expression add(final Variable variable1, final Variable variable2, final Comparable<?> value) {
        return this.doAdd(this.toIntRowColumn(variable1, variable2), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #add(Variable, Comparable)
     */
    public final Expression add(final Variable variable1, final Variable variable2, final double value) {
        return this.doAdd(this.toIntRowColumn(variable1, variable2), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #add(Variable, Comparable)
     */
    public final Expression add(final Variable variable1, final Variable variable2, final long value) {
        return this.doAdd(this.toIntRowColumn(variable1, variable2), ModelEntity.toBigDecimal(value));
    }

    @Override
    public final void addTo(final Expression target, final BigDecimal scale) {

        for (Entry<IntIndex, BigDecimal> entry : myLinear.entrySet()) {
            BigDecimal value = entry.getValue().multiply(scale);
            target.doAdd(entry.getKey(), value);
        }

        if (myQuadratic != null) {
            for (Entry<IntRowColumn, BigDecimal> entry : myQuadratic.entrySet()) {
                BigDecimal value = entry.getValue().multiply(scale);
                target.doAdd(entry.getKey(), value);
            }
        }
    }

    @Override
    public int compareTo(final Expression obj) {
        return this.getName().compareTo(obj.getName());
    }

    /**
     * Will return an Expression with factors corresponding to fixed variables removed, and lower/upper limits
     * compensated for the fixed part of the expression. Factors corresponding to bilinear variables, where
     * one is fixed and the other is not, are linearized.
     *
     * @param fixedVariables A set of (by the presolver) fixed variable indices
     * @return The reduced/modified expression
     */
    public final Expression compensate(final Set<IntIndex> fixedVariables) {

        if (fixedVariables.size() == 0 || !this.isAnyQuadraticFactorNonZero() && Collections.disjoint(fixedVariables, this.getLinearKeySet())) {
            // No need (not possible) to copy/compensate anything
            if (this.isGeneratedObjective()) {
                this.getModel().setObjectiveAdjustment(this.getConstant());
            }
            return this;
        }

        ExpressionsBasedModel model = this.getModel();

        Expression retVal = new Expression(this.getName(), model);
        retVal.myOrigin = this.getOrigin();

        BigDecimal fixedValue = BigMath.ZERO;

        for (Entry<IntIndex, BigDecimal> tmpEntry : myLinear.entrySet()) {

            IntIndex tmpKey = tmpEntry.getKey();
            BigDecimal tmpFactor = tmpEntry.getValue();

            if (fixedVariables.contains(tmpKey)) {
                // Fixed

                Variable variable = model.getVariable(tmpKey.index);
                BigDecimal tmpValue = variable.getValue();

                fixedValue = fixedValue.add(tmpFactor.multiply(tmpValue));

            } else {
                // Not fixed

                retVal.doSet(tmpKey, tmpFactor);
            }
        }

        if (myQuadratic != null) {
            for (Entry<IntRowColumn, BigDecimal> tmpEntry : myQuadratic.entrySet()) {

                IntRowColumn tmpKey = tmpEntry.getKey();
                BigDecimal tmpFactor = tmpEntry.getValue();

                Variable tmpRowVariable = model.getVariable(tmpKey.row);
                Variable tmpColVariable = model.getVariable(tmpKey.column);
                IntIndex tmpRowKey = tmpRowVariable.getIndex();
                IntIndex tmpColKey = tmpColVariable.getIndex();

                if (fixedVariables.contains(tmpRowKey)) {

                    BigDecimal tmpRowValue = tmpRowVariable.getValue();

                    if (fixedVariables.contains(tmpColKey)) {
                        // Both fixed

                        BigDecimal tmpColValue = tmpColVariable.getValue();

                        fixedValue = fixedValue.add(tmpFactor.multiply(tmpRowValue).multiply(tmpColValue));

                    } else {
                        // Row fixed

                        retVal.doAdd(tmpColKey, tmpFactor.multiply(tmpRowValue));
                    }

                } else if (fixedVariables.contains(tmpColKey)) {
                    // Column fixed

                    BigDecimal tmpColValue = tmpColVariable.getValue();

                    retVal.doAdd(tmpRowKey, tmpFactor.multiply(tmpColValue));

                } else {
                    // Neither fixed

                    retVal.doSet(tmpKey, tmpFactor);
                }
            }
        }

        if (this.isLowerLimitSet()) {
            retVal.lower(this.getLowerLimit().subtract(fixedValue));
        }

        if (this.isUpperLimitSet()) {
            retVal.upper(this.getUpperLimit().subtract(fixedValue));
        }

        if (this.isInteger()) {
            retVal.setInteger();
        }

        if (this.isGeneratedObjective()) {
            BigDecimal newConstant = this.getConstant().add(fixedValue);
            retVal.setConstant(newConstant);
            model.setObjectiveAdjustment(newConstant);
        }

        return retVal;
    }

    public final double density() {

        int nbVars = myModel.countVariables();

        if (nbVars == 0) {

            return ZERO;

        } else {

            if (this.isAnyQuadraticFactorNonZero()) {

                int nbQuads = this.countQuadraticFactors();

                double denom = nbVars * nbVars;

                double numer = nbQuads;

                return numer / denom;

            } else if (this.isAnyLinearFactorNonZero()) {

                int nbLins = this.countLinearFactors();

                double denom = nbVars;

                double numer = nbLins;

                return numer / denom;

            } else {

                return ZERO;
            }
        }
    }

    public final double doubleValue(final IntIndex key, final boolean adjusted) {
        return this.get(key, adjusted).doubleValue();
    }

    public final double doubleValue(final IntRowColumn key, final boolean adjusted) {
        return this.get(key, adjusted).doubleValue();
    }

    public final void enforce(final NumberContext enforcer) {

        myLinear.replaceAll((key, value) -> enforcer.enforce(value));

        if (myQuadratic != null) {
            myQuadratic.replaceAll((key, value) -> enforcer.enforce(value));
        }

        if (this.isLowerLimitSet()) {
            this.lower(enforcer.withMode(RoundingMode.FLOOR).enforce(this.getLowerLimit()));
        }

        if (this.isUpperLimitSet()) {
            this.upper(enforcer.withMode(RoundingMode.CEILING).enforce(this.getUpperLimit()));
        }
    }

    @Override
    public boolean equals(final Object obj) {
        if (this == obj) {
            return true;
        }
        if (!super.equals(obj)) {
            return false;
        }
        if (!(obj instanceof Expression)) {
            return false;
        }
        Expression other = (Expression) obj;
        return Objects.equals(myConstant, other.myConstant) && Objects.equals(myLinear, other.myLinear)
                && Objects.equals(this.getQuadraticEntrySet(), other.getQuadraticEntrySet()) && myShallowCopy == other.myShallowCopy;
    }

    public final BigDecimal evaluate(final Access1D<BigDecimal> point) {

        BigDecimal retVal = this.getConstant();

        BigDecimal factor;

        if (myQuadratic != null) {
            for (IntRowColumn quadKey : myQuadratic.keySet()) {
                factor = this.get(quadKey);
                retVal = retVal.add(factor.multiply(point.get(quadKey.row)).multiply(point.get(quadKey.column)));
            }
        }

        for (IntIndex linKey : this.getLinearKeySet()) {
            factor = this.get(linKey);
            retVal = retVal.add(factor.multiply(point.get(linKey.index)));
        }

        return retVal;
    }

    public final BigDecimal get(final IntIndex key) {
        return this.get(key, false);
    }

    public final BigDecimal get(final IntIndex key, final boolean adjusted) {
        return this.convert(myLinear.get(key), adjusted);
    }

    public final BigDecimal get(final IntRowColumn key) {
        return this.get(key, false);
    }

    public final BigDecimal get(final IntRowColumn key, final boolean adjusted) {
        return this.convert(myQuadratic != null ? myQuadratic.get(key) : null, adjusted);
    }

    public final BigDecimal get(final Variable variable) {
        IntIndex index = variable.getIndex();
        if (index != null) {
            return this.get(index);
        } else {
            throw new IllegalStateException("Variable not part of (this) model!");
        }
    }

    public final MatrixStore<Double> getAdjustedGradient(final Access1D<?> point) {

        R064Store retVal = R064Store.FACTORY.make(myModel.countVariables(), 1);

        BinaryFunction<Double> tmpBaseFunc = PrimitiveMath.ADD;
        double tmpAdjustedFactor;
        UnaryFunction<Double> tmpModFunc;
        if (myQuadratic != null) {
            for (IntRowColumn key : myQuadratic.keySet()) {
                tmpAdjustedFactor = this.doubleValue(key, true);
                tmpModFunc = tmpBaseFunc.second(tmpAdjustedFactor * point.doubleValue(key.column));
                retVal.modifyOne(key.row, 0, tmpModFunc);
                tmpModFunc = tmpBaseFunc.second(tmpAdjustedFactor * point.doubleValue(key.row));
                retVal.modifyOne(key.column, 0, tmpModFunc);
            }
        }

        for (IntIndex key : this.getLinearKeySet()) {
            tmpAdjustedFactor = this.doubleValue(key, true);
            tmpModFunc = tmpBaseFunc.second(tmpAdjustedFactor);
            retVal.modifyOne(key.index, 0, tmpModFunc);
        }

        return retVal;
    }

    public final MatrixStore<Double> getAdjustedHessian() {

        int tmpCountVariables = myModel.countVariables();
        R064Store retVal = R064Store.FACTORY.make(tmpCountVariables, tmpCountVariables);

        BinaryFunction<Double> tmpBaseFunc = PrimitiveMath.ADD;
        UnaryFunction<Double> tmpModFunc;
        if (myQuadratic != null) {
            for (IntRowColumn key : myQuadratic.keySet()) {
                tmpModFunc = tmpBaseFunc.second(this.doubleValue(key, true));
                retVal.modifyOne(key.row, key.column, tmpModFunc);
                retVal.modifyOne(key.column, key.row, tmpModFunc);
            }
        }

        return retVal;
    }

    /**
     * If this is a linear expression in integer variables only, its value at any integer point is an integer
     * multiple of the returned step: the greatest common divisor of the coefficients, {@code 1} when the
     * coefficients are integers with no common factor. When {@link #isInteger()} the step is a whole number.
     * The step is {@code null} when the expression is not integer, has quadratic factors, or the coefficients
     * have too many decimals for the step to be of any use.
     */
    public final BigDecimal getIntegerStep() {

        if (myIntegerStep == null) {
            Set<IntIndex> keys = this.getLinearKeySet();
            if (keys.size() > 0 && !this.isAnyQuadraticFactorNonZero() && myModel.isInteger(keys)) {
                myIntegerStep = this.computeIntegerStep(keys);
            }
        }

        return myIntegerStep;
    }

    public final Set<Entry<IntIndex, BigDecimal>> getLinearEntrySet() {
        return myLinear.entrySet();
    }

    public final Set<IntIndex> getLinearKeySet() {
        return myLinear.keySet();
    }

    public final Set<Entry<IntRowColumn, BigDecimal>> getQuadraticEntrySet() {
        return myQuadratic != null ? myQuadratic.entrySet() : Collections.EMPTY_SET;
    }

    public final Set<IntRowColumn> getQuadraticKeySet() {
        return myQuadratic != null ? myQuadratic.keySet() : Collections.EMPTY_SET;
    }

    @Override
    public int hashCode() {
        final int prime = 31;
        int result = super.hashCode();
        return prime * result + Objects.hash(myConstant, myLinear, myQuadratic, myShallowCopy);
    }

    public final boolean isAnyLinearFactorNonZero() {
        return myLinear.size() > 0;
    }

    public final boolean isAnyQuadraticFactorNonZero() {
        return myQuadratic != null && !myQuadratic.isEmpty();
    }

    public final boolean isFunctionConstant() {
        return !this.isAnyQuadraticFactorNonZero() && !this.isAnyLinearFactorNonZero();
    }

    public final boolean isFunctionLinear() {
        return !this.isAnyQuadraticFactorNonZero() && this.isAnyLinearFactorNonZero();
    }

    public final boolean isFunctionPureQuadratic() {
        return this.isAnyQuadraticFactorNonZero() && !this.isAnyLinearFactorNonZero();
    }

    public final boolean isFunctionQuadratic() {
        return this.isAnyQuadraticFactorNonZero() && this.isAnyLinearFactorNonZero();
    }

    /**
     * @return true if this is the aggregated objective expression produced by
     *         {@link ExpressionsBasedModel#objective()} (identified by its reserved name). Distinct from
     *         {@link ModelEntity#isObjective()}, which only reports whether an entity has a non-zero
     *         contribution weight.
     */
    public final boolean isGeneratedObjective() {
        return ExpressionsBasedModel.OBJECTIVE.equals(this.getName());
    }

    @Override
    public final boolean isInteger() {
        if (myInteger == null) {
            this.doIntegerRounding();
        }
        return myInteger.booleanValue();
    }

    /**
     * @return true if this is a purely linear expression and all referenced variables are binary
     */
    public final boolean isLinearAndAllBinary() {
        return !this.isAnyQuadraticFactorNonZero() && myLinear.size() > 0 && myLinear.keySet().stream().allMatch(i -> myModel.getVariable(i).isBinary());
    }

    /**
     * @return true if this is a purely linear expression and all referenced variables are integer
     */
    public final boolean isLinearAndAllInteger() {
        return !this.isAnyQuadraticFactorNonZero() && myLinear.size() > 0 && myLinear.keySet().stream().allMatch(i -> myModel.getVariable(i).isInteger());
    }

    /**
     * @return true if this is a purely linear expression and at least one referenced variable is binary
     */
    public final boolean isLinearAndAnyBinary() {
        return !this.isAnyQuadraticFactorNonZero() && myLinear.size() > 0 && myLinear.keySet().stream().anyMatch(i -> myModel.getVariable(i).isBinary());
    }

    /**
     * @return true if this is a purely linear expression and at least one referenced variable is integer
     */
    public final boolean isLinearAndAnyInteger() {
        return !this.isAnyQuadraticFactorNonZero() && myLinear.size() > 0 && myLinear.keySet().stream().anyMatch(i -> myModel.getVariable(i).isInteger());
    }

    /**
     * @see #set(Variable, Comparable)
     */
    public final Expression set(final int index, final Comparable<?> value) {
        return this.doSet(this.toIntIndex(index), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #set(Variable, Comparable)
     */
    public final Expression set(final int index, final double value) {
        return this.doSet(this.toIntIndex(index), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #set(Variable, Comparable)
     */
    public final Expression set(final int row, final int column, final Comparable<?> value) {
        return this.doSet(this.toIntRowColumn(row, column), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #set(Variable, Comparable)
     */
    public final Expression set(final int row, final int column, final double value) {
        return this.doSet(this.toIntRowColumn(row, column), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #set(Variable, Comparable)
     */
    public final Expression set(final int row, final int column, final long value) {
        return this.doSet(this.toIntRowColumn(row, column), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #set(Variable, Comparable)
     */
    public final Expression set(final int index, final long value) {
        return this.doSet(this.toIntIndex(index), ModelEntity.toBigDecimal(value));
    }

    /**
     * Will set (replace) the variable's factor to this value
     */
    public final Expression set(final Variable variable, final Comparable<?> value) {
        return this.doSet(variable.getIndex(), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #set(Variable, Comparable)
     */
    public final Expression set(final Variable variable, final double value) {
        return this.doSet(variable.getIndex(), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #set(Variable, Comparable)
     */
    public final Expression set(final Variable variable, final long value) {
        return this.doSet(variable.getIndex(), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #set(Variable, Comparable)
     */
    public final Expression set(final Variable variable1, final Variable variable2, final Comparable<?> value) {
        return this.doSet(this.toIntRowColumn(variable1, variable2), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #set(Variable, Comparable)
     */
    public final Expression set(final Variable variable1, final Variable variable2, final double value) {
        return this.doSet(this.toIntRowColumn(variable1, variable2), ModelEntity.toBigDecimal(value));
    }

    /**
     * @see #set(Variable, Comparable)
     */
    public final Expression set(final Variable variable1, final Variable variable2, final long value) {
        return this.doSet(this.toIntRowColumn(variable1, variable2), ModelEntity.toBigDecimal(value));
    }

    /**
     * Will set the quadratic and linear factors to an expression that measures (the square of) the distance
     * from the given point.
     *
     * @param variables The relevant variables
     * @param point     The point to measure from
     */
    public final void setCompoundFactorsOffset(final List<Variable> variables, final Access1D<?> point) {

        int tmpLength = variables.size();

        if (point.count() != tmpLength) {
            throw new IllegalArgumentException();
        }

        BigDecimal tmpLinearWeight = BigMath.TWO.negate();

        Variable tmpVariable;
        BigDecimal tmpVal;
        for (int ij = 0; ij < tmpLength; ij++) {

            tmpVariable = variables.get(ij);
            tmpVal = ModelEntity.toBigDecimal(point.get(ij));

            this.set(tmpVariable, tmpVariable, BigMath.ONE);

            this.set(tmpVariable, tmpVal.multiply(tmpLinearWeight));
        }
    }

    public final void setLinearFactors(final List<Variable> variables, final Access1D<?> factors) {

        int tmpLimit = variables.size();

        if (factors.count() != tmpLimit) {
            throw new IllegalArgumentException();
        }

        for (int i = 0; i < tmpLimit; i++) {
            this.set(variables.get(i), factors.get(i));
        }
    }

    /**
     * Will set the linear factors to a simple sum expression - all factors equal 1.0.
     *
     * @param variables The relevant variables
     */
    public final void setLinearFactorsSimple(final List<Variable> variables) {
        for (Variable tmpVariable : variables) {
            this.set(tmpVariable, BigMath.ONE);
        }
    }

    public final void setQuadraticFactors(final List<Variable> variables, final Access2D<?> factors) {

        int tmpLimit = variables.size();

        if (factors.countRows() != tmpLimit || factors.countColumns() != tmpLimit) {
            throw new IllegalArgumentException();
        }

        for (int j = 0; j < tmpLimit; j++) {
            Variable tmpVar2 = variables.get(j);
            for (int i = 0; i < tmpLimit; i++) {
                this.set(variables.get(i), tmpVar2, factors.get(i, j));
            }
        }
    }

    /**
     * Will attempt to exploit integer property to tighten the lower and/or upper limits (integer rounding).
     */
    public final void tighten() {
        if (this.isConstraint()) {
            this.doIntegerRounding();
        }
    }

    public final MultiaryFunction.TwiceDifferentiable<Double> toFunction() {

        if (this.isFunctionQuadratic()) {
            return this.makeQuadraticFunction();
        }

        if (this.isFunctionPureQuadratic()) {
            return this.makePureQuadraticFunction();
        }

        if (this.isFunctionLinear()) {
            return this.makeAffineFunction();
        }

        return this.makeConstantFunction();
    }

    /**
     * The greatest common divisor of the coefficients of the given (integer) variables, as a decimal, or
     * {@code null} if the coefficients have more than 8 decimals or share no factor beyond a decimal scale.
     */
    private BigDecimal computeIntegerStep(final Set<IntIndex> variables) {

        int maxScale = Integer.MIN_VALUE;

        for (IntIndex index : variables) {
            maxScale = Math.max(maxScale, myLinear.get(index).stripTrailingZeros().scale());
            if (maxScale > 8) {
                return null;
            }
        }

        BigInteger gcd = null;

        for (IntIndex index : variables) {
            // All coefficients expressed as integers at the common (max) scale
            BigInteger unscaled = myLinear.get(index).abs().setScale(maxScale, RoundingMode.UNNECESSARY).unscaledValue();
            gcd = gcd != null ? gcd.gcd(unscaled) : unscaled;
            if (gcd.equals(BigInteger.ONE) && maxScale > 0) {
                return null;
            }
        }

        return new BigDecimal(gcd, maxScale);
    }

    private BigDecimal convert(final BigDecimal value, final boolean adjusted) {

        if (value == null) {
            return BigMath.ZERO;
        }

        if (!adjusted) {
            return value;
        }

        int tmpAdjExp = this.getAdjustmentExponent();
        if (tmpAdjExp != 0) {
            return value.scaleByPowerOfTen(tmpAdjExp);
        }

        return value;
    }

    private Expression doAdd(final BigDecimal scale, final Expression values) {
        for (Entry<IntIndex, BigDecimal> entry : values.getLinearEntrySet()) {
            this.doAdd(entry.getKey(), entry.getValue().multiply(scale));
        }
        if (values.myQuadratic != null) {
            for (Entry<IntRowColumn, BigDecimal> entry : values.myQuadratic.entrySet()) {
                this.doAdd(entry.getKey(), entry.getValue().multiply(scale));
            }
        }
        return this;
    }

    private Expression doAdd(final IntIndex key, final BigDecimal value) {

        BigDecimal existing = myLinear.get(key);

        if (existing != null) {
            this.doSet(key, value.add(existing));
        } else {
            this.doSet(key, value);
        }

        return this;
    }

    private Expression doAdd(final IntRowColumn key, final BigDecimal value) {

        BigDecimal existing = myQuadratic != null ? myQuadratic.get(key) : null;

        if (existing != null) {
            this.doSet(key, value.add(existing));
        } else {
            this.doSet(key, value);
        }

        return this;
    }

    private Map<IntRowColumn, BigDecimal> ensureQuadratic() {
        if (myQuadratic == null) {
            myQuadratic = new TreeMap<>();
        }
        return myQuadratic;
    }

    BigDecimal getConstant() {
        return myConstant != null ? myConstant : BigMath.ZERO;
    }

    private AffineFunction<Double> makeAffineFunction() {

        AffineFunction<Double> retVal = AffineFunction.factory(R064Store.FACTORY).make(myModel.countVariables());

        if (this.isAnyLinearFactorNonZero()) {
            for (Entry<IntIndex, BigDecimal> entry : myLinear.entrySet()) {
                retVal.linear().set(entry.getKey().index, entry.getValue().doubleValue());
            }
        }

        retVal.setConstant(this.getConstant());

        return retVal;
    }

    private ConstantFunction<Double> makeConstantFunction() {
        return ConstantFunction.factory(R064Store.FACTORY).constant(this.getConstant()).make(myModel.countVariables());
    }

    private PureQuadraticFunction<Double> makePureQuadraticFunction() {

        PureQuadraticFunction<Double> retVal = PureQuadraticFunction.factory(R064Store.FACTORY).make(myModel.countVariables());

        if (this.isAnyQuadraticFactorNonZero()) {
            for (Entry<IntRowColumn, BigDecimal> entry : myQuadratic.entrySet()) {
                retVal.quadratic().set(entry.getKey().row, entry.getKey().column, entry.getValue().doubleValue());
            }
        }

        retVal.setConstant(this.getConstant());

        return retVal;
    }

    private QuadraticFunction<Double> makeQuadraticFunction() {

        QuadraticFunction<Double> retVal = QuadraticFunction.factory(R064Store.FACTORY).make(myModel.countVariables());

        if (this.isAnyQuadraticFactorNonZero()) {
            for (Entry<IntRowColumn, BigDecimal> entry : myQuadratic.entrySet()) {
                retVal.quadratic().set(entry.getKey().row, entry.getKey().column, entry.getValue().doubleValue());
            }
        }

        if (this.isAnyLinearFactorNonZero()) {
            for (Entry<IntIndex, BigDecimal> entry : myLinear.entrySet()) {
                retVal.linear().set(entry.getKey().index, entry.getValue().doubleValue());
            }
        }

        retVal.setConstant(this.getConstant());

        return retVal;
    }

    private IntIndex toIntIndex(final int index) {
        return myModel.toIntIndex(index);
    }

    private IntRowColumn toIntRowColumn(final int row, final int column) {
        return myModel.toIntRowColumn(row, column);
    }

    private IntRowColumn toIntRowColumn(final Variable variable1, final Variable variable2) {
        return new IntRowColumn(variable1.getIndex(), variable2.getIndex());
    }

    protected final void appendMiddlePart(final StringBuilder builder, final Access1D<BigDecimal> solution, final NumberContext display) {

        builder.append(this.getName());
        builder.append(": ");
        builder.append(display.enforce(this.toFunction().invoke(Primitive1D.wrap(solution))));

        if (this.isObjective()) {
            builder.append(" (");
            builder.append(display.enforce(this.getContributionWeight()));
            builder.append(")");
        }
    }

    @Override
    protected void destroy() {

        super.destroy();

        if (!myShallowCopy) {
            myLinear.clear();
            myQuadratic = null;
        }
    }

    /**
     * Add all indices of referenced variables to the supplied {@link Set}.
     */
    final void addAll(final Set<IntIndex> referenced) {
        referenced.addAll(this.getLinearKeySet());
        if (myQuadratic != null) {
            for (IntRowColumn quad : myQuadratic.keySet()) {
                referenced.add(quad.row());
                referenced.add(quad.column());
            }
        }
    }

    /**
     * Adds the factors of the expression, times its contribution weight, to the factors of this expression. A
     * factor that sums to zero is removed. The expression must be one of this expression's model: its
     * variables are already referenced, and are not referenced again.
     */
    final void addContribution(final Expression expression) {

        BigDecimal weight = expression.getContributionWeight();
        boolean one = weight.compareTo(BigMath.ONE) == 0;

        for (Entry<IntIndex, BigDecimal> entry : expression.myLinear.entrySet()) {
            Expression.accumulate(myLinear, entry.getKey(), one ? entry.getValue() : weight.multiply(entry.getValue()));
        }

        if (expression.myQuadratic != null) {
            for (Entry<IntRowColumn, BigDecimal> entry : expression.myQuadratic.entrySet()) {
                BigDecimal addend = one ? entry.getValue() : weight.multiply(entry.getValue());
                if (myQuadratic != null || addend.signum() != 0) {
                    Expression.accumulate(this.ensureQuadratic(), entry.getKey(), addend);
                }
            }
        }
    }

    final void addObjectiveConstant(final BigDecimal value) {

        BigDecimal weight = this.getContributionWeight();

        if (weight != null && weight.signum() != 0) {
            myModel.addObjectiveConstant(value.multiply(weight));
        } else {
            myModel.addObjectiveConstant(value);
        }
    }

    final void appendToString(final StringBuilder builder, final Access1D<BigDecimal> solution, final NumberContext display) {

        this.appendLeftPart(builder, display);
        if (solution != null) {
            this.appendMiddlePart(builder, solution, display);
        } else {
            this.appendMiddlePart(builder, display);
        }
        this.appendRightPart(builder, display);
    }

    /**
     * Calculates this expression's value - the subset variables' part of this expression. Will never return
     * null.
     */
    final BigDecimal calculateSetValue(final Collection<IntIndex> subset) {

        BigDecimal retVal = BigMath.ZERO;

        if (subset.size() > 0) {

            for (IntIndex linKey : myLinear.keySet()) {
                if (subset.contains(linKey)) {
                    BigDecimal coefficient = this.get(linKey);
                    BigDecimal value = myModel.getVariable(linKey.index).getValue();
                    retVal = retVal.add(coefficient.multiply(value));
                }
            }

            if (myQuadratic != null) {
                for (IntRowColumn quadKey : myQuadratic.keySet()) {
                    if (subset.contains(quadKey.row()) && subset.contains(quadKey.column())) {
                        BigDecimal coefficient = this.get(quadKey);
                        BigDecimal rowValue = myModel.getVariable(quadKey.row).getValue();
                        BigDecimal colValue = myModel.getVariable(quadKey.column).getValue();
                        retVal = retVal.add(coefficient.multiply(rowValue).multiply(colValue));
                    }
                }
            }
        }

        return retVal;
    }

    final Expression copy(final ExpressionsBasedModel destinationModel, final boolean deep) {
        return new Expression(this, destinationModel, deep);
    }

    final long countIntegerFactors() {
        return myLinear.keySet().stream().map(this::resolve).filter(Variable::isInteger).count();
    }

    final int countLinearFactors() {
        return myLinear.size();
    }

    final int countQuadraticFactors() {
        return myQuadratic != null ? myQuadratic.size() : 0;
    }

    @Override
    final int deriveAdjustmentExponent() {

        if (this.isInteger()) {
            return 0;
        }

        AggregatorSet<BigDecimal> aggregators = BigAggregator.getSet();
        AggregatorFunction<BigDecimal> largest = aggregators.maximum();
        AggregatorFunction<BigDecimal> smallest = aggregators.minimum();

        BigDecimal factor;

        if (this.isAnyQuadraticFactorNonZero()) {

            boolean onDiagonal = false;

            for (Entry<IntRowColumn, BigDecimal> quadraticEntry : myQuadratic.entrySet()) {
                IntRowColumn key = quadraticEntry.getKey();
                if (key.row == key.column) {
                    onDiagonal = true;
                    factor = quadraticEntry.getValue().abs();
                    largest.invoke(factor);
                    smallest.invoke(factor);
                }
            }

            if (!onDiagonal) {
                for (BigDecimal quadraticFactor : myQuadratic.values()) {
                    factor = quadraticFactor.abs();
                    largest.invoke(factor);
                    smallest.invoke(factor);
                }
            }

            return ModelEntity.deriveAdjustmentExponent(largest, smallest, RANGE);

        } else if (this.isAnyLinearFactorNonZero()) {

            for (BigDecimal linearFactor : myLinear.values()) {
                factor = linearFactor.abs();
                largest.invoke(factor);
                smallest.invoke(factor);
            }

            return ModelEntity.deriveAdjustmentExponent(largest, smallest, RANGE);

        } else {

            return 0;
        }
    }

    /**
     * Detects whether all referenced variables are integer and, if so, tightens the lower/upper limits to
     * multiples of the integer step – to the nearest multiple if a limit is equal to it at the model's
     * feasibility precision.
     */
    @Override
    final void doIntegerRounding() {
        this.doIntegerRounding(this.getLinearKeySet(), this.getLowerLimit(), this.getUpperLimit());
    }

    final void doIntegerRounding(final Set<IntIndex> remaining, final BigDecimal lower, final BigDecimal upper) {

        boolean full = myLinear.size() == remaining.size();

        BigDecimal divisor;

        if (myInteger != null) {
            // Already analysed. The limits may have changed since (e.g. an objective cutoff row), so an
            // integer expression still gets its (current) limits rounded.
            if (!full || !myInteger.booleanValue()) {
                return;
            }
            divisor = this.getIntegerStep();
            if (divisor == null) {
                return;
            }
        } else {

            if (remaining.size() == 0 || !myModel.isInteger(remaining) || myQuadratic != null && !myQuadratic.isEmpty()) {
                myInteger = Boolean.FALSE;
                return;
            }

            divisor = this.computeIntegerStep(remaining);

            if (divisor == null) {
                myInteger = Boolean.FALSE;
                return;
            }
        }

        NumberContext precision = myModel.options.feasibility;

        BigDecimal newLower = null, newUpper = null;

        if (lower != null) {
            newLower = Presolvers.ceiling(lower, divisor, precision);
            if (full) {
                this.lower(newLower);
            }
        }

        if (upper != null) {
            newUpper = Presolvers.floor(upper, divisor, precision);
            if (full) {
                this.upper(newUpper);
            }
        }

        if (ModelEntity.isInfeasible(newLower, newUpper)) {
            this.setInfeasible();
        }

        if (full) {
            myIntegerStep = divisor;
        }

        myInteger = Boolean.valueOf(divisor.scale() <= 0);
    }

    final Expression doSet(final IntIndex key, final BigDecimal value) {

        if (value.signum() != 0) {
            myLinear.put(key, value);
            myModel.addReference(key);
        } else {
            myLinear.remove(key);
        }

        return this;
    }

    final Expression doSet(final IntRowColumn key, final BigDecimal value) {

        if (value.signum() != 0) {
            this.ensureQuadratic().put(key, value);
            myModel.addReference(key.row());
            myModel.addReference(key.column());
        } else if (myQuadratic != null) {
            myQuadratic.remove(key);
        }

        return this;
    }

    final Set<Variable> getBinaryVariables(final Set<IntIndex> subset) {

        HashSet<Variable> retVal = new HashSet<>();

        for (IntIndex varInd : myLinear.keySet()) {
            if (subset.contains(varInd)) {
                Variable variable = myModel.getVariable(varInd.index);
                if (variable.isBinary()) {
                    retVal.add(variable);
                }
            }
        }

        return retVal;
    }

    final Map<IntIndex, BigDecimal> getLinear() {
        return myLinear;
    }

    final Collection<BigDecimal> getLinearValues() {
        return myLinear.values();
    }

    final ExpressionsBasedModel getModel() {
        return myModel;
    }

    @Override
    final Expression getOrigin() {
        return myOrigin != null ? myOrigin : this;
    }

    final Optional<Map<IntRowColumn, BigDecimal>> getQuadratic() {
        return Optional.ofNullable(myQuadratic);
    }

    final Collection<BigDecimal> getQuadraticValues() {
        return myQuadratic != null ? myQuadratic.values() : Collections.EMPTY_SET;
    }

    final boolean includes(final Variable variable) {
        IntIndex tmpVarInd = variable.getIndex();
        return myLinear.containsKey(tmpVarInd) || myQuadratic != null && !myQuadratic.isEmpty()
                && myQuadratic.keySet().stream().anyMatch(k -> (k.row == tmpVarInd.index || k.column == tmpVarInd.index));
    }

    final boolean isConstantSet() {
        return myConstant != null && myConstant.signum() != 0;
    }

    final boolean isDegenerate() {
        return myDegenerate;
    }

    @Override
    final boolean isInfeasible() {
        return myInfeasible || super.isInfeasible();
    }

    /**
     * @param subset The indices of a variable subset
     * @return true if none of the variables in the subset can make a positive contribution to the expression
     *         value
     */
    final boolean isNegativeOn(final Set<IntIndex> subset) {

        if (this.isAnyQuadraticFactorNonZero()) {

            return false;

        } else {

            for (IntIndex index : subset) {
                Variable setVar = myModel.getVariable(index);
                int signum = myLinear.get(index).signum();
                if (signum < 0 && setVar.isLowerLimitSet() && setVar.getLowerLimit().signum() >= 0) {
                    continue;
                } else if (signum > 0 && setVar.isUpperLimitSet() && setVar.getUpperLimit().signum() <= 0) {
                    continue;
                } else {
                    return false;
                }
            }

            return true;
        }
    }

    /**
     * @param subset The indices of a variable subset
     * @return true if none of the variables in the subset can make a negative contribution to the expression
     *         value
     */
    final boolean isPositiveOn(final Set<IntIndex> subset) {

        if (this.isAnyQuadraticFactorNonZero()) {

            return false;

        } else {

            for (IntIndex index : subset) {
                Variable setVar = myModel.getVariable(index);
                int signum = myLinear.get(index).signum();
                if (signum > 0 && setVar.isLowerLimitSet() && setVar.getLowerLimit().signum() >= 0) {
                    continue;
                } else if (signum < 0 && setVar.isUpperLimitSet() && setVar.getUpperLimit().signum() <= 0) {
                    continue;
                } else {
                    return false;
                }
            }

            return true;
        }
    }

    final boolean isRedundant() {
        return myRedundant;
    }

    final boolean isSafeToPresolve() {
        return !myRedundant && !myInfeasible;
    }

    final Variable resolve(final Structure1D.IntIndex index) {
        return myModel.getVariable(index);
    }

    final void setConstant(final Comparable<?> value) {
        myConstant = ModelEntity.toBigDecimal(value);
    }

    final void setConstant(final double value) {
        myConstant = ModelEntity.toBigDecimal(value);
    }

    final void setConstant(final long value) {
        myConstant = ModelEntity.toBigDecimal(value);
    }

    final void setDegenerate() {
        myDegenerate = true;
    }

    final void setInfeasible() {
        myInfeasible = true;
        myModel.setInfeasible();
    }

    final void setInteger() {
        myInteger = Boolean.TRUE;
    }

    final void setRedundant() {
        myRedundant = true;
    }

}
