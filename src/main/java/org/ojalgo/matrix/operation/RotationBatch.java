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

import org.ojalgo.concurrent.DivideAndConquer;
import org.ojalgo.concurrent.Parallelism;

/**
 * Collects plane rotations, and applies many of them at a time to the columns of a matrix: to {@link #ROWS}
 * rows at a time, copied to arrays of their own, and with the rows split over several threads when there is a
 * lot to do, see {@link #THRESHOLD}. The matrix is not up to date until after {@link #flush()}.
 * <p>
 * The rotations are those of {@link STEQR} or {@link BDSQR}: they come in sweeps, each rotation of two
 * adjacent columns, one column further on than the one before it. Two sweeps are done together, two rotations
 * of each in every pass over the rows. A rotation of columns that are not adjacent is applied directly, after
 * those collected before it.
 */
final class RotationBatch implements RotateColumns {

    private static final DivideAndConquer.Divider DIVIDER = Parallelism.CORES.newDivider();
    /**
     * The largest number of rotations to collect before they are applied.
     */
    private static final int LARGEST_CAPACITY = 262_144;
    /**
     * The number of rows to apply all the rotations to, before the next rows.
     */
    private static final int ROWS = 64;
    /**
     * The rows of the matrix are split over several threads when there are more rotations, times the number
     * of rows, than this cubed. Each part then gets more than half of that.
     */
    static int THRESHOLD = 60;

    /**
     * One rotation, of the columns 0 and 1.
     */
    private static void rotate1(final int m, final double[] col0, final double[] col1, final double cos, final double sin) {
        for (int i = 0; i < m; i++) {
            double old0 = col0[i];
            double old1 = col1[i];
            col0[i] = GEMM.JVM.fma(-sin, old1, cos * old0);
            col1[i] = GEMM.JVM.fma(sin, old0, cos * old1);
        }
    }

    /**
     * Two rotations: of the columns 1 and 2 (A), and then 0 and 1 (B).
     */
    private static void rotate2(final int m, final double[] col0, final double[] col1, final double[] col2, final double cosA, final double sinA,
            final double cosB, final double sinB) {
        for (int i = 0; i < m; i++) {
            double old0 = col0[i];
            double old1 = col1[i];
            double old2 = col2[i];
            double tmp1 = GEMM.JVM.fma(-sinA, old2, cosA * old1);
            col0[i] = GEMM.JVM.fma(-sinB, tmp1, cosB * old0);
            col1[i] = GEMM.JVM.fma(sinB, old0, cosB * tmp1);
            col2[i] = GEMM.JVM.fma(sinA, old1, cosA * old2);
        }
    }

    /**
     * Four rotations, two each of two sweeps: of the columns 1 and 2 (A), 0 and 1 (B), and then 2 and 3 (C),
     * 1 and 2 (D).
     */
    private static void rotate4(final int m, final double[] col0, final double[] col1, final double[] col2, final double[] col3, final double cosA,
            final double sinA, final double cosB, final double sinB, final double cosC, final double sinC, final double cosD, final double sinD) {
        for (int i = 0; i < m; i++) {
            double old0 = col0[i];
            double old1 = col1[i];
            double old2 = col2[i];
            double old3 = col3[i];
            double tmpA1 = GEMM.JVM.fma(-sinA, old2, cosA * old1);
            double tmpA2 = GEMM.JVM.fma(sinA, old1, cosA * old2);
            double tmpB1 = GEMM.JVM.fma(sinB, old0, cosB * tmpA1);
            double tmpC2 = GEMM.JVM.fma(-sinC, old3, cosC * tmpA2);
            col0[i] = GEMM.JVM.fma(-sinB, tmpA1, cosB * old0);
            col1[i] = GEMM.JVM.fma(-sinD, tmpC2, cosD * tmpB1);
            col2[i] = GEMM.JVM.fma(sinD, tmpB1, cosD * tmpC2);
            col3[i] = GEMM.JVM.fma(sinC, tmpA2, cosC * old3);
        }
    }

    private final double[] myA;
    private final boolean myAscending;
    private final double[] myCos;
    private int myCount = 0;
    /**
     * Negative when the columns are in reverse order
     */
    private final int myLDA;
    private final int[] myLow;
    private final int myM;
    private final int myN;
    private final int myOffsetA;
    private final double[] mySin;

    /**
     * @param ascending The order of the columns of the rotations within a sweep: with false they descend, and
     *                  the rotations are of the columns low and high = low + 1 (as by {@link STEQR}); with
     *                  true they ascend, and high = low - 1 (as by {@link BDSQR}). The columns are then
     *                  referred to in reverse order internally, which makes the two cases the same.
     */
    RotationBatch(final int m, final int n, final double[] a, final int offsetA, final int lda, final boolean ascending) {
        super();
        myM = m;
        myN = n;
        myA = a;
        myAscending = ascending;
        myOffsetA = ascending ? offsetA + (n - 1) * lda : offsetA;
        myLDA = ascending ? -lda : lda;
        int capacity = (int) Math.min(LARGEST_CAPACITY, 2L * n * n);
        myLow = new int[capacity];
        myCos = new double[capacity];
        mySin = new double[capacity];
    }

    @Override
    public void rotateColumns(final int low, final int high, final double cos, final double sin) {

        int first = myAscending ? myN - 1 - low : low;
        int second = myAscending ? myN - 1 - high : high;

        if (second != first + 1) {
            this.flush();
            this.rotate(first, second, cos, sin);
            return;
        }

        if (myCount == myLow.length) {
            this.flush();
        }
        myLow[myCount] = first;
        myCos[myCount] = cos;
        mySin[myCount] = sin;
        myCount++;
    }

    /**
     * Applies the rotations to the rows from (inclusive) to (exclusive) of the columns first to last.
     */
    private void apply(final int from, final int to, final int first, final int last) {

        int rows = Math.min(ROWS, to - from);

        double[][] columns = new double[last + 1][];
        for (int j = first; j <= last; j++) {
            columns[j] = new double[rows];
        }

        for (int row = from; row < to; row += rows) {

            int m = Math.min(rows, to - row);

            for (int j = first; j <= last; j++) {
                System.arraycopy(myA, myOffsetA + row + j * myLDA, columns[j], 0, m);
            }

            int sweep1 = 0;
            while (sweep1 < myCount) {
                int sweep2 = this.endOfSweep(sweep1);
                if (sweep2 < myCount) {
                    int limit = this.endOfSweep(sweep2);
                    this.apply(m, columns, sweep1, sweep2, limit);
                    sweep1 = limit;
                } else {
                    this.apply(m, columns, sweep1, sweep2);
                    sweep1 = sweep2;
                }
            }

            for (int j = first; j <= last; j++) {
                System.arraycopy(columns[j], 0, myA, myOffsetA + row + j * myLDA, m);
            }
        }
    }

    /**
     * Applies (part of) one sweep: the rotations from (inclusive) to (exclusive).
     */
    private void apply(final int m, final double[][] columns, final int from, final int to) {
        int r = from;
        for (; r + 1 < to; r += 2) {
            int low = myLow[r + 1];
            RotationBatch.rotate2(m, columns[low], columns[low + 1], columns[low + 2], myCos[r], mySin[r], myCos[r + 1], mySin[r + 1]);
        }
        if (r < to) {
            int low = myLow[r];
            RotationBatch.rotate1(m, columns[low], columns[low + 1], myCos[r], mySin[r]);
        }
    }

    /**
     * Applies two sweeps: the rotations from sweep1 to sweep2, and then from sweep2 to limit. A rotation of
     * the second sweep can be done as soon as those of the first have passed its columns.
     */
    private void apply(final int m, final double[][] columns, final int sweep1, final int sweep2, final int limit) {

        int r1 = sweep1;
        int r2 = sweep2;

        // Those of the second sweep that don't share any column with the first
        while (r2 < limit && myLow[r2] > myLow[sweep1] + 1) {
            r2++;
        }
        this.apply(m, columns, sweep2, r2);

        if (r2 < limit) {

            // The first sweep, until it is 1 column ahead of the second
            while (r1 < sweep2 && myLow[r1] >= myLow[r2]) {
                r1++;
            }
            this.apply(m, columns, sweep1, r1);

            for (; r1 + 1 < sweep2 && r2 + 1 < limit; r1 += 2, r2 += 2) {
                int low = myLow[r1 + 1];
                RotationBatch.rotate4(m, columns[low], columns[low + 1], columns[low + 2], columns[low + 3], myCos[r1], mySin[r1], myCos[r1 + 1], mySin[r1 + 1],
                        myCos[r2], mySin[r2], myCos[r2 + 1], mySin[r2 + 1]);
            }
        }

        this.apply(m, columns, r1, sweep2);
        this.apply(m, columns, r2, limit);
    }

    /**
     * The index after the last rotation of the sweep that starts at this index.
     */
    private int endOfSweep(final int start) {
        int end = start + 1;
        while (end < myCount && myLow[end] == myLow[end - 1] - 1) {
            end++;
        }
        return end;
    }

    /**
     * Applies one rotation, of any two columns, to all the rows.
     */
    private void rotate(final int first, final int second, final double cos, final double sin) {
        int col1 = myOffsetA + first * myLDA;
        int col2 = myOffsetA + second * myLDA;
        for (int i = 0; i < myM; i++) {
            double old1 = myA[col1 + i];
            double old2 = myA[col2 + i];
            myA[col1 + i] = cos * old1 - sin * old2;
            myA[col2 + i] = cos * old2 + sin * old1;
        }
    }

    /**
     * Applies the rotations collected since the last time.
     */
    void flush() {

        if (myCount == 0) {
            return;
        }

        int min = myLow[0];
        int max = myLow[0];
        for (int r = 1; r < myCount; r++) {
            min = Math.min(min, myLow[r]);
            max = Math.max(max, myLow[r]);
        }
        int first = min;
        int last = max + 1;

        int chunk = MatrixOperation.chunk(THRESHOLD, myCount);
        if (myM > chunk) {
            DIVIDER.threshold(chunk).divide(0, myM, (from, to) -> this.apply(from, to, first, last));
        } else {
            this.apply(0, myM, first, last);
        }

        myCount = 0;
    }

}
