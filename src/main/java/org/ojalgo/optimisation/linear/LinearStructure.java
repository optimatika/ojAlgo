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
package org.ojalgo.optimisation.linear;

import java.util.Arrays;
import java.util.Objects;

import org.ojalgo.optimisation.ConstraintsMetaData;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.ModelEntity;
import org.ojalgo.type.keyvalue.EntryPair;

/**
 * LP (simplex tableau) meta data.
 *
 * @author apete
 */
final class LinearStructure implements ExpressionsBasedModel.EntityMap {

    /**
     * For a problem from {@link LinearSolver.Builder}: the row of each of its constraints, the inequalities
     * first and then the equalities, each in the order they were added. Null otherwise.
     */
    int[] builderRows = null;
    /**
     * For a problem built from a model: the column singletons substituted out, see {@link ColumnSingletons}.
     * Null if none were.
     */
    ColumnSingletons columnSingletons = null;
    final ConstraintsMetaData constraints;
    /**
     * The number of rows added after the others, see {@link #withRows(int)}: inequalities, each with a slack
     * variable of its own, after all other variables. Their slacks are basic when they are added, and are not
     * artificial.
     */
    final int nbAdded;
    /**
     * The number of artificial variables
     */
    final int nbArti;
    /**
     * The number of equality constraints
     */
    final int nbEqus;
    /**
     * The number of slack variables that also form an identity sub-matrix (in the tableau).
     */
    final int nbIdty;
    /**
     * The number of inequality constraints
     */
    final int nbInes;
    /**
     * The number of negated model variables
     */
    final int nbNegs;
    /**
     * The number of slack variables (not known to be "identity")
     */
    final int nbSlck;
    /**
     * The number of positive (as-is) model variables
     */
    final int nbVars;
    final int[] negativePartVariables;
    final int[] positivePartVariables;

    LinearStructure(final boolean inclMap, final int constrIn, final int constrEq, final int varsPos, final int varsNeg, final int varsSlk, final int varsEye) {

        positivePartVariables = new int[varsPos];
        negativePartVariables = new int[varsNeg];
        constraints = ConstraintsMetaData.newInstance(constrIn + constrEq, inclMap);

        nbInes = constrIn;
        nbEqus = constrEq;

        nbVars = varsPos;
        nbNegs = varsNeg;
        nbSlck = varsSlk;
        nbIdty = varsEye;
        nbArti = constrIn + constrEq - varsEye;
        nbAdded = 0;

        if (this.countConstraints() != this.countVariablesIncluded()) {
            throw new IllegalStateException();
        }
    }

    /**
     * See {@link #withRows(int)}
     */
    private LinearStructure(final LinearStructure base, final int nbRows) {

        builderRows = base.builderRows;
        columnSingletons = base.columnSingletons;

        positivePartVariables = base.positivePartVariables;
        negativePartVariables = base.negativePartVariables;
        constraints = base.constraints.withAdditional(nbRows);

        nbInes = base.nbInes;
        nbEqus = base.nbEqus;

        nbVars = base.nbVars;
        nbNegs = base.nbNegs;
        nbSlck = base.nbSlck;
        nbIdty = base.nbIdty;
        nbArti = base.nbArti;
        nbAdded = base.nbAdded + nbRows;
    }

    LinearStructure(final int nbConstraints, final int nbVariables) {
        this(false, 0, nbConstraints, nbVariables, 0, 0, 0);
    }

    @Override
    public int countAdditionalConstraints() {
        return 0;
    }

    @Override
    public int countConstraints() {
        return nbInes + nbEqus + nbAdded;
    }

    @Override
    public int countEqualityConstraints() {
        return nbEqus;
    }

    @Override
    public int countInequalityConstraints() {
        return nbInes + nbAdded;
    }

    @Override
    public int countModelVariables() {
        return nbVars + nbNegs;
    }

    /**
     * With rows added, see {@link #withRows(int)}, the logical variables of all rows count as slack
     * variables, also the artificial variables of the equality rows before them. Then slack variable i is
     * that of row i, and column {@link #countModelVariables()} + i.
     */
    @Override
    public int countSlackVariables() {
        return nbAdded > 0 ? nbSlck + nbIdty + nbArti + nbAdded : nbSlck + nbIdty;
    }

    @Override
    public int countVariables() {
        return this.countModelVariables() + this.countSlackVariables();
    }

    @Override
    public boolean equals(final Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof LinearStructure)) {
            return false;
        }
        LinearStructure other = (LinearStructure) obj;
        return Objects.equals(constraints, other.constraints) && nbAdded == other.nbAdded && nbArti == other.nbArti && nbEqus == other.nbEqus
                && nbIdty == other.nbIdty && nbInes == other.nbInes && nbNegs == other.nbNegs && nbSlck == other.nbSlck && nbVars == other.nbVars
                && Arrays.equals(negativePartVariables, other.negativePartVariables) && Arrays.equals(positivePartVariables, other.positivePartVariables);
    }

    @Override
    public EntryPair<ModelEntity<?>, ConstraintType> getConstraint(final int idc) {
        return constraints.getEntry(idc);
    }

    @Override
    public EntryPair<ModelEntity<?>, ConstraintType> getSlack(final int ids) {
        return this.getConstraint(this.indexOfSlackConstraint(ids));
    }

    @Override
    public int hashCode() {
        final int prime = 31;
        int result = 1;
        result = prime * result + Arrays.hashCode(negativePartVariables);
        result = prime * result + Arrays.hashCode(positivePartVariables);
        return prime * result + Objects.hash(constraints, nbAdded, nbArti, nbEqus, nbIdty, nbInes, nbNegs, nbSlck, nbVars);
    }

    @Override
    public int indexOf(final int solverIndex) {

        if (solverIndex < 0) {
            throw new IllegalArgumentException();
        }

        if (solverIndex < positivePartVariables.length) {
            return positivePartVariables[solverIndex];
        }

        int jn = solverIndex - positivePartVariables.length;

        if (jn < negativePartVariables.length) {
            return negativePartVariables[jn];
        }

        return -1;
    }

    public boolean isConstraintNegated(final int i) {
        return constraints.isNegated(i);
    }

    public boolean isEntityMap() {
        return constraints.isEntityMap();
    }

    @Override
    public boolean isNegated(final int solverIndex) {

        if (solverIndex < 0) {
            throw new IllegalArgumentException();
        }

        if (solverIndex < positivePartVariables.length) {
            return false;
        }

        if (solverIndex - positivePartVariables.length < negativePartVariables.length) {
            return true;
        }

        // TODO This case depends on the solver
        // return slack[idx - positivePartVariables.length - negativePartVariables.length].getValue() == ConstraintType.LOWER;
        return false;
    }

    @Override
    public boolean isSlackAdjusted(final int ids) {
        return constraints.isAdjusted(this.indexOfSlackConstraint(ids));
    }

    public boolean negated(final int i, final boolean negated) {
        return constraints.negated(i, negated);
    }

    /**
     * @param adjusted Whether the row was built from the entity's adjusted (scaled) parameters, see
     *                 {@link ConstraintsMetaData#setEntry(int, ModelEntity, ConstraintType, boolean, boolean)}
     */
    public void setConstraintMap(final int i, final ModelEntity<?> entity, final ConstraintType type, final boolean negated, final boolean adjusted) {
        constraints.setEntry(i, entity, type, negated, adjusted);
    }

    public void setConstraintNegated(final int i, final boolean negated) {
        constraints.setNegated(i, negated);
    }

    @Override
    public String toString() {
        return this.countConstraints() + " x " + this.countVariables();
    }

    /**
     * The constraint (row) index of slack variable ids.
     */
    private int indexOfSlackConstraint(final int ids) {
        return ids < nbSlck ? nbIdty + ids : ids - nbSlck;
    }

    /**
     * The number of non-basic variables.
     */
    int countVariablesExcluded() {
        return nbVars + nbNegs + nbSlck;
    }

    /**
     * The number of basic variables.
     */
    int countVariablesIncluded() {
        return nbIdty + nbArti + nbAdded;
    }

    int countVariablesTotally() {
        return nbVars + nbNegs + nbSlck + nbIdty + nbArti + nbAdded;
    }

    /**
     * The objective's adjustment factor (10^exponent) — the scaling applied to the objective coefficients
     * when the simplex is built. The reported objective value and reduced costs come out of the simplex
     * scaled by this factor; divide by it to map back to model space (the same factor un-scales the dual
     * multipliers via {@link ConstraintsMetaData#getMultiplierScale()}). 1.0 means no scaling.
     */
    double getObjectiveAdjustmentFactor() {
        return constraints.getMultiplierScale();
    }

    double getProblemRatio() {
        double m = this.countConstraints();
        double n = this.countVariablesTotally();
        return n / m;
    }

    long getProblemSize() {
        long m = this.countConstraints();
        long n = this.countVariablesTotally();
        return m * n;
    }

    boolean isAnyArtificials() {
        return nbArti > 0;
    }

    /**
     * Also true for indices outside the range of the variables. The slacks of rows added with
     * {@link #withRows(int)} come after the artificial variables, and are not.
     */
    boolean isArtificialVariable(final int variableIndex) {
        int first = nbVars + nbNegs + nbSlck + nbIdty;
        return variableIndex < 0 || variableIndex >= first && variableIndex < first + nbArti || variableIndex >= first + nbArti + nbAdded;
    }

    boolean isFullSetOfArtificials() {
        return nbArti == this.countConstraints();
    }

    boolean isModelVariable(final int variableIndex) {
        return variableIndex >= 0 && variableIndex < this.countModelVariables();
    }

    void setObjectiveAdjustmentFactor(final double multiplierScale) {
        constraints.setMultiplierScale(multiplierScale);
    }

    /**
     * A new structure: this with rows added after the others, see {@link #nbAdded}. The constraint map
     * entries of those rows are to be set. This instance is left unchanged.
     *
     * @throws IllegalStateException If there are slack variables that are not identity, then the slack
     *                               variable of row i is not column {@link #countModelVariables()} + i
     */
    LinearStructure withRows(final int nbRows) {

        if (nbSlck != 0) {
            throw new IllegalStateException("The slack variable of row i must be column countModelVariables() + i!");
        }

        return new LinearStructure(this, nbRows);
    }

}
