package org.ojalgo.optimisation.linear;

import java.util.Arrays;

import org.ojalgo.array.DensityTrackingArray;
import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.matrix.store.R064CSC;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.matrix.transformation.InvertibleFactor;

/**
 * Maintains a factored representation of the basis inverse (B^-1) for the revised simplex method. On each
 * pivot the representation is updated to reflect the column exchange, avoiding a full re-inversion.
 * <p>
 * Implementations:
 * <ul>
 * <li>{@link SparseDecomposition} — sparse LU ({@link org.ojalgo.matrix.decomposition.SparseLU}: triangular
 * pass plus Markowitz kernel) with Forrest-Tomlin updates. The default.
 * <li>{@link DenseDecomposition} — dense LU.
 * <li>{@link ProductFormInverse} — accumulates elementary column operations (eta vectors).
 * </ul>
 * The constraint matrix is given as its structural part only. A column index from {@code matrix.getColDim()}
 * on is a logical variable: {@code matrix.getColDim() + i} is the unit column with a 1 in row i (as with
 * {@link org.ojalgo.matrix.decomposition.SparseLU#factor(R064CSC, int[])}).
 *
 * @see RevisedStore
 */
interface BasisRepresentation extends InvertibleFactor<Double> {

    /**
     * The basis matrix, the selected columns (see {@link #supplyColumn(R064CSC, int, double[])}), as a dense
     * store.
     */
    static R064Store basis(final R064CSC matrix, final int[] included) {

        int dim = matrix.getRowDim();
        R064Store retVal = R064Store.FACTORY.make(dim, included.length);
        double[] column = new double[dim];

        for (int p = 0; p < included.length; p++) {
            BasisRepresentation.supplyColumn(matrix, included[p], column);
            System.arraycopy(column, 0, retVal.data, p * dim, dim);
        }

        return retVal;
    }

    /**
     * @param dim The number of rows of the constraint matrix (the basis dimension)
     */
    static BasisRepresentation newInstance(final int dim) {
        return new SparseDecomposition(dim);
    }

    /**
     * Column {@code column} of the constraint matrix into a dense target (reset first): a column of the
     * matrix, or, from {@code matrix.getColDim()} on, the unit column of a logical variable.
     */
    static void supplyColumn(final R064CSC matrix, final int column, final double[] target) {
        int nbColumns = matrix.getColDim();
        if (column < nbColumns) {
            matrix.supplyTo(column, target);
        } else {
            Arrays.fill(target, PrimitiveMath.ZERO);
            target[column - nbColumns] = PrimitiveMath.ONE;
        }
    }

    /**
     * BTRAN of the unit vector for a basis position: the row of the basis inverse corresponding to the
     * variable about to leave the basis. Implementations that can reuse partial results in the following
     * {@link #update(R064CSC, int[], int, int)} may retain them.
     *
     * @param position The basis position
     * @param result   Overwritten with the result, indexed by row
     */
    default void btranUnit(final int position, final DensityTrackingArray result) {
        double[] values = result.values;
        Arrays.fill(values, PrimitiveMath.ZERO);
        values[position] = PrimitiveMath.ONE;
        this.btran(values);
        result.reindex();
    }

    /**
     * @return The number of incremental updates since the basis was last factorised, by
     *         {@link #reset(R064CSC, int[])} or by a refactorisation within
     *         {@link #update(R064CSC, int[], int, int)}
     */
    int countUpdates();

    /**
     * FTRAN of a column of the constraint matrix: the column about to enter the basis. Implementations that
     * can reuse partial results in the following {@link #update(R064CSC, int[], int, int)} may retain them.
     *
     * @param matrix The structural part of the constraint matrix in CSC format
     * @param column The column index in the constraint matrix, from {@code matrix.getColDim()} on a logical
     *               variable
     * @param result Overwritten with the result, indexed by basis position
     */
    default void ftranColumn(final R064CSC matrix, final int column, final DensityTrackingArray result) {
        double[] values = result.values;
        BasisRepresentation.supplyColumn(matrix, column, values);
        this.ftran(values);
        result.reindex();
    }

    /**
     * When the factorisation is singular, see {@link #isSingular()}: the basis positions of the columns that
     * make it so, each paired with a row. Replacing the column at each such position with the unit column of
     * its row (a logical variable) gives a basis that is no longer singular for that reason. The default
     * knows of none.
     *
     * @param positions Receives the basis positions, length at least the basis dimension
     * @param rows      Receives the rows, length at least the basis dimension
     * @return The number of pairs, the number of elements set in each array
     */
    default int getDeficiency(final int[] positions, final int[] rows) {
        return 0;
    }

    /**
     * @return true if the current factorisation is (numerically) singular, by the implementation's own
     *         criteria. Then solves with it are meaningless. The default is false.
     */
    default boolean isSingular() {
        return false;
    }

    /**
     * Factorise the basis formed by selecting columns from the constraint matrix. Until this has been called
     * there is an implicit assumption that the basis is the identity matrix.
     *
     * @param matrix   The structural part of the constraint matrix in CSC format
     * @param included The column indices that form the basis, from {@code matrix.getColDim()} on logical
     *                 variables
     */
    void reset(R064CSC matrix, int[] included);

    /**
     * Update the inverse to reflect a replaced column in the basis. Implementations refactorise instead, when
     * their own criteria say so (such as the number of updates, fill-in or a small pivot). A caller that
     * wants a refactorisation for reasons of its own calls {@link #reset(R064CSC, int[])} instead.
     *
     * @param matrix      The structural part of the constraint matrix in CSC format
     * @param included    The current basis column indices (already reflecting the exchange)
     * @param exitIndex   The position within the basis that was replaced
     * @param enterColumn The column index that entered the basis, from {@code matrix.getColDim()} on a
     *                    logical variable
     * @return true if a full refactorisation was performed (rather than an incremental update)
     */
    boolean update(R064CSC matrix, int[] included, int exitIndex, int enterColumn);

}
