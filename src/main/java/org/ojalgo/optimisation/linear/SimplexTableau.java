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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import org.ojalgo.equation.Equation;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.linear.SimplexSolver.EnterInfo;
import org.ojalgo.optimisation.linear.SimplexSolver.ExitInfo;
import org.ojalgo.optimisation.linear.SimplexSolver.IterDescr;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Access2D;
import org.ojalgo.structure.ElementView1D;
import org.ojalgo.structure.Mutate2D;
import org.ojalgo.structure.Primitive1D;
import org.ojalgo.structure.Primitive2D;
import org.ojalgo.type.NumberDefinition;
import org.ojalgo.type.context.NumberContext;

/**
 * {@link SimplexStore} subclass that stores the simplex tableau explicitly — constraint body, RHS, and
 * objective row are all materialised and updated in-place on each pivot. This is the traditional full-tableau
 * approach.
 * <p>
 * Concrete implementations choose the storage layout:
 * <ul>
 * <li>{@link DenseTableau} — dense two-dimensional array; efficient for smaller or denser problems.
 * <li>{@link SparseTableau} — sparse row vectors; better for large or highly sparse problems.
 * </ul>
 * Used by {@link SimplexTableauSolver} (the classic 2-phase primal simplex).
 */
abstract class SimplexTableau extends SimplexStore implements Access2D<Double>, Mutate2D {

    /**
     * When fixing a variable, the pivot column is chosen among the negative elements of the auxiliary row
     * that are not zero by this tolerance. The same absolute tolerance as the pivot test in
     * {@link SimplexTableauSolver}.
     */
    private static final NumberContext FIX_VARIABLE_PIVOT = NumberContext.ofScale(8);
    /**
     * Used when pivoting to identify rows with elements that are already very close to zero (to avoid
     * updating those rows).
     */
    static final NumberContext PRECISION = NumberContext.of(15);

    private static boolean isZero(final Equation equation, final int[] indices) {
        for (int k = 0; k < indices.length; k++) {
            if (equation.doubleValue(indices[k]) != ZERO) {
                return false;
            }
        }
        return true;
    }

    static Function<LinearStructure, SimplexTableau> newTableauFactory(final Optimisation.Options options) {

        if (Boolean.TRUE.equals(options.sparse)) {
            return SparseTableau::new;
        } else {
            return DenseTableau::new;
        }
    }

    /**
     * Per-instance scratch for
     * {@link #generateCut(Primitive1D, int, double, double, int[], boolean[], double[], double[])} when
     * scaling is active. Holds {@code mySolutionShift} transformed to original-variable space
     * ({@code shift_orig = shift_scaled * primal.values[j]} for model variables). Invalidated by
     * {@link #invalidateCachedScaledShifts()}, which is called wherever {@code mySolutionShift} is mutated.
     */
    private transient double[] myCachedScaledShifts = null;
    private transient boolean myCachedScaledShiftsValid = false;
    private transient Primitive2D myConstraintsBody = null;
    private transient Primitive1D myConstraintsRHS = null;
    private transient Primitive1D myObjective = null;
    /**
     * A copy of the constraints' RHS, made in {@link #doneBuilding(Optimisation.Options)}. The RHS of the
     * tableau changes with every pivot and shift.
     */
    private double[] myOriginalRHS = null;
    private final double[] mySolutionShift;
    private double myValueShift = ZERO;

    SimplexTableau(final LinearStructure linearStructure) {
        super(linearStructure);
        mySolutionShift = new double[n];
    }

    @Override
    public final Double get(final long row, final long col) {
        return Double.valueOf(this.doubleValue(row, col));
    }

    @Override
    public final void set(final long row, final long col, final Comparable<?> value) {
        this.set(row, col, NumberDefinition.doubleValue(value));
    }

    @Override
    public String toString() {
        return super.toString();
    }

    /**
     * The indices of both parts of every model variable x = x+ - x- that is split in a positive part x+ and a
     * negative part x-, with both parts non-basic.
     */
    private int[] getNonBasicSplitParts() {

        int nbPositive = structure.positivePartVariables.length;
        int nbNegative = structure.negativePartVariables.length;

        int nbModelEntities = 0;
        for (int jp = 0; jp < nbPositive; jp++) {
            nbModelEntities = Math.max(nbModelEntities, structure.positivePartVariables[jp] + 1);
        }

        int[] positivePart = new int[nbModelEntities];
        Arrays.fill(positivePart, -1);
        for (int jp = 0; jp < nbPositive; jp++) {
            positivePart[structure.positivePartVariables[jp]] = jp;
        }

        int[] retVal = new int[2 * nbNegative];
        int count = 0;

        for (int k = 0; k < nbNegative; k++) {
            int mj = structure.negativePartVariables[k];
            int jp = mj < nbModelEntities ? positivePart[mj] : -1;
            int jn = nbPositive + k;
            if (jp >= 0 && this.isExcluded(jp) && this.isExcluded(jn)) {
                retVal[count++] = jp;
                retVal[count++] = jn;
            }
        }

        return Arrays.copyOf(retVal, count);
    }

    /**
     * Invalidate the cached scaled-shifts array used by {@link #generateCut}. Must be called whenever
     * {@link #mySolutionShift} is mutated.
     */
    private void invalidateCachedScaledShifts() {
        myCachedScaledShiftsValid = false;
    }

    /**
     * Perform the pivot operation on the tableau – only. Various auxiliary bookkeeping should NOT be done
     * here.
     */
    protected abstract void doPivot(int row, int col);

    @Override
    protected final void pivot(final SimplexSolver.IterDescr iteration) {

        int row = iteration.exit.index;
        int col = iteration.enter.column();

        this.doPivot(row, col);

        super.pivot(iteration);
    }

    protected final void pivot(final SimplexTableauSolver.IterationPoint iteration) {

        int row = iteration.row;
        int col = iteration.col;

        this.doPivot(row, col);

        this.update(row, col);
    }

    protected void shiftColumn(final int col, final double shift) {
        this.shiftBounds(col, shift);
        mySolutionShift[col] += shift;
        myValueShift += this.getCost(col) * shift;
        this.invalidateCachedScaledShifts();
    }

    @Override
    final void calculateDualDirection(final ExitInfo exit) {
        // With a tableau all calculations are continuously done when pivoting
    }

    @Override
    void calculateIteration(final IterDescr iteration) {
        int col = iteration.enter.column();
        ColumnState state = iteration.exit.to;
        double shift = ZERO;
        if (state == ColumnState.LOWER) {
            shift = this.getLowerBound(col);
        } else if (state == ColumnState.UPPER) {
            shift = this.getUpperBound(col);
        }
        if (shift != ZERO) {
            this.shiftColumn(col, shift);
        }
    }

    @Override
    final void calculatePrimalDirection(final EnterInfo enter) {
        // With a tableau all calculations are continuously done when pivoting
    }

    /**
     * The area of the tableau corresponding to the constraints' body.
     *
     * @see org.ojalgo.optimisation.linear.SimplexStore#constraintsBody()
     */
    @Override
    final Primitive2D constraintsBody() {
        if (myConstraintsBody == null) {
            myConstraintsBody = this.newConstraintsBody();
        }
        return myConstraintsBody;
    }

    /**
     * The area of the tableau corresponding to the constraints' RHS.
     *
     * @see org.ojalgo.optimisation.linear.SimplexStore#constraintsRHS()
     */
    @Override
    final Primitive1D constraintsRHS() {
        if (myConstraintsRHS == null) {
            myConstraintsRHS = this.newConstraintsRHS();
        }
        return myConstraintsRHS;
    }

    @Override
    void doneBuilding(final Optimisation.Options options) {

        super.doneBuilding(options);

        Primitive1D constraintsRHS = this.constraintsRHS();
        myOriginalRHS = new double[m];
        for (int i = 0; i < m; i++) {
            myOriginalRHS[i] = constraintsRHS.doubleValue(i);
        }
    }

    @Override
    double[] extractSolution() {

        double[] retVal = new double[n];

        for (int je = 0; je < excluded.length; je++) {
            int j = excluded[je];
            ColumnState columnState = this.getColumnState(j);

            if (columnState == ColumnState.LOWER) {
                double lowerBound = this.getLowerBound(j);
                if (Double.isFinite(lowerBound)) {
                    retVal[j] = lowerBound;
                }
            } else if (columnState == ColumnState.UPPER) {
                double upperBound = this.getUpperBound(j);
                if (Double.isFinite(upperBound)) {
                    retVal[j] = upperBound;
                }
            }
        }

        this.copyBasicSolution(retVal);

        for (int i = 0; i < n; i++) {
            retVal[i] += mySolutionShift[i];
        }

        return retVal;
    }

    final int findNextPivotColumn(final Access1D<Double> auxiliaryRow, final Access1D<Double> objectiveRow) {

        int retVal = -1;
        double minQuotient = MACHINE_LARGEST;

        for (ElementView1D<Double, ?> nz : auxiliaryRow.nonzeros()) {
            final int i = (int) nz.index();
            if (i >= structure.countVariables()) {
                break;
            }
            final double denominator = nz.doubleValue();
            if (denominator < ZERO && !FIX_VARIABLE_PIVOT.isZero(denominator)) {
                double numerator = objectiveRow.doubleValue(i);
                double quotient = Math.abs(numerator / denominator);
                if (quotient < minQuotient) {
                    minQuotient = quotient;
                    retVal = i;
                }
            }
        }

        return retVal;
    }

    abstract boolean fixVariable(int index, double value);

    @Override
    Equation generateCut(final Primitive1D body, final int index, final double rhs, final double fractionality, final boolean[] integers, final double[] lowers,
            final double[] uppers, final boolean[] atUpper, final boolean mirRelaxation) {

        Equation eq = TableauCutGenerator.doGomoryMixedInteger(body, index, rhs, fractionality, excluded, integers, lowers, uppers, atUpper, mirRelaxation);

        if (eq != null) {
            double[] shifts = mySolutionShift;
            if (equilibrator != null) {
                if (!myCachedScaledShiftsValid) {
                    if (myCachedScaledShifts == null || myCachedScaledShifts.length != mySolutionShift.length) {
                        myCachedScaledShifts = new double[mySolutionShift.length];
                    }
                    double[] primalScale = equilibrator.primal.values;
                    int nbModelVars = primalScale.length;
                    int limModel = Math.min(myCachedScaledShifts.length, nbModelVars);
                    for (int j = 0; j < limModel; j++) {
                        myCachedScaledShifts[j] = mySolutionShift[j] * primalScale[j];
                    }
                    if (limModel < myCachedScaledShifts.length) {
                        System.arraycopy(mySolutionShift, limModel, myCachedScaledShifts, limModel, myCachedScaledShifts.length - limModel);
                    }
                    myCachedScaledShiftsValid = true;
                }
                shifts = myCachedScaledShifts;
            }
            TableauCutGenerator.applyShiftBackConversion(eq, excluded, lowers, uppers, shifts, atUpper, structure.countModelVariables());
        }

        return eq;
    }

    /**
     * Simplified version of {@link SimplexStore#generateCutCandidates(boolean[], NumberContext, double)} for
     * specific use with {@link SimplexTableauSolver}. {@link SimplexSolver} and {@link SimplexTableauSolver}
     * can both use {@link SimplexTableau}, but they use them differently.
     * <p>
     * A model variable x = x+ - x-, split in a positive and a negative part with both parts non-basic (x =
     * 0), that has a non-zero coefficient in the cut gives no cut. The cut term c+ x+ + c- x- is c+ max(x, 0)
     * + c- max(-x, 0) in x, which is not linear.
     */
    final Collection<Equation> generateSimpleCutCandidates(final boolean[] integer, final NumberContext accuracy, final double fractionality,
            final boolean relaxation) {

        if (this.countRemainingArtificials() > 0) {
            return Collections.emptyList();
        }

        int nbVars = integer.length;

        if (nbVars != structure.countVariables()) {
            BasicLogger.debug("generateCutCandidates: integer.length != structure.countVariables()");
        }

        int[] splitParts = this.getNonBasicSplitParts();

        List<Equation> retVal = new ArrayList<>();

        for (int i = 0; i < m; i++) {
            int j = included[i];

            double rhs = this.getCurrentRHS(i);

            if (j >= 0 && j < nbVars && integer[j] && !accuracy.isInteger(rhs)) {

                Equation maybe = TableauCutGenerator.doGomoryMixedInteger(this.sliceBodyRow(i), j, rhs, fractionality, excluded, integer, relaxation);

                if (maybe != null && SimplexTableau.isZero(maybe, splitParts)) {
                    retVal.add(maybe);
                }
            }
        }

        return retVal;
    }

    @Override
    final double getCost(final int j) {
        // return myTableau[m][j];
        return this.objective().doubleValue(j);
    }

    @Override
    final double getCurrentElement(final ExitInfo exit, final int je) {
        // return myTableau[exit.index][excluded[je]];
        return this.constraintsBody().doubleValue(exit.index, excluded[je]);
    }

    @Override
    final double getCurrentElement(final int i, final EnterInfo enter) {
        // return myTableau[i][enter.column()];
        return this.constraintsBody().doubleValue(i, enter.column());
    }

    @Override
    final double getCurrentRHS(final int i) {
        // return myTableau[i][n];
        return this.constraintsRHS().doubleValue(i);
    }

    /**
     * @return The phase 1 objective function value
     */
    abstract double getInfeasibility();

    @Override
    final double getInfeasibility(final int i) {

        int j = included[i];

        double xi = this.getCurrentRHS(i);
        double lb = this.getLowerBound(j);
        double ub = this.getUpperBound(j);

        // BasicLogger.debug(1, "{}({}): {} < {} < {}", ii, i, lb, xi, ub);

        if (xi < lb) {
            return xi - lb; // Negative, lower bound infeasibility
        } else if (xi > ub) {
            return xi - ub; // Positive, upper bound infeasibility
        } else {
            return ZERO; // No infeasibility
        }
    }

    @Override
    double getOriginalLowerBound(final int index) {
        return this.getLowerBound(index) + mySolutionShift[index];
    }

    @Override
    double getOriginalRHS(final int i) {
        return myOriginalRHS[i];
    }

    @Override
    double getOriginalUpperBound(final int index) {
        return this.getUpperBound(index) + mySolutionShift[index];
    }

    /**
     * @return The (phase 2) objective function value
     */
    abstract double getValue();

    /**
     * The cumulative objective value adjustment due to shifting.
     */
    final double getValueShift() {
        return myValueShift;
    }

    abstract Primitive2D newConstraintsBody();

    abstract Primitive1D newConstraintsRHS();

    abstract Primitive1D newObjective();

    final SimplexTableauSolver newSimplexTableauSolver(final Optimisation.Options optimisationOptions) {
        return new SimplexTableauSolver(this, optimisationOptions);
    }

    /**
     * The area of the tableau corresponding to the objective function.
     *
     * @see org.ojalgo.optimisation.linear.SimplexStore#objective()
     */
    @Override
    final Primitive1D objective() {
        if (myObjective == null) {
            myObjective = this.newObjective();
        }
        return myObjective;
    }

    @Override
    final void prepareToIterate(final boolean cold) {
        // no-op: the tableau is always up to date (kept in-place on every pivot), so neither the cold
        // nor the warm prepare needs to do anything here.
    }

    /**
     * The RHS is B<sup>-1</sup>(b - sum(a<sub>j</sub> s<sub>j</sub>)), where b is the original RHS and
     * s<sub>j</sub> the shifts of the columns. The pivots and shifts maintain it incrementally, and so it
     * accumulates the rounding errors of all of them – large when large shifts came and went. Here it is
     * recomputed from b, the columns of the initial identity basis (now B<sup>-1</sup>) and the tableau
     * columns of the shifted non-basic variables. The shifts of the basic variables are removed first, so
     * that their values are the RHS. The objective's RHS and the value shift are reset to match, -yb and
     * sum(d<sub>j</sub> s<sub>j</sub>), where y is the dual solution (the negated reduced costs of the
     * identity columns) and d<sub>j</sub> the reduced costs. Not during phase 1, which has its own objective
     * (also when that is a perturbed copy of the original).
     */
    @Override
    final void recomputeBasicSolution() {

        if (myOriginalRHS == null || this.isPhase1()) {
            return;
        }

        for (int i = 0; i < m; i++) {
            int j = included[i];
            double shift = mySolutionShift[j];
            if (shift != ZERO) {
                this.shiftBounds(j, -shift);
                mySolutionShift[j] = ZERO;
            }
        }

        double[] weights = new double[n];
        double valueShift = ZERO;

        for (int je = 0; je < excluded.length; je++) {
            int j = excluded[je];
            double shift = mySolutionShift[j];
            if (shift != ZERO) {
                weights[j] = -shift;
                valueShift += this.getCost(j) * shift;
            }
        }

        int base = n - m;
        double objective = ZERO;
        for (int i = 0; i < m; i++) {
            double rhs = myOriginalRHS[i];
            weights[base + i] += rhs;
            objective += this.getCost(base + i) * rhs;
        }

        this.resetRHS(weights, objective);

        myValueShift = valueShift;
        this.invalidateCachedScaledShifts();
    }

    /**
     * Unused, and unsound: re-pivots the rows in the order of the given basis, which fails when a wanted
     * column is basic in another row, and loses the upper-bound shifts.
     */
    @Override
    final void resetBasis(final int[] newBasis) {

        super.resetBasis(newBasis);

        for (int i = 0; i < newBasis.length; i++) {
            this.doPivot(i, newBasis[i]);
        }
    }

    /**
     * The column's shift is removed first. It is the sum of all the shifts the column has had, and if some
     * were large – a provisional bound, see {@link SimplexSolver#placeAtProvisionalBound(int, double)} – it
     * has lost the low order digits of the bound the variable is at. Then the bounds are set without a shift,
     * and the variable is shifted to its (new) bound exactly.
     */
    @Override
    final void resetBounds(final int col, final double lower, final double upper) {

        double shift = mySolutionShift[col];
        if (shift != ZERO) {
            this.shiftColumn(col, -shift);
        }

        super.resetBounds(col, lower, upper);
    }

    /**
     * Sets the RHS of each constraint row to the dot product of that row with the weights, and the RHS of the
     * (phase 2) objective row to the given value.
     */
    abstract void resetRHS(double[] weights, double objective);

    @Override
    void setToLower(final int col) {
        this.lower(col);
        double lb = this.getLowerBound(col);
        if (lb != ZERO) {
            this.shiftColumn(col, lb);
        }
    }

    @Override
    void setToUpper(final int col) {
        this.upper(col);
        double ub = this.getUpperBound(col);
        if (ub != ZERO) {
            this.shiftColumn(col, ub);
        }
    }

    @Override
    final void setupClassicPhase1Objective() {
        // Happens while the tableau is initially built
    }

    final Primitive1D sliceBodyColumn(final int col) {

        Primitive2D body = this.constraintsBody();

        return new Primitive1D() {

            @Override
            public double doubleValue(final int index) {
                return body.doubleValue(index, col);
            }

            @Override
            public void set(final int index, final double value) {
                body.set(index, col, value);
            }

            @Override
            public int size() {
                return m;
            }

        };
    }

    @Override
    final Primitive1D sliceBodyRow(final int row) {

        Primitive2D body = this.constraintsBody();

        return new Primitive1D() {

            @Override
            public double doubleValue(final int index) {
                return body.doubleValue(row, index);
            }

            @Override
            public void set(final int index, final double value) {
                body.set(row, index, value);
            }

            @Override
            public int size() {
                return n;
            }

        };
    }

    final Primitive1D sliceConstraintsRHS() {
        return this.constraintsRHS();
    }

    /**
     * @return An array of the dual variable values (of the original problem, never phase 1).
     */
    @Override
    final Primitive1D sliceDualValues() {

        Primitive1D slice = this.objective();
        int base = n - m;

        return new Primitive1D() {

            @Override
            public double doubleValue(final int index) {
                return slice.doubleValue(base + index);
            }

            @Override
            public void set(final int index, final double value) {
                slice.set(base + index, value);
            }

            @Override
            public int size() {
                return m;
            }

        };
    }

    /**
     * The initial basis (the last {@link #m} columns) is the identity matrix, so its columns in the current
     * tableau are the basis inverse.
     */
    @Override
    final Primitive1D sliceInverseRow(final int row) {

        Primitive2D body = this.constraintsBody();
        int base = n - m;

        return new Primitive1D() {

            @Override
            public double doubleValue(final int index) {
                return body.doubleValue(row, base + index);
            }

            @Override
            public void set(final int index, final double value) {
                body.set(row, base + index, value);
            }

            @Override
            public int size() {
                return m;
            }

        };
    }

    final Primitive1D sliceTableauColumn(final int col) {

        return new Primitive1D() {

            @Override
            public double doubleValue(final int index) {
                return SimplexTableau.this.doubleValue(index, col);
            }

            @Override
            public void set(final int index, final double value) {
                SimplexTableau.this.set(index, col, value);
            }

            @Override
            public int size() {
                return SimplexTableau.this.getRowDim();
            }

        };
    }

    final Primitive1D sliceTableauRow(final int row) {

        return new Primitive1D() {

            @Override
            public double doubleValue(final int index) {
                return SimplexTableau.this.doubleValue(row, index);
            }

            @Override
            public void set(final int index, final double value) {
                SimplexTableau.this.set(row, index, value);
            }

            @Override
            public int size() {
                return SimplexTableau.this.getColDim();
            }

        };
    }

    @Override
    void updateDualEdgeWeights(final IterDescr iteration) {

        int p = iteration.exit.index;
        int j = iteration.enter.column();

        double pivotElement = this.doubleValue(p, j);

        if (!DEVEX_PIVOT.isZero(pivotElement)) {

            double w_p = edgeWeights[p];
            double largest = ONE;

            for (int i = 0; i < included.length; i++) {

                if (i != p) {
                    double ratio = this.doubleValue(i, j) / pivotElement;
                    double candidate = ratio * ratio * w_p;
                    if (candidate > edgeWeights[i]) {
                        edgeWeights[i] = candidate;
                    }
                    if (edgeWeights[i] > largest) {
                        largest = edgeWeights[i];
                    }
                }
            }

            edgeWeights[p] = Math.max(w_p / (pivotElement * pivotElement), ONE);
            if (edgeWeights[p] > largest) {
                largest = edgeWeights[p];
            }
            this.resetEdgeWeightsIfDegraded(largest);
        }
    }

    @Override
    void updatePrimalEdgeWeights(final IterDescr iteration) {

        int i = iteration.exit.index;
        int p = iteration.enter.index;

        double pivotElement = this.doubleValue(i, excluded[p]);

        if (!DEVEX_PIVOT.isZero(pivotElement)) {

            double w_p = edgeWeights[p];
            double largest = ONE;

            for (int je = 0; je < excluded.length; je++) {

                if (je != p) {
                    double ratio = this.doubleValue(i, excluded[je]) / pivotElement;
                    double candidate = ratio * ratio * w_p;
                    if (candidate > edgeWeights[je]) {
                        edgeWeights[je] = candidate;
                    }
                    if (edgeWeights[je] > largest) {
                        largest = edgeWeights[je];
                    }
                }
            }

            edgeWeights[p] = Math.max(w_p / (pivotElement * pivotElement), ONE);
            if (edgeWeights[p] > largest) {
                largest = edgeWeights[p];
            }
            this.resetEdgeWeightsIfDegraded(largest);
        }
    }

    @Override
    boolean updateRange(final int index, final double lower, final double upper) {
        double scale = ONE;
        if (equilibrator != null && index < structure.countModelVariables()) {
            scale = equilibrator.primal.inverse[index];
        }
        double shift = mySolutionShift[index];
        this.setBounds(index, lower * scale - shift, upper * scale - shift);
        return true;
    }

    /**
     * The current, phase 1 or 2, objective function value
     */
    final double value(final boolean phase1) {
        if (phase1) {
            return this.getInfeasibility();
        } else {
            return this.getValue();
        }
    }

}
