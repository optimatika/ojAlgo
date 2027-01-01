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

import static org.ojalgo.function.constant.PrimitiveMath.ONE;
import static org.ojalgo.function.constant.PrimitiveMath.ZERO;

import java.util.Random;

import org.junit.jupiter.api.Test;
import org.ojalgo.RecoverableCondition;
import org.ojalgo.TestUtils;
import org.ojalgo.array.DensityTrackingArray;
import org.ojalgo.array.DensityTrackingArrayTest;
import org.ojalgo.matrix.decomposition.DecompositionUpdateTest.UpdateCase;
import org.ojalgo.matrix.decomposition.DecompositionUpdateTest.UpdateSequence;
import org.ojalgo.matrix.store.ColumnsSupplier;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.matrix.store.R064CSC;
import org.ojalgo.matrix.store.R064CSR;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.matrix.store.RowsSupplier;
import org.ojalgo.matrix.store.SparseStore;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.random.Uniform;
import org.ojalgo.type.context.NumberContext;
import org.ojalgo.type.keyvalue.EntryPair.KeyedPrimitive;

public class SparseLUTest extends MatrixDecompositionTests {

    private static final NumberContext ACCURACY = NumberContext.of(8);

    static SparseLU doTestBuildingViaUpdates(final UpdateCase updateCase) {

        SparseLU sparse = SparseLUTest.doTestDecomposition(updateCase.originalMatrix);

        DecompositionUpdateTest.doTestTran(updateCase.originalMatrix, sparse, updateCase.rhs());

        return sparse;
    }

    static SparseLU doTestDecomposition(final MatrixStore<Double> matrix) {

        if (DEBUG) {
            LU<Double> refDecomp = LU.R064.decompose(matrix);
            BasicLogger.debugMatrix("Reference Original matrix", matrix);
            BasicLogger.debug("Reference Pivot order: {}", refDecomp.getPivotOrder());
            BasicLogger.debugMatrix("Reference L matrix", refDecomp.getL());
            BasicLogger.debugMatrix("Reference U matrix", refDecomp.getU());
            BasicLogger.debug("Reference getRank: {}", refDecomp.getRank());
            BasicLogger.debug("Reference isSolvable: {}", refDecomp.isSolvable());
            TestUtils.assertEquals(matrix, refDecomp, ACCURACY);
        }

        SparseLU decomposition = new SparseLU();
        TestUtils.assertTrue(decomposition.decompose(matrix));

        if (DEBUG) {
            BasicLogger.debugMatrix("Original matrix", matrix);
            BasicLogger.debug("Pivot order: {}", decomposition.getPivotOrder());
            BasicLogger.debugMatrix("L matrix", decomposition.getL());
            BasicLogger.debugMatrix("U matrix", decomposition.getU());
        }

        TestUtils.assertEquals(matrix, decomposition, ACCURACY);

        return decomposition;
    }

    static void doTestUpdate(final UpdateCase updateCase, final SparseLU sparse) {

        sparse.updateColumn(updateCase.columnIndex, updateCase.newColumn);

        MatrixStore<Double> modifiedMatrix = updateCase.getModifiedMatrix();

        DecompositionUpdateTest.doTestTran(modifiedMatrix, sparse, updateCase.rhs());
    }

    /**
     * dim x 3dim: [D1 D2 I] where the columns of D1 and D2 are strictly diagonally dominant, the diagonal of
     * column j of either at row j. Any selection with one column per diagonal position is non-singular. The
     * first column of D2 is dense, the others have at most 4 nonzeros.
     */
    static SparseStore<Double> makeDiagonallyDominant(final int dim, final Random random) {

        SparseStore<Double> retVal = SparseStore.R064.make(dim, 3 * dim);

        for (int block = 0; block < 2; block++) {
            for (int j = 0; j < dim; j++) {
                int column = block * dim + j;
                retVal.set(j, column, 4.0 + random.nextDouble());
                for (int k = 0; k < 3; k++) {
                    int i = random.nextInt(dim);
                    if (i != j) {
                        retVal.set(i, column, random.nextDouble() - 0.5);
                    }
                }
            }
        }

        for (int i = 1; i < dim; i++) {
            retVal.set(i, dim, (random.nextDouble() - 0.5) / dim);
        }

        for (int j = 0; j < dim; j++) {
            retVal.set(j, 2 * dim + j, ONE);
        }

        return retVal;
    }

    @Test
    public void test3x3NoPivotingOrSpikes() {

        UpdateCase updateCase = DecompositionUpdateTest.make3x3NoPivotingOrSpikes();

        SparseLU sparse = SparseLUTest.doTestBuildingViaUpdates(updateCase);

        SparseLUTest.doTestUpdate(updateCase, sparse);
    }

    @Test
    public void testColumnShiftingInU() {

        // Create a 5x5 matrix with a structure that will require column shifts
        SparseStore<Double> mOriginal = SparseStore.R064.make(5, 5);

        // Set up a matrix that will require column shifts when updated
        // The structure is designed so that updating column 2 will require shifting columns
        mOriginal.set(0, 0, 4.0);
        mOriginal.set(0, 1, 2.0);
        mOriginal.set(0, 2, 1.0);
        mOriginal.set(0, 3, 3.0);
        mOriginal.set(0, 4, 5.0);

        mOriginal.set(1, 0, 2.0);
        mOriginal.set(1, 1, 3.0);
        mOriginal.set(1, 2, 2.0);
        mOriginal.set(1, 3, 4.0);
        mOriginal.set(1, 4, 6.0);

        mOriginal.set(2, 0, 1.0);
        mOriginal.set(2, 1, 2.0);
        mOriginal.set(2, 2, 4.0);
        mOriginal.set(2, 3, 5.0);
        mOriginal.set(2, 4, 7.0);

        mOriginal.set(3, 0, 3.0);
        mOriginal.set(3, 1, 4.0);
        mOriginal.set(3, 2, 5.0);
        mOriginal.set(3, 3, 6.0);
        mOriginal.set(3, 4, 8.0);

        mOriginal.set(4, 0, 5.0);
        mOriginal.set(4, 1, 6.0);
        mOriginal.set(4, 2, 7.0);
        mOriginal.set(4, 3, 8.0);
        mOriginal.set(4, 4, 9.0);

        // Create a new column to update (column 2)
        // This column is designed to force column shifts in U
        R064Store mColumn = R064Store.FACTORY.make(5, 1);
        mColumn.set(0, 0, 0.0); // Zero at top to force shift
        mColumn.set(1, 0, 0.0); // Zero at top to force shift
        mColumn.set(2, 0, 1.0); // Non-zero here to force shift
        mColumn.set(3, 0, 2.0);
        mColumn.set(4, 0, 3.0);

        // Create SparseLU decomposition
        SparseLU decomp = new SparseLU();
        decomp.decompose(mOriginal);
        decomp.updateColumn(2, mColumn);

        PhysicalStore<Double> mModified = mOriginal.copy();
        mModified.fillColumn(2, mColumn);

        // Verify that the decomposition is still valid after the update
        // PA = LU where P is the permutation matrix
        PhysicalStore<Double> mP = R064Store.FACTORY.make(5, 5);
        int[] pivotOrder = decomp.getPivotOrder();
        for (int i = 0; i < 5; i++) {
            mP.set(i, pivotOrder[i], ONE);
        }

        // Verify PA = LU
        MatrixStore<Double> mPA = mP.multiply(mModified);
        MatrixStore<Double> mLU = decomp.getL().multiply(decomp.getU());
        // TestUtils.assertEquals(mPA, mLU, ACCURACY);

        // Test ftran: Solve Ax = b
        PhysicalStore<Double> mB = R064Store.FACTORY.make(5, 1);
        mB.set(0, 0, 1.0);
        mB.set(1, 0, 2.0);
        mB.set(2, 0, 3.0);
        mB.set(3, 0, 4.0);
        mB.set(4, 0, 5.0);

        // Make a copy of b for comparison
        PhysicalStore<Double> mX = mB.copy();
        // Apply ftran to solve Ax = b
        decomp.ftran(mX);

        // Verify that x is indeed a solution to Ax = b
        // Compute Ax and compare with original b
        TestUtils.assertEquals(mB, mModified.multiply(mX), ACCURACY);

        // Test btran: Solve Aᵀx = b
        mB.supplyTo(mX);
        // Apply btran to solve Aᵀx = b
        decomp.btran(mX);

        // Verify that x is indeed a solution to Aᵀx = b
        // Compute Aᵀx and compare with original b
        TestUtils.assertEquals(mB, mModified.transpose().multiply(mX), ACCURACY);

        for (int col = 0; col < pivotOrder.length; col++) {

            PhysicalStore<Double> original = mOriginal.copy();
            PhysicalStore<Double> column = mColumn.copy();

            PhysicalStore<Double> modified = mOriginal.copy();
            modified.fillColumn(col, column);

            LU<Double> expDecomp = LU.R064.decompose(modified);

            LU<Double> actDecomp = new SparseLU();
            actDecomp.decompose(original);
            actDecomp.updateColumn(col, column);

            // TestUtils.assertEquals(modified, actDecomp.reconstruct());

            if (expDecomp.isSolvable()) {
                MatrixStore<Double> exp = expDecomp.getInverse();
                MatrixStore<Double> act = actDecomp.getInverse();
                TestUtils.assertEquals(exp, act);
            }
        }
    }

    @Test
    public void testControlledUpdateWithKnownPermutationAndEta() {

        // Start with a simple lower-triangular matrix (not diagonal, but lower triangular)
        // A = [1 0 0; 2 1 0; 3 4 1]
        SparseStore<Double> matrix = SparseStore.R064.make(3, 3);
        matrix.set(0, 0, 1.0);
        matrix.set(1, 0, 2.0);
        matrix.set(1, 1, 1.0);
        matrix.set(2, 0, 3.0);
        matrix.set(2, 1, 4.0);
        matrix.set(2, 2, 1.0);

        // Now update column 1 to [0, 1, 5]^T
        R064Store newCol = R064Store.FACTORY.make(3, 1);
        newCol.set(0, 0, 0.0);
        newCol.set(1, 0, 1.0);
        newCol.set(2, 0, 5.0);

        UpdateCase updateCase = new UpdateCase(matrix, 1, newCol);

        SparseLU sparse = SparseLUTest.doTestBuildingViaUpdates(updateCase);

        SparseLUTest.doTestUpdate(updateCase, sparse);
    }

    /**
     * A column without nonzero pivot candidates does not use up a pivot row. The rank is revealed and [U] is
     * upper triangular (row echelon form).
     */
    @Test
    public void testDeferredZeroColumn() {

        R064Store square = R064Store.FACTORY.make(4, 4);
        square.set(0, 0, 1.0);
        square.set(0, 2, 2.0);
        square.set(1, 2, 1.0);
        square.set(1, 3, 3.0);
        square.set(2, 0, 2.0);
        square.set(2, 2, 5.0);
        square.set(2, 3, 1.0);
        square.set(3, 0, 1.0);
        square.set(3, 3, 4.0);

        SparseLU decomposition = SparseLUTest.doTestDecomposition(square);

        TestUtils.assertEquals(3, decomposition.getRank());
        TestUtils.assertFalse(decomposition.isSolvable());
        TestUtils.assertEquals(ZERO, decomposition.getDeterminant().doubleValue());

        MatrixStore<Double> mtrxU = decomposition.getU();
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < i; j++) {
                TestUtils.assertEquals(ZERO, mtrxU.doubleValue(i, j));
            }
        }

        R064Store wide = R064Store.FACTORY.make(2, 3);
        wide.set(0, 1, 1.0);
        wide.set(1, 2, 1.0);

        TestUtils.assertEquals(2, SparseLUTest.doTestDecomposition(wide).getRank());
    }

    @Test
    public void testEmptyMatrixConversions() {
        // Test LSR to CSC/CSR
        SparseStore<Double> lsrMatrix = SparseStore.R064.make(3, 3);
        R064CSC lsrToCsc = lsrMatrix.toCSC();
        R064CSR lsrToCsr = lsrMatrix.toCSR();

        TestUtils.assertEquals(3, lsrToCsc.getRowDim());
        TestUtils.assertEquals(3, lsrToCsc.getColDim());
        TestUtils.assertEquals(3, lsrToCsr.getRowDim());
        TestUtils.assertEquals(3, lsrToCsr.getColDim());

        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                TestUtils.assertEquals(0.0, lsrToCsc.doubleValue(i, j));
                TestUtils.assertEquals(0.0, lsrToCsr.doubleValue(i, j));
            }
        }

        // Test LSC to CSC/CSR
        SparseStore<Double> lscMatrix = SparseStore.R064.make(3, 3);
        R064CSC lscToCsc = lscMatrix.toCSC();
        R064CSR lscToCsr = lscMatrix.toCSR();

        TestUtils.assertEquals(3, lscToCsc.getRowDim());
        TestUtils.assertEquals(3, lscToCsc.getColDim());
        TestUtils.assertEquals(3, lscToCsr.getRowDim());
        TestUtils.assertEquals(3, lscToCsr.getColDim());

        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                TestUtils.assertEquals(0.0, lscToCsc.doubleValue(i, j));
                TestUtils.assertEquals(0.0, lscToCsr.doubleValue(i, j));
            }
        }
    }

    @Test
    public void testEtaMatrixConstructionAndApplication() {

        // Matrix with nontrivial structure
        // [1 2 0]
        // [0 1 3]
        // [4 0 1]
        SparseStore<Double> matrix = SparseStore.R064.make(3, 3);
        matrix.set(0, 0, 1.0);
        matrix.set(0, 1, 2.0);
        matrix.set(0, 2, 0.0);
        matrix.set(1, 0, 0.0);
        matrix.set(1, 1, 1.0);
        matrix.set(1, 2, 3.0);
        matrix.set(2, 0, 4.0);
        matrix.set(2, 1, 0.0);
        matrix.set(2, 2, 1.0);

        // Update column 0 to a new vector
        // [2]
        // [5]
        // [1]
        R064Store newCol = R064Store.FACTORY.make(3, 1);
        newCol.set(0, 0, 2.0);
        newCol.set(1, 0, 5.0);
        newCol.set(2, 0, 1.0);

        UpdateCase updateCase = new UpdateCase(matrix, 0, newCol);

        SparseLU sparse = SparseLUTest.doTestBuildingViaUpdates(updateCase);

        SparseLUTest.doTestUpdate(updateCase, sparse);
    }

    /**
     * The drop tolerance follows the scale of the matrix, so scaling the matrix and the right-hand side does
     * not change the solution. With a fixed tolerance of 1e-14 the fill-in of the two smallest scales is
     * dropped, and the solutions are wrong without any indication of that.
     */
    @Test
    public void testFactorWithScaledMatrix() {

        int dim = 100;

        for (double scale : new double[] { 1E6, ONE, 1E-6, 1E-13, 1E-30 }) {

            Random random = new Random(5678L);

            R064CSC csc = SparseLUTest.makeDiagonallyDominant(dim, random).toCSC();
            R064CSC.scale(csc, scale);

            int[] selection = new int[dim];
            R064Store body = R064Store.FACTORY.make(dim, dim);
            for (int j = 0; j < dim; j++) {
                selection[j] = j;
                body.fillColumn(j, csc.sliceColumn(j));
            }

            R064Store expected = R064Store.FACTORY.make(dim, 1);
            for (int i = 0; i < dim; i++) {
                expected.set(i, 0, ONE + random.nextDouble());
            }

            SparseLU decomposition = new SparseLU();
            TestUtils.assertTrue(decomposition.factor(csc, selection));
            TestUtils.assertTrue(decomposition.isSolvable());

            for (int j = 0; j < 20; j++) {

                double[] solution = body.multiply(expected).toRawCopy1D();
                decomposition.ftran(solution);
                TestUtils.assertEquals(expected, R064Store.FACTORY.column(solution), ACCURACY);

                double[] transposed = body.transpose().multiply(expected).toRawCopy1D();
                decomposition.btran(transposed);
                TestUtils.assertEquals(expected, R064Store.FACTORY.column(transposed), ACCURACY);

                TestUtils.assertTrue(decomposition.updateColumn(j, csc, dim + j));
                body.fillColumn(j, csc.sliceColumn(dim + j));
            }
        }
    }

    /**
     * Factorise a selection of columns, and then repeatedly: solve for an entering column and for a unit
     * vector with the sparse solves, and replace a column reusing their partial results. Every solve is
     * verified against the explicitly formed matrix.
     */
    @Test
    public void testFactorWithSparseSolvesAndUpdates() {

        int dim = 200;
        Random random = new Random(1234L);

        SparseStore<Double> matrix = SparseLUTest.makeDiagonallyDominant(dim, random);
        R064CSC csc = matrix.toCSC();

        int[] selection = new int[dim];
        R064Store body = R064Store.FACTORY.make(dim, dim);
        for (int j = 0; j < dim; j++) {
            selection[j] = j;
            body.fillColumn(j, matrix.sliceColumn(j));
        }

        SparseLU decomposition = new SparseLU();
        TestUtils.assertTrue(decomposition.factor(csc, selection));
        TestUtils.assertEquals(body, decomposition, ACCURACY);

        DensityTrackingArray column = new DensityTrackingArray(dim);
        DensityTrackingArray row = new DensityTrackingArray(dim);
        MatrixStore<Double> rhs = DecompositionUpdateTest.rhs(dim);

        for (int iteration = 0; iteration < 60; iteration++) {

            int position = iteration == 7 ? 0 : random.nextInt(dim);
            int entering = iteration == 7 ? dim : (1 + random.nextInt(2)) * dim + position;

            decomposition.ftranColumn(csc, entering, column);
            DensityTrackingArrayTest.assertIndexComplete(column);
            TestUtils.assertEquals(matrix.sliceColumn(entering), body.multiply(R064Store.FACTORY.column(column.values)), ACCURACY);

            decomposition.btranUnit(position, row);
            DensityTrackingArrayTest.assertIndexComplete(row);
            MatrixStore<Double> unit = body.transpose().multiply(R064Store.FACTORY.column(row.values));
            for (int i = 0; i < dim; i++) {
                TestUtils.assertEquals(i == position ? ONE : ZERO, unit.doubleValue(i), ACCURACY);
            }

            TestUtils.assertTrue(decomposition.updateColumn(position, csc, entering));

            selection[position] = entering;
            body.fillColumn(position, matrix.sliceColumn(entering));

            DecompositionUpdateTest.doTestTran(body, decomposition, rhs);
        }

        LU<Double> reference = LU.R064.decompose(body);
        TestUtils.assertEquals(reference.getDeterminant(), decomposition.getDeterminant(), ACCURACY);
    }

    @Test
    public void testFtranBtranAfterUpdate() {

        // Create a 3x3 matrix
        SparseStore<Double> matrix = SparseStore.R064.make(3, 3);
        matrix.set(0, 0, 4.0);
        matrix.set(0, 1, 2.0);
        matrix.set(0, 2, 1.0);
        matrix.set(1, 0, 2.0);
        matrix.set(1, 1, 3.0);
        matrix.set(1, 2, 2.0);
        matrix.set(2, 0, 1.0);
        matrix.set(2, 1, 2.0);
        matrix.set(2, 2, 4.0);

        // Create a new column to update
        R064Store newColumn = R064Store.FACTORY.make(3, 1);
        newColumn.set(0, 0, 3.0);
        newColumn.set(1, 0, 4.0);
        newColumn.set(2, 0, 5.0);

        UpdateCase updateCase = new UpdateCase(matrix, 1, newColumn);

        SparseLU sparse = SparseLUTest.doTestBuildingViaUpdates(updateCase);

        SparseLUTest.doTestUpdate(updateCase, sparse);
    }

    /**
     * Minimal test to mimic the structure of testUpdateAfiro and help isolate the update bug.
     */
    @Test
    public void testMinimalAfiroUpdateScenario() {

        UpdateSequence sequence = DecompositionUpdateTest.makeMinimalAfiroUpdateScenario();

        // Perform initial LU decomposition
        PhysicalStore<Double> matrix = sequence.matrix;
        LU<Double> decomposition = LU.newSparseR064();
        decomposition.decompose(matrix);

        MatrixStore<Double> rhs = sequence.rhs();

        DecompositionUpdateTest.doTestTran(matrix, decomposition, rhs);

        for (KeyedPrimitive<MatrixStore<Double>> update : sequence.updates) {

            int columnIndex = update.intValue();
            MatrixStore<Double> newColumn = update.left();

            matrix.fillColumn(columnIndex, newColumn);

            if (decomposition.updateColumn(columnIndex, newColumn)) {
                DecompositionUpdateTest.doTestTran(matrix, decomposition, rhs);
            } else {
                break;
            }
        }

    }

    @Test
    public void testMultipleUpdatesToSameMatrix() {

        // Create initial matrix
        R064Store matrix = R064Store.FACTORY.make(4, 4);
        matrix.set(0, 0, 4.0);
        matrix.set(0, 1, 2.0);
        matrix.set(0, 2, 1.0);
        matrix.set(0, 3, 3.0);
        matrix.set(1, 0, 2.0);
        matrix.set(1, 1, 3.0);
        matrix.set(1, 2, 2.0);
        matrix.set(1, 3, 4.0);
        matrix.set(2, 0, 1.0);
        matrix.set(2, 1, 2.0);
        matrix.set(2, 2, 4.0);
        matrix.set(2, 3, 5.0);
        matrix.set(3, 0, 3.0);
        matrix.set(3, 1, 4.0);
        matrix.set(3, 2, 5.0);
        matrix.set(3, 3, 6.0);

        PhysicalStore<Double> expected = matrix.copy();

        // Create SparseLU decomposition
        SparseLU decomp = new SparseLU();
        decomp.decompose(matrix);

        // First update: column 1
        R064Store newCol1 = R064Store.FACTORY.make(4, 1);
        newCol1.set(0, 0, 5.0);
        newCol1.set(1, 0, 7.0);
        newCol1.set(2, 0, 8.0);
        newCol1.set(3, 0, 6.0);

        // Apply updates
        TestUtils.assertTrue(decomp.updateColumn(1, newCol1));

        expected.fillColumn(1, newCol1);

        DecompositionUpdateTest.doTestTran(expected, decomp, DecompositionUpdateTest.rhs(4));

        // Second update: column 2
        R064Store newCol2 = R064Store.FACTORY.make(4, 1);
        newCol2.set(0, 0, 9.0);
        newCol2.set(1, 0, 12.0);
        newCol2.set(2, 0, 10.0);
        newCol2.set(3, 0, 11.0);

        // Apply second update
        TestUtils.assertTrue(decomp.updateColumn(2, newCol2));

        expected.fillColumn(2, newCol2);

        DecompositionUpdateTest.doTestTran(expected, decomp, DecompositionUpdateTest.rhs(4));
    }

    /**
     * The first 2 columns are the rows (1, 1) and (0, small). Replacing column 0 eliminates the other element
     * of the first row with the small pivot, so the multiplier is 1 / small.
     */
    @Test
    public void testMaxMultiplierMagnitude() {

        for (double small : new double[] { 1E-3, 1E-7 }) {

            R064CSC matrix = R064CSC.of(R064Store.FACTORY.rows(new double[][] { { 1.0, 1.0, 1.0 }, { 0.0, small, 1.0 } }));

            SparseLU decomp = new SparseLU();
            decomp.factor(matrix, new int[] { 0, 1 });
            TestUtils.assertEquals(0.0, decomp.getMaxMultiplierMagnitude());

            TestUtils.assertTrue(decomp.updateColumn(0, matrix, 2));
            TestUtils.assertEquals(1.0 / small, decomp.getMaxMultiplierMagnitude(), 1E-6 / small);

            decomp.factor(matrix, new int[] { 2, 1 });
            TestUtils.assertEquals(0.0, decomp.getMaxMultiplierMagnitude());
        }
    }

    /**
     * A non-finite pivot (from non-finite input) counts as zero, so the factorisation does not look well
     * conditioned.
     */
    @Test
    public void testNonFinitePivotCountsAsZero() {

        R064CSC matrix = R064CSC.of(R064Store.FACTORY.rows(new double[][] { { Double.NaN, 0.0 }, { 0.0, 1.0 } }));

        SparseLU decomp = new SparseLU();
        decomp.factor(matrix, new int[] { 0, 1 });

        TestUtils.assertEquals(0.0, decomp.getMinPivotMagnitude());
    }

    @Test
    public void testR064LSCToCSCConversion() {
        // Create a sparse matrix in LSC format
        SparseStore<Double> matrix = SparseStore.R064.make(4, 4);
        matrix.set(0, 0, 1.0);
        matrix.set(0, 1, 2.0);
        matrix.set(1, 1, 3.0);
        matrix.set(1, 2, 4.0);
        matrix.set(2, 2, 5.0);
        matrix.set(2, 3, 6.0);
        matrix.set(3, 0, 7.0);
        matrix.set(3, 3, 8.0);

        // Convert to CSC format
        R064CSC csc = matrix.toCSC();

        // Verify dimensions
        TestUtils.assertEquals(4, csc.getRowDim());
        TestUtils.assertEquals(4, csc.getColDim());

        // Verify values
        TestUtils.assertEquals(1.0, csc.doubleValue(0, 0));
        TestUtils.assertEquals(2.0, csc.doubleValue(0, 1));
        TestUtils.assertEquals(3.0, csc.doubleValue(1, 1));
        TestUtils.assertEquals(4.0, csc.doubleValue(1, 2));
        TestUtils.assertEquals(5.0, csc.doubleValue(2, 2));
        TestUtils.assertEquals(6.0, csc.doubleValue(2, 3));
        TestUtils.assertEquals(7.0, csc.doubleValue(3, 0));
        TestUtils.assertEquals(8.0, csc.doubleValue(3, 3));

        // Verify zeros
        TestUtils.assertEquals(0.0, csc.doubleValue(0, 2));
        TestUtils.assertEquals(0.0, csc.doubleValue(0, 3));
        TestUtils.assertEquals(0.0, csc.doubleValue(1, 0));
        TestUtils.assertEquals(0.0, csc.doubleValue(1, 3));
        TestUtils.assertEquals(0.0, csc.doubleValue(2, 0));
        TestUtils.assertEquals(0.0, csc.doubleValue(2, 1));
        TestUtils.assertEquals(0.0, csc.doubleValue(3, 1));
        TestUtils.assertEquals(0.0, csc.doubleValue(3, 2));

        // Additional checks: RowsSupplier, ColumnsSupplier, round-trip
        RowsSupplier<Double> rows = R064Store.FACTORY.makeRowsSupplier(matrix.getColDim());
        rows.addRows(matrix.getRowDim());
        for (int i = 0; i < matrix.getRowDim(); i++) {
            for (int j = 0; j < matrix.getColDim(); j++) {
                rows.set(i, j, matrix.doubleValue(i, j));
            }
        }
        ColumnsSupplier<Double> cols = R064Store.FACTORY.makeColumnsSupplier(matrix.getRowDim());
        cols.addColumns(matrix.getColDim());
        for (int i = 0; i < matrix.getRowDim(); i++) {
            for (int j = 0; j < matrix.getColDim(); j++) {
                cols.set(i, j, matrix.doubleValue(i, j));
            }
        }
        R064CSC cscRows = rows.toCSC();
        R064CSC cscCols = cols.toCSC();
        TestUtils.assertEquals(csc, cscRows, ACCURACY);
        TestUtils.assertEquals(csc, cscCols, ACCURACY);
        TestUtils.assertEquals(cscRows, cscCols, ACCURACY);
        // Round-trip CSC -> CSR -> CSC
        R064CSR csr = csc.toCSR();
        R064CSC csc2 = csr.toCSC();
        TestUtils.assertEquals(csc, csc2, ACCURACY);
    }

    @Test
    public void testR064LSCToCSRConversion() {
        // Create a sparse matrix in LSC format
        SparseStore<Double> matrix = SparseStore.R064.make(4, 4);
        matrix.set(0, 0, 1.0);
        matrix.set(0, 1, 2.0);
        matrix.set(1, 1, 3.0);
        matrix.set(1, 2, 4.0);
        matrix.set(2, 2, 5.0);
        matrix.set(2, 3, 6.0);
        matrix.set(3, 0, 7.0);
        matrix.set(3, 3, 8.0);

        // Convert to CSR format
        R064CSR csr = matrix.toCSR();

        // Verify dimensions
        TestUtils.assertEquals(4, csr.getRowDim());
        TestUtils.assertEquals(4, csr.getColDim());

        // Verify values
        TestUtils.assertEquals(1.0, csr.doubleValue(0, 0));
        TestUtils.assertEquals(2.0, csr.doubleValue(0, 1));
        TestUtils.assertEquals(3.0, csr.doubleValue(1, 1));
        TestUtils.assertEquals(4.0, csr.doubleValue(1, 2));
        TestUtils.assertEquals(5.0, csr.doubleValue(2, 2));
        TestUtils.assertEquals(6.0, csr.doubleValue(2, 3));
        TestUtils.assertEquals(7.0, csr.doubleValue(3, 0));
        TestUtils.assertEquals(8.0, csr.doubleValue(3, 3));

        // Verify zeros
        TestUtils.assertEquals(0.0, csr.doubleValue(0, 2));
        TestUtils.assertEquals(0.0, csr.doubleValue(0, 3));
        TestUtils.assertEquals(0.0, csr.doubleValue(1, 0));
        TestUtils.assertEquals(0.0, csr.doubleValue(1, 3));
        TestUtils.assertEquals(0.0, csr.doubleValue(2, 0));
        TestUtils.assertEquals(0.0, csr.doubleValue(2, 1));
        TestUtils.assertEquals(0.0, csr.doubleValue(3, 1));
        TestUtils.assertEquals(0.0, csr.doubleValue(3, 2));

        // Additional checks: RowsSupplier, ColumnsSupplier, round-trip
        RowsSupplier<Double> rows = R064Store.FACTORY.makeRowsSupplier(matrix.getColDim());
        rows.addRows(matrix.getRowDim());
        for (int i = 0; i < matrix.getRowDim(); i++) {
            for (int j = 0; j < matrix.getColDim(); j++) {
                rows.set(i, j, matrix.doubleValue(i, j));
            }
        }
        ColumnsSupplier<Double> cols = R064Store.FACTORY.makeColumnsSupplier(matrix.getRowDim());
        cols.addColumns(matrix.getColDim());
        for (int i = 0; i < matrix.getRowDim(); i++) {
            for (int j = 0; j < matrix.getColDim(); j++) {
                cols.set(i, j, matrix.doubleValue(i, j));
            }
        }
        R064CSR csrRows = rows.toCSR();
        R064CSR csrCols = cols.toCSR();
        TestUtils.assertEquals(csr, csrRows, ACCURACY);
        TestUtils.assertEquals(csr, csrCols, ACCURACY);
        TestUtils.assertEquals(csrRows, csrCols, ACCURACY);
        // Round-trip CSR -> CSC -> CSR
        R064CSC csc = csr.toCSC();
        R064CSR csr2 = csc.toCSR();
        TestUtils.assertEquals(csr, csr2, ACCURACY);
    }

    @Test
    public void testR064LSRToCSCConversion() {
        // Create a sparse matrix in LSR format
        SparseStore<Double> matrix = SparseStore.R064.make(4, 4);
        matrix.set(0, 0, 1.0);
        matrix.set(0, 1, 2.0);
        matrix.set(1, 1, 3.0);
        matrix.set(1, 2, 4.0);
        matrix.set(2, 2, 5.0);
        matrix.set(2, 3, 6.0);
        matrix.set(3, 0, 7.0);
        matrix.set(3, 3, 8.0);

        // Convert to CSC format
        R064CSC csc = matrix.toCSC();

        // Verify dimensions
        TestUtils.assertEquals(4, csc.getRowDim());
        TestUtils.assertEquals(4, csc.getColDim());

        // Verify values
        TestUtils.assertEquals(1.0, csc.doubleValue(0, 0));
        TestUtils.assertEquals(2.0, csc.doubleValue(0, 1));
        TestUtils.assertEquals(3.0, csc.doubleValue(1, 1));
        TestUtils.assertEquals(4.0, csc.doubleValue(1, 2));
        TestUtils.assertEquals(5.0, csc.doubleValue(2, 2));
        TestUtils.assertEquals(6.0, csc.doubleValue(2, 3));
        TestUtils.assertEquals(7.0, csc.doubleValue(3, 0));
        TestUtils.assertEquals(8.0, csc.doubleValue(3, 3));

        // Verify zeros
        TestUtils.assertEquals(0.0, csc.doubleValue(0, 2));
        TestUtils.assertEquals(0.0, csc.doubleValue(0, 3));
        TestUtils.assertEquals(0.0, csc.doubleValue(1, 0));
        TestUtils.assertEquals(0.0, csc.doubleValue(1, 3));
        TestUtils.assertEquals(0.0, csc.doubleValue(2, 0));
        TestUtils.assertEquals(0.0, csc.doubleValue(2, 1));
        TestUtils.assertEquals(0.0, csc.doubleValue(3, 1));
        TestUtils.assertEquals(0.0, csc.doubleValue(3, 2));

        // Additional checks: RowsSupplier, ColumnsSupplier, round-trip
        RowsSupplier<Double> rows = R064Store.FACTORY.makeRowsSupplier(matrix.getColDim());
        rows.addRows(matrix.getRowDim());
        for (int i = 0; i < matrix.getRowDim(); i++) {
            for (int j = 0; j < matrix.getColDim(); j++) {
                rows.set(i, j, matrix.doubleValue(i, j));
            }
        }
        ColumnsSupplier<Double> cols = R064Store.FACTORY.makeColumnsSupplier(matrix.getRowDim());
        cols.addColumns(matrix.getColDim());
        for (int i = 0; i < matrix.getRowDim(); i++) {
            for (int j = 0; j < matrix.getColDim(); j++) {
                cols.set(i, j, matrix.doubleValue(i, j));
            }
        }
        R064CSC cscRows = rows.toCSC();
        R064CSC cscCols = cols.toCSC();
        TestUtils.assertEquals(csc, cscRows, ACCURACY);
        TestUtils.assertEquals(csc, cscCols, ACCURACY);
        TestUtils.assertEquals(cscRows, cscCols, ACCURACY);
        // Round-trip CSC -> CSR -> CSC
        R064CSR csr = csc.toCSR();
        R064CSC csc2 = csr.toCSC();
        TestUtils.assertEquals(csc, csc2, ACCURACY);
    }

    @Test
    public void testR064LSRToCSRConversion() {
        // Create a sparse matrix in LSR format
        SparseStore<Double> matrix = SparseStore.R064.make(4, 4);
        matrix.set(0, 0, 1.0);
        matrix.set(0, 1, 2.0);
        matrix.set(1, 1, 3.0);
        matrix.set(1, 2, 4.0);
        matrix.set(2, 2, 5.0);
        matrix.set(2, 3, 6.0);
        matrix.set(3, 0, 7.0);
        matrix.set(3, 3, 8.0);

        // Convert to CSR format
        R064CSR csr = matrix.toCSR();

        // Verify dimensions
        TestUtils.assertEquals(4, csr.getRowDim());
        TestUtils.assertEquals(4, csr.getColDim());

        // Verify values
        TestUtils.assertEquals(1.0, csr.doubleValue(0, 0));
        TestUtils.assertEquals(2.0, csr.doubleValue(0, 1));
        TestUtils.assertEquals(3.0, csr.doubleValue(1, 1));
        TestUtils.assertEquals(4.0, csr.doubleValue(1, 2));
        TestUtils.assertEquals(5.0, csr.doubleValue(2, 2));
        TestUtils.assertEquals(6.0, csr.doubleValue(2, 3));
        TestUtils.assertEquals(7.0, csr.doubleValue(3, 0));
        TestUtils.assertEquals(8.0, csr.doubleValue(3, 3));

        // Verify zeros
        TestUtils.assertEquals(0.0, csr.doubleValue(0, 2));
        TestUtils.assertEquals(0.0, csr.doubleValue(0, 3));
        TestUtils.assertEquals(0.0, csr.doubleValue(1, 0));
        TestUtils.assertEquals(0.0, csr.doubleValue(1, 3));
        TestUtils.assertEquals(0.0, csr.doubleValue(2, 0));
        TestUtils.assertEquals(0.0, csr.doubleValue(2, 1));
        TestUtils.assertEquals(0.0, csr.doubleValue(3, 1));
        TestUtils.assertEquals(0.0, csr.doubleValue(3, 2));

        // Additional checks: RowsSupplier, ColumnsSupplier, round-trip
        RowsSupplier<Double> rows = R064Store.FACTORY.makeRowsSupplier(matrix.getColDim());
        rows.addRows(matrix.getRowDim());
        for (int i = 0; i < matrix.getRowDim(); i++) {
            for (int j = 0; j < matrix.getColDim(); j++) {
                rows.set(i, j, matrix.doubleValue(i, j));
            }
        }
        ColumnsSupplier<Double> cols = R064Store.FACTORY.makeColumnsSupplier(matrix.getRowDim());
        cols.addColumns(matrix.getColDim());
        for (int i = 0; i < matrix.getRowDim(); i++) {
            for (int j = 0; j < matrix.getColDim(); j++) {
                cols.set(i, j, matrix.doubleValue(i, j));
            }
        }
        R064CSR csrRows = rows.toCSR();
        R064CSR csrCols = cols.toCSR();
        TestUtils.assertEquals(csr, csrRows, ACCURACY);
        TestUtils.assertEquals(csr, csrCols, ACCURACY);
        TestUtils.assertEquals(csrRows, csrCols, ACCURACY);
        // Round-trip CSR -> CSC -> CSR
        R064CSC csc = csr.toCSC();
        R064CSR csr2 = csc.toCSR();
        TestUtils.assertEquals(csr, csr2, ACCURACY);
    }

    @Test
    public void testRandom5x5() {

        R064Store matrix = R064Store.FACTORY.makeFilled(5, 5, Uniform.standard());

        SparseLU decomp = SparseLUTest.doTestDecomposition(matrix);
    }

    /**
     * Tall and wide matrices: [L] is unit lower triangular (rows x rank) and [U] upper triangular (rank x
     * columns).
     */
    @Test
    public void testRectangular() {

        Random random = new Random(42L);

        for (int[] shape : new int[][] { { 7, 4 }, { 4, 7 } }) {

            R064Store matrix = R064Store.FACTORY.make(shape[0], shape[1]);
            for (int i = 0; i < shape[0]; i++) {
                for (int j = 0; j < shape[1]; j++) {
                    if (random.nextDouble() < 0.6) {
                        matrix.set(i, j, random.nextDouble() - 0.5);
                    }
                }
            }

            SparseLU decomposition = SparseLUTest.doTestDecomposition(matrix);

            MatrixStore<Double> mtrxL = decomposition.getL();
            MatrixStore<Double> mtrxU = decomposition.getU();
            TestUtils.assertEquals(4, mtrxL.getColDim());
            TestUtils.assertEquals(4, mtrxU.getRowDim());
            for (int i = 0; i < mtrxL.getRowDim(); i++) {
                for (int j = i; j < mtrxL.getColDim(); j++) {
                    TestUtils.assertEquals(i == j ? ONE : ZERO, mtrxL.doubleValue(i, j));
                }
            }
            for (int i = 0; i < mtrxU.getRowDim(); i++) {
                for (int j = 0; j < i; j++) {
                    TestUtils.assertEquals(ZERO, mtrxU.doubleValue(i, j));
                }
            }

            LU<Double> reference = LU.R064.decompose(matrix);
            TestUtils.assertEquals(reference.getRank(), decomposition.getRank());
        }
    }

    /**
     * Several right hand sides are solved column by column, also for a 1x1 matrix (where a 1 x k right hand
     * side is not a row vector).
     */
    @Test
    public void testSeveralRightHandSides() {

        SparseLU decomp = new SparseLU();

        decomp.decompose(R064Store.FACTORY.rows(new double[][] { { 2.0 } }));
        MatrixStore<Double> solution = decomp.getSolution(R064Store.FACTORY.rows(new double[][] { { 4.0, 6.0 } }));
        TestUtils.assertEquals(R064Store.FACTORY.rows(new double[][] { { 2.0, 3.0 } }), solution);

        R064Store body = R064Store.FACTORY.rows(new double[][] { { 4.0, 1.0, 0.0 }, { 1.0, 3.0, 1.0 }, { 0.0, 1.0, 2.0 } });
        R064Store rhs = R064Store.FACTORY.rows(new double[][] { { 1.0, 0.0 }, { 2.0, 1.0 }, { 3.0, -1.0 } });
        decomp.decompose(body);
        TestUtils.assertEquals(rhs, body.multiply(decomp.getSolution(rhs)), ACCURACY);
    }

    @Test
    public void testSimple2x2() throws RecoverableCondition {

        // Create a simple 2x2 matrix
        SparseStore<Double> matrix = SparseStore.R064.make(2, 2);
        matrix.set(0, 0, 4.0);
        matrix.set(0, 1, 3.0);
        matrix.set(1, 0, 6.0);
        matrix.set(1, 1, 3.0);

        SparseLU decomp = SparseLUTest.doTestDecomposition(matrix);

        // Verify L is unit lower triangular
        TestUtils.assertEquals(1.0, decomp.getL().doubleValue(0, 0));
        TestUtils.assertEquals(0.0, decomp.getL().doubleValue(0, 1));
        TestUtils.assertEquals(1.0, decomp.getL().doubleValue(1, 1));

        // Verify U is upper triangular
        TestUtils.assertEquals(0.0, decomp.getU().doubleValue(1, 0));

        // Create permutation matrix P
        PhysicalStore<Double> P = R064Store.FACTORY.make(2, 2);
        P.set(0, decomp.getPivotOrder()[0], 1.0);
        P.set(1, decomp.getPivotOrder()[1], 1.0);

        // Verify PA = LU
        MatrixStore<Double> PA = P.multiply(matrix);
        MatrixStore<Double> LU = decomp.getL().multiply(decomp.getU());

        if (DEBUG) {
            BasicLogger.debugMatrix("PA", PA);
            BasicLogger.debugMatrix("LU", LU);
        }

        TestUtils.assertEquals(PA, LU);

        // Also verify that solving works
        PhysicalStore<Double> rhs = R064Store.FACTORY.make(2, 1);
        rhs.set(0, 0, 1.0);
        rhs.set(1, 0, 2.0);

        MatrixStore<Double> solution = decomp.solve(matrix, rhs);

        // Verify Ax = b
        MatrixStore<Double> computed = matrix.multiply(solution);
        TestUtils.assertEquals(rhs, computed);
    }

    @Test
    public void testSimple3x3() throws RecoverableCondition {

        // Create a 3x3 matrix that requires pivoting
        SparseStore<Double> matrix = SparseStore.R064.make(3, 3);

        // Set values to force pivoting:
        // 1 2 3
        // 4 5 6
        // 7 8 9
        matrix.set(0, 0, 1.0);
        matrix.set(0, 1, 2.0);
        matrix.set(0, 2, 3.0);
        matrix.set(1, 0, 4.0);
        matrix.set(1, 1, 5.0);
        matrix.set(1, 2, 6.0);
        matrix.set(2, 0, 7.0);
        matrix.set(2, 1, 8.0);
        matrix.set(2, 2, 9.0);

        SparseLU decomp = SparseLUTest.doTestDecomposition(matrix);

        // Create permutation matrix P
        R064Store P = R064Store.FACTORY.make(3, 3);
        for (int i = 0; i < 3; i++) {
            P.set(i, decomp.getPivotOrder()[i], 1.0);
        }

        // Verify PA = LU
        MatrixStore<Double> PA = P.multiply(matrix);
        MatrixStore<Double> LU = decomp.getL().multiply(decomp.getU());

        if (DEBUG) {
            BasicLogger.debugMatrix("PA", PA);
            BasicLogger.debugMatrix("LU", LU);
        }

        TestUtils.assertEquals(PA, LU);

        // Verify L is unit lower triangular
        for (int i = 0; i < 3; i++) {
            TestUtils.assertEquals(1.0, decomp.getL().doubleValue(i, i));
            for (int j = i + 1; j < 3; j++) {
                TestUtils.assertEquals(0.0, decomp.getL().doubleValue(i, j));
            }
        }

        // Verify U is upper triangular
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < i; j++) {
                TestUtils.assertEquals(0.0, decomp.getU().doubleValue(i, j));
            }
        }

        // Verify rank and solvability
        TestUtils.assertEquals(2, decomp.getRank());
        TestUtils.assertFalse(decomp.isSolvable());
    }

    @Test
    public void testSingleElementMatrixConversions() {
        // Test LSR to CSC/CSR
        SparseStore<Double> lsrMatrix = SparseStore.R064.make(3, 3);
        lsrMatrix.set(1, 1, 42.0);

        R064CSC lsrToCsc = lsrMatrix.toCSC();
        R064CSR lsrToCsr = lsrMatrix.toCSR();

        TestUtils.assertEquals(42.0, lsrToCsc.doubleValue(1, 1));
        TestUtils.assertEquals(42.0, lsrToCsr.doubleValue(1, 1));

        // Test LSC to CSC/CSR
        SparseStore<Double> lscMatrix = SparseStore.R064.make(3, 3);
        lscMatrix.set(1, 1, 42.0);

        R064CSC lscToCsc = lscMatrix.toCSC();
        R064CSR lscToCsr = lscMatrix.toCSR();

        TestUtils.assertEquals(42.0, lscToCsc.doubleValue(1, 1));
        TestUtils.assertEquals(42.0, lscToCsr.doubleValue(1, 1));
    }

    @Test
    public void testSingularMatrix() {

        // Create a singular matrix
        SparseStore<Double> matrix = SparseStore.R064.make(3, 3);
        matrix.set(0, 0, 1.0);
        matrix.set(0, 1, 2.0);
        matrix.set(0, 2, 3.0);
        matrix.set(1, 0, 2.0);
        matrix.set(1, 1, 4.0);
        matrix.set(1, 2, 6.0); // Row 1 = 2 * Row 0
        matrix.set(2, 0, 7.0);
        matrix.set(2, 1, 8.0);
        matrix.set(2, 2, 9.0);

        SparseLU decomp = SparseLUTest.doTestDecomposition(matrix);

        TestUtils.assertFalse(decomp.isSolvable());
    }

    @Test
    public void testSparse4x4() {

        // Create a sparse matrix with known pattern
        SparseStore<Double> matrix = SparseStore.R064.make(4, 4);
        matrix.set(0, 0, 1.0);
        matrix.set(1, 1, 2.0);
        matrix.set(2, 2, 3.0);
        matrix.set(3, 3, 4.0);
        matrix.set(1, 0, 0.5);
        matrix.set(2, 1, 0.5);
        matrix.set(3, 2, 0.5);

        SparseLU decomp = SparseLUTest.doTestDecomposition(matrix);

        // Verify L is unit lower triangular
        for (int i = 0; i < 4; i++) {
            TestUtils.assertEquals(1.0, decomp.getL().doubleValue(i, i));
            for (int j = i + 1; j < 4; j++) {
                TestUtils.assertEquals(ZERO, decomp.getL().doubleValue(i, j));
            }
        }

        // Verify decomposition via reconstruct
        TestUtils.assertEquals(matrix, decomp.reconstruct());
    }

    /**
     * Test to reproduce update problem encountered with afiro.mps
     */
    @Test
    public void testUpdateAfiro() {

        UpdateSequence sequence = DecompositionUpdateTest.makeUpdateAfiro();

        // Perform initial LU decomposition
        PhysicalStore<Double> matrix = sequence.matrix;
        LU<Double> decomposition = LU.newSparseR064();
        decomposition.decompose(matrix);

        MatrixStore<Double> rhs = sequence.rhs();

        DecompositionUpdateTest.doTestTran(matrix, decomposition, rhs);

        for (KeyedPrimitive<MatrixStore<Double>> update : sequence.updates) {

            int columnIndex = update.intValue();
            MatrixStore<Double> newColumn = update.left();

            matrix.fillColumn(columnIndex, newColumn);

            if (decomposition.updateColumn(columnIndex, newColumn)) {
                DecompositionUpdateTest.doTestTran(matrix, decomposition, rhs);
            } else {
                break;
            }
        }
    }

    /**
     * Test to reproduce update problem encountered with afiro.mps
     */
    @Test
    public void testUpdateAfiro2() {

        UpdateSequence sequence = DecompositionUpdateTest.makeUpdateAfiro2();

        // Perform initial LU decomposition
        PhysicalStore<Double> matrix = sequence.matrix;
        LU<Double> decomposition = LU.newSparseR064();
        decomposition.decompose(matrix);

        MatrixStore<Double> rhs = sequence.rhs();

        DecompositionUpdateTest.doTestTran(matrix, decomposition, rhs);

        for (KeyedPrimitive<MatrixStore<Double>> update : sequence.updates) {

            int columnIndex = update.intValue();
            MatrixStore<Double> newColumn = update.left();

            matrix.fillColumn(columnIndex, newColumn);

            decomposition.updateColumn(columnIndex, newColumn);

            DecompositionUpdateTest.doTestTran(matrix, decomposition, rhs);
        }
    }

    /**
     * An update can not repair a rank deficient factorisation. Here the update itself succeeds (the new pivot
     * is significant), but the matrix is still singular, so updateColumn returns false, as specified by
     * {@link MatrixDecomposition.Updatable}.
     */
    @Test
    public void testUpdateRankDeficient() {

        SparseLU decomp = new SparseLU();
        decomp.decompose(R064Store.FACTORY.rows(new double[][] { { 0.0, 1.0, 2.0 }, { 0.0, 3.0, 1.0 }, { 0.0, 1.0, 1.0 } }));
        TestUtils.assertFalse(decomp.isSolvable());

        TestUtils.assertFalse(decomp.updateColumn(1, R064Store.FACTORY.rows(new double[][] { { 1.0 }, { 0.0 }, { 2.0 } })));
        TestUtils.assertFalse(decomp.isSolvable());
        TestUtils.assertEquals(2, decomp.getRank());
    }

}
