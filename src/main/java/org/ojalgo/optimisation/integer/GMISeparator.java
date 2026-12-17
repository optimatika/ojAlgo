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

import static org.ojalgo.function.constant.PrimitiveMath.ONE;
import static org.ojalgo.function.constant.PrimitiveMath.ZERO;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map.Entry;
import java.util.Set;

import org.ojalgo.array.DensityTrackingArray;
import org.ojalgo.equation.Equation;
import org.ojalgo.function.constant.BigMath;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.ModelEntity;
import org.ojalgo.optimisation.Optimisation.ConstraintType;
import org.ojalgo.optimisation.UpdatableSolver;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.optimisation.integer.IntegerStrategy.CutConfiguration;
import org.ojalgo.optimisation.integer.IntegerStrategy.CutType;
import org.ojalgo.optimisation.integer.NodeSolver.CutRound;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.type.TypeUtils;
import org.ojalgo.type.context.NumberContext;
import org.ojalgo.type.keyvalue.EntryPair;

final class GMISeparator extends NodeSolver.Separator {

    /**
     * A slack variable's row in double precision, as {@link GMISeparator#preCheck} expands it: the model
     * variables and coefficients of its entity (a constraint expression, or a variable), the limit it
     * measures the distance from, and the scale (adjustment and sign) that turns a candidate coefficient into
     * the factor the row is added with. Cached per round.
     */
    private static final class SlackRow {

        final int[] indices;
        final double limit;
        final double scale;
        final double[] values;

        SlackRow(final int[] indices, final double limit, final double scale, final double[] values) {
            super();
            this.indices = indices;
            this.limit = limit;
            this.scale = scale;
            this.values = values;
        }

    }

    /**
     * Returned by {@link #preCheck} when the right-hand side of the cut certainly exceeds the violation
     * limit.
     */
    private static final int BEYOND_VIOLATION = -1;
    /**
     * Bound on the relative error of the double precision derivation, relative to the sum of the magnitudes
     * of the terms of a value. Generous: the exact derivation rounds the coefficients to 14 digits.
     */
    private static final double RELATIVE_ERROR = 1.0E-9;
    private static final NumberContext SCALE = NumberContext.of(14);
    /**
     * Coefficients smaller than this, relative to the largest (at least 1), are not counted by
     * {@link #preCheck}. The exact derivation removes those smaller than {@link #PRECISION} allows, 1E-11.
     */
    private static final double SMALL = 1.0E-9;
    /**
     * Marks a slack row that {@link #preCheck} can not expand (quadratic, or no limit), which disables it for
     * that candidate.
     */
    private static final SlackRow UNSUPPORTED = new SlackRow(new int[0], ZERO, ZERO, new double[0]);

    /**
     * If there are numerical problems the LP solver may give candidates with NaN or infinite elements. No cut
     * can be derived from those: as a {@link BigDecimal} a NaN coefficient would be 0, and the cut not valid.
     */
    private static boolean isFinite(final Equation equation, final int nbVariables) {
        if (!Double.isFinite(equation.getRHS())) {
            return false;
        }
        for (int j = 0; j < nbVariables; j++) {
            if (!Double.isFinite(equation.doubleValue(j))) {
                return false;
            }
        }
        return true;
    }

    /**
     * The non-zero (index, coefficient) pairs and the right-hand side, coefficients rounded to 10 decimals.
     */
    private static List<Long> signature(final Equation equation, final int nbVariables) {
        List<Long> retVal = new ArrayList<>();
        for (int j = 0; j < nbVariables; j++) {
            double value = equation.doubleValue(j);
            if (value != 0.0) {
                retVal.add(Long.valueOf(j));
                retVal.add(Long.valueOf(Math.round(value * 1.0E10)));
            }
        }
        retVal.add(Long.valueOf(Math.round(equation.getRHS() * 1.0E10)));
        return retVal;
    }

    private boolean[] myCachedIntegers = null;
    private ExpressionsBasedModel.EntityMap myCachedIntegersFor = null;
    /**
     * Per model variable, the sum of the magnitudes of the terms accumulated by {@link #preCheck}. Non-zero
     * exactly for the variables listed in {@link #myValues}.
     */
    private double[] myMagnitudes = new double[0];
    /**
     * Signatures (in solver space) of the candidates already built this round. Tableau rows of the same
     * structure give the same Gomory cut; on stein27 more than half of the candidates are duplicates, and
     * building them (BigDecimal coefficients, slack expansion) was the dominant separation cost.
     */
    private final Set<List<Long>> myRoundSignatures = new HashSet<>();
    private SlackRow[] mySlackRows = new SlackRow[0];
    /**
     * Per model variable, the coefficient accumulated by {@link #preCheck}, listing the variables touched.
     */
    private DensityTrackingArray myValues = new DensityTrackingArray(0);
    private double myViolation = ZERO;

    GMISeparator() {
        super();
    }

    /**
     * The slack row of solver slack index, created on first use this round.
     */
    private SlackRow getSlackRow(final ExpressionsBasedModel.EntityMap entityMap, final int index) {

        SlackRow retVal = mySlackRows[index];

        if (retVal == null) {

            EntryPair<ModelEntity<?>, ConstraintType> pair = entityMap.getSlack(index);
            ModelEntity<?> entity = pair.getKey();
            ConstraintType type = pair.getValue();

            double adjustment = entityMap.isSlackAdjusted(index) ? entity.getAdjustmentFactor() : ONE;

            BigDecimal limit = null;
            double scale = ZERO;
            if (ConstraintType.LOWER.equals(type)) {
                limit = entity.getLowerLimit();
                scale = adjustment;
            } else if (ConstraintType.UPPER.equals(type) || ConstraintType.RANGE.equals(type)) {
                limit = entity.getUpperLimit();
                scale = -adjustment;
            }

            if (scale == ZERO) {
                retVal = new SlackRow(new int[0], ZERO, ZERO, new double[0]);
            } else if (limit == null) {
                retVal = UNSUPPORTED;
            } else if (entity instanceof Variable) {
                retVal = new SlackRow(new int[] { ((Variable) entity).getIndex().index }, limit.doubleValue(), scale, new double[] { ONE });
            } else if (entity instanceof Expression && !((Expression) entity).isAnyQuadraticFactorNonZero()) {
                Set<Entry<IntIndex, BigDecimal>> entries = ((Expression) entity).getLinearEntrySet();
                int[] indices = new int[entries.size()];
                double[] values = new double[entries.size()];
                int k = 0;
                for (Entry<IntIndex, BigDecimal> entry : entries) {
                    indices[k] = entry.getKey().index;
                    values[k] = entry.getValue().doubleValue();
                    k++;
                }
                retVal = new SlackRow(indices, limit.doubleValue(), scale, values);
            } else {
                retVal = UNSUPPORTED;
            }

            mySlackRows[index] = retVal;
        }

        return retVal;
    }

    /**
     * Derives the cut in double precision, the same way as the exact (BigDecimal) derivation but without
     * building it, to reject early a candidate that the exact derivation would certainly reject: one whose
     * right-hand side exceeds the violation limit, or one with more elements than
     * {@link #accept(CutRound, Expression)} allows.
     * <p>
     * Conservative: the right-hand side has to exceed the limit by more than the error bound, and an element
     * is counted only if its coefficient is clearly non-zero and above the size at which the exact derivation
     * removes it. The cuts that are kept, and their order in the model, are the same as without the
     * pre-check.
     *
     * @return {@link #BEYOND_VIOLATION}, or a lower bound on the number of elements of the built cut (0 if
     *         not known)
     */
    private int preCheck(final Equation equation, final ExpressionsBasedModel.EntityMap entityMap, final int nbProblVars, final int nbSlackVars) {

        double rhs = equation.getRHS();
        double magnitude = Math.abs(rhs);

        for (int j = 0; j < nbProblVars; j++) {
            double aj = equation.doubleValue(j);
            if (!SCALE.isZero(aj)) {
                int mj = entityMap.indexOf(j);
                myValues.add(mj, entityMap.isNegated(j) ? -aj : aj);
                myMagnitudes[mj] += Math.abs(aj);
            }
        }

        boolean supported = true;

        for (int j = 0; supported && j < nbSlackVars; j++) {
            double aj = equation.doubleValue(nbProblVars + j);
            if (!SCALE.isZero(aj)) {

                SlackRow row = this.getSlackRow(entityMap, j);

                if (row == UNSUPPORTED) {
                    supported = false;
                } else {

                    double factor = aj * row.scale;
                    double shift = row.limit * factor;
                    rhs += shift;
                    magnitude += Math.abs(shift);

                    for (int k = 0; k < row.indices.length; k++) {
                        double term = row.values[k] * factor;
                        if (term != ZERO) {
                            myValues.add(row.indices[k], term);
                            myMagnitudes[row.indices[k]] += Math.abs(term);
                        }
                    }
                }
            }
        }

        int retVal = 0;

        int nbTouched = myValues.countNonzeros();
        int[] touched = myValues.indices();

        if (supported) {

            double largest = ONE;
            for (int t = 0; t < nbTouched; t++) {
                largest = Math.max(largest, Math.abs(myValues.doubleValue(touched[t])));
            }

            if (Math.abs(rhs) - RELATIVE_ERROR * magnitude > myViolation) {
                retVal = BEYOND_VIOLATION;
            } else {
                double threshold = SMALL * largest;
                for (int t = 0; t < nbTouched; t++) {
                    int index = touched[t];
                    if (Math.abs(myValues.doubleValue(index)) > threshold + RELATIVE_ERROR * myMagnitudes[index]) {
                        retVal++;
                    }
                }
            }
        }

        for (int t = 0; t < nbTouched; t++) {
            myMagnitudes[touched[t]] = ZERO;
        }
        myValues.reset();

        return retVal;
    }

    /**
     * Start a round of {@link #preCheck}: size the work arrays, and forget the slack rows of the previous
     * round.
     */
    private void prepare(final ExpressionsBasedModel model, final int nbSlackVars, final CutConfiguration configuration) {

        int nbVariables = model.countVariables();

        if (myValues.size() < nbVariables) {
            myMagnitudes = new double[nbVariables];
            myValues = new DensityTrackingArray(nbVariables);
        }

        if (mySlackRows.length < nbSlackVars) {
            mySlackRows = new SlackRow[nbSlackVars];
        } else {
            Arrays.fill(mySlackRows, null);
        }

        myViolation = configuration.violation.doubleValue();
    }

    /**
     * The cut candidates are in solver space, and are converted to model variables. A slack's coefficient is
     * on the distance from the limit it measures: u − a·x for an upper limit, also for a two-sided (RANGE)
     * row, and a·x − l for a lower limit.
     */
    @Override
    int generateCuts(final CutRound round) {

        this.beginRound(round);
        myRoundSignatures.clear();

        ExpressionsBasedModel model = round.model;
        UpdatableSolver solver = round.solver;
        CutConfiguration configuration = round.configuration;

        ExpressionsBasedModel.EntityMap entityMap = solver != null ? solver.getEntityMap().orElse(null) : null;

        if (entityMap == null) {
            return 0;
        }

        int nbProblVars = entityMap.countModelVariables();
        int nbSlackVars = entityMap.countSlackVariables();

        boolean[] integers;
        if (myCachedIntegersFor == entityMap && myCachedIntegers != null) {
            integers = myCachedIntegers;
        } else {
            integers = entityMap.integers(model);
            myCachedIntegers = integers;
            myCachedIntegersFor = entityMap;
        }

        this.prepare(model, nbSlackVars, configuration);

        Collection<Equation> potentialCuts = solver.generateCutCandidates(integers, configuration);

        for (Equation equation : potentialCuts) {

            if (!GMISeparator.isFinite(equation, nbProblVars + nbSlackVars)) {
                continue;
            }

            if (!myRoundSignatures.add(GMISeparator.signature(equation, nbProblVars + nbSlackVars))) {
                this.skipAsDuplicate();
                continue;
            }

            Expression cut = this.newCut(round);
            String name = cut.getName();

            int minElements = this.preCheck(equation, entityMap, nbProblVars, nbSlackVars);
            if (minElements == BEYOND_VIOLATION || this.isTooDense(minElements)) {
                model.removeExpression(name);
                continue;
            }

            if (DEBUG) {
                BasicLogger.debug();
                BasicLogger.debug("Equat: {} {}", name, equation.toString());
                BasicLogger.debug();
            }

            cut.lower(BigDecimal.valueOf(equation.getRHS()));

            for (int j = 0; j < nbProblVars; j++) {
                double aj = equation.doubleValue(j);
                if (!SCALE.isZero(aj)) {

                    int mj = entityMap.indexOf(j);

                    BigDecimal AJ = TypeUtils.toBigDecimal(aj, SCALE);
                    if (entityMap.isNegated(j)) {
                        cut.add(mj, AJ.negate());
                    } else {
                        cut.add(mj, AJ);
                    }

                    if (DEBUG) {
                        BasicLogger.debug("Var   {} =->> Cut {}: {} < {}", model.getVariable(mj), name, cut.getLowerLimit(), cut.getLinearEntrySet());
                    }
                }
            }

            for (int j = 0; j < nbSlackVars; j++) {
                double aj = equation.doubleValue(nbProblVars + j);
                if (!SCALE.isZero(aj)) {

                    EntryPair<ModelEntity<?>, ConstraintType> pair = entityMap.getSlack(j);

                    ModelEntity<?> entity = pair.getKey();
                    ConstraintType type = pair.getValue();
                    BigDecimal coefficient = TypeUtils.toBigDecimal(aj, SCALE);
                    BigDecimal adjusted = entityMap.isSlackAdjusted(j) ? entity.adjust(coefficient) : coefficient;

                    if (ConstraintType.LOWER.equals(type)) {

                        BigDecimal factor = adjusted;
                        BigDecimal limit = entity.getLowerLimit();

                        BigDecimal shift = limit.multiply(factor);
                        cut.shift(shift);

                        entity.addTo(cut, factor);
                    }

                    if (ConstraintType.UPPER.equals(type) || ConstraintType.RANGE.equals(type)) {

                        BigDecimal factor = adjusted.negate();
                        BigDecimal limit = entity.getUpperLimit();

                        BigDecimal shift = limit.multiply(factor);
                        cut.shift(shift);

                        entity.addTo(cut, factor);
                    }

                    if (DEBUG) {
                        BasicLogger.debug("Slack {} {} =->> Cut {}: {} < {}", type, entity, name, cut.getLowerLimit(), cut.getLinearEntrySet());
                    }
                }
            }

            BigDecimal cRHS = cut.getLowerLimit();

            BigDecimal violation = configuration.violation;
            if (cRHS.abs().compareTo(violation) > 0) {
                model.removeExpression(name);
                if (DEBUG) {
                    BasicLogger.debug(1, "Violation small! {}", cRHS);
                }
                continue;
            }

            BigDecimal cLargest = BigMath.ONE;
            for (Entry<IntIndex, BigDecimal> entry : cut.getLinearEntrySet()) {
                cLargest = cLargest.max(entry.getValue().abs());
            }

            boolean discardCut = false;
            for (Iterator<Entry<IntIndex, BigDecimal>> iterator = cut.getLinearEntrySet().iterator(); iterator.hasNext();) {
                Entry<IntIndex, BigDecimal> entry = iterator.next();

                BigDecimal cValue = entry.getValue();

                if (PRECISION.isSmall(cLargest, cValue)) {
                    Variable var = model.getVariable(entry.getKey().index);
                    BigDecimal bound = cValue.signum() > 0 ? var.getUpperLimit() : var.getLowerLimit();
                    if (bound == null) {
                        discardCut = true;
                        break;
                    }
                    cRHS = cRHS.subtract(cValue.multiply(bound));
                    iterator.remove();
                }
            }

            if (discardCut) {
                model.removeExpression(name);
                continue;
            }

            cut.lower(cRHS);

            if (this.accept(round, cut)) {

                if (DEBUG) {
                    BasicLogger.debug(1, "{}", cut);
                    BasicLogger.debug(1, "{} < {}", cut.getLowerLimit(), cut.getLinearEntrySet());
                }

                if (model.options.logger_detailed && model.options.logger_appender != null) {
                    model.options.logger_appender.println("{}: {} < {}", name, cut.getLowerLimit(), cut.getLinearEntrySet());
                }
            }
        }

        return this.endRound(round);
    }

    /**
     * Gomory Mixed integer
     */
    @Override
    CutType type() {
        return CutType.GOMORY_MIXED_INTEGER;
    }

}
