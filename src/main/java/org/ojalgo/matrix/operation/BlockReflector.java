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
package org.ojalgo.matrix.operation;

import static org.ojalgo.function.constant.PrimitiveMath.NEG;
import static org.ojalgo.function.constant.PrimitiveMath.ONE;
import static org.ojalgo.function.constant.PrimitiveMath.ZERO;

import java.util.Arrays;

import org.ojalgo.concurrent.DivideAndConquer;
import org.ojalgo.concurrent.Parallelism;

/**
 * LAPACK {@code ?larft} and {@code ?larfb}: applies several of the reflectors of {@link GEQRF} at a time, as
 * one block:
 *
 * <pre>{@code
 * H(1) * H(2) * ... * H(k) = I - V * T * V^T
 * }</pre>
 *
 * The columns of V are the reflectors, and T is upper triangular. {@link #set} makes V and T from k
 * reflectors, and {@link #apply} then multiplies a matrix by the block, or its transpose, from the left. The
 * columns of that matrix are split over several threads when there is a lot to do, see {@link #THRESHOLD}.
 * <p>
 * It's pure Java. Everything it calls is pure Java as well.
 */
final class BlockReflector {

    private static final DivideAndConquer.Divider DIVIDER = Parallelism.CORES.newDivider();
    /**
     * The block size when there are many reflectors: each block is then itself made with blocks of
     * {@link #SMALL_SIZE}.
     */
    private static final int LARGE_SIZE = 32;
    /**
     * Blocks of {@link #LARGE_SIZE} are used when there are more reflectors than this, and as long as more
     * than half of this remain.
     */
    private static final int LARGE_THRESHOLD = 130;
    /**
     * With this few reflectors left there are no more blocks.
     */
    private static final int MIN_COLUMNS = 6;
    /**
     * With this few rows left there are no more blocks.
     */
    private static final int MIN_ROWS = 18;
    private static final int SMALL_SIZE = 4;
    /**
     * The columns of the matrix to multiply are split over several threads when the number of multiply-adds
     * is larger than this cubed. Each part then gets more than half of that.
     */
    static int THRESHOLD = 64;

    /**
     * W := T*W, or T<sup>T</sup>*W, for {@link #SMALL_SIZE} rows and n columns.
     */
    private static void multiplyT(final boolean transpose, final double[] t, final double[] w, final int n) {

        double t00 = t[0];
        double t01 = t[4], t11 = t[5];
        double t02 = t[8], t12 = t[9], t22 = t[10];
        double t03 = t[12], t13 = t[13], t23 = t[14], t33 = t[15];

        for (int j = 0, limit = SMALL_SIZE * n; j < limit; j += SMALL_SIZE) {

            double w0 = w[j], w1 = w[j + 1], w2 = w[j + 2], w3 = w[j + 3];

            if (transpose) {
                w[j] = t00 * w0;
                w[j + 1] = t01 * w0 + t11 * w1;
                w[j + 2] = t02 * w0 + t12 * w1 + t22 * w2;
                w[j + 3] = t03 * w0 + t13 * w1 + t23 * w2 + t33 * w3;
            } else {
                w[j] = t00 * w0 + t01 * w1 + t02 * w2 + t03 * w3;
                w[j + 1] = t11 * w1 + t12 * w2 + t13 * w3;
                w[j + 2] = t22 * w2 + t23 * w3;
                w[j + 3] = t33 * w3;
            }
        }
    }

    /**
     * Whether the next {@code size} reflectors should be a block, when that is the block size and this is
     * what remains of the rows and the reflectors.
     */
    static boolean isWorthwhile(final int size, final int rows, final int reflectors) {
        if (size == LARGE_SIZE) {
            return reflectors > LARGE_THRESHOLD / 2;
        } else {
            return reflectors > MIN_COLUMNS && rows > MIN_ROWS;
        }
    }

    /**
     * The block size to use for that many reflectors.
     */
    static int size(final int reflectors) {
        return reflectors > LARGE_THRESHOLD ? LARGE_SIZE : SMALL_SIZE;
    }

    private int myRows = 0;
    private final int mySize;
    private final double[] myT;
    private final double[] myV;
    private final double[] myWork;

    /**
     * @param size    The number of reflectors in a block, see {@link #size(int)}
     * @param rows    The largest number of rows
     * @param columns The largest number of columns to multiply
     */
    BlockReflector(final int size, final int rows, final int columns) {
        super();
        mySize = size;
        myV = new double[rows * size];
        myT = new double[size * size];
        myWork = new double[this.sizeOfWork(Math.max(size, columns))];
    }

    private void applyColumns(final boolean transpose, final double[] c, final int offsetC, final int ldc, final int n, final double[] work) {

        if (mySize == SMALL_SIZE) {

            int n4 = n - n % 4;

            GEMM.JVM.invokeTN(SMALL_SIZE, 0, n4, myRows, ONE, myV, 0, myRows, c, offsetC, ldc, ZERO, work, 0, SMALL_SIZE);
            for (int j = n4; j < n; j++) {
                GEMV.JVM.invokeT(myRows, SMALL_SIZE, ONE, myV, 0, myRows, c, offsetC + j * ldc, 1, ZERO, work, j * SMALL_SIZE, 1);
            }

            BlockReflector.multiplyT(transpose, myT, work, n);

            GEMM.JVM.invokeNN(myRows, 0, n, SMALL_SIZE, NEG, myV, 0, myRows, work, 0, SMALL_SIZE, ONE, c, offsetC, ldc);

        } else {

            int offsetTW = mySize * n;

            GEMM.JVM.invokeColumns(true, false, mySize, 0, n, myRows, ONE, myV, 0, myRows, c, offsetC, ldc, ZERO, work, 0, mySize);
            GEMM.JVM.invokeColumns(transpose, false, mySize, 0, n, mySize, ONE, myT, 0, mySize, work, 0, mySize, ZERO, work, offsetTW, mySize);
            GEMM.JVM.invokeColumns(false, false, myRows, 0, n, mySize, NEG, myV, 0, myRows, work, offsetTW, mySize, ONE, c, offsetC, ldc);
        }
    }

    private int sizeOfWork(final int columns) {
        return mySize == SMALL_SIZE ? mySize * columns : 2 * mySize * columns;
    }

    /**
     * C := (I - V*T*V<sup>T</sup>)*C, or with T<sup>T</sup> if {@code transpose} is true – the product of the
     * reflectors in reverse order. C has as many rows as the reflectors, and n columns.
     */
    void apply(final boolean transpose, final double[] c, final int offsetC, final int ldc, final int n) {

        int chunk = MatrixOperation.chunk(THRESHOLD, 2.0 * mySize, myRows);

        if (n > chunk) {
            DIVIDER.threshold(chunk).divide(0, n,
                    (first, limit) -> this.applyColumns(transpose, c, offsetC + first * ldc, ldc, limit - first, new double[this.sizeOfWork(limit - first)]));
        } else {
            this.applyColumns(transpose, c, offsetC, ldc, n, myWork);
        }
    }

    /**
     * The next block: the reflectors are stored below the diagonal of the first columns of A, which has this
     * many rows, and their tau from {@code offsetTau}.
     */
    void set(final int rows, final double[] a, final int offsetA, final int lda, final double[] tau, final int offsetTau) {

        myRows = rows;

        for (int j = 0; j < mySize; j++) {
            int column = j * rows;
            Arrays.fill(myV, column, column + j, ZERO);
            myV[column + j] = ONE;
            System.arraycopy(a, offsetA + j + 1 + j * lda, myV, column + j + 1, rows - j - 1);
        }

        // V^T*V
        if (mySize == SMALL_SIZE) {
            GEMM.JVM.invokeTN(mySize, 0, mySize, rows, ONE, myV, 0, rows, myV, 0, rows, ZERO, myWork, 0, mySize);
        } else {
            GEMM.JVM.invoke(true, false, mySize, mySize, rows, ONE, myV, 0, rows, myV, 0, rows, ZERO, myWork, 0, mySize);
        }

        for (int j = 0; j < mySize; j++) {
            int column = j * mySize;
            double beta = tau[offsetTau + j];
            for (int i = 0; i < j; i++) {
                double sum = ZERO;
                for (int c = i; c < j; c++) {
                    sum += myT[i + c * mySize] * myWork[c + column];
                }
                myT[i + column] = -beta * sum;
            }
            myT[j + column] = beta;
        }
    }

}
