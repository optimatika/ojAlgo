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
package org.ojalgo.matrix.store;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.array.ArrayR064;
import org.ojalgo.function.aggregator.Aggregator;
import org.ojalgo.function.constant.QuadrupleMath;
import org.ojalgo.matrix.store.SparseStore.Builder;
import org.ojalgo.random.Uniform;
import org.ojalgo.scalar.ComplexNumber;
import org.ojalgo.scalar.Quadruple;
import org.ojalgo.scalar.Quaternion;
import org.ojalgo.scalar.RationalNumber;
import org.ojalgo.structure.ElementView2D;
import org.ojalgo.structure.Structure2D;

public class SparseCase extends NonPhysicalTest {

    static <N extends Comparable<N>> void doTestMultiplication(final SparseStore<N> sparseA, final SparseStore<N> sparseB, final SparseStore<N> sparseC,
            final PhysicalStore.Factory<N, ?> fctory) {

        SparsePerformance.fill(sparseA);
        SparsePerformance.fill(sparseB);
        SparsePerformance.fill(sparseC);

        PhysicalStore<N> denseA = sparseA.copy();
        PhysicalStore<N> denseB = sparseB.copy();
        PhysicalStore<N> denseC = sparseC.copy();

        TestUtils.assertEquals(denseA.multiply(denseB), sparseA.multiply(sparseB));
        TestUtils.assertEquals(denseA.multiply(sparseB), sparseA.multiply(denseB));

        TestUtils.assertEquals(denseB.premultiply(denseA).collect(fctory), sparseB.premultiply(sparseA).collect(fctory));
        TestUtils.assertEquals(denseB.premultiply(sparseA).collect(fctory), sparseB.premultiply(denseA).collect(fctory));

        denseA.multiply(denseB, denseC);
        sparseA.multiply(sparseB, sparseC);
        TestUtils.assertEquals(denseC, sparseC);

        denseA.multiply(sparseB, denseC);
        sparseA.multiply(denseB, sparseC);
        TestUtils.assertEquals(denseC, sparseC);
    }

    @Override
    @BeforeEach
    public void setUp() {

        int dim = Uniform.randomInteger(1, 9);

        rationalStore = SparseStore.Q128.make(dim, dim);
        complexStore = SparseStore.C128.make(dim, dim);
        primitiveStore = SparseStore.R064.make(dim, dim);

        for (int ij = 0; ij < dim; ij++) {
            ((SparseStore<?>) rationalStore).set(ij, ij, 1.0);
            ((SparseStore<?>) complexStore).set(ij, ij, 1.0);
            ((SparseStore<?>) primitiveStore).set(ij, ij, 1.0);
        }

        numberOfRows = dim;
        numberOfColumns = dim;
    }

    @Test
    public void testAggregateAndReduce() {

        SparseStore<Double> sparse = SparseStore.R064.make(3, 4);
        sparse.set(0, 0, 1.0);
        sparse.set(0, 1, 2.0);
        sparse.set(0, 2, 3.0);
        sparse.set(2, 0, -4.0);
        sparse.set(2, 3, 5.0);

        PhysicalStore<Double> dense = R064Store.FACTORY.copy(sparse);

        for (Aggregator aggregator : Aggregator.values()) {

            TestUtils.assertEquals(dense.reduceRows(aggregator).collect(R064Store.FACTORY), sparse.reduceRows(aggregator).collect(R064Store.FACTORY));
            TestUtils.assertEquals(dense.reduceColumns(aggregator).collect(R064Store.FACTORY), sparse.reduceColumns(aggregator).collect(R064Store.FACTORY));

            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 4; j++) {
                    TestUtils.assertEquals(dense.aggregateRow(i, j, aggregator), sparse.aggregateRow(i, j, aggregator));
                    TestUtils.assertEquals(dense.aggregateColumn(i, j, aggregator), sparse.aggregateColumn(i, j, aggregator));
                }
            }
        }
    }

    @Test
    public void testBuilderAndCopy() {

        int dim = 40_000;

        Builder<Quadruple> builder = SparseStore.R128.newBuilder(dim, dim);

        builder.set(Uniform.randomInteger(dim), 0, QuadrupleMath.E);
        builder.set(0, Uniform.randomInteger(dim), QuadrupleMath.PI);

        Quadruple expected = QuadrupleMath.PI.add(QuadrupleMath.E);

        SparseStore<Quadruple> sparse1 = builder.build();

        int count = 0;
        Quadruple value = Quadruple.ZERO;

        for (ElementView2D<Quadruple, ?> element : sparse1.nonzeros()) {
            count++;
            value = value.add(element.get());
        }
        TestUtils.assertEquals(2, count);
        TestUtils.assertEquals(expected, value);

        SparseStore<Quadruple> sparse2 = SparseStore.R128.copy(sparse1);

        count = 0;
        value = Quadruple.ZERO;

        for (ElementView2D<Quadruple, ?> element : sparse2.nonzeros()) {
            count++;
            value = value.add(element.get());
        }
        TestUtils.assertEquals(2, count);
        TestUtils.assertEquals(expected, value);

        TestUtils.assertEquals(builder.getRowDim(), sparse1.getRowDim());
        TestUtils.assertEquals(sparse2.getRowDim(), sparse1.getRowDim());

        TestUtils.assertEquals(builder.getColDim(), sparse1.getColDim());
        TestUtils.assertEquals(sparse2.getColDim(), sparse1.getColDim());
    }

    @Test
    public void testIndexOfLargest() {

        SparseStore<Double> sparseStore = SparseStore.R064.make(1_000L, 1_000L);

        for (int i = 0; i < 100; i++) {
            long row = Uniform.randomInteger(1_000L);
            long col = Uniform.randomInteger(1_000L);
            sparseStore.set(row, col, Math.random());
        }

        long row = Uniform.randomInteger(1_000L);
        long col = Uniform.randomInteger(1_000L);
        sparseStore.set(row, col, -2.0);

        long expected = Structure2D.index(1_000L, row, col);
        long actual = sparseStore.indexOfLargest();
        TestUtils.assertEquals(expected, actual);
    }

    /**
     * With offsets the range of nonzero elements, in each row and column, is that of another row or column of
     * the original matrix. Each matrix is compared to a dense copy, that has no such ranges.
     */
    @Test
    public void testMultiplyOffsets() {

        int dim = 5;

        SparseStore<Double> sparse = SparseStore.R064.make(dim, dim);
        for (int i = 0; i < dim; i++) {
            sparse.set(i, dim - 1 - i, 1.0 + i);
        }
        sparse.set(dim - 1, dim - 1, 6.0);

        R064Store full = R064Store.FACTORY.makeFilled(dim, dim, Uniform.standard());

        List<MatrixStore<Double>> matrices = List.of(sparse, sparse.toCSC(), sparse.toCSR(), R064Store.FACTORY.makeIdentity(dim), full.triangular(true, false),
                full.triangular(false, false), full.hessenberg(true), full.hessenberg(false), full.tridiagonal());

        for (MatrixStore<Double> matrix : matrices) {

            R064Store dense = R064Store.FACTORY.copy(matrix);

            for (int i = 0; i < dim; i++) {
                for (int j = 0; j < dim; j++) {

                    String name = matrix.getClass().getSimpleName() + " " + i + "," + j;

                    R064Store right = R064Store.FACTORY.makeFilled(dim - j, dim, Uniform.standard());
                    TestUtils.assertEquals(name, dense.offsets(i, j).multiply(right), matrix.offsets(i, j).multiply(right));

                    R064Store left = R064Store.FACTORY.makeFilled(dim, dim - i, Uniform.standard());
                    TestUtils.assertEquals(name, left.multiply(dense.offsets(i, j)), left.multiply(matrix.offsets(i, j)));
                }
            }
        }
    }

    @Test
    public void testMultiplySparseDenseComplex() {

        SparseStore<ComplexNumber> sparseA = SparseStore.C128.make(7, 8);
        SparseStore<ComplexNumber> sparseB = SparseStore.C128.make(8, 9);
        SparseStore<ComplexNumber> sparseC = SparseStore.C128.make(7, 9);

        SparseCase.doTestMultiplication(sparseA, sparseB, sparseC, GenericStore.C128);
    }

    @Test
    public void testMultiplySparseDensePrimitive() {

        SparseStore<Double> sparseA = SparseStore.R064.make(7, 8);
        SparseStore<Double> sparseB = SparseStore.R064.make(8, 9);
        SparseStore<Double> sparseC = SparseStore.R064.make(7, 9);

        SparseCase.doTestMultiplication(sparseA, sparseB, sparseC, R064Store.FACTORY);
    }

    @Test
    public void testMultiplySparseDenseQuaternion() {

        SparseStore<Quaternion> sparseA = SparseStore.H256.make(7, 8);
        SparseStore<Quaternion> sparseB = SparseStore.H256.make(8, 9);
        SparseStore<Quaternion> sparseC = SparseStore.H256.make(7, 9);

        SparseCase.doTestMultiplication(sparseA, sparseB, sparseC, GenericStore.H256);
    }

    @Test
    public void testMultiplySparseDenseRational() {

        SparseStore<RationalNumber> sparseA = SparseStore.Q128.make(7, 8);
        SparseStore<RationalNumber> sparseB = SparseStore.Q128.make(8, 9);
        SparseStore<RationalNumber> sparseC = SparseStore.Q128.make(7, 9);

        SparseCase.doTestMultiplication(sparseA, sparseB, sparseC, GenericStore.Q128);
    }

    @Test
    public void testOneFullColumn() {

        int ind = Uniform.randomInteger(0, 10);

        SparseStore<Double> store = SparseStore.R064.make(10, 10);
        store.fillColumn(ind, 1.0);

        for (int i = 0; i < 10; i++) {
            double sum = store.aggregateRow(i, Aggregator.SUM);
            double prod = store.aggregateRow(i, Aggregator.PRODUCT);
            TestUtils.assertEquals(1.0, sum);
            TestUtils.assertEquals(0.0, prod);
        }

        for (int j = 0; j < 10; j++) {
            double sum = store.aggregateColumn(j, Aggregator.SUM);
            double prod = store.aggregateColumn(j, Aggregator.PRODUCT);
            if (j == ind) {
                TestUtils.assertEquals(10.0, sum);
                TestUtils.assertEquals(1.0, prod);
            } else {
                TestUtils.assertEquals(0.0, sum);
                TestUtils.assertEquals(0.0, prod);
            }
        }
    }

    @Test
    public void testOneFullRow() {

        int ind = Uniform.randomInteger(0, 10);

        SparseStore<Double> store = SparseStore.R064.make(10, 10);
        store.fillRow(ind, 1.0);

        for (int i = 0; i < 10; i++) {
            double sum = store.aggregateRow(i, Aggregator.SUM);
            double prod = store.aggregateRow(i, Aggregator.PRODUCT);
            if (i == ind) {
                TestUtils.assertEquals(10.0, sum);
                TestUtils.assertEquals(1.0, prod);
            } else {
                TestUtils.assertEquals(0.0, sum);
                TestUtils.assertEquals(0.0, prod);
            }
        }

        for (int j = 0; j < 10; j++) {
            double sum = store.aggregateColumn(j, Aggregator.SUM);
            double prod = store.aggregateColumn(j, Aggregator.PRODUCT);
            TestUtils.assertEquals(1.0, sum);
            TestUtils.assertEquals(0.0, prod);
        }
    }

    /**
     * The sums replace what was in the receiver, and elements that there are no sums for are left as they
     * were. The receiver doesn't have to be 2-dimensional.
     */
    @Test
    public void testReduceSumToReceiver() {

        for (SparseStore<?> sparse : List.of(SparseStore.R064.make(3, 2), SparseStore.Q128.make(3, 2))) {

            sparse.set(0, 0, 1.0);
            sparse.set(0, 1, 2.0);
            sparse.set(2, 1, 5.0);

            R064Store rowSums = R064Store.FACTORY.make(3, 1);
            rowSums.fillAll(100.0);
            sparse.reduceRows(Aggregator.SUM, rowSums);
            TestUtils.assertEquals(R064Store.FACTORY.column(3, 0, 5), rowSums);

            R064Store columnSums = R064Store.FACTORY.make(1, 2);
            columnSums.fillAll(100.0);
            sparse.reduceColumns(Aggregator.SUM, columnSums);
            TestUtils.assertEquals(R064Store.FACTORY.row(1, 7), columnSums);

            double[] larger = { 100, 100, 100, 100 };
            sparse.reduceRows(Aggregator.SUM, ArrayR064.wrap(larger));
            TestUtils.assertEquals(new double[] { 3, 0, 5, 100 }, larger);

            double[] smaller = { 100 };
            sparse.reduceColumns(Aggregator.SUM, ArrayR064.wrap(smaller));
            TestUtils.assertEquals(new double[] { 1 }, smaller);
        }
    }

}
