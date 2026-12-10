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

import static org.ojalgo.function.constant.PrimitiveMath.*;

import java.math.RoundingMode;
import java.util.Arrays;
import java.util.Collection;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import org.ojalgo.array.Array1D;
import org.ojalgo.array.ArrayR064;
import org.ojalgo.array.LongToNumberMap;
import org.ojalgo.array.SparseArray.NonzeroView;
import org.ojalgo.equation.Equation;
import org.ojalgo.matrix.store.R064CSR;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.ModelEntity;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;
import org.ojalgo.optimisation.integer.IntegerStrategy.CutConfiguration;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Primitive1D;
import org.ojalgo.structure.Primitive2D;
import org.ojalgo.type.context.NumberContext;
import org.ojalgo.type.keyvalue.EntryPair;
import org.ojalgo.type.keyvalue.EntryPair.KeyedPrimitive;

/**
 * Classic 2-phase primal simplex operating on an explicit tableau ({@link SimplexTableau}).
 * <p>
 * Problem form requirements:
 * <ul>
 * <li>All variables are assumed non-negative (>= 0).
 * <li>The RHS of every constraint must be non-negative after internal sign normalisation.
 * <li>Variable bounds other than the default >= 0 are handled as additional constraints rather than natively;
 * use the store-based {@link SimplexSolver} hierarchy when explicit finite lower/upper bounds are needed.
 * </ul>
 * Phase 1 drives artificial variables to zero to obtain a basic feasible solution; phase 2 then optimises the
 * original objective. The tableau may be dense ({@link DenseTableau}) or sparse ({@link SparseTableau}),
 * selected automatically based on problem characteristics.
 * <p>
 * This is the older of the two simplex families in ojAlgo. It is selected by default when the
 * {@link LinearSolver.Builder} has no modified variable bounds, or when
 * {@link LinearSolver.Configuration#primal()} is explicitly requested.
 */
final class SimplexTableauSolver extends LinearSolver {

    static final class IterationPoint {

        private boolean myPhase1 = true;

        int col;
        int row;

        IterationPoint() {
            super();
            this.reset();
        }

        @Override
        public String toString() {
            int phase = myPhase1 ? 1 : 2;
            return phase + "-[row=" + row + ", col=" + col + "]";
        }

        boolean isPhase1() {
            return myPhase1;
        }

        boolean isPhase2() {
            return !myPhase1;
        }

        void reset() {
            row = -1;
            col = -1;
        }

        void returnToPhase1() {
            myPhase1 = true;
        }

        void switchToPhase2() {
            myPhase1 = false;
        }

    }

    private static final NumberContext ACC = NumberContext.of(12, 14).withMode(RoundingMode.HALF_DOWN);
    private static final NumberContext DEGENERATE = NumberContext.of(12, 8).withMode(RoundingMode.HALF_DOWN);
    private static final NumberContext PHASE1 = NumberContext.of(12, 8).withMode(RoundingMode.HALF_DOWN);
    private static final NumberContext PIVOT = NumberContext.of(12, 8).withMode(RoundingMode.HALF_DOWN);
    private static final NumberContext RATIO = NumberContext.of(12, 8).withMode(RoundingMode.HALF_DOWN);
    private static final NumberContext WEIGHT = NumberContext.of(8, 10).withMode(RoundingMode.HALF_DOWN);

    /**
     * The tableau of the model's LP, see {@link LinearData#of(ExpressionsBasedModel)}, in standard form: the
     * columns are split into positive and negative parts (a column has a positive part if its upper bound is
     * above 0, and a negative part if its lower bound is below 0), and all variables are ≥ 0. A column's
     * bounds, other than 0, become rows with a single coefficient: the variable's adjustment factor if the
     * bounds are adjusted (see {@link SimplexSolver#ADJUSTED_BOUNDS}), or else 1. A ranged row becomes two
     * rows. The rows are negated where needed to make the right-hand side non-negative, and grouped: those
     * with a +1 slack first, then those with a -1 slack, then the equalities.
     */
    static <T extends SimplexTableau> T build(final ExpressionsBasedModel model, final Function<LinearStructure, T> factory) {

        LinearData data = LinearData.of(model);

        int nbColumns = data.countColumns();
        int nbRows = data.countRows();

        double[] columnLower = data.columnLower;
        double[] columnUpper = data.columnUpper;
        double[] rowLower = data.rowLower;
        double[] rowUpper = data.rowUpper;

        int[] positiveColumns = new int[nbColumns];
        int[] negativeColumns = new int[nbColumns];
        int nbPosProbVars = 0;
        int nbNegProbVars = 0;
        for (int j = 0; j < nbColumns; j++) {
            positiveColumns[j] = columnUpper[j] > ZERO ? nbPosProbVars++ : -1;
            negativeColumns[j] = columnLower[j] < ZERO ? nbNegProbVars++ : -1;
        }
        for (int j = 0; j < nbColumns; j++) {
            if (negativeColumns[j] >= 0) {
                negativeColumns[j] += nbPosProbVars;
            }
        }

        int[] varsPosUp = IntStream.range(0, nbColumns).filter(j -> positiveColumns[j] >= 0 && columnUpper[j] > ZERO && columnUpper[j] < POSITIVE_INFINITY)
                .toArray();
        int[] varsPosLo = IntStream.range(0, nbColumns).filter(j -> positiveColumns[j] >= 0 && columnLower[j] > ZERO).toArray();
        int[] varsNegUp = IntStream.range(0, nbColumns).filter(j -> negativeColumns[j] >= 0 && columnUpper[j] < ZERO).toArray();
        int[] varsNegLo = IntStream.range(0, nbColumns).filter(j -> negativeColumns[j] >= 0 && columnLower[j] < ZERO && columnLower[j] > NEGATIVE_INFINITY)
                .toArray();

        int[] exprUpPos = IntStream.range(0, nbRows).filter(i -> rowLower[i] != rowUpper[i] && rowUpper[i] >= ZERO && rowUpper[i] < POSITIVE_INFINITY)
                .toArray();
        int[] exprUpNeg = IntStream.range(0, nbRows).filter(i -> rowLower[i] != rowUpper[i] && rowUpper[i] < ZERO).toArray();
        int[] exprLoPos = IntStream.range(0, nbRows).filter(i -> rowLower[i] != rowUpper[i] && rowLower[i] >= ZERO).toArray();
        int[] exprLoNeg = IntStream.range(0, nbRows).filter(i -> rowLower[i] != rowUpper[i] && rowLower[i] < ZERO && rowLower[i] > NEGATIVE_INFINITY).toArray();
        int[] exprEqPos = IntStream.range(0, nbRows).filter(i -> rowLower[i] == rowUpper[i] && rowUpper[i] >= ZERO).toArray();
        int[] exprEqNeg = IntStream.range(0, nbRows).filter(i -> rowLower[i] == rowUpper[i] && rowUpper[i] < ZERO).toArray();

        int nbIdentitySlackVars = exprUpPos.length + exprLoNeg.length + varsPosUp.length + varsNegLo.length;
        int nbOtherSlackVars = exprUpNeg.length + exprLoPos.length + varsNegUp.length + varsPosLo.length;
        int constrEq = exprEqPos.length + exprEqNeg.length;
        int constrIn = nbIdentitySlackVars + nbOtherSlackVars;

        LinearStructure structure = new LinearStructure(true, constrIn, constrEq, nbPosProbVars, nbNegProbVars, nbOtherSlackVars, nbIdentitySlackVars);

        T retVal = factory.apply(structure);
        double[] upperBounds = retVal.getUpperBounds();
        Arrays.fill(upperBounds, POSITIVE_INFINITY);

        Primitive2D retConstraintsBdy = retVal.constraintsBody();
        Primitive1D retConstraintsRHS = retVal.constraintsRHS();
        Primitive1D retObjective = retVal.objective();

        int baseSlackVars = nbPosProbVars + nbNegProbVars;
        int baseIdSlackVars = baseSlackVars + nbOtherSlackVars;

        for (int j = 0; j < nbColumns; j++) {
            int variable = data.columnVariables[j];
            if (positiveColumns[j] >= 0) {
                structure.positivePartVariables[positiveColumns[j]] = variable;
            }
            if (negativeColumns[j] >= 0) {
                structure.negativePartVariables[negativeColumns[j] - nbPosProbVars] = variable;
            }
        }

        structure.setObjectiveAdjustmentFactor(data.objectiveFactor);

        for (int j = 0; j < nbColumns; j++) {
            double cost = data.cost[j];
            if (cost != ZERO) {
                if (positiveColumns[j] >= 0) {
                    retObjective.set(positiveColumns[j], cost);
                }
                if (negativeColumns[j] >= 0) {
                    retObjective.set(negativeColumns[j], -cost);
                }
            }
        }

        R064CSR rows = data.rows;
        boolean adjustedConstraints = SimplexSolver.ADJUSTED_CONSTRAINTS;
        boolean adjustedBounds = SimplexSolver.ADJUSTED_BOUNDS;

        int indCnstr = 0;
        int indSlack = baseIdSlackVars;

        for (int i : exprUpPos) {
            SimplexTableauSolver.set(retConstraintsBdy, indCnstr, rows, i, ONE, positiveColumns, negativeColumns);
            retConstraintsBdy.set(indCnstr, indSlack, ONE);
            retConstraintsRHS.set(indCnstr, rowUpper[i]);
            structure.setConstraintMap(indCnstr, data.rowConstraints[i], ConstraintType.UPPER, false, adjustedConstraints);
            indCnstr++;
            indSlack++;
        }

        for (int i : exprLoNeg) {
            SimplexTableauSolver.set(retConstraintsBdy, indCnstr, rows, i, NEG, positiveColumns, negativeColumns);
            retConstraintsBdy.set(indCnstr, indSlack, ONE);
            retConstraintsRHS.set(indCnstr, -rowLower[i]);
            structure.setConstraintMap(indCnstr, data.rowConstraints[i], ConstraintType.LOWER, false, adjustedConstraints);
            indCnstr++;
            indSlack++;
        }

        for (int j : varsPosUp) {
            Variable variable = model.getVariable(data.columnVariables[j]);
            double factor = adjustedBounds ? variable.getAdjustmentFactor() : ONE;
            SimplexTableauSolver.set(retConstraintsBdy, indCnstr, j, factor, positiveColumns, negativeColumns);
            retConstraintsBdy.set(indCnstr, indSlack, ONE);
            retConstraintsRHS.set(indCnstr, columnUpper[j]);
            structure.setConstraintMap(indCnstr, variable, ConstraintType.UPPER, false, adjustedBounds);
            indCnstr++;
            indSlack++;
        }

        for (int j : varsNegLo) {
            Variable variable = model.getVariable(data.columnVariables[j]);
            double factor = adjustedBounds ? -variable.getAdjustmentFactor() : NEG;
            SimplexTableauSolver.set(retConstraintsBdy, indCnstr, j, factor, positiveColumns, negativeColumns);
            retConstraintsBdy.set(indCnstr, indSlack, ONE);
            retConstraintsRHS.set(indCnstr, -columnLower[j]);
            structure.setConstraintMap(indCnstr, variable, ConstraintType.LOWER, false, adjustedBounds);
            indCnstr++;
            indSlack++;
        }

        indSlack = baseSlackVars;

        for (int i : exprLoPos) {
            SimplexTableauSolver.set(retConstraintsBdy, indCnstr, rows, i, ONE, positiveColumns, negativeColumns);
            retConstraintsBdy.set(indCnstr, indSlack, NEG);
            retConstraintsRHS.set(indCnstr, rowLower[i]);
            structure.setConstraintMap(indCnstr, data.rowConstraints[i], ConstraintType.LOWER, true, adjustedConstraints);
            indCnstr++;
            indSlack++;
        }

        for (int i : exprUpNeg) {
            SimplexTableauSolver.set(retConstraintsBdy, indCnstr, rows, i, NEG, positiveColumns, negativeColumns);
            retConstraintsBdy.set(indCnstr, indSlack, NEG);
            retConstraintsRHS.set(indCnstr, -rowUpper[i]);
            structure.setConstraintMap(indCnstr, data.rowConstraints[i], ConstraintType.UPPER, true, adjustedConstraints);
            indCnstr++;
            indSlack++;
        }

        for (int j : varsPosLo) {
            Variable variable = model.getVariable(data.columnVariables[j]);
            double factor = adjustedBounds ? variable.getAdjustmentFactor() : ONE;
            SimplexTableauSolver.set(retConstraintsBdy, indCnstr, j, factor, positiveColumns, negativeColumns);
            retConstraintsBdy.set(indCnstr, indSlack, NEG);
            retConstraintsRHS.set(indCnstr, columnLower[j]);
            structure.setConstraintMap(indCnstr, variable, ConstraintType.LOWER, true, adjustedBounds);
            indCnstr++;
            indSlack++;
        }

        for (int j : varsNegUp) {
            Variable variable = model.getVariable(data.columnVariables[j]);
            double factor = adjustedBounds ? -variable.getAdjustmentFactor() : NEG;
            SimplexTableauSolver.set(retConstraintsBdy, indCnstr, j, factor, positiveColumns, negativeColumns);
            retConstraintsBdy.set(indCnstr, indSlack, NEG);
            retConstraintsRHS.set(indCnstr, -columnUpper[j]);
            structure.setConstraintMap(indCnstr, variable, ConstraintType.UPPER, true, adjustedBounds);
            indCnstr++;
            indSlack++;
        }

        for (int i : exprEqPos) {
            SimplexTableauSolver.set(retConstraintsBdy, indCnstr, rows, i, ONE, positiveColumns, negativeColumns);
            retConstraintsRHS.set(indCnstr, rowUpper[i]);
            structure.setConstraintMap(indCnstr, data.rowConstraints[i], ConstraintType.EQUALITY, false, adjustedConstraints);
            indCnstr++;
        }

        for (int i : exprEqNeg) {
            SimplexTableauSolver.set(retConstraintsBdy, indCnstr, rows, i, NEG, positiveColumns, negativeColumns);
            retConstraintsRHS.set(indCnstr, -rowLower[i]);
            structure.setConstraintMap(indCnstr, data.rowConstraints[i], ConstraintType.EQUALITY, true, adjustedConstraints);
            indCnstr++;
        }

        return retVal;
    }

    /**
     * Sets a column's coefficient in a tableau row: in its positive part, and negated in its negative part.
     */
    private static void set(final Primitive2D constraintsBdy, final int indCnstr, final int column, final double factor, final int[] positiveColumns,
            final int[] negativeColumns) {
        if (positiveColumns[column] >= 0) {
            constraintsBdy.set(indCnstr, positiveColumns[column], factor);
        }
        if (negativeColumns[column] >= 0) {
            constraintsBdy.set(indCnstr, negativeColumns[column], -factor);
        }
    }

    /**
     * Sets a row of the LP, multiplied by the sign, as a tableau row.
     */
    private static void set(final Primitive2D constraintsBdy, final int indCnstr, final R064CSR rows, final int row, final double sign,
            final int[] positiveColumns, final int[] negativeColumns) {
        for (int k = rows.pointers[row], limit = rows.pointers[row + 1]; k < limit; k++) {
            SimplexTableauSolver.set(constraintsBdy, indCnstr, rows.indices[k], sign * rows.values[k], positiveColumns, negativeColumns);
        }
    }

    private LongToNumberMap<Double> myFixedVariables = null;
    private final SimplexTableauSolver.IterationPoint myPoint;
    private final SimplexTableau myTableau;

    SimplexTableauSolver(final SimplexTableau tableau, final Optimisation.Options solverOptions) {

        super(solverOptions);

        for (int i = 0, limit = tableau.structure.countVariablesExcluded(); i < limit; i++) {
            tableau.lower(i);
        }

        myTableau = tableau;

        myPoint = new SimplexTableauSolver.IterationPoint();

        if (this.isLogProgress()) {
            this.log("");
            this.log("Created SimplexSolver");
            this.log("countVariables: {}", tableau.structure.countVariables());
            this.log("countProblemVariables: {}", tableau.structure.countModelVariables());
            this.log("countSlackVariables: {}", tableau.structure.nbSlck + tableau.structure.nbIdty);
            this.log("countArtificialVariables: {}", tableau.structure.nbArti);
            this.log("countVariablesTotally: {}",
                    tableau.structure.countModelVariables() + tableau.structure.nbSlck + tableau.structure.nbIdty + tableau.structure.nbArti);
            this.log("countConstraints: {}", tableau.m);
            this.log("countBasisDeficit: {}", tableau.countRemainingArtificials());
        }

        if (this.isLogDebug() && this.isTableauPrintable()) {
            this.logDebugTableau("Tableau Created");
        }
    }

    @Override
    public boolean fixVariable(final int index, final double value) {

        if (value < ZERO) {
            return false;
        }

        boolean retVal = myTableau.fixVariable(index, value);

        if (retVal) {
            if (myFixedVariables == null) {
                myFixedVariables = LongToNumberMap.factory(ArrayR064.FACTORY).make();
            }
            myFixedVariables.put(index, value);
            myPoint.returnToPhase1();
            this.invalidateCache();
        }

        return retVal;
    }

    @Override
    public Collection<Equation> generateCutCandidates(final boolean[] integer, final CutConfiguration configuration) {

        NumberContext integralityTolerance = options.integer().getIntegralityTolerance();

        return myTableau.generateSimpleCutCandidates(integer, integralityTolerance, configuration.fractionality, configuration.relaxation);
    }

    @Override
    public Optional<ExpressionsBasedModel.EntityMap> getEntityMap() {
        return myTableau.structure.isEntityMap() ? Optional.of(myTableau.structure) : Optional.empty();
    }

    @Override
    public boolean updateRange(final int index, final double lower, final double upper) {

        if (lower == upper) {
            return this.fixVariable(index, lower);
        } else {
            this.invalidateCache();
            return false;
        }
    }

    /**
     * https://math.stackexchange.com/questions/3254444/artificial-variables-in-two-phase-simplex-method
     */
    private void cleanUpPhase1Artificials() {

        int[] included = myTableau.included;
        int[] excluded = myTableau.excluded;

        int colRHS = myTableau.n;

        for (int i = 0; i < included.length; i++) {

            if (myTableau.isArtificial(included[i])) {

                double rhs = myTableau.doubleValue(i, colRHS);

                if (options.validate && !PHASE1.isZero(rhs)) {
                    this.log("Non-zero RHS artificial variable: {} = {}", i, rhs);
                }

                int enter = -1;
                double maxPivot = ZERO;
                for (int j = 0; j < excluded.length; j++) {
                    int posEnt = excluded[j];
                    double pivot = myTableau.doubleValue(i, posEnt);
                    if (pivot > maxPivot && !PIVOT.isZero(pivot)) {
                        maxPivot = pivot;
                        enter = posEnt;
                    }
                }

                if (enter >= 0) {
                    myPoint.row = i;
                    myPoint.col = enter;
                    this.performIteration(myPoint);
                }
            }
        }
    }

    private int getRowObjective() {
        return myPoint.isPhase1() ? myTableau.m + 1 : myTableau.m;
    }

    private double infeasibility() {
        return -myTableau.value(true);
    }

    private boolean isTableauPrintable() {
        return myTableau.count() <= 512L;
    }

    private void logDebugTableau(final String message) {
        this.log(message + "; Basics: " + Arrays.toString(myTableau.included), myTableau);
        // this.debug("New/alt " + message + "; Basics: " + Arrays.toString(myBasis), myTableau);
    }

    /**
     * The tableau has the variable bounds as constraint rows, so its reduced costs include the bound
     * multipliers (and are 0 at an active bound). This moves them back out, giving the bounded-variable
     * reduced cost, non-zero at an active bound. (The bound multipliers are also reported as dual values,
     * with the variables.) In the minimisation form, with x = x+ - x-, a bound x <= u contributes μ(x+ - x- -
     * u) and a bound x >= l contributes μ(l - x+ + x-).
     */
    private void moveBoundMultipliers(final double[] gradients) {

        LinearStructure structure = myTableau.structure;

        if (!structure.isEntityMap()) {
            return;
        }

        int nbPositive = structure.positivePartVariables.length;
        int nbNegative = structure.negativePartVariables.length;

        int nbModelVariables = 0;
        for (int p = 0; p < nbPositive; p++) {
            nbModelVariables = Math.max(nbModelVariables, structure.positivePartVariables[p] + 1);
        }
        for (int n = 0; n < nbNegative; n++) {
            nbModelVariables = Math.max(nbModelVariables, structure.negativePartVariables[n] + 1);
        }

        int[] positiveColumn = new int[nbModelVariables];
        int[] negativeColumn = new int[nbModelVariables];
        Arrays.fill(positiveColumn, -1);
        Arrays.fill(negativeColumn, -1);
        for (int p = 0; p < nbPositive; p++) {
            positiveColumn[structure.positivePartVariables[p]] = p;
        }
        for (int n = 0; n < nbNegative; n++) {
            negativeColumn[structure.negativePartVariables[n]] = nbPositive + n;
        }

        for (KeyedPrimitive<EntryPair<ModelEntity<?>, ConstraintType>> dual : structure.constraints.match(ArrayR064.wrap(this.extractDualMultipliers()))) {
            ModelEntity<?> entity = dual.getKey().left();
            if (entity instanceof Variable) {
                int index = ((Variable) entity).getIndex().index;
                double term = dual.getKey().right() == ConstraintType.LOWER ? -dual.doubleValue() : dual.doubleValue();
                if (index < nbModelVariables && positiveColumn[index] >= 0) {
                    gradients[positiveColumn[index]] -= term;
                }
                if (index < nbModelVariables && negativeColumn[index] >= 0) {
                    gradients[negativeColumn[index]] += term;
                }
            }
        }
    }

    private int phase() {
        return myPoint.isPhase2() ? 2 : 1;
    }

    private double value() {
        return -myTableau.value(false);
    }

    /**
     * With state INFEASIBLE there are no dual multipliers and no reduced gradient: this solver provides no
     * infeasibility certificate.
     */
    protected Result buildResult() {

        Access1D<?> solution = this.extractSolution();
        // The objective was scaled by the adjustment factor at build time, so the tableau value is in scaled
        // units. Divide by the factor to report the value in model space (consistent with the solution,
        // reduced costs and dual multipliers).
        double value = this.evaluateFunction(solution) / myTableau.structure.getObjectiveAdjustmentFactor();

        Result result = new Optimisation.Result(state, value, solution);

        if (state == State.INFEASIBLE) {
            return result;
        }

        Supplier<Access1D<?>> reducedGradient = () -> ArrayR064.wrap(this.extractReducedGradients());

        result = result.withReducedGradient(reducedGradient);

        if (myTableau.structure.isEntityMap()) {
            return result.withDualValues(myTableau.structure.constraints, this::extractMultipliers);
        } else {
            return result.withDualSolution(this::extractMultipliers);
        }
    }

    @Override
    protected Result doSolve(final Result kickStarter) {

        this.invalidateCache();

        if (this.isLogDebug() && this.isTableauPrintable()) {
            this.logDebugTableau("Initial Tableau");
        }

        while (this.isIterationAllowed() && this.needsAnotherIteration()) {

            this.performIteration(myPoint);

            this.incrementIterationsCount();

            if (this.isLogDebug() && this.isTableauPrintable()) {
                this.logDebugTableau("Tableau Iteration");
            }
        }

        if (this.isLogDebug() && this.isTableauPrintable()) {
            this.logDebugTableau("Final Tableau");
        }

        // BasicLogger.debug("Total iters: {}", this.countIterations());

        return this.buildResult();
    }

    protected double evaluateFunction(final Access1D<?> solution) {
        return -myTableau.value(false);
    }

    protected Access1D<?> extractMultipliers() {

        int nbConstraints = myTableau.structure.countConstraints();

        return new Access1D<Double>() {

            @Override
            public double doubleValue(final int index) {
                return SimplexTableauSolver.this.getDualMultiplier(index);
            }

            @Override
            public Double get(final long index) {
                return Double.valueOf(this.doubleValue(index));
            }

            @Override
            public int size() {
                return nbConstraints;
            }

            @Override
            public String toString() {
                return Access1D.toString(this);
            }
        };
    }

    /**
     * Extract solution MatrixStore from the tableau. Should be able to feed this to
     * {@link #evaluateFunction(Access1D)}.
     */
    protected Access1D<?> extractSolution() {

        int colRHS = myTableau.n;

        R064Store solution = R064Store.FACTORY.make(myTableau.structure.countVariables(), 1);

        int numberOfConstraints = myTableau.m;
        for (int row = 0; row < numberOfConstraints; row++) {
            int variableIndex = myTableau.included[row];
            if (!myTableau.isArtificial(variableIndex)) {
                solution.set(variableIndex, myTableau.doubleValue(row, colRHS));
            }
        }

        if (myFixedVariables != null) {
            for (NonzeroView<Double> entry : myFixedVariables.nonzeros()) {
                solution.set(entry.index(), entry.doubleValue());
            }
        }

        return solution;
    }

    protected boolean initialise(final Result kickStarter) {
        return false;
    }

    protected boolean needsAnotherIteration() {

        if (this.isLogDebug()) {
            this.log();
            this.log("Needs Another Iteration? Phase={} Artificials={} Infeasibility={} Objective={}", this.phase(), myTableau.countRemainingArtificials(),
                    this.infeasibility(), this.value());
        }

        boolean retVal = false;
        myPoint.reset();

        if (myPoint.isPhase1() && (PHASE1.isZero(this.infeasibility()) || !myTableau.isRemainingArtificials())) {

            this.cleanUpPhase1Artificials();

            if (this.isLogDebug()) {
                this.log();
                this.log("Switching to Phase2 with {} artificial variable(s) still in the basis and infeasibility {}.", myTableau.countRemainingArtificials(),
                        this.infeasibility());
                this.log();
            }

            // BasicLogger.debug("Phase1 iters: {}", this.countIterations());

            myPoint.switchToPhase2();
            myTableau.removePhase1();
            state = Optimisation.State.FEASIBLE;
        }

        myPoint.col = this.findNextPivotCol();

        if (myPoint.col >= 0) {

            myPoint.row = this.findNextPivotRow();

            if (myPoint.row >= 0) {

                retVal = true;

            } else {

                if (myPoint.isPhase2()) {
                    state = State.UNBOUNDED;
                } else {
                    // The phase-1 objective, a sum of artificial variables, is bounded below by 0
                    state = State.FAILED;
                }

                retVal = false;
            }

        } else {

            if (myPoint.isPhase1()) {
                // A negative sum of artificial variables is rounding error, not a proof of infeasibility
                state = this.infeasibility() < ZERO ? State.FAILED : State.INFEASIBLE;
            } else {
                state = State.OPTIMAL;
            }

            retVal = false;
        }

        if (this.isLogDebug()) {
            if (retVal) {
                this.log("\n==>>\tRow: {},\tExit: {},\tColumn/Enter: {}.\n", myPoint.row, myTableau.included[myPoint.row], myPoint.col);
            } else {
                this.log("\n==>>\tNo more iterations needed/possible.\n");
            }
        }

        return retVal;
    }

    protected boolean validate() {

        boolean retVal = true;
        state = State.VALID;

        return retVal;
    }

    /**
     * All NaN if the state is INFEASIBLE: this solver provides no infeasibility certificate. For a problem
     * from {@link LinearSolver.Builder} they are in the order of its constraints, see
     * {@link LinearStructure#builderRows}.
     */
    @Override
    double[] extractDualMultipliers() {
        double[] duals = new double[myTableau.m];
        if (state == State.INFEASIBLE) {
            Arrays.fill(duals, NaN);
            return duals;
        }
        myTableau.extractDualValues(duals);
        for (int i = 0; i < duals.length; i++) {
            if (myTableau.structure.isConstraintNegated(i)) {
                duals[i] = -duals[i];
            }
        }
        if (myTableau.structure.builderRows == null) {
            return duals;
        }
        double[] retVal = new double[duals.length];
        for (int i = 0; i < retVal.length; i++) {
            retVal[i] = duals[myTableau.structure.builderRows[i]];
        }
        return retVal;
    }

    /**
     * All NaN if the state is INFEASIBLE: this solver provides no infeasibility certificate.
     */
    @Override
    double[] extractReducedGradients() {
        double[] gradients = new double[myTableau.n];
        if (state == State.INFEASIBLE) {
            Arrays.fill(gradients, NaN);
            return gradients;
        }
        myTableau.extractReducedCosts(gradients);
        myTableau.unscaleReducedCosts(gradients);
        // Map reduced costs back to model space: the objective was scaled by the adjustment factor when the
        // tableau was built, so the reduced costs come out scaled by the same factor.
        double objectiveScale = myTableau.structure.getObjectiveAdjustmentFactor();
        if (objectiveScale != ONE) {
            for (int j = 0; j < gradients.length; j++) {
                gradients[j] /= objectiveScale;
            }
        }
        this.moveBoundMultipliers(gradients);
        return gradients;
    }

    int findNextPivotCol() {

        int row = this.getRowObjective();

        boolean phase2 = myPoint.isPhase2();

        int nbVariables = myTableau.structure.countVariables();

        if (this.isLogDebug()) {
            if (options.validate) {
                int[] excluded = myTableau.excluded;
                Access1D<Double> sliceTableauRow = myTableau.sliceTableauRow(row);
                double[] exclVals = new double[excluded.length];
                for (int i = 0; i < exclVals.length; i++) {
                    exclVals[i] = sliceTableauRow.doubleValue(excluded[i]);
                }
                this.log("\nfindNextPivotCol (index of most negative value) among these:\n{}", Arrays.toString(exclVals));
            } else {
                this.log("\nfindNextPivotCol");
            }
        }

        int retVal = -1;

        double tmpVal;
        double minVal = phase2 ? -ACC.epsilon() : ZERO;

        // for (int e = 0; e < excluded.length; e++) {
        for (int j = 0; j < nbVariables; j++) {
            if (myTableau.isExcluded(j)) {
                tmpVal = myTableau.doubleValue(row, j);
                if (tmpVal < minVal && (retVal < 0 || WEIGHT.isDifferent(minVal, tmpVal))) {
                    retVal = j;
                    minVal = tmpVal;
                    if (this.isLogDebug()) {
                        this.log("Col: {}\t=>\tReduced Contribution Weight: {}.", j, tmpVal);
                    }
                }
            }
        }

        return retVal;
    }

    int findNextPivotRow() {

        int numerCol = myTableau.n;
        int denomCol = myPoint.col;

        boolean phase1 = myPoint.isPhase1();
        boolean phase2 = myPoint.isPhase2();

        if (this.isLogDebug()) {
            if (options.validate) {
                Access1D<Double> numerators = myTableau.sliceBodyColumn(numerCol);
                Access1D<Double> denominators = myTableau.sliceBodyColumn(denomCol);
                Array1D<Double> ratios = Array1D.R064.copy(numerators);
                ratios.modifyMatching(DIVIDE, denominators);
                this.log("\nfindNextPivotRow (smallest positive ratio) among these:\nNumerators={}\nDenominators={}\nRatios={}", numerators, denominators,
                        ratios);
            } else {
                this.log("\nfindNextPivotRow");
            }
        }

        int retVal = -1;
        double numer = NaN, denom = NaN, ratio = NaN, minRatio = MACHINE_LARGEST, curDenom = MACHINE_SMALLEST;

        int constraintsCount = myTableau.m;
        for (int i = 0; i < constraintsCount; i++) {

            // Numerator/RHS: Should always be >=0.0, but very small numbers may "accidentally" get a negative
            // sign.
            numer = Math.abs(myTableau.doubleValue(i, numerCol));

            // Denominator/Pivot
            denom = myTableau.doubleValue(i, denomCol);

            // Phase 2, artificial variable still in basis & RHS ≈ 0.0
            int basisColumnIndex = myTableau.included[i];
            boolean artificial = myTableau.isArtificial(basisColumnIndex);
            boolean degenerate = artificial && DEGENERATE.isZero(numer);
            boolean specialCase = phase2 && degenerate;

            if (specialCase) {
                ratio = ZERO;
            } else {
                ratio = numer / denom;
            }

            if ((denom > ZERO || specialCase) && !PIVOT.isZero(denom)) {

                if (ratio >= ZERO && (ratio < minRatio || !RATIO.isDifferent(minRatio, ratio) && denom > curDenom)) {

                    retVal = i;
                    minRatio = ratio;
                    // curDenom = denom;
                    curDenom = degenerate ? Math.max(denom, ONE) : denom;

                    if (this.isLogDebug()) {
                        this.log("Row: {}\t=>\tRatio: {},\tNumerator/RHS: {}, \tDenominator/Pivot: {},\tArtificial: {}.", i, ratio, numer, denom, artificial);
                    }
                }
            }
        }

        return retVal;
    }

    void performIteration(final SimplexTableauSolver.IterationPoint pivot) {

        double tmpPivotElement = myTableau.doubleValue(pivot.row, pivot.col);
        int tmpColRHS = myTableau.n;
        double tmpPivotRHS = myTableau.doubleValue(pivot.row, tmpColRHS);

        myTableau.pivot(pivot);

        if (this.isLogDebug()) {
            this.log("Iteration Point <{},{}>\tPivot: {} => {}\tRHS: {} => {}.", pivot.row, pivot.col, tmpPivotElement,
                    myTableau.doubleValue(pivot.row, pivot.col), tmpPivotRHS, myTableau.doubleValue(pivot.row, tmpColRHS));
        }

        if (this.isLogDebug() && options.validate) {

            // Right-most column of the tableau
            Access1D<Double> colRHS = myTableau.sliceConstraintsRHS();

            double tmpRHS;
            double minRHS = Double.MAX_VALUE;
            for (int i = 0; i < colRHS.size(); i++) {
                tmpRHS = colRHS.doubleValue(i);
                if (tmpRHS < minRHS) {
                    minRHS = tmpRHS;
                    if (minRHS < ZERO) {
                        this.log("Negative RHS {} @ Row: {}", minRHS, i);
                        this.log();
                    }
                }
            }

            if (minRHS < ZERO && !ACC.isZero(minRHS) && this.isLogDebug()) {
                this.log("Entire RHS columns: {}", colRHS);
                this.log();
            }

        }
    }

}
