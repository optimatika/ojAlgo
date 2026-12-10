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

import static org.ojalgo.function.constant.PrimitiveMath.ONE;
import static org.ojalgo.function.constant.PrimitiveMath.ZERO;

import java.util.Arrays;

import org.ojalgo.array.DensityTrackingArray;
import org.ojalgo.array.operation.AXPY;
import org.ojalgo.array.operation.INV;
import org.ojalgo.array.operation.SQRT;
import org.ojalgo.matrix.store.R064CSC;
import org.ojalgo.matrix.store.R064CSR;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.matrix.store.RowsSupplier;
import org.ojalgo.optimisation.Equilibrator;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.linear.SimplexSolver.EnterInfo;
import org.ojalgo.optimisation.linear.SimplexSolver.ExitInfo;
import org.ojalgo.optimisation.linear.SimplexSolver.IterDescr;
import org.ojalgo.structure.Mutate1D;
import org.ojalgo.structure.Mutate2D;
import org.ojalgo.structure.Primitive1D;
import org.ojalgo.type.context.NumberContext;

/**
 * Revised simplex data structure. Instead of materialising the full tableau, this class stores the original
 * constraint matrix and maintains the basis inverse in factored form through a {@link BasisRepresentation}.
 * Tableau elements (pivot rows/columns, reduced costs, dual variables) are computed on demand by multiplying
 * through the factored inverse.
 * <p>
 * This approach is more memory-efficient and often faster for larger or sparser problems than
 * {@link DenseTableau}. It is the backing data structure for the {@link SimplexSolver} family
 * ({@link PhasedSimplexSolver}, {@link DualSimplexSolver}, {@link PrimalSimplexSolver}).
 */
final class RevisedStore extends SimplexStore {

    /**
     * Ruiz-style diagonal equilibration for an LP held in a {@link RevisedStore}. Mirrors
     * {@link DenseTableau.Scaling}: each iteration computes per-row and per-model-column infinity norms (over
     * the model-variable region of A only), clamps and inverse-square-roots them into row/column scaling
     * factors, and applies them in place to the constraint body, RHS, and objective. The unit columns of the
     * logical variables are implicit, and not scaled.
     * <p>
     * Operates on {@link #myConstraintsCSR} (the model-variable region of A), in place. Must run before
     * {@link #myConstraintsCSC} is made from it in {@link #doneBuilding(Optimisation.Options)}.
     */
    static final class Scaling extends Equilibrator<RevisedStore> {

        Scaling(final int nbIterations, final int nbModelVars, final int nbConstraints) {
            super(nbIterations, nbModelVars, nbConstraints);
        }

        @Override
        protected void doAfterUpdate(final RevisedStore store) {
            store.scaleBounds(this);
        }

        @Override
        protected void doUpdateIteration(final RevisedStore store, final double[] wPrimal, final double[] wDual) {

            int nbVars = wPrimal.length;
            int m = store.m;

            if (nbVars == 0 || m == 0) {
                return;
            }

            R064CSR body = store.myConstraintsCSR;
            int[] pointers = body.pointers;
            int[] indices = body.indices;
            double[] values = body.values;

            // Single sweep: per-row max (for wDual[i]) and per-column max (for wPrimal[j]).
            Arrays.fill(wPrimal, ZERO);
            for (int i = 0; i < m; i++) {
                double rowNorm = ZERO;
                for (int k = pointers[i], limit = pointers[i + 1]; k < limit; k++) {
                    int j = indices[k];
                    double abs = Math.abs(values[k]);
                    if (abs > rowNorm) {
                        rowNorm = abs;
                    }
                    if (abs > wPrimal[j]) {
                        wPrimal[j] = abs;
                    }
                }
                wDual[i] = rowNorm;
            }

            Equilibrator.clamp(wPrimal);
            Equilibrator.clamp(wDual);
            SQRT.invoke(wPrimal);
            SQRT.invoke(wDual);
            INV.invoke(wPrimal, wPrimal);
            INV.invoke(wDual, wDual);

            // Scale A, (a * column factor) * row factor: the same order as the two sweeps of
            // DenseTableau.Scaling (multiplying by 1 is exact), so the scaled values are bit-identical between
            // backends.
            for (int i = 0; i < m; i++) {
                double d = wDual[i];
                for (int k = pointers[i], limit = pointers[i + 1]; k < limit; k++) {
                    values[k] = values[k] * wPrimal[indices[k]] * d;
                }
            }

            // Scale the model-variable region of the objective row by column factors.
            for (int j = 0; j < nbVars; j++) {
                double p = wPrimal[j];
                if (p != ONE) {
                    store.myObjective.set(j, 0, store.myObjective.doubleValue(j, 0) * p);
                }
            }

            // Scale RHS by row factors.
            for (int i = 0; i < m; i++) {
                double d = wDual[i];
                if (d != ONE) {
                    store.myConstraintsRHS.set(i, 0, store.myConstraintsRHS.doubleValue(i, 0) * d);
                }
            }

            // Accumulate cumulative column and row scales.
            for (int j = 0; j < nbVars; j++) {
                primal.values[j] *= wPrimal[j];
            }
            for (int i = 0; i < m; i++) {
                dual.values[i] *= wDual[i];
            }
        }

    }

    /**
     * The pivot element is computed twice each iteration: from the pivot row (BTRAN + PRICE) and from the
     * entering column (FTRAN). A relative difference larger than this indicates that the updated basis
     * representation has lost accuracy, see {@link #isPivotAccurate(IterDescr)}.
     */
    private static final NumberContext BASIS_REPRESENTATION_ACCURACY = NumberContext.ofPrecision(8);
    /**
     * The most rounds of exchanges, and refactorisations, a repair of a singular basis may take, see
     * {@link #repairBasis()}.
     */
    private static final int REPAIR_ROUNDS = 3;
    /**
     * The largest residual of a row, |b - A x|, that the recomputed basic solution may have, relative to
     * max(1, |b| + sum |a x|) of that row: 400 times the spacing of doubles at 1, see
     * {@link #isResidualSmall()}.
     */
    private static final double RESIDUAL_LIMIT = 400.0 * Math.ulp(ONE);

    private static R064Store newColumn(final int nbRows) {
        return R064Store.FACTORY.make(nbRows, 1);
    }

    private static RowsSupplier<Double> newMatrix(final int nbRows, final int nbCols) {
        RowsSupplier<Double> retVal = R064Store.FACTORY.makeRowsSupplier(nbCols);
        retVal.addRows(nbRows);
        return retVal;
    }

    private static R064Store newRow(final int nbCols) {
        return R064Store.FACTORY.make(1, nbCols);
    }

    /**
     * A copy of the first nbRows rows, without explicit zeros.
     */
    private static R064CSR withoutZeros(final R064CSR rows, final int nbRows, final int nbColumns) {

        int nbNonzeros = 0;
        for (int k = rows.pointers[0]; k < rows.pointers[nbRows]; k++) {
            if (rows.values[k] != ZERO) {
                nbNonzeros++;
            }
        }

        int[] pointers = new int[nbRows + 1];
        int[] indices = new int[nbNonzeros];
        double[] values = new double[nbNonzeros];

        int pos = 0;
        for (int i = 0; i < nbRows; i++) {
            pointers[i] = pos;
            for (int k = rows.pointers[i]; k < rows.pointers[i + 1]; k++) {
                if (rows.values[k] != ZERO) {
                    indices[pos] = rows.indices[k];
                    values[pos] = rows.values[k];
                    pos++;
                }
            }
        }
        pointers[nbRows] = pos;

        return new R064CSR(nbRows, nbColumns, values, indices, pointers);
    }

    /**
     * Reduced costs for non-basic variables. Shows objective change per unit increase in a non-basic
     * variable. Updated incrementally with each iteration and pivot.
     */
    private final double[] d;

    /**
     * Dual variables (Lagrange multipliers) for constraints. Computed as π = B^(-T) * c_B. Updated as needed
     * for reporting or solution extraction.
     */
    private double[] l;

    /**
     * Set after the basic solution has been fully computed (via {@link #refreshBasicSolution()}), cleared by
     * {@link #resetBasis}. Only while it is set do {@link #setToLower}, {@link #setToUpper} and bound changes
     * update the basic solution incrementally.
     */
    private boolean myBasicSolutionReady = false;

    /**
     * Direction vector for the entering variable in primal simplex: the FTRAN of the entering column (by
     * basis position), with the index list of its nonzeros. Shows how the basic variables change when the
     * entering variable increases.
     */
    private DensityTrackingArray myColumnDirection;

    /**
     * The constraint matrix, all columns, when built through {@link #constraintsBody()}. Allocated when first
     * asked for; its structural part is frozen to {@link #myConstraintsCSR}, and it is released, in
     * {@link #doneBuilding(Optimisation.Options)}. Never allocated when the body is loaded with
     * {@link #loadBody(LinearData)}.
     */
    private RowsSupplier<Double> myConstraintsBody;

    /**
     * Frozen compressed-sparse-column form of the structural part of the constraint matrix (see
     * {@link #myFirstLogical}). Created from {@link #myConstraintsCSR} in
     * {@link #doneBuilding(Optimisation.Options)}, and used for all column-access operations during the solve
     * loop.
     */
    private R064CSC myConstraintsCSC;

    /**
     * Row-wise form of the structural part of the constraint matrix (see {@link #myFirstLogical}), for the
     * row-wise PRICE and the equilibration. Created by {@link #loadBody(LinearData)}, or from
     * {@link #myConstraintsBody} in {@link #doneBuilding(Optimisation.Options)}. Once it exists the body can
     * no longer be changed through {@link #constraintsBody()}.
     */
    private R064CSR myConstraintsCSR;

    /**
     * The column of the logical variable of row 0, the number of structural columns. The logical variable of
     * row i is the unit column {@code myFirstLogical + i}. It is not stored: {@link #myConstraintsCSR} and
     * {@link #myConstraintsCSC} hold the structural columns only, and the basis representation implies the
     * unit columns (see {@link BasisRepresentation}).
     */
    private final int myFirstLogical;

    /**
     * Right-hand side vector b of Ax = b. Not changed after building (bounds are not shifted). Used to
     * compute the current basic solution.
     */
    private R064Store myConstraintsRHS;

    /**
     * Inverse of the current basis matrix B^(-1). Maintained and updated using factorization techniques.
     * Updated when the basis changes or is reset. Created in {@link #doneBuilding(Optimisation.Options)}.
     */
    private BasisRepresentation myInvBasis;

    /**
     * True until {@link #myInvBasis} has been factorised the first time, by
     * {@link #prepareToIterate(boolean)} or {@link #resetBasis(int[])}. After that pivots keep it in sync via
     * {@link BasisRepresentation#update}.
     */
    private boolean myInvBasisStale = true;

    /**
     * The BTRAN of the unit vector for the leaving basis position (by row), with the index list of its
     * nonzeros.
     */
    private DensityTrackingArray myInverseRow;

    /**
     * Objective function coefficients c for all variables. Static during solve. Used to compute duals and
     * objective value.
     */
    private R064Store myObjective;

    /**
     * Phase-1 objective function (sum of artificial variables). Used only during phase-1. Created and set up
     * at the start of phase-1, and set to null after phase-1.
     */
    private R064Store myPhase1Objective = null;

    /**
     * The row-wise PRICE (by column, length {@code n}), with the index list of the columns touched.
     */
    private DensityTrackingArray myPriceAccumulator;

    /**
     * Set when the basis representation was fully refactored (rather than incrementally updated). Both the
     * basic solution x and reduced costs d are recomputed from scratch after refactorisation, since the fresh
     * factors make the recompute accurate. Between refactorisations, x and d are maintained incrementally.
     */
    private boolean myRefactored = false;

    /**
     * Pivot row for dual simplex: the coefficients of the non-basic variables in the tableau row of the
     * exiting basic variable (by non-basic position), with the index list of its nonzeros.
     */
    private final DensityTrackingArray myRowDirection;

    /**
     * Scratch for FTRAN of columns that do not enter the basis (bound flips and bound changes), and for the
     * residual of the recomputed basic solution, see {@link #isResidualSmall()}.
     */
    private double[] myScratchColumn;

    /**
     * Current basic solution x_B. Values of basic variables in the current iteration. Updated incrementally
     * with each iteration and pivot.
     */
    private double[] x;

    RevisedStore(final int mm, final int nn) {
        this(new LinearStructure(mm, nn));
    }

    RevisedStore(final LinearStructure linearStructure) {

        super(linearStructure);

        if (linearStructure.nbSlck != 0) {
            throw new IllegalArgumentException("The logical variable of row i must be column countModelVariables() + i!");
        }
        myFirstLogical = linearStructure.countModelVariables();

        myObjective = RevisedStore.newColumn(n);
        myConstraintsRHS = RevisedStore.newColumn(m);

        myColumnDirection = new DensityTrackingArray(m);
        myInverseRow = new DensityTrackingArray(m);
        myPriceAccumulator = new DensityTrackingArray(n);
        myRowDirection = new DensityTrackingArray(n - m);
        myScratchColumn = new double[m];

        x = new double[m];
        l = new double[m];

        d = new double[n - m];
    }

    /**
     * The residual r = b - A x of the current solution, basic and non-basic variables, into
     * {@link #myScratchColumn}. Is |r| of every row at most {@link #RESIDUAL_LIMIT} times max(1, |b| + sum |a
     * x|) of that row?
     */
    private boolean isResidualSmall() {

        System.arraycopy(myConstraintsRHS.data, 0, myScratchColumn, 0, m);

        double[] magnitude = new double[m];
        for (int i = 0; i < m; i++) {
            magnitude[i] = Math.abs(myConstraintsRHS.data[i]);
        }

        for (int je = 0; je < excluded.length; je++) {
            int j = excluded[je];
            this.subtractFromResidual(j, this.nonBasicValue(j, this.getColumnState(j)), magnitude);
        }

        for (int ji = 0; ji < included.length; ji++) {
            this.subtractFromResidual(included[ji], x[ji], magnitude);
        }

        for (int i = 0; i < m; i++) {
            if (Math.abs(myScratchColumn[i]) > RESIDUAL_LIMIT * Math.max(ONE, magnitude[i])) {
                return false;
            }
        }

        return true;
    }

    private double nonBasicValue(final int col, final ColumnState state) {
        if (state == ColumnState.LOWER) {
            return this.getLowerBound(col);
        } else if (state == ColumnState.UPPER) {
            return this.getUpperBound(col);
        } else {
            return ZERO;
        }
    }

    /**
     * The row-wise PRICE, the target (reset first) = left [A | I]: only the rows where left is nonzero are
     * visited. The logical variable of a row comes after its structural entries.
     */
    private void price(final DensityTrackingArray left, final DensityTrackingArray target) {

        target.reset();

        int[] rows = left.indices();
        int nbRows = left.countNonzeros();

        if (left.isSparse()) {

            int[] pointers = myConstraintsCSR.pointers;
            int[] indices = myConstraintsCSR.indices;
            double[] values = myConstraintsCSR.values;

            for (int k = 0; k < nbRows; k++) {
                int i = rows[k];
                double factor = left.values[i];
                if (factor != ZERO) {
                    for (int p = pointers[i], limit = pointers[i + 1]; p < limit; p++) {
                        target.add(indices[p], factor * values[p]);
                    }
                    target.add(myFirstLogical + i, factor);
                }
            }

        } else {

            for (int k = 0; k < nbRows; k++) {
                int i = rows[k];
                double factor = left.values[i];
                if (factor != ZERO) {
                    myConstraintsCSR.axpy(i, factor, target.values);
                    target.values[myFirstLogical + i] += factor;
                }
            }

            target.invalidateIndex();
        }
    }

    /**
     * The pivot row (tableau row) for a basis position, into {@link #myRowDirection}: BTRAN of the unit
     * vector, a row-wise PRICE that only visits the rows of the constraint matrix where that BTRAN result is
     * nonzero, and then a gather of the non-basic (non-artificial) columns. When the BTRAN result is sparse
     * the gather only visits the columns the PRICE touched, otherwise all non-basic columns (in order).
     */
    private void priceRow(final int row) {

        myInvBasis.btranUnit(row, myInverseRow);

        this.price(myInverseRow, myPriceAccumulator);

        myRowDirection.reset();
        int[] packed = myRowDirection.indices();
        int nbPacked = 0;

        if (myInverseRow.isSparse()) {

            int[] reverse = this.getExcludedReverseMap();
            int[] touched = myPriceAccumulator.indices();

            for (int k = 0, limit = myPriceAccumulator.countNonzeros(); k < limit; k++) {
                int col = touched[k];
                double value = myPriceAccumulator.values[col];
                int je = reverse[col];
                if (je >= 0 && value != ZERO && !this.isArtificial(col)) {
                    myRowDirection.values[je] = value;
                    packed[nbPacked++] = je;
                }
            }

        } else {

            for (int je = 0, limit = excluded.length; je < limit; je++) {
                int col = excluded[je];
                double value = myPriceAccumulator.values[col];
                if (value != ZERO && !this.isArtificial(col)) {
                    myRowDirection.values[je] = value;
                    packed[nbPacked++] = je;
                }
            }
        }

        myRowDirection.setNonzeroCount(nbPacked);
    }

    /**
     * One step of iterative refinement: x = x + B<sup>-1</sup>r, with the residual r in
     * {@link #myScratchColumn}, see {@link #isResidualSmall()}.
     */
    private void refineBasicSolution() {
        myInvBasis.ftran(myScratchColumn);
        AXPY.invoke(x, ONE, myScratchColumn);
    }

    /**
     * Recompute x = B^{-1}(b - N*x_N) from scratch, eliminating accumulated rounding errors.
     */
    private void refreshBasicSolution() {

        System.arraycopy(myConstraintsRHS.data, 0, x, 0, m);

        for (int je = 0; je < excluded.length; je++) {
            int j = excluded[je];
            double v = this.nonBasicValue(j, this.getColumnState(j));
            if (v == ZERO) {
                continue;
            }
            if (j < myFirstLogical) {
                myConstraintsCSC.axpy(j, -v, x);
            } else {
                x[j - myFirstLogical] -= v;
            }
        }

        myInvBasis.ftran(x);
        myBasicSolutionReady = true;
    }

    /**
     * {@link #myScratchColumn} minus value times column col of A, and |value| times |a| added to magnitude.
     */
    private void subtractFromResidual(final int col, final double value, final double[] magnitude) {

        if (value == ZERO) {
            return;
        }

        if (col >= myFirstLogical) {
            int i = col - myFirstLogical;
            myScratchColumn[i] -= value;
            magnitude[i] += Math.abs(value);
            return;
        }

        for (int k = myConstraintsCSC.pointers[col], limit = myConstraintsCSC.pointers[col + 1]; k < limit; k++) {
            int i = myConstraintsCSC.indices[k];
            double term = myConstraintsCSC.values[k] * value;
            myScratchColumn[i] -= term;
            magnitude[i] += Math.abs(term);
        }
    }

    /**
     * The basic solution after a non-basic variable moves by delta: x = x - delta
     * B<sup>-1</sup>A<sub>col</sub>.
     */
    private void updateBasicSolution(final int col, final double delta) {
        BasisRepresentation.supplyColumn(myConstraintsCSC, col, myScratchColumn);
        myInvBasis.ftran(myScratchColumn);
        AXPY.invoke(x, -delta, myScratchColumn);
    }

    private void updateDualsAndReducedCosts() {

        R064Store objective = myPhase1Objective != null ? myPhase1Objective : myObjective;
        double[] objData = objective.data;

        for (int ji = 0, lim = included.length; ji < lim; ji++) {
            l[ji] = objData[included[ji]];
        }
        myInvBasis.btran(l);

        for (int je = 0, lim = excluded.length; je < lim; je++) {
            int col = excluded[je];
            if (this.isArtificial(col)) {
                d[je] = objData[col];
            } else if (col >= myFirstLogical) {
                d[je] = objData[col] - l[col - myFirstLogical];
            } else {
                d[je] = objData[col] - myConstraintsCSC.dot(col, l);
            }
        }
    }

    /**
     * Update the basis representation. The representation refactorises by itself when its own limits are
     * reached (see {@link BasisRepresentation#update(R064CSC, int[], int, int)}).
     */
    @Override
    protected void pivot(final IterDescr iteration) {

        int iterExitInd = iteration.exit.index;
        int iterEnterCol = iteration.enter.column();

        super.pivot(iteration);

        if (myInvBasis.update(myConstraintsCSC, included, iterExitInd, iterEnterCol)) {
            myRefactored = true;
        }
    }

    /**
     * The rows are stacked below the others, into new {@link #myConstraintsCSR} and {@link #myConstraintsCSC}
     * (explicit zeros dropped, as {@link #loadBody(LinearData)} does). The basis representation is
     * refactorised, and the basic solution, the duals and the reduced costs are recomputed. Nothing is done
     * if the problem is equilibrated: the rows would have to be scaled as well.
     */
    @Override
    boolean addRows(final LinearStructure extended, final R064CSR rows, final double[] lower, final double[] upper) {

        if (equilibrator != null || myConstraintsCSR == null) {
            return false;
        }

        int oldM = m;
        int oldN = n;

        double[] rhs = this.extendRows(extended, lower, upper);

        int nbRows = m - oldM;
        R064CSR added = RevisedStore.withoutZeros(rows, nbRows, myFirstLogical);

        int oldNonzeros = myConstraintsCSR.pointers[oldM];
        int addedNonzeros = added.pointers[nbRows];

        int[] rowPointers = Arrays.copyOf(myConstraintsCSR.pointers, m + 1);
        for (int r = 1; r <= nbRows; r++) {
            rowPointers[oldM + r] = oldNonzeros + added.pointers[r];
        }

        int[] columnIndices = Arrays.copyOf(myConstraintsCSR.indices, oldNonzeros + addedNonzeros);
        System.arraycopy(added.indices, 0, columnIndices, oldNonzeros, addedNonzeros);

        double[] elementValues = Arrays.copyOf(myConstraintsCSR.values, oldNonzeros + addedNonzeros);
        System.arraycopy(added.values, 0, elementValues, oldNonzeros, addedNonzeros);

        myConstraintsCSR = new R064CSR(m, myFirstLogical, elementValues, columnIndices, rowPointers);
        myConstraintsCSC = myConstraintsCSR.toCSC();

        R064Store constraintsRHS = RevisedStore.newColumn(m);
        System.arraycopy(myConstraintsRHS.data, 0, constraintsRHS.data, 0, oldM);
        System.arraycopy(rhs, 0, constraintsRHS.data, oldM, rhs.length);
        myConstraintsRHS = constraintsRHS;

        R064Store objective = RevisedStore.newColumn(n);
        System.arraycopy(myObjective.data, 0, objective.data, 0, oldN);
        myObjective = objective;

        if (myPhase1Objective != null) {
            R064Store phase1 = RevisedStore.newColumn(n);
            System.arraycopy(myPhase1Objective.data, 0, phase1.data, 0, oldN);
            myPhase1Objective = phase1;
        }

        myColumnDirection = new DensityTrackingArray(m);
        myInverseRow = new DensityTrackingArray(m);
        myPriceAccumulator = new DensityTrackingArray(n);
        myScratchColumn = new double[m];

        x = new double[m];
        l = new double[m];

        myInvBasis = BasisRepresentation.newInstance(m);
        myInvBasis.reset(myConstraintsCSC, included);
        myInvBasisStale = false;
        myRefactored = false;

        this.updateDualsAndReducedCosts();
        this.refreshBasicSolution();

        return true;
    }

    @Override
    void calculateDualDirection(final ExitInfo exit) {
        this.priceRow(exit.index);
    }

    @Override
    void calculateIteration(final SimplexSolver.IterDescr iteration) {

        int exit = iteration.exit.index;
        int enter = iteration.enter.index;

        if (iteration.isBasisUpdate()) {

            if (myRefactored) {
                this.updateDualsAndReducedCosts();
            } else {
                double stepD = d[enter] / myRowDirection.values[enter];
                myRowDirection.axpy(-stepD, d);
                d[enter] = -stepD;
            }
        }

        if (myRefactored) {
            this.refreshBasicSolution();
            myRefactored = false;
        } else {
            // Post-pivot: exit.column() = old entering column, enter.column() = old exiting column
            int enterCol = iteration.exit.column();
            int exitCol = iteration.enter.column();

            double enterValue = this.nonBasicValue(enterCol, iteration.enter.from);
            double exitBound = this.nonBasicValue(exitCol, iteration.exit.to);

            double theta = (x[exit] - exitBound) / myColumnDirection.values[exit];
            myColumnDirection.axpy(-theta, x);
            x[exit] = enterValue + theta;
        }
    }

    @Override
    void calculatePrimalDirection(final EnterInfo enter) {
        myInvBasis.ftranColumn(myConstraintsCSC, enter.column(), myColumnDirection);
    }

    /**
     * @throws IllegalStateException When the body has been loaded with {@link #loadBody(LinearData)}, or
     *                               building is done
     */
    @Override
    Mutate2D constraintsBody() {
        if (myConstraintsCSR != null) {
            throw new IllegalStateException("The constraints body is frozen when loaded or when building is done!");
        }
        if (myConstraintsBody == null) {
            myConstraintsBody = RevisedStore.newMatrix(m, n);
        }
        return myConstraintsBody;
    }

    @Override
    Mutate1D constraintsRHS() {
        return myConstraintsRHS;
    }

    @Override
    void copyBasicSolution(final double[] solution) {
        for (int ji = 0; ji < included.length; ji++) {
            int j = included[ji];
            solution[j] = x[ji];
        }
    }

    @Override
    int countDualDirection() {
        return myRowDirection.countNonzeros();
    }

    @Override
    int countPrimalDirection() {
        return myColumnDirection.countNonzeros();
    }

    @Override
    void doneBuilding(final Optimisation.Options options) {

        if (myConstraintsCSR == null) {
            myConstraintsCSR = myConstraintsBody != null ? this.toStructural(myConstraintsBody.toCSR()) : new R064CSR(m, myFirstLogical, 0);
            myConstraintsBody = null;
        }

        super.doneBuilding(options);

        myConstraintsCSC = myConstraintsCSR.toCSC();
        myInvBasis = BasisRepresentation.newInstance(m);
    }

    /**
     * Copies the data's rows to {@link #myConstraintsCSR}, instead of replaying them through
     * {@link #constraintsBody()}. Explicit zeros are dropped, as the build API does, see
     * {@link #withoutZeros(R064CSR, int, int)}. The logical variables are implied.
     */
    @Override
    void loadBody(final LinearData data) {
        myConstraintsBody = null;
        myConstraintsCSR = RevisedStore.withoutZeros(data.rows, m, myFirstLogical);
    }

    /**
     * The structural part of a body built through {@link #constraintsBody()}, all columns. The builder must
     * have written the logical variables as they are implied: row i's in column {@link #myFirstLogical} + i,
     * with coefficient 1, or not at all (then it is fixed at zero by its bounds, and the unit column changes
     * nothing).
     *
     * @throws IllegalStateException When a logical column holds anything else
     */
    private R064CSR toStructural(final R064CSR body) {

        int[] pointers = body.pointers;
        int[] indices = body.indices;
        double[] values = body.values;

        int[] rowPointers = new int[m + 1];
        int[] columnIndices = new int[values.length];
        double[] elementValues = new double[values.length];

        int pos = 0;
        for (int i = 0; i < m; i++) {
            rowPointers[i] = pos;
            for (int k = pointers[i]; k < pointers[i + 1]; k++) {
                int j = indices[k];
                if (j < myFirstLogical) {
                    columnIndices[pos] = j;
                    elementValues[pos] = values[k];
                    pos++;
                } else if (j != myFirstLogical + i || values[k] != ONE) {
                    throw new IllegalStateException("The logical variable of row " + i + " must be the unit column " + (myFirstLogical + i) + "!");
                }
            }
        }
        rowPointers[m] = pos;

        return new R064CSR(m, myFirstLogical, Arrays.copyOf(elementValues, pos), Arrays.copyOf(columnIndices, pos), rowPointers);
    }

    @Override
    double[] extractSolution() {

        double[] retVal = new double[n];

        for (int je = 0; je < excluded.length; je++) {
            int j = excluded[je];
            ColumnState columnState = this.getColumnState(j);

            if (columnState == ColumnState.LOWER) {
                double lb = this.getLowerBound(j);
                retVal[j] = Double.isFinite(lb) ? lb : ZERO;
            } else if (columnState == ColumnState.UPPER) {
                double ub = this.getUpperBound(j);
                retVal[j] = Double.isFinite(ub) ? ub : ZERO;
            }
        }

        for (int ji = 0; ji < included.length; ji++) {
            retVal[included[ji]] = x[ji];
        }

        return retVal;
    }

    @Override
    double extractValue() {

        double retVal = ZERO;

        for (int ji = 0; ji < included.length; ji++) {
            retVal += x[ji] * myObjective.doubleValue(included[ji]);
        }

        for (int je = 0; je < excluded.length; je++) {
            int j = excluded[je];
            double v = this.nonBasicValue(j, this.getColumnState(j));
            if (v != ZERO) {
                retVal += v * myObjective.doubleValue(j);
            }
        }

        return retVal;
    }

    @Override
    double getCost(final int j) {
        return myObjective.doubleValue(j);
    }

    @Override
    double getCurrentElement(final ExitInfo exit, final int je) {
        return myRowDirection.values[je];
    }

    @Override
    double getCurrentElement(final int i, final EnterInfo enter) {
        return myColumnDirection.values[i];
    }

    @Override
    double getCurrentRHS(final int i) {
        return x[i];
    }

    @Override
    int[] getDualDirectionIndices() {
        return myRowDirection.indices();
    }

    @Override
    double getInfeasibility(final int i) {

        int ii = included[i];

        double xi = x[i];
        double lb = this.getLowerBound(ii);
        double ub = this.getUpperBound(ii);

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
    double getOriginalRHS(final int i) {
        return myConstraintsRHS.doubleValue(i);
    }

    @Override
    int[] getPrimalDirectionIndices() {
        return myColumnDirection.indices();
    }

    @Override
    double getReducedCost(final int je) {
        return d[je];
    }

    @Override
    boolean isBasisSingular() {
        return myInvBasis.isSingular();
    }

    @Override
    boolean isPhase1() {
        return myPhase1Objective != null;
    }

    /**
     * By {@link #BASIS_REPRESENTATION_ACCURACY}
     */
    @Override
    boolean isPivotAccurate(final IterDescr iteration) {

        double alphaFromColumn = Math.abs(myColumnDirection.values[iteration.exit.index]);
        double alphaFromRow = Math.abs(myRowDirection.values[iteration.enter.index]);

        return !BASIS_REPRESENTATION_ACCURACY.isDifferent(alphaFromColumn, alphaFromRow);
    }

    @Override
    Scaling newEquilibrator(final int nbIterations, final int nbPrimals, final int nbDuals) {

        Scaling retVal = new Scaling(nbIterations, nbPrimals, nbDuals);

        retVal.update(this);

        return retVal;
    }

    @Override
    Mutate1D objective() {
        return myObjective;
    }

    @Override
    R064Store phase1() {

        if (myPhase1Objective == null) {
            myPhase1Objective = RevisedStore.newColumn(n);
        }

        return myPhase1Objective;
    }

    /**
     * The duals and reduced costs are unchanged, the costs are the same.
     */
    @Override
    void phase1FromObjective() {
        System.arraycopy(myObjective.data, 0, this.phase1().data, 0, n);
    }

    @Override
    void prepareToIterate(final boolean cold) {

        if (myInvBasisStale) {
            myInvBasis.reset(myConstraintsCSC, included);
            myInvBasisStale = false;
        }

        if (cold) {
            this.updateDualsAndReducedCosts();
            this.refreshBasicSolution();
        }
    }

    /**
     * Recomputed with the current basis representation. If the residual is then larger than
     * {@link #RESIDUAL_LIMIT} allows, the solution is refined once, and if it still is, the basis is
     * refactorised (if it has been updated since it was last factorised) and the solution recomputed.
     */
    @Override
    void recomputeBasicSolution() {

        this.refreshBasicSolution();

        if (!this.isResidualSmall()) {
            this.refineBasicSolution();
            if (!this.isResidualSmall()) {
                this.refactorise();
            }
        }
    }

    @Override
    boolean refactorise() {

        if (myInvBasis.countUpdates() <= 0) {
            return false;
        }

        myInvBasis.reset(myConstraintsCSC, included);

        this.updateDualsAndReducedCosts();
        this.refreshBasicSolution();

        return true;
    }

    @Override
    void removePhase1() {

        if (myPhase1Objective != null) {
            myPhase1Objective = null;
            this.updateDualsAndReducedCosts();
        }
    }

    /**
     * Each basis position that {@link BasisRepresentation#getDeficiency(int[], int[])} names gets the logical
     * variable of the row paired with it, and the variable there leaves to its bound nearest 0. Refactorising
     * may reveal further deficiencies, so this is repeated, at most {@link #REPAIR_ROUNDS} times. Not done if
     * such a logical variable is already basic, or if a leaving variable has no finite bound.
     */
    @Override
    boolean repairBasis() {

        int[] positions = new int[m];
        int[] rows = new int[m];

        for (int round = 0; round < REPAIR_ROUNDS && myInvBasis.isSingular(); round++) {

            int nbPairs = myInvBasis.getDeficiency(positions, rows);
            if (nbPairs <= 0) {
                return false;
            }

            for (int k = 0; k < nbPairs; k++) {
                int col = included[positions[k]];
                if (this.isIncluded(myFirstLogical + rows[k]) || !Double.isFinite(this.getLowerBound(col)) && !Double.isFinite(this.getUpperBound(col))) {
                    return false;
                }
            }

            for (int k = 0; k < nbPairs; k++) {
                int col = included[positions[k]];
                ColumnState bound = Math.abs(this.getLowerBound(col)) <= Math.abs(this.getUpperBound(col)) ? ColumnState.LOWER : ColumnState.UPPER;
                this.exchange(positions[k], bound, myFirstLogical + rows[k]);
            }

            myInvBasis.reset(myConstraintsCSC, included);
        }

        if (myInvBasis.isSingular()) {
            return false;
        }

        this.updateDualsAndReducedCosts();
        this.refreshBasicSolution();

        return true;
    }

    @Override
    void resetBasis(final int[] basis) {

        super.resetBasis(basis);

        myInvBasis.reset(myConstraintsCSC, included);
        myInvBasisStale = false;
        myBasicSolutionReady = false;
    }

    @Override
    void setToLower(final int col) {
        ColumnState prevState = this.getColumnState(col);
        this.lower(col);
        if (myBasicSolutionReady) {
            double delta = this.getLowerBound(col) - this.nonBasicValue(col, prevState);
            if (delta != ZERO) {
                this.updateBasicSolution(col, delta);
            }
        }
    }

    @Override
    void setToUpper(final int col) {
        ColumnState prevState = this.getColumnState(col);
        this.upper(col);
        if (myBasicSolutionReady) {
            double delta = this.getUpperBound(col) - this.nonBasicValue(col, prevState);
            if (delta != ZERO) {
                this.updateBasicSolution(col, delta);
            }
        }
    }

    @Override
    void shiftCost(final int je, final double shift) {
        myPhase1Objective.data[excluded[je]] += shift;
        d[je] += shift;
    }

    /**
     * A view of the pivot row {@link #myRowDirection} (the non-basic part of the tableau row), valid until
     * the next {@link #priceRow(int)}. The caller,
     * {@link SimplexStore#generateCutCandidates(boolean[], NumberContext, double)}, consumes it before asking
     * for the next row.
     */
    @Override
    Primitive1D sliceBodyRow(final int i) {

        this.priceRow(i);

        // Return a view backed by the pivot row and the cached excluded-reverse-map for O(1) doubleValue(k):
        // - basic columns (reverse[k] == -1) → ZERO (the tableau row of a basic var has 0 at other basic cols)
        // - non-basic columns → the pivot row at reverse[k] (zero at the non-basic columns not in the row)
        // This avoids allocating a full-size Primitive1D and copying n-m entries on every cut row.
        final int[] reverse = this.getExcludedReverseMap();
        return new Primitive1D() {

            @Override
            public double doubleValue(final int k) {
                if (k < 0 || k >= n) {
                    return ZERO;
                }
                int je = reverse[k];
                return je >= 0 ? myRowDirection.values[je] : ZERO;
            }

            @Override
            public void set(final int k, final double value) {
                throw new UnsupportedOperationException();
            }

            @Override
            public int size() {
                return n;
            }
        };
    }

    @Override
    Primitive1D sliceDualValues() {

        this.updateDualsAndReducedCosts();

        return new Primitive1D() {

            @Override
            public double doubleValue(final int index) {
                return -l[index];
            }

            @Override
            public void set(final int index, final double value) {
                throw new UnsupportedOperationException();
            }

            @Override
            public int size() {
                return m;
            }

        };
    }

    @Override
    Primitive1D sliceInverseRow(final int row) {
        myInvBasis.btranUnit(row, myInverseRow);
        return myInverseRow;
    }

    @Override
    void updateDualEdgeWeights(final IterDescr iteration) {

        int p = iteration.exit.index;
        int je = iteration.enter.index;

        double pivotElement = myRowDirection.values[je];

        if (!DEVEX_PIVOT.isZero(pivotElement)) {

            double w_p = edgeWeights[p];
            double largest = ONE;

            int[] indices = myColumnDirection.indices();
            for (int k = 0, limit = myColumnDirection.countNonzeros(); k < limit; k++) {
                int i = indices[k];
                if (i != p) {
                    double ratio = myColumnDirection.values[i] / pivotElement;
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

        int p = iteration.enter.index;

        double pivotElement = myRowDirection.values[p];

        if (!DEVEX_PIVOT.isZero(pivotElement)) {

            double w_p = edgeWeights[p];
            double largest = ONE;

            int[] indices = myRowDirection.indices();
            for (int k = 0, limit = myRowDirection.countNonzeros(); k < limit; k++) {
                int je = indices[k];
                if (je != p) {
                    double ratio = myRowDirection.values[je] / pivotElement;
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
        double scaledLower = lower * scale;
        double scaledUpper = upper * scale;
        double oldLower = this.getLowerBound(index);
        double oldUpper = this.getUpperBound(index);
        if (myBasicSolutionReady && this.isExcluded(index)) {
            ColumnState columnState = this.getColumnState(index);
            double delta = ZERO;
            if (columnState == ColumnState.LOWER) {
                delta = scaledLower - oldLower;
            } else if (columnState == ColumnState.UPPER) {
                delta = scaledUpper - oldUpper;
            }
            if (delta != ZERO && Double.isFinite(delta)) {
                this.updateBasicSolution(index, delta);
            }
        }
        this.setBounds(index, scaledLower, scaledUpper);
        return true;
    }

}