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
package org.ojalgo.matrix.decomposition;

import static org.ojalgo.function.constant.PrimitiveMath.*;

import java.util.List;
import java.util.Optional;

import org.ojalgo.RecoverableCondition;
import org.ojalgo.array.operation.AXPY;
import org.ojalgo.array.operation.SWAP;
import org.ojalgo.function.aggregator.Aggregator;
import org.ojalgo.matrix.operation.GETRS;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.matrix.store.RawStore;
import org.ojalgo.matrix.store.TransformableRegion;
import org.ojalgo.matrix.transformation.InvertibleFactor;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Access2D;
import org.ojalgo.structure.Access2D.Collectable;
import org.ojalgo.type.context.NumberContext;

final class RawLU extends RawDecomposition implements LU<Double> {

    /**
     * [A]=[P][L][U][Q]
     */
    static final class FactorL extends AbstractDecomposition.PrimitiveFactor {

        private final RawStore myBody;

        FactorL(final RawStore body) {
            super();
            myBody = body;
        }

        @Override
        public void btran(final double[] arg) {
            myBody.substituteBackwards(true, true, arg);
        }

        @Override
        public void ftran(final double[] arg) {
            myBody.substituteForwards(false, true, arg);
        }

        @Override
        public MatrixStore<Double> get() {
            return myBody.triangular(false, true).limits(this.getRowDim(), this.getColDim());
        }

        @Override
        public int getColDim() {
            return myBody.getMinDim();
        }

        @Override
        public int getRowDim() {
            return myBody.getRowDim();
        }

    }

    /**
     * [A]=[P][L][U][Q]
     */
    static final class FactorU extends AbstractDecomposition.PrimitiveFactor {

        private final RawStore myBody;
        private final Pivot myColPivot;

        FactorU(final RawStore body, final Pivot colPivot) {
            super();
            myBody = body;
            myColPivot = colPivot;
        }

        @Override
        public void btran(final double[] arg) {
            myBody.substituteForwards(true, false, arg);
        }

        @Override
        public void ftran(final double[] arg) {
            myBody.substituteBackwards(false, false, arg);
        }

        @Override
        public MatrixStore<Double> get() {
            MatrixStore<Double> retVal = myBody.triangular(true, false).limits(this.getRowDim(), this.getColDim());
            if (myColPivot != null && myColPivot.isModified()) {
                retVal = retVal.columns(myColPivot.reverseOrder());
            }
            return retVal;
        }

        @Override
        public int getColDim() {
            return myBody.getColDim();
        }

        @Override
        public int getRowDim() {
            return myBody.getMinDim();
        }

    }

    private Pivot myColPivot = null;
    private final Pivot myPivot = new Pivot();
    private transient R064Store myWorkerColumn = null;
    private transient R064Store myWorkerRow = null;

    /**
     * Not recommended to use this constructor directly. Consider using the static factory method
     * {@linkplain org.ojalgo.matrix.decomposition.LU#make(Access2D)} instead.
     */
    RawLU() {
        super();
    }

    @Override
    public void btran(final double[] arg) {

        if (myColPivot != null) {
            myColPivot.applyPivotOrder(arg);
        }

        RawStore body = this.getInternalStore();

        body.substituteForwards(true, false, arg);

        body.substituteBackwards(true, true, arg);

        myPivot.applyReverseOrder(arg);
    }

    @Override
    public void btran(final PhysicalStore<Double> arg) {

        if (myColPivot != null) {
            this.applyPivotOrder(myColPivot, arg);
        }

        RawStore body = this.getInternalStore();

        body.substituteForwards(true, false, arg);

        body.substituteBackwards(true, true, arg);

        this.applyReverseOrder(myPivot, arg);
    }

    @Override
    public Double calculateDeterminant(final Access2D<?> matrix) {

        final double[][] data = this.reset(matrix, false);

        this.getInternalStore().fillMatching(matrix);

        this.doDecompose(data, true);

        return this.getDeterminant();
    }

    @Override
    public int countSignificant(final double threshold) {

        RawStore internal = this.getInternalStore();

        int significant = 0;
        for (int ij = 0, limit = this.getMinDim(); ij < limit; ij++) {
            if (Math.abs(internal.doubleValue(ij, ij)) > threshold) {
                significant++;
            }
        }

        return significant;
    }

    @Override
    public boolean decompose(final Access2D.Collectable<Double, ? super TransformableRegion<Double>> matrix) {

        double[][] data = this.reset(matrix, false);

        matrix.supplyTo(this.getInternalStore());

        return this.doDecompose(data, true);
    }

    @Override
    public boolean decomposeWithoutPivoting(final Collectable<Double, ? super TransformableRegion<Double>> matrix) {

        double[][] data = this.reset(matrix, false);

        matrix.supplyTo(this.getInternalStore());

        return this.doDecompose(data, false);
    }

    @Override
    public void ftran(final double[] arg) {

        myPivot.applyPivotOrder(arg);

        RawStore body = this.getInternalStore();

        body.substituteForwards(false, true, arg);

        body.substituteBackwards(false, false, arg);

        if (myColPivot != null) {
            myColPivot.applyReverseOrder(arg);
        }
    }

    @Override
    public void ftran(final PhysicalStore<Double> arg) {

        this.applyPivotOrder(myPivot, arg);

        RawStore body = this.getInternalStore();

        body.substituteForwards(false, true, arg);

        body.substituteBackwards(false, false, arg);

        if (myColPivot != null) {
            this.applyReverseOrder(myColPivot, arg);
        }
    }

    @Override
    public Double getDeterminant() {

        int m = this.getRowDim();
        int n = this.getColDim();

        if (m != n) {
            throw new IllegalArgumentException("RawStore must be square.");
        }

        double[][] internalData = this.getInternalData();

        double retVal = myPivot.signum();
        if (myColPivot != null) {
            retVal *= myColPivot.signum();
        }
        for (int j = 0; j < n; j++) {
            retVal *= internalData[j][j];
        }

        return Double.valueOf(retVal);
    }

    /**
     * [A]=[P][L][U][Q]
     */
    @Override
    public List<InvertibleFactor<Double>> getFactors() {

        if (myColPivot != null) {
            return List.of(this.getFactorP(), this.getFactorL(), this.getFactorU(), this.getFactorQ().get());
        } else {
            return List.of(this.getFactorP(), this.getFactorL(), this.getFactorU());
        }
    }

    @Override
    public MatrixStore<Double> getInverse(final PhysicalStore<Double> preallocated) {
        return this.doGetInverse(preallocated);
    }

    @Override
    public MatrixStore<Double> getL() {
        return this.getFactorL().get();
    }

    @Override
    public int[] getPivotOrder() {
        return myPivot.getOrder();
    }

    @Override
    public double getRankThreshold() {

        double largest = this.getInternalStore().aggregateDiagonal(Aggregator.LARGEST).doubleValue();
        double epsilon = this.getDimensionalEpsilon();

        return epsilon * Math.max(MACHINE_SMALLEST, largest);
    }

    @Override
    public int[] getReversePivotOrder() {
        return myPivot.reverseOrder();
    }

    /**
     * A single right hand side, from one {@link R064Store} to another, is copied to the pivot order in one
     * pass – no permutation cycles to follow.
     */
    @Override
    public MatrixStore<Double> getSolution(final Collectable<Double, ? super PhysicalStore<Double>> rhs, final PhysicalStore<Double> preallocated) {

        if (rhs != preallocated && this.isColumn(rhs) && this.isColumn(preallocated)) {

            double[] column = ((R064Store) rhs).data;
            double[] solution = ((R064Store) preallocated).data;
            int[] pivotOrder = myPivot.getOrder();

            for (int i = 0; i < pivotOrder.length; i++) {
                solution[i] = column[pivotOrder[i]];
            }

        } else {

            rhs.supplyTo(preallocated);

            this.applyPivotOrder(myPivot, preallocated);
        }

        return this.doSolve(preallocated);
    }

    @Override
    public MatrixStore<Double> getU() {
        return this.getFactorU().get();
    }

    @Override
    public MatrixStore<Double> invert(final Access2D<?> original, final PhysicalStore<Double> preallocated) throws RecoverableCondition {

        final double[][] tmpData = this.reset(original, false);

        this.getInternalStore().fillMatching(original);

        this.doDecompose(tmpData, true);

        if (this.isSolvable()) {
            return this.getInverse(preallocated);
        } else {
            throw RecoverableCondition.newMatrixNotInvertible();
        }
    }

    @Override
    public boolean isPivoted() {
        return myPivot.isModified();
    }

    @Override
    public boolean isSolvable() {
        return super.isSolvable();
    }

    @Override
    public PhysicalStore<Double> preallocate(final int nbEquations, final int nbVariables, final int nbSolutions) {
        return this.makeZero(nbEquations, nbSolutions);
    }

    @Override
    public MatrixStore<Double> solve(final Access2D<?> body, final Access2D<?> rhs, final PhysicalStore<Double> preallocated) throws RecoverableCondition {

        double[][] tmpData = this.reset(body, false);

        this.getInternalStore().fillMatching(body);

        this.doDecompose(tmpData, true);

        if (this.isSolvable()) {

            preallocated.fillMatching(rhs);

            this.applyPivotOrder(myPivot, preallocated);

            return this.doSolve(preallocated);

        } else {

            throw RecoverableCondition.newEquationSystemNotSolvable();
        }
    }

    @Override
    public boolean updateColumn(final int columnIndex, final Access1D.Collectable<Double, ? super TransformableRegion<Double>> newColumn) {

        if (myColPivot == null) {
            myColPivot = new Pivot();
            myColPivot.reset(this.getColDim());
        }

        return FletcherMatthews.update(myPivot, this.getInternalStore(), myColPivot, columnIndex, newColumn, this.getWorkerColumn(this.getRowDim()));
    }

    private double[] copyColumnMajor(final int dim) {

        double[][] data = this.getInternalData();

        double[] retVal = new double[dim * dim];
        for (int i = 0; i < dim; i++) {
            double[] row = data[i];
            for (int j = 0; j < dim; j++) {
                retVal[i + j * dim] = row[j];
            }
        }
        return retVal;
    }

    private boolean doDecompose(final double[][] data, final boolean pivoting) {

        final int m = this.getRowDim();
        final int n = this.getColDim();

        myPivot.reset(m);
        myColPivot = null;

        double[] rowP;
        double[] rowI;

        double valP;
        double valI;

        // Main loop along the diagonal
        for (int ij = 0, limit = Math.min(m, n); ij < limit; ij++) {

            if (pivoting) {
                int p = ij;
                valP = ABS.invoke(data[p][ij]);
                for (int i = ij + 1; i < m; i++) {
                    valI = ABS.invoke(data[i][ij]);
                    if (valI > valP) {
                        p = i;
                        valP = valI;
                    }
                }
                if (p != ij) {
                    SWAP.exchangeRows(data, ij, p);
                    myPivot.change(ij, p);
                }
            }

            rowP = data[ij];
            valP = rowP[ij];

            if (NumberContext.compare(valP, ZERO) != 0) {
                for (int i = ij + 1; i < m; i++) {

                    rowI = data[i];
                    valI = rowI[ij] / valP;

                    if (NumberContext.compare(valI, ZERO) != 0) {
                        rowI[ij] = valI;
                        AXPY.invoke(rowI, 0, -valI, rowP, 0, ij + 1, n);
                    }
                }
            }
        }

        return this.computed(true);
    }

    /**
     * Square matrices are inverted by {@link GETRS}, with a column-major copy of the body, when that is
     * native.
     */
    private MatrixStore<Double> doGetInverse(final PhysicalStore<Double> preallocated) {

        int dim = this.getRowDim();

        if (this.isSquare() && GETRS.isNativeIdentity(dim) && preallocated instanceof R064Store && preallocated.getRowDim() == dim
                && preallocated.getColDim() == dim) {

            GETRS.invokeIdentity(dim, this.copyColumnMajor(dim), 0, dim, myPivot.getInterchanges(), 0, ((R064Store) preallocated).data, 0, dim);

            if (myColPivot != null) {
                this.applyReverseOrder(myColPivot, preallocated);
            }

            return preallocated;
        }

        if (myPivot.isModified()) {
            preallocated.fillAll(ZERO);
            int[] pivotOrder = myPivot.getOrder();
            int numbRows = this.getRowDim();
            for (int i = 0; i < numbRows; i++) {
                preallocated.set(i, pivotOrder[i], ONE);
            }
        }

        RawStore body = this.getInternalStore();

        preallocated.substituteForwards(body, true, false, !myPivot.isModified());

        preallocated.substituteBackwards(body, false, false, false);

        if (myColPivot != null) {
            this.applyReverseOrder(myColPivot, preallocated);
        }

        return preallocated;
    }

    /**
     * A single right hand side, in an {@link R064Store}, is solved in place by the kernels for the row-major
     * body, where each row of L and U is contiguous. Otherwise each row of the body is copied, through
     * {@link Access2D}, and then used for all right hand sides.
     */
    private MatrixStore<Double> doSolve(final PhysicalStore<Double> preallocated) {

        RawStore body = this.getInternalStore();

        if (this.isColumn(preallocated)) {

            double[] solution = ((R064Store) preallocated).data;

            body.substituteForwards(false, true, solution);

            body.substituteBackwards(false, false, solution);

        } else {

            preallocated.substituteForwards(body, true, false, false);

            preallocated.substituteBackwards(body, false, false, false);
        }

        if (myColPivot != null) {
            this.applyReverseOrder(myColPivot, preallocated);
        }

        return preallocated;
    }

    /**
     * A single column {@link R064Store}, with as many rows as the decomposed matrix – and that matrix is
     * square.
     */
    private boolean isColumn(final Object store) {
        if (store instanceof R064Store && this.isSquare()) {
            R064Store column = (R064Store) store;
            return column.getRowDim() == this.getRowDim() && column.getColDim() == 1;
        }
        return false;
    }

    @Override
    protected boolean checkSolvability() {
        return this.isSquare() && this.isFullRank();
    }

    /**
     * [A]=[P][L][U][Q]
     */
    MatrixDecomposition.Factor<Double> getFactorL() {
        return new FactorL(this.getInternalStore());
    }

    /**
     * [A]=[P][L][U][Q]
     */
    MatrixDecomposition.Factor<Double> getFactorP() {
        return new FactorPivot<>(this.makeIdentity(this.getRowDim()), myPivot, true);
    }

    /**
     * [A]=[P][L][U][Q]
     */
    Optional<MatrixDecomposition.Factor<Double>> getFactorQ() {

        if (myColPivot != null) {
            return Optional.of(new FactorPivot<>(this.makeIdentity(this.getColDim()), myColPivot, false));
        } else {
            return Optional.empty();
        }
    }

    /**
     * [A]=[P][L][U][Q]
     */
    MatrixDecomposition.Factor<Double> getFactorU() {
        return new FactorU(this.getInternalStore(), myColPivot);
    }

    R064Store getWorkerColumn(final int nbRows) {
        if (myWorkerColumn == null || myWorkerColumn.getRowDim() != nbRows) {
            myWorkerColumn = R064Store.FACTORY.make(nbRows, 1);
        }
        return myWorkerColumn;
    }

    R064Store getWorkerRow(final int nbCols) {
        if (myWorkerRow == null || myWorkerRow.getColDim() != nbCols) {
            myWorkerRow = R064Store.FACTORY.make(1, nbCols);
        }
        return myWorkerRow;
    }

}
