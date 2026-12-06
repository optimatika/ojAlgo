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

import static org.ojalgo.function.constant.BigMath.ONE;
import static org.ojalgo.function.constant.BigMath.ZERO;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Iterator;
import java.util.Map.Entry;
import java.util.Set;

import org.ojalgo.function.constant.BigMath;
import org.ojalgo.optimisation.ExpressionsBasedModel.Simplifier;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.type.context.NumberContext;
import org.ojalgo.type.keyvalue.EntryPair;

public abstract class Presolvers {

    public static final ExpressionsBasedModel.ExpressionAnalyser DEGENERATE = new ExpressionsBasedModel.ExpressionAnalyser(-10) {

        @Override
        public void simplify(final Expression target, final ExpressionsBasedModel model) {

            int nbLinear = target.countLinearFactors();
            int nbQuadratic = target.countQuadraticFactors();

            int count = nbLinear + nbQuadratic;

            NumberContext degeneracy = model.options.degeneracy;
            NumberContext feasibility = model.options.feasibility;

            if (nbLinear > 0) {
                for (BigDecimal value : target.getLinearValues()) {
                    if (degeneracy.isZero(value)) {
                        Simplifier.markDegenerate(target);
                        --count;
                    }
                }
            }

            if (nbQuadratic > 0) {
                for (BigDecimal value : target.getQuadraticValues()) {
                    if (degeneracy.isZero(value)) {
                        Simplifier.markDegenerate(target);
                        --count;
                    }
                }
            }

            if (count == 0) {

                Simplifier.markRedundant(target);

                BigDecimal constant = target.getConstant();
                BigDecimal lower = target.getLowerLimit();
                BigDecimal upper = target.getUpperLimit();

                if (lower != null && feasibility.isLessThan(lower, constant)) {
                    Simplifier.markInfeasible(target);
                }
                if (upper != null && feasibility.isMoreThan(upper, constant)) {
                    Simplifier.markInfeasible(target);
                }
            }
        }

        @Override
        protected boolean isApplicable(final Expression target) {
            return target.isConstraint();
        }

    };

    public static final ExpressionsBasedModel.Presolver INTEGER = new ExpressionsBasedModel.Presolver(70) {

        @Override
        public boolean simplify(final Expression expression, final Set<IntIndex> remaining, final BigDecimal lower, final BigDecimal upper,
                final NumberContext precision) {

            expression.doIntegerRounding(remaining, lower, upper);

            return false;
        }
    };

    /**
     * If the expression is linear and contributes to the objective function, then the contributions are
     * transferred to the variables and the weight of the expression set to null.
     * <p>
     * Not one of the default presolvers. It changes the model itself: afterwards the expression is no longer
     * part of the objective function, so changes to it – to {@link ExpressionsBasedModel#getObjective()}, say
     * – no longer count when the model is solved again, and the objective function loses its name when the
     * model is written to a file.
     */
    public static final ExpressionsBasedModel.ExpressionAnalyser LINEAR_OBJECTIVE = new ExpressionsBasedModel.ExpressionAnalyser(10) {

        @Override
        public void simplify(final Expression target, final ExpressionsBasedModel model) {

            BigDecimal exprWeight = target.getContributionWeight();

            Variable tmpVariable;
            BigDecimal varWeight;
            BigDecimal contribution;
            for (Entry<IntIndex, BigDecimal> entry : target.getLinearEntrySet()) {
                tmpVariable = Simplifier.resolve(target, entry.getKey());

                varWeight = tmpVariable.getContributionWeight();
                contribution = exprWeight.multiply(entry.getValue());

                varWeight = varWeight != null ? varWeight.add(contribution) : contribution;

                tmpVariable.weight(varWeight);
            }

            target.weight(null);
        }

        @Override
        protected boolean isApplicable(final Expression target) {
            return target.isObjective() && target.isFunctionLinear();
        }

    };

    /**
     * Calculates the min and max value of this expression based on the variables' individual bounds. Then
     * compares those with the expression's bounds.
     */
    public static final ExpressionsBasedModel.Presolver REDUNDANT_CONSTRAINT = new ExpressionsBasedModel.Presolver(90) {

        @Override
        public boolean simplify(final Expression expression, final Set<IntIndex> remaining, final BigDecimal lower, final BigDecimal upper,
                final NumberContext precision) {

            if (remaining.isEmpty()) {
                Simplifier.markRedundant(expression);
                return false;
            }

            if (expression.isFunctionLinear()) {

                BigDecimal min = BigMath.ZERO;
                BigDecimal max = BigMath.ZERO;

                for (IntIndex index : remaining) {
                    Variable variable = Simplifier.resolve(expression, index);

                    BigDecimal coefficient = expression.get(index);

                    if (coefficient.signum() < 0) {
                        if (max != null) {
                            if (variable.isLowerLimitSet()) {
                                max = max.add(coefficient.multiply(variable.getLowerLimit()));
                            } else {
                                max = null;
                            }
                        }
                        if (min != null) {
                            if (variable.isUpperLimitSet()) {
                                min = min.add(coefficient.multiply(variable.getUpperLimit()));
                            } else {
                                min = null;
                            }
                        }
                    } else if (coefficient.signum() > 0) {
                        if (max != null) {
                            if (variable.isUpperLimitSet()) {
                                max = max.add(coefficient.multiply(variable.getUpperLimit()));
                            } else {
                                max = null;
                            }
                        }
                        if (min != null) {
                            if (variable.isLowerLimitSet()) {
                                min = min.add(coefficient.multiply(variable.getLowerLimit()));
                            } else {
                                min = null;
                            }
                        }
                    }
                }

                boolean upperRedundant = false;
                if (upper != null) {
                    if (min != null && precision.isMoreThan(upper, min)) {
                        Simplifier.markInfeasible(expression);
                    } else if (max != null && !precision.isMoreThan(upper, max)) {
                        upperRedundant = true;
                    }
                } else {
                    upperRedundant = true;
                }

                boolean lowerRedundant = false;
                if (lower != null) {
                    if (max != null && precision.isLessThan(lower, max)) {
                        Simplifier.markInfeasible(expression);
                    } else if (min != null && !precision.isLessThan(lower, min)) {
                        lowerRedundant = true;
                    }
                } else {
                    lowerRedundant = true;
                }

                if (lowerRedundant && upperRedundant) {
                    Simplifier.markRedundant(expression);
                }
            }

            return false;
        }

    };

    /**
     * Verifies that the variable is actually referenced/used in some expression. If not then that variable
     * can either be fixed or marked as unbounded.
     *
     * <pre>{@code
     * 2019-02-15: Turned this off. Very slow for large models
     * 2019-02-22: Turned this on again, different implementation
     * }</pre>
     */
    public static final ExpressionsBasedModel.VariableAnalyser UNREFERENCED = new ExpressionsBasedModel.VariableAnalyser(30) {

        @Override
        public void simplify(final Variable variable, final ExpressionsBasedModel model) {

            if (!model.isReferenced(variable)) {

                if (variable.isInfeasible()) {
                    // Lower limit above the upper – fixing it at either would hide that the model is infeasible
                    return;
                }

                if (variable.isObjective()) {
                    int weightSignum = variable.getContributionWeight().signum();

                    Optimisation.Sense sense = model.getOptimisationSense();

                    if (sense == Optimisation.Sense.MAX && weightSignum == -1 || sense == Optimisation.Sense.MIN && weightSignum == 1) {
                        if (variable.isLowerLimitSet()) {
                            Simplifier.fix(variable, variable.getLowerLimit());
                        } else {
                            variable.setUnbounded(true);
                        }
                    } else if (sense == Optimisation.Sense.MAX && weightSignum == 1 || sense == Optimisation.Sense.MIN && weightSignum == -1) {
                        if (variable.isUpperLimitSet()) {
                            Simplifier.fix(variable, variable.getUpperLimit());
                        } else {
                            variable.setUnbounded(true);
                        }
                    }

                } else if (!variable.isValueSet()) {
                    variable.setValue(BigMath.ZERO);
                    variable.level(variable.getValue());
                }
            }
        }

        @Override
        protected boolean isApplicable(final Variable target) {
            return true;
        }

    };

    /**
     * Looks for constraint expressions with 0, 1 or 2 non-fixed variables. Transfers the constraints of the
     * expressions to the variables and then (if possible) marks the expression as redundant.
     */
    public static final ExpressionsBasedModel.Presolver ZERO_ONE_TWO = new ExpressionsBasedModel.Presolver(50) {

        @Override
        public boolean simplify(final Expression expression, final Set<IntIndex> remaining, final BigDecimal lower, final BigDecimal upper,
                final NumberContext precision) {

            return switch (remaining.size()) {
                case 0  -> Presolvers.doCase0(expression, remaining, lower, upper, precision);
                case 1  -> Presolvers.doCase1(expression, remaining, lower, upper, precision);
                case 2  -> Presolvers.doCase2(expression, remaining, lower, upper, precision);
                default -> Presolvers.doCaseN(expression, remaining, lower, upper, precision);
            };
        }

    };

    private static final BigDecimal LARGEST = BigDecimal.valueOf(Double.MAX_VALUE);
    private static final MathContext LOWER = NumberContext.ofMath(MathContext.DECIMAL128).withMode(RoundingMode.FLOOR).getMathContext();
    private static final MathContext SIMILARITY = NumberContext.of(12).getMathContext();
    private static final BigDecimal SMALLEST = BigDecimal.valueOf(-Double.MAX_VALUE);
    private static final MathContext UPPER = NumberContext.ofMath(MathContext.DECIMAL128).withMode(RoundingMode.CEILING).getMathContext();

    /**
     * Checks if the potential {@link Expression} is similar to any in the current collection, see
     * {@link #findSimilar(Collection, Expression)}. If it is, the limits of that similar expression are
     * tightened with those of the potential expression (scaled to match), and the potential expression is
     * marked as redundant.
     *
     * @return true, if the potential {@link Expression} is found to be similar and marked as redundant by
     *         this method.
     */
    public static boolean checkSimilarity(final Collection<Expression> current, final Expression potential) {

        EntryPair<Expression, BigDecimal> similar = Presolvers.findSimilar(current, potential);

        if (similar == null) {
            return false;
        }

        Expression expression = similar.getKey();
        BigDecimal fctVal = similar.getValue();

        boolean pos = fctVal.signum() == 1;

        BigDecimal refLo = expression.getLowerLimit();
        BigDecimal refUp = expression.getUpperLimit();

        BigDecimal subLo = pos ? potential.getLowerLimit() : potential.getUpperLimit();
        BigDecimal subUp = pos ? potential.getUpperLimit() : potential.getLowerLimit();

        if (fctVal.compareTo(ONE) != 0) {
            if (subLo != null) {
                subLo = subLo.multiply(fctVal);
            }
            if (subUp != null) {
                subUp = subUp.multiply(fctVal);
            }
        }

        if (subLo != null) {
            if (refLo != null) {
                expression.lower(subLo.max(refLo));
            } else {
                expression.lower(subLo);
            }
        }

        if (subUp != null) {
            if (refUp != null) {
                expression.upper(subUp.min(refUp));
            } else {
                expression.upper(subUp);
            }
        }

        Simplifier.markRedundant(potential);

        return true;
    }

    /**
     * Finds a constraint in the current collection that is similar to the potential expression: the same
     * variables, and every coefficient of the current constraint is the same factor times the corresponding
     * coefficient of the potential expression. Only linear constraints are considered; if the potential
     * expression is not a constraint, is already redundant, or has any quadratic term, nothing is searched.
     * Nothing is modified.
     *
     * @return The first similar constraint (other than the potential expression itself) together with the
     *         factor {@code current = factor * potential}, or null if there is none.
     */
    public static EntryPair<Expression, BigDecimal> findSimilar(final Collection<Expression> current, final Expression potential) {

        if (!potential.isConstraint() || potential.isRedundant() || potential.isAnyQuadraticFactorNonZero()) {
            return null;
        }

        Set<IntIndex> potentialLinearKeySet = potential.getLinearKeySet();

        for (Expression expression : current) {

            if (!expression.isConstraint() || expression.isRedundant() || expression.getName().equals(potential.getName())) {
                continue;
            }

            Set<IntIndex> currentLinearKeySet = expression.getLinearKeySet();

            if (!currentLinearKeySet.equals(potentialLinearKeySet)) {
                continue;
            }

            BigDecimal factor = Presolvers.commonFactor(expression, potential, currentLinearKeySet);

            if (factor != null) {
                return EntryPair.of(expression, factor);
            }
        }

        return null;
    }

    public static boolean reduce(final Collection<Expression> expressions) {
        boolean retVal = false;
        for (Expression expression : expressions) {
            retVal |= Presolvers.checkSimilarity(expressions, expression);
        }
        return retVal;
    }

    /**
     * The factor such that {@code current = factor * potential} for every coefficient of the given keys, or
     * null if there is no single such factor.
     */
    private static BigDecimal commonFactor(final Expression current, final Expression potential, final Set<IntIndex> keys) {

        BigDecimal factor = null;

        for (IntIndex index : keys) {

            BigDecimal currentValue = current.get(index);
            BigDecimal potentialValue = potential.get(index);

            if (potentialValue.signum() == 0 || currentValue.signum() == 0) {
                // A zero coefficient (an entry set to zero through the entry set view) is consistent only
                // with a zero on the other side
                if (potentialValue.signum() == 0 && currentValue.signum() == 0) {
                    continue;
                }
                return null;
            }

            BigDecimal quotient = currentValue.divide(potentialValue, SIMILARITY);

            if (factor == null) {
                factor = quotient;
            } else if (quotient.compareTo(factor) != 0) {
                return null;
            }
        }

        return factor;
    }

    /**
     * Fixes the variable at the common level of the lower and upper bounds, if there are both and they are
     * equal at the given precision. If the lower bound is less than the upper, the range must also be small
     * relative to the bounds, or all of it zero at the precision's scale. When the bounds differ, the
     * discarded range is also measured in the units of the variable's largest coefficient (constraint
     * coefficients, and objective coefficients times the contribution weight). If it is not negligible there
     * the model is badly scaled, and a warning is printed to standard error, at most once per model.
     * <p>
     * An integer variable, with integer bounds, is fixed only if the bounds are equal or cross, and then at
     * an integer. If the lower bound is less than the upper, there is more than one integer value to choose
     * from.
     *
     * @return true if the variable was fixed
     */
    private static boolean fixWithinTolerance(final Expression expression, final Variable variable, final BigDecimal lower, final BigDecimal upper,
            final NumberContext precision) {

        if (lower == null || upper == null) {
            return false;
        }

        BigDecimal level = precision.common(lower, upper);

        if (level == null) {
            return false;
        }

        if (lower.compareTo(upper) < 0 && !precision.isSmall(lower.abs().max(upper.abs()), upper.subtract(lower))) {
            return false;
        }

        if (variable.isInteger()) {
            if (lower.compareTo(upper) < 0) {
                return false;
            }
            level = level.setScale(0, RoundingMode.HALF_EVEN);
        }

        ExpressionsBasedModel model = expression.getModel();

        if (lower.compareTo(upper) != 0 && model.isScalingWarningPending()) {

            IntIndex index = variable.getIndex();

            BigDecimal largest = ZERO;
            if (variable.isObjective()) {
                largest = variable.getContributionWeight().abs();
            }
            for (Expression other : model.getExpressions()) {
                BigDecimal coefficient = other.get(index).abs();
                if (other.isConstraint()) {
                    largest = largest.max(coefficient);
                }
                if (other.isObjective()) {
                    largest = largest.max(coefficient.multiply(other.getContributionWeight().abs()));
                }
            }

            if (precision.common(lower.multiply(largest), upper.multiply(largest)) == null) {
                model.warnScaling(
                        "Presolve fixed {} at {}: its range [{}, {}] is within the feasibility tolerance, but not with coefficients up to {}. The model is badly scaled, and the solution may be suboptimal or infeasible.",
                        variable.getName(), level, lower, upper, largest);
            }
        }

        Simplifier.fix(variable, level);
        return true;
    }

    /**
     * No double value is within these limits, so no solver can find one: the lower limit is larger than any,
     * or the upper limit smaller.
     */
    private static boolean isOutsideDoubleRange(final BigDecimal lower, final BigDecimal upper) {
        return lower != null && lower.compareTo(LARGEST) > 0 || upper != null && upper.compareTo(SMALLEST) < 0;
    }

    /**
     * Rounds a lower bound up to an integer multiple of the step, with tolerance: the nearest multiple if the
     * bound is equal to it at the given precision, otherwise the smallest multiple that is not less than the
     * bound.
     */
    static BigDecimal ceiling(final BigDecimal lower, final BigDecimal step, final NumberContext precision) {
        BigDecimal nearest = lower.divide(step, 0, RoundingMode.HALF_EVEN).multiply(step);
        if (precision.common(lower, nearest) != null) {
            return nearest;
        }
        return lower.divide(step, 0, RoundingMode.CEILING).multiply(step);
    }

    /**
     * General activity-based bound propagation. Computes the total contribution range (sumMin/sumMax) over
     * all free variables, then for each variable subtracts its own contribution to derive implied bounds from
     * the remaining variables. Generalises the logic in doCase2 to any number of variables.
     * <p>
     * Disabled: enabling this for constraints with 3+ variables caused LP test failures and made
     * MIPLIBTheEasySet 2-3x slower (tested 2026-09). The tightened variable bounds also did not help
     * fixed-charge network models (fixnet3, vpm1) because the LP relaxation quality is driven by VUB
     * constraint coefficients, not variable bounds — coefficient strengthening on the VUB expression itself
     * would be needed instead.
     */
    static boolean doBoundPropagation(final Expression expression, final Set<IntIndex> remaining, final BigDecimal lower, final BigDecimal upper,
            final NumberContext precision) {

        int n = remaining.size();

        Variable[] variables = new Variable[n];
        BigDecimal[] factors = new BigDecimal[n];
        boolean[] neg = new boolean[n];
        BigDecimal[] contrMin = new BigDecimal[n];
        BigDecimal[] contrMax = new BigDecimal[n];

        BigDecimal sumMin = ZERO;
        BigDecimal sumMax = ZERO;

        int idx = 0;
        for (IntIndex index : remaining) {
            variables[idx] = Simplifier.resolve(expression, index);
            factors[idx] = expression.get(index);
            neg[idx] = factors[idx].signum() < 0;

            BigDecimal lo = variables[idx].getLowerLimit();
            BigDecimal up = variables[idx].getUpperLimit();

            if (neg[idx]) {
                contrMin[idx] = up != null ? factors[idx].multiply(up) : null;
                contrMax[idx] = lo != null ? factors[idx].multiply(lo) : null;
            } else {
                contrMin[idx] = lo != null ? factors[idx].multiply(lo) : null;
                contrMax[idx] = up != null ? factors[idx].multiply(up) : null;
            }

            sumMin = sumMin != null && contrMin[idx] != null ? sumMin.add(contrMin[idx]) : null;
            sumMax = sumMax != null && contrMax[idx] != null ? sumMax.add(contrMax[idx]) : null;

            idx++;
        }

        if (lower != null && sumMax != null && precision.isLessThan(lower, sumMax)) {
            Simplifier.markInfeasible(expression);
            return false;
        }

        if (upper != null && sumMin != null && precision.isMoreThan(upper, sumMin)) {
            Simplifier.markInfeasible(expression);
            return false;
        }

        boolean upperRedundant = upper == null || sumMax != null && sumMax.compareTo(upper) <= 0;
        boolean lowerRedundant = lower == null || sumMin != null && sumMin.compareTo(lower) >= 0;

        if (upperRedundant && lowerRedundant) {
            Simplifier.markRedundant(expression);
            return false;
        }

        boolean didFix = false;

        for (int i = 0; i < n; i++) {

            BigDecimal otherMax = sumMax != null && contrMax[i] != null ? sumMax.subtract(contrMax[i]) : null;
            BigDecimal otherMin = sumMin != null && contrMin[i] != null ? sumMin.subtract(contrMin[i]) : null;

            BigDecimal allowedMin = contrMin[i];
            BigDecimal allowedMax = contrMax[i];

            if ((lower != null) && (otherMax != null)) {
                BigDecimal limit = lower.subtract(otherMax);
                allowedMin = allowedMin != null ? allowedMin.max(limit) : limit;
            }

            if ((upper != null) && (otherMin != null)) {
                BigDecimal limit = upper.subtract(otherMin);
                allowedMax = allowedMax != null ? allowedMax.min(limit) : limit;
            }

            BigDecimal lowerNew = variables[i].getLowerLimit();
            BigDecimal upperNew = variables[i].getUpperLimit();

            if (allowedMin != null) {
                if (neg[i]) {
                    upperNew = allowedMin.divide(factors[i], UPPER);
                } else {
                    lowerNew = allowedMin.divide(factors[i], LOWER);
                }
            }

            if (allowedMax != null) {
                if (neg[i]) {
                    lowerNew = allowedMax.divide(factors[i], LOWER);
                } else {
                    upperNew = allowedMax.divide(factors[i], UPPER);
                }
            }

            // Integer bounds must be rounded before any fixing: the quotients above are rounded (FLOOR/CEILING)
            // and an integer variable fixed at e.g. 0.999...975 rather than 1 corrupts every later deduction
            if (variables[i].isInteger()) {
                if (lowerNew != null) {
                    lowerNew = Presolvers.ceiling(lowerNew, ONE, precision);
                }
                if (upperNew != null) {
                    upperNew = Presolvers.floor(upperNew, ONE, precision);
                }
            }

            if (Presolvers.fixWithinTolerance(expression, variables[i], lowerNew, upperNew, precision)) {
                didFix = true;
                continue;
            }

            if (lowerNew != null && upperNew != null && lowerNew.compareTo(upperNew) > 0) {
                Simplifier.markInfeasible(expression);
                return false;
            }

            variables[i].lower(lowerNew).upper(upperNew);
        }

        return didFix;
    }

    /**
     * This constraint expression has 0 remaining free variable. It is entirely redundant.
     */
    static boolean doCase0(final Expression expression, final Set<IntIndex> remaining, final BigDecimal lower, final BigDecimal upper,
            final NumberContext precision) {

        Simplifier.markRedundant(expression);

        if (lower != null && precision.isMoreThan(ZERO, lower)) {
            Simplifier.markInfeasible(expression);
        }
        if (upper != null && precision.isLessThan(ZERO, upper)) {
            Simplifier.markInfeasible(expression);
        }

        return false;
    }

    /**
     * This constraint expression has 1 remaining free variable. The lower/upper limits can be transferred to
     * that variable, and the expression marked as redundant.
     */
    static boolean doCase1(final Expression expression, final Set<IntIndex> remaining, final BigDecimal lower, final BigDecimal upper,
            final NumberContext precision) {

        Simplifier.markRedundant(expression);

        IntIndex index = remaining.iterator().next();
        Variable variable = Simplifier.resolve(expression, index);
        BigDecimal factor = expression.get(index);
        boolean neg = factor.signum() == -1;
        BigDecimal lowerOld = variable.getLowerLimit();
        BigDecimal upperOld = variable.getUpperLimit();

        if (expression.isEqualityConstraint()) {
            // Simple case when already equality constraint, just check feasibility and fix the variable

            BigDecimal solution = BigMath.DIVIDE.invoke(upper, factor);

            if (!Simplifier.validate(variable, solution, precision) || Presolvers.isOutsideDoubleRange(solution, solution)) {
                Simplifier.markInfeasible(expression);
                return false;
            }
            if (variable.isInteger()) {
                // Validated as integer at this precision - fix at that integer, not at the quotient
                solution = solution.setScale(0, RoundingMode.HALF_EVEN);
            }
            if (!variable.isFixed()) {
                Simplifier.fix(variable, solution);
                return true;
            }
            if (precision.common(solution, variable.getValue()) == null) {
                Simplifier.markInfeasible(expression);
            }

            return false;

        }
        BigDecimal lowerCand;
        BigDecimal upperCand;
        if (neg) {
            lowerCand = upper != null ? upper.divide(factor, LOWER) : null;
            upperCand = lower != null ? lower.divide(factor, UPPER) : null;
        } else {
            lowerCand = lower != null ? lower.divide(factor, LOWER) : null;
            upperCand = upper != null ? upper.divide(factor, UPPER) : null;
        }

        BigDecimal lowerNew;
        if (lowerOld != null) {
            if (lowerCand != null) {
                lowerNew = lowerOld.max(lowerCand);
            } else {
                lowerNew = lowerOld;
            }
        } else {
            lowerNew = lowerCand;
        }

        BigDecimal upperNew;
        if (upperOld != null) {
            if (upperCand != null) {
                upperNew = upperOld.min(upperCand);
            } else {
                upperNew = upperOld;
            }
        } else {
            upperNew = upperCand;
        }

        if (lowerNew != null && variable.isInteger()) {
            lowerNew = Presolvers.ceiling(lowerNew, ONE, precision);
        }
        if (upperNew != null && variable.isInteger()) {
            upperNew = Presolvers.floor(upperNew, ONE, precision);
        }

        if (Presolvers.isOutsideDoubleRange(lowerNew, upperNew)) {
            Simplifier.markInfeasible(expression);
            return false;
        }

        if (Presolvers.fixWithinTolerance(expression, variable, lowerNew, upperNew, precision)) {
            return true;
        }

        if (lowerNew != null && upperNew != null && lowerNew.compareTo(upperNew) > 0) {
            Simplifier.markInfeasible(expression);
            return false;
        }

        variable.lower(lowerNew).upper(upperNew);
        return false;
    }

    /**
     * Checks if bounds on either of the variables (together with the expressions's bounds) implies tighter
     * bounds on the other variable.
     */
    static boolean doCase2(final Expression expression, final Set<IntIndex> remaining, final BigDecimal lower, final BigDecimal upper,
            final NumberContext precision) {

        Iterator<IntIndex> iterator = remaining.iterator();

        Variable variableA = Simplifier.resolve(expression, iterator.next());
        BigDecimal factorA = expression.get(variableA);
        boolean negA = factorA.signum() == -1;
        BigDecimal lowerOldA = variableA.getLowerLimit();
        BigDecimal upperOldA = variableA.getUpperLimit();
        BigDecimal contrMinA;
        BigDecimal contrMaxA;
        if (negA) {
            contrMinA = upperOldA != null ? factorA.multiply(upperOldA) : null;
            contrMaxA = lowerOldA != null ? factorA.multiply(lowerOldA) : null;
        } else {
            contrMinA = lowerOldA != null ? factorA.multiply(lowerOldA) : null;
            contrMaxA = upperOldA != null ? factorA.multiply(upperOldA) : null;
        }

        Variable variableB = Simplifier.resolve(expression, iterator.next());
        BigDecimal factorB = expression.get(variableB);
        boolean negB = factorB.signum() == -1;
        BigDecimal lowerOldB = variableB.getLowerLimit();
        BigDecimal upperOldB = variableB.getUpperLimit();
        BigDecimal contrMinB;
        BigDecimal contrMaxB;
        if (negB) {
            contrMinB = upperOldB != null ? factorB.multiply(upperOldB) : null;
            contrMaxB = lowerOldB != null ? factorB.multiply(lowerOldB) : null;
        } else {
            contrMinB = lowerOldB != null ? factorB.multiply(lowerOldB) : null;
            contrMaxB = upperOldB != null ? factorB.multiply(upperOldB) : null;
        }

        if (lower != null && contrMaxA != null && contrMaxB != null && precision.isLessThan(lower, contrMaxA.add(contrMaxB))) {
            Simplifier.markInfeasible(expression);
            return false;
        }

        if (upper != null && contrMinA != null && contrMinB != null && precision.isMoreThan(upper, contrMinA.add(contrMinB))) {
            Simplifier.markInfeasible(expression);
            return false;
        }

        BigDecimal allowedMinA = contrMinA;
        BigDecimal allowedMaxA = contrMaxA;
        BigDecimal allowedMinB = contrMinB;
        BigDecimal allowedMaxB = contrMaxB;

        if (lower != null) {

            if (contrMaxB != null) {
                BigDecimal limit = lower.subtract(contrMaxB);
                if (contrMinA != null) {
                    allowedMinA = contrMinA.max(limit);
                } else {
                    allowedMinA = limit;
                }
            }

            if (contrMaxA != null) {
                BigDecimal limit = lower.subtract(contrMaxA);
                if (contrMinB != null) {
                    allowedMinB = contrMinB.max(limit);
                } else {
                    allowedMinB = limit;
                }
            }
        }

        if (upper != null) {

            if (contrMinB != null) {
                BigDecimal limit = upper.subtract(contrMinB);
                if (contrMaxA != null) {
                    allowedMaxA = contrMaxA.min(limit);
                } else {
                    allowedMaxA = limit;
                }
            }

            if (contrMinA != null) {
                BigDecimal limit = upper.subtract(contrMinA);
                if (contrMaxB != null) {
                    allowedMaxB = contrMaxB.min(limit);
                } else {
                    allowedMaxB = limit;
                }
            }
        }

        BigDecimal lowerNewA = lowerOldA;
        BigDecimal upperNewA = upperOldA;
        BigDecimal lowerNewB = lowerOldB;
        BigDecimal upperNewB = upperOldB;

        // Most often nothing has changed, and the divisions are expensive. Something has if it's not the same
        // instance: BigDecimal's min and max return the instance they are called on, unless the argument is
        // strictly smaller or larger.

        if (allowedMinA != contrMinA) {
            if (negA) {
                upperNewA = allowedMinA.divide(factorA, UPPER);
            } else {
                lowerNewA = allowedMinA.divide(factorA, LOWER);
            }
        }

        if (allowedMaxA != contrMaxA) {
            if (negA) {
                lowerNewA = allowedMaxA.divide(factorA, LOWER);
            } else {
                upperNewA = allowedMaxA.divide(factorA, UPPER);
            }
        }

        if (allowedMinB != contrMinB) {
            if (negB) {
                upperNewB = allowedMinB.divide(factorB, UPPER);
            } else {
                lowerNewB = allowedMinB.divide(factorB, LOWER);
            }
        }

        if (allowedMaxB != contrMaxB) {
            if (negB) {
                lowerNewB = allowedMaxB.divide(factorB, LOWER);
            } else {
                upperNewB = allowedMaxB.divide(factorB, UPPER);
            }
        }

        // Integer bounds must be rounded before any fixing: the quotients above are rounded (FLOOR/CEILING) and
        // an integer variable fixed at e.g. 0.999...975 rather than 1 corrupts every later deduction
        if (variableA.isInteger()) {
            if (lowerNewA != null) {
                lowerNewA = Presolvers.ceiling(lowerNewA, ONE, precision);
            }
            if (upperNewA != null) {
                upperNewA = Presolvers.floor(upperNewA, ONE, precision);
            }
        }

        if (variableB.isInteger()) {
            if (lowerNewB != null) {
                lowerNewB = Presolvers.ceiling(lowerNewB, ONE, precision);
            }
            if (upperNewB != null) {
                upperNewB = Presolvers.floor(upperNewB, ONE, precision);
            }
        }

        if (Presolvers.isOutsideDoubleRange(lowerNewA, upperNewA) || Presolvers.isOutsideDoubleRange(lowerNewB, upperNewB)) {
            Simplifier.markInfeasible(expression);
            return false;
        }

        if (!Presolvers.fixWithinTolerance(expression, variableA, lowerNewA, upperNewA, precision)) {
            if (lowerNewA != null && upperNewA != null && lowerNewA.compareTo(upperNewA) > 0) {
                Simplifier.markInfeasible(expression);
                return false;
            }
            variableA.lower(lowerNewA).upper(upperNewA);
        }

        if (!Presolvers.fixWithinTolerance(expression, variableB, lowerNewB, upperNewB, precision)) {
            if (lowerNewB != null && upperNewB != null && lowerNewB.compareTo(upperNewB) > 0) {
                Simplifier.markInfeasible(expression);
                return false;
            }
            variableB.lower(lowerNewB).upper(upperNewB);
        }

        return variableA.isFixed() || variableB.isFixed();
    }

    /**
     * Expressions with at least 3 free variables: full activity-based bound propagation.
     */
    static boolean doCase3(final Expression expression, final Set<IntIndex> remaining, final BigDecimal lower, final BigDecimal upper,
            final NumberContext precision) {
        boolean result = Presolvers.doBoundPropagation(expression, remaining, lower, upper, precision);
        return result || Presolvers.doCaseN(expression, remaining, lower, upper, precision);
    }

    /**
     * Checks the sign of the limits and the sign of the expression parameters to deduce variables that in
     * fact can only be zero.
     */
    static boolean doCaseN(final Expression expression, final Set<IntIndex> remaining, final BigDecimal lower, final BigDecimal upper,
            final NumberContext precision) {

        boolean didFixVariable = false;

        if (lower != null && expression.isNegativeOn(remaining)) {

            int signum = lower.signum();

            if (signum > 0) {

                Simplifier.markInfeasible(expression);
                return false;

            }
            for (IntIndex indexOfFree : remaining) {
                Variable freeVariable = Simplifier.resolve(expression, indexOfFree);

                if (signum == 0) {
                    if (!Simplifier.validate(freeVariable, ZERO, precision)) {
                        Simplifier.markInfeasible(expression);
                        return false;
                    }
                    Simplifier.fix(freeVariable, ZERO);
                    didFixVariable = true;
                } else if (freeVariable.isBinary() && expression.get(freeVariable).compareTo(lower) < 0) {
                    Simplifier.fix(freeVariable, ZERO);
                    didFixVariable = true;
                }
            }
        }

        if (upper != null && expression.isPositiveOn(remaining)) {

            int signum = upper.signum();

            if (signum < 0) {

                Simplifier.markInfeasible(expression);
                return false;

            }
            for (IntIndex indexOfFree : remaining) {
                Variable freeVariable = Simplifier.resolve(expression, indexOfFree);

                if (signum == 0) {
                    if (!Simplifier.validate(freeVariable, ZERO, precision)) {
                        Simplifier.markInfeasible(expression);
                        return false;
                    }
                    Simplifier.fix(freeVariable, ZERO);
                    didFixVariable = true;
                } else if (freeVariable.isBinary() && expression.get(freeVariable).compareTo(upper) > 0) {
                    Simplifier.fix(freeVariable, ZERO);
                    didFixVariable = true;
                }
            }
        }

        return didFixVariable;
    }

    /**
     * Rounds an upper bound down to an integer multiple of the step, with tolerance: the nearest multiple if
     * the bound is equal to it at the given precision, otherwise the largest multiple that is not greater
     * than the bound.
     */
    static BigDecimal floor(final BigDecimal upper, final BigDecimal step, final NumberContext precision) {
        BigDecimal nearest = upper.divide(step, 0, RoundingMode.HALF_EVEN).multiply(step);
        if (precision.common(upper, nearest) != null) {
            return nearest;
        }
        return upper.divide(step, 0, RoundingMode.FLOOR).multiply(step);
    }

}
