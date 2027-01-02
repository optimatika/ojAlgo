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

import static org.ojalgo.function.constant.PrimitiveMath.E;
import static org.ojalgo.function.constant.PrimitiveMath.ZERO;

import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntBinaryOperator;
import java.util.function.ToLongFunction;

import org.ojalgo.ProgrammingError;
import org.ojalgo.array.BasicArray;
import org.ojalgo.array.SparseArray;
import org.ojalgo.array.SparseArray.NonzeroView;
import org.ojalgo.function.BinaryFunction;
import org.ojalgo.function.FunctionSet;
import org.ojalgo.function.UnaryFunction;
import org.ojalgo.function.VoidFunction;
import org.ojalgo.function.aggregator.Aggregator;
import org.ojalgo.function.aggregator.AggregatorFunction;
import org.ojalgo.scalar.ComplexNumber;
import org.ojalgo.scalar.Quadruple;
import org.ojalgo.scalar.Quaternion;
import org.ojalgo.scalar.RationalNumber;
import org.ojalgo.scalar.Scalar;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Access2D;
import org.ojalgo.structure.ElementView2D;
import org.ojalgo.structure.Factory2D;
import org.ojalgo.structure.Mutate1D;
import org.ojalgo.structure.Structure2D;
import org.ojalgo.type.NumberDefinition;
import org.ojalgo.type.context.NumberContext;
import org.ojalgo.type.keyvalue.EntryPair;
import org.ojalgo.type.keyvalue.EntryPair.KeyedPrimitive;
import org.ojalgo.type.math.MathType;

/**
 * A sparse matrix: only the non-zero elements are stored. Create instances with the factories {@link #R064},
 * {@link #R032}, {@link #R128}, {@link #C128}, {@link #H256} or {@link #Q128}. The number of rows times the
 * number of columns must not exceed {@link Integer#MAX_VALUE}.
 * {@snippet class = org.ojalgo.matrix.store.SparseStoreSnippets region = introduction}
 * A sparse matrix (this implementation) is not thread safe. Mutating the matrix (in particular creating
 * new/more non-zero elements) from multiple threads will result in unpredictable behaviour (even if the
 * threads update different elements). To mutate the matrix in a concurrent/multi-threaded environment you
 * need to do one of the following:
 * <ul>
 * <li>Use the {@link #synchronised()} method to create a synchronised wrapper of the matrix.
 * <li>Use the {@link Builder} to build the matrix.
 * </ul>
 */
public final class SparseStore<N extends Comparable<N>> extends FactoryStore<N> implements TransformableRegion<N>, SparseStructure2D {

    /**
     * May be a preferable way to build a sparse matrix if:
     * <ul>
     * <li>You don't know the number of nonzero elements in advance.
     * <li>Setting elements in strictly increasing column major order is not possible.
     * <li>Multiple threads are used to set elements.
     * </ul>
     * This builder uses separate/additional memory to store the elements before they are copied to the actual
     * sparse matrix. The actual sparse matrix is built when the {@link #build()} method is called.
     */
    public static final class Builder<N extends Comparable<N>> implements Factory2D.Builder<SparseStore<N>> {

        private final int myColDim;
        private final Set<KeyedPrimitive<Comparable<?>>> myElements = ConcurrentHashMap.newKeySet();
        private final PhysicalStore.Factory<N, ?> myPhysicalFactory;
        private final int myRowDim;

        Builder(final PhysicalStore.Factory<N, ?> physicalFactory, final int rowDim, final int colDim) {
            super();
            SparseStore.checkSize(rowDim, colDim);
            myPhysicalFactory = physicalFactory;
            myRowDim = rowDim;
            myColDim = colDim;
        }

        @Override
        public SparseStore<N> build() {

            SparseStore<N> retVal = new SparseStore<>(myPhysicalFactory, myRowDim, myColDim, (r, c) -> myElements.size());
            SparseArray<N> destination = retVal.getElements();

            myElements.stream().sorted().forEach(element -> destination.set(element.longValue(), element.getKey()));

            myElements.clear();

            return retVal;
        }

        @Override
        public int getColDim() {
            return myColDim;
        }

        @Override
        public int getRowDim() {
            return myRowDim;
        }

        @Override
        public void set(final int row, final int col, final double value) {
            myElements.add(EntryPair.of(Double.valueOf(value), Structure2D.index(myRowDim, row, col)));
        }

        @Override
        public void set(final long row, final long col, final Comparable<?> value) {
            myElements.add(EntryPair.of(value, Structure2D.index(myRowDim, row, col)));
        }

    }

    public static final class Factory<N extends Comparable<N>> implements Factory2D<SparseStore<N>>, Factory2D.TwoStep<SparseStore<N>, SparseStore.Builder<N>> {

        private final IntBinaryOperator myInitial;
        private final PhysicalStore.Factory<N, ?> myPhysicalFactory;

        Factory(final PhysicalStore.Factory<N, ?> physicalFactory) {
            this(physicalFactory, Math::max);
        }

        Factory(final PhysicalStore.Factory<N, ?> physicalFactory, final IntBinaryOperator initial) {
            super();
            myPhysicalFactory = physicalFactory;
            myInitial = initial;
        }

        @Override
        public SparseStore<N> copy(final Access2D<?> source) {

            if (source instanceof SparseStore) {

                SparseArray<N> elements = ((SparseStore<N>) source).getElements();

                SparseStore<N> retVal = new SparseStore<>(myPhysicalFactory, source.getRowDim(), source.getColDim(), (r, c) -> elements.countNonzeros());

                SparseArray<N> destination = retVal.getElements();

                if (myPhysicalFactory.getMathType().isPrimitive()) {
                    elements.nonzeros().stream().forEach(element -> destination.set(element.index(), element.doubleValue()));
                } else {
                    elements.nonzeros().stream().forEach(element -> destination.set(element.index(), element.get()));
                }

                return retVal;

            } else {

                return TwoStep.super.copy(source);
            }
        }

        @Override
        public FunctionSet<?> function() {
            return myPhysicalFactory.function();
        }

        @Override
        public MathType getMathType() {
            return myPhysicalFactory.getMathType();
        }

        /**
         * Specify how to calculate the initial capacity of the sparse store, based on the number of rows and
         * columns.
         */
        public Factory<N> initial(final IntBinaryOperator initial) {
            return new Factory<>(myPhysicalFactory, initial);
        }

        @Override
        public SparseStore<N> make(final int nbRows, final int nbCols) {
            return new SparseStore<>(myPhysicalFactory, nbRows, nbCols, myInitial);
        }

        @Override
        public SparseStore.Builder<N> newBuilder(final long nbRows, final long nbCols) {
            return new SparseStore.Builder<>(myPhysicalFactory, Math.toIntExact(nbRows), Math.toIntExact(nbCols));
        }

        @Override
        public Scalar.Factory<?> scalar() {
            return myPhysicalFactory.scalar();
        }

    }

    public static final SparseStore.Factory<ComplexNumber> C128 = SparseStore.factory(GenericStore.C128);
    public static final SparseStore.Factory<Quaternion> H256 = SparseStore.factory(GenericStore.H256);
    public static final SparseStore.Factory<RationalNumber> Q128 = SparseStore.factory(GenericStore.Q128);
    public static final SparseStore.Factory<Double> R032 = SparseStore.factory(R032Store.FACTORY);
    public static final SparseStore.Factory<Double> R064 = SparseStore.factory(R064Store.FACTORY);
    public static final SparseStore.Factory<Quadruple> R128 = SparseStore.factory(GenericStore.R128);

    public static <N extends Comparable<N>> SparseStore.Factory<N> factory(final PhysicalStore.Factory<N, ?> physicalFactory) {
        return new SparseStore.Factory<>(physicalFactory);
    }

    private static void checkSize(final int nbRows, final int nbCols) {
        if ((long) nbRows * nbCols > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Too large: " + nbRows + " x " + nbCols + " – rows times columns must not exceed Integer.MAX_VALUE!");
        }
    }

    private static <N extends Scalar<N>> void doGenericColumnAXPY(final SparseArray<N> elements, final long colX, final long colY, final N a,
            final TransformableRegion<N> y) {

        long structure = y.countRows();

        long first = structure * colX;
        long limit = first + structure;

        elements.visitReferenceTypeNonzerosInRange(first, limit, (index, value) -> y.add(Structure2D.row(index, structure), colY, value.multiply(a)));
    }

    private static void doPrimitiveColumnAXPY(final SparseArray<Double> elements, final long colX, final long colY, final double a,
            final TransformableRegion<Double> y) {

        long structure = y.countRows();

        long first = structure * colX;
        long limit = first + structure;

        elements.visitPrimitiveNonzerosInRange(first, limit, (index, value) -> y.add(Structure2D.row(index, structure), colY, a * value));
    }

    static <N extends Comparable<N>> void multiply(final SparseStore<N> left, final SparseStore<N> right, final TransformableRegion<N> target) {

        target.reset();

        if (left.isPrimitive()) {

            SparseArray<Double> tmpLeft = (SparseArray<Double>) left.getElements();
            TransformableRegion<Double> tmpTarget = (TransformableRegion<Double>) target;

            right.nonzeros().stream().forEach(element -> {
                SparseStore.doPrimitiveColumnAXPY(tmpLeft, element.row(), element.column(), element.doubleValue(), tmpTarget);
            });

        } else if (left.getComponentType().isAssignableFrom(ComplexNumber.class)) {

            SparseArray<ComplexNumber> tmpLeft = (SparseArray<ComplexNumber>) left.getElements();
            SparseStore<ComplexNumber> tmpRight = (SparseStore<ComplexNumber>) right;
            TransformableRegion<ComplexNumber> tmpTarget = (TransformableRegion<ComplexNumber>) target;

            tmpRight.nonzeros().stream().forEach(element -> {
                SparseStore.doGenericColumnAXPY(tmpLeft, element.row(), element.column(), element.get(), tmpTarget);
            });

        } else if (left.getComponentType().isAssignableFrom(RationalNumber.class)) {

            SparseArray<RationalNumber> tmpLeft = (SparseArray<RationalNumber>) left.getElements();
            SparseStore<RationalNumber> tmpRight = (SparseStore<RationalNumber>) right;
            TransformableRegion<RationalNumber> tmpTarget = (TransformableRegion<RationalNumber>) target;

            tmpRight.nonzeros().stream().forEach(element -> {
                SparseStore.doGenericColumnAXPY(tmpLeft, element.row(), element.column(), element.get(), tmpTarget);
            });

        } else if (left.getComponentType().isAssignableFrom(Quaternion.class)) {

            SparseArray<Quaternion> tmpLeft = (SparseArray<Quaternion>) left.getElements();
            SparseStore<Quaternion> tmpRight = (SparseStore<Quaternion>) right;
            TransformableRegion<Quaternion> tmpTarget = (TransformableRegion<Quaternion>) target;

            tmpRight.nonzeros().stream().forEach(element -> {
                SparseStore.doGenericColumnAXPY(tmpLeft, element.row(), element.column(), element.get(), tmpTarget);
            });

        } else {

            throw new IllegalStateException("Unsupported element type!");
        }
    }

    private final SparseArray<N> myElements;
    private final int[] myFirsts;
    private final int[] myLimits;
    private final TransformableRegion.FillByMultiplying<N> myMultiplier;

    SparseStore(final PhysicalStore.Factory<N, ?> factory, final int nbRows, final int nbCols, final IntBinaryOperator initial) {

        super(factory, nbRows, nbCols);

        SparseStore.checkSize(nbRows, nbCols);

        myElements = SparseArray.factory(factory.array()).initial(initial.applyAsInt(nbRows, nbCols)).make(this.size());
        myFirsts = new int[nbRows];
        myLimits = new int[nbRows];
        Arrays.fill(myFirsts, nbCols);
        // Arrays.fill(myLimits, 0); // Behövs inte, redan 0

        myMultiplier = Subregion2D.findMultiplier(factory.getMathType(), nbRows, nbCols);
    }

    @Override
    public void add(final int row, final int col, final double addend) {
        myElements.add(Structure2D.index(myFirsts.length, row, col), addend);
        this.updateNonZeros(row, col);
    }

    @Override
    public void add(final long row, final long col, final Comparable<?> addend) {
        myElements.add(Structure2D.index(myFirsts.length, row, col), addend);
        this.updateNonZeros(row, col);
    }

    @Override
    public void add(final long row, final long col, final double addend) {
        myElements.add(Structure2D.index(myFirsts.length, row, col), addend);
        this.updateNonZeros(row, col);
    }

    @Override
    public N aggregateColumn(final long row, final long col, final Aggregator aggregator) {

        if (aggregator != Aggregator.AVERAGE) {
            return super.aggregateColumn(row, col, aggregator);
        }

        AggregatorFunction<N> sum = this.physical().aggregator().sum();
        this.visitColumn(row, col, sum);
        return sum.toScalar().divide(this.countRows() - row).get();
    }

    @Override
    public N aggregateRow(final long row, final long col, final Aggregator aggregator) {

        if (aggregator != Aggregator.AVERAGE) {
            return super.aggregateRow(row, col, aggregator);
        }

        AggregatorFunction<N> sum = this.physical().aggregator().sum();
        this.visitRow(row, col, sum);
        return sum.toScalar().divide(this.countColumns() - col).get();
    }

    @Override
    public int countNonzeros() {
        return myElements.countNonzeros();
    }

    @Override
    public double doubleValue(final int row, final int col) {
        return myElements.doubleValue(Structure2D.index(myFirsts.length, row, col));
    }

    @Override
    public boolean equals(final Object obj) {
        if (this == obj) {
            return true;
        }
        if (!super.equals(obj) || !(obj instanceof SparseStore)) {
            return false;
        }
        SparseStore<?> other = (SparseStore<?>) obj;
        if (myElements == null) {
            if (other.myElements != null) {
                return false;
            }
        } else if (!myElements.equals(other.myElements)) {
            return false;
        }
        if (!Arrays.equals(myFirsts, other.myFirsts) || !Arrays.equals(myLimits, other.myLimits)) {
            return false;
        }
        return true;
    }

    @Override
    public void fillByMultiplying(final Access1D<N> left, final Access1D<N> right) {

        int complexity = Math.toIntExact(left.count() / this.countRows());
        if (complexity != Math.toIntExact(right.count() / this.countColumns())) {
            ProgrammingError.throwForMultiplicationNotPossible();
        }

        myMultiplier.invoke(this.synchronised(), left, complexity, right);
    }

    @Override
    public int firstInColumn(final int col) {

        long structure = myFirsts.length;

        long rangeFirst = structure * col;
        long rangeLimit = structure * (col + 1);

        long firstInRange = myElements.firstInRange(rangeFirst, rangeLimit);

        if (rangeFirst == firstInRange) {
            return 0;
        }
        return (int) (firstInRange % structure);
    }

    @Override
    public int firstInRow(final int row) {
        return myFirsts[row];
    }

    @Override
    public N get(final int row, final int col) {
        return myElements.get(Structure2D.index(myFirsts.length, row, col));
    }

    @Override
    public int hashCode() {
        int prime = 31;
        int result = super.hashCode();
        result = prime * result + (myElements == null ? 0 : myElements.hashCode());
        result = prime * result + Arrays.hashCode(myFirsts);
        return prime * result + Arrays.hashCode(myLimits);
    }

    @Override
    public long indexOfLargest() {
        return myElements.indexOfLargest();
    }

    @Override
    public int limitOfColumn(final int col) {

        long structure = myFirsts.length;

        long rangeFirst = structure * col;
        long rangeLimit = rangeFirst + structure;

        long limitOfRange = myElements.limitOfRange(rangeFirst, rangeLimit);

        if (rangeLimit == limitOfRange) {
            return (int) structure;
        }
        return (int) (limitOfRange % structure);
    }

    @Override
    public int limitOfRow(final int row) {
        return myLimits[row];
    }

    @Override
    public void modifyAll(final UnaryFunction<N> modifier) {
        long tmpLimit = this.count();
        if (this.isPrimitive()) {
            for (long i = 0L; i < tmpLimit; i++) {
                this.set(i, modifier.invoke(this.doubleValue(i)));
            }
        } else {
            for (long i = 0L; i < tmpLimit; i++) {
                this.set(i, modifier.invoke(this.get(i)));
            }
        }
    }

    @Override
    public void modifyMatching(final Access1D<N> left, final BinaryFunction<N> function) {

        long limit = Math.min(left.count(), this.count());
        boolean notModifiesZero = function.invoke(E, ZERO) == ZERO;

        if (this.isPrimitive()) {
            if (notModifiesZero) {
                for (NonzeroView<N> element : myElements.nonzeros()) {
                    element.modify(left.doubleValue(element.index()), function);
                }
            } else {
                for (long i = 0L; i < limit; i++) {
                    this.set(i, function.invoke(left.doubleValue(i), this.doubleValue(i)));
                }
            }
        } else if (notModifiesZero) {
            for (NonzeroView<N> element : myElements.nonzeros()) {
                element.modify(left.get(element.index()), function);
            }
        } else {
            for (long i = 0L; i < limit; i++) {
                this.set(i, function.invoke(left.get(i), this.get(i)));
            }
        }
    }

    @Override
    public void modifyMatching(final BinaryFunction<N> function, final Access1D<N> right) {

        long limit = Math.min(this.count(), right.count());
        boolean notModifiesZero = function.invoke(ZERO, E) == ZERO;

        if (this.isPrimitive()) {
            if (notModifiesZero) {
                for (NonzeroView<N> element : myElements.nonzeros()) {
                    element.modify(function, right.doubleValue(element.index()));
                }
            } else {
                for (long i = 0L; i < limit; i++) {
                    this.set(i, function.invoke(this.doubleValue(i), right.doubleValue(i)));
                }
            }
        } else if (notModifiesZero) {
            for (NonzeroView<N> element : myElements.nonzeros()) {
                element.modify(function, right.get(element.index()));
            }
        } else {
            for (long i = 0L; i < limit; i++) {
                this.set(i, function.invoke(this.get(i), right.get(i)));
            }
        }
    }

    @Override
    public void modifyOne(final long row, final long col, final UnaryFunction<N> modifier) {
        if (this.isPrimitive()) {
            this.set(row, col, modifier.invoke(this.doubleValue(row, col)));
        } else {
            this.set(row, col, modifier.invoke(this.get(row, col)));
        }
    }

    @Override
    public void multiply(final Access1D<N> right, final TransformableRegion<N> target) {

        if (right instanceof SparseStore<?>) {

            SparseStore.multiply(this, (SparseStore<N>) right, target);

        } else if (this.isPrimitive()) {

            long complexity = this.countColumns();
            long numberOfColumns = target.countColumns();

            target.reset();

            this.nonzeros().stream().forEach(element -> {

                long row = element.row();
                long col = element.column();
                double value = element.doubleValue();

                long first = Structure2D.firstInRow(right, col, 0L);
                long limit = Structure2D.limitOfRow(right, col, numberOfColumns);
                for (long j = first; j < limit; j++) {
                    long index = Structure2D.index(complexity, col, j);
                    double addition = value * right.doubleValue(index);
                    if (NumberContext.compare(addition, ZERO) != 0) {
                        target.add(row, j, addition);
                    }
                }
            });

        } else {

            super.multiply(right, target);
        }
    }

    @Override
    public MatrixStore<N> multiply(final double scalar) {

        SparseStore<N> retVal = new SparseStore<>(this.physical(), this.getRowDim(), this.getColDim(), (r, c) -> myElements.countNonzeros());

        if (this.isPrimitive()) {

            for (ElementView2D<N, ?> nonzero : this.nonzeros()) {
                retVal.set(nonzero.index(), nonzero.doubleValue() * scalar);
            }

        } else {

            Scalar<N> sclr = this.physical().scalar().convert(scalar);

            for (ElementView2D<N, ?> nonzero : this.nonzeros()) {
                retVal.set(nonzero.index(), sclr.multiply(nonzero.get()).get());
            }
        }

        return retVal;
    }

    @Override
    public MatrixStore<N> multiply(final MatrixStore<N> right) {

        int numberOfRows = this.getRowDim();
        int numberOfColumns = right.getColDim();

        if (right instanceof SparseStore) {

            SparseStore<N> retVal = new SparseStore<>(this.physical(), numberOfRows, numberOfColumns, (r, c) -> myElements.countNonzeros());

            SparseStore.multiply(this, (SparseStore<N>) right, retVal);

            return retVal;
        }

        PhysicalStore<N> retVal = this.physical().make(numberOfRows, numberOfColumns);

        this.multiply(right, retVal);

        return retVal;
    }

    @Override
    public MatrixStore<N> multiply(final N scalar) {

        SparseStore<N> retVal = new SparseStore<>(this.physical(), this.getRowDim(), this.getColDim(), (r, c) -> myElements.countNonzeros());

        if (this.isPrimitive()) {

            double sclr = NumberDefinition.doubleValue(scalar);

            for (ElementView2D<N, ?> nonzero : this.nonzeros()) {
                retVal.set(nonzero.index(), nonzero.doubleValue() * sclr);
            }

        } else {

            BinaryFunction<N> multiply = this.physical().function().multiply();

            for (ElementView2D<N, ?> nonzero : this.nonzeros()) {
                retVal.set(nonzero.index(), multiply.invoke(nonzero.get(), scalar));
            }
        }

        return retVal;
    }

    @Override
    public N multiplyBoth(final Access1D<N> leftAndRight) {
        // TODO Auto-generated method stub
        return super.multiplyBoth(leftAndRight);
    }

    @Override
    public ElementView2D<N, ?> nonzeros() {
        return new Access2D.ElementView<>(myElements.nonzeros(), this.countRows());
    }

    @Override
    public ElementsSupplier<N> premultiply(final Access1D<N> left) {

        int complexity = this.getRowDim();
        int nbCols = this.getColDim();
        int nbRows = Math.toIntExact(left.count() / complexity);

        if (left instanceof SparseStore<?>) {

            SparseStore<N> retVal = new SparseStore<>(this.physical(), nbRows, nbCols, (r, c) -> myElements.countNonzeros());

            SparseStore.multiply((SparseStore<N>) left, this, retVal);

            return retVal;

        } else if (!this.isPrimitive()) {

            return super.premultiply(left);

        } else {

            SparseStore<N> retVal = new SparseStore<>(this.physical(), nbRows, nbCols, (r, c) -> myElements.countNonzeros());

            this.nonzeros().stream().forEach(element -> {

                long row = element.row();
                long col = element.column();
                double value = element.doubleValue();

                long first = Structure2D.firstInColumn(left, row, 0L);
                long limit = Structure2D.limitOfColumn(left, row, nbRows);
                for (long i = first; i < limit; i++) {
                    long index = Structure2D.index(nbRows, i, row);
                    double addition = value * left.doubleValue(index);
                    if (NumberContext.compare(addition, ZERO) != 0) {
                        retVal.add(i, col, addition);
                    }
                }
            });

            return retVal;
        }
    }

    @Override
    public void reduceColumns(final Aggregator aggregator, final Mutate1D receiver) {
        if (aggregator == Aggregator.SUM) {
            this.supplySums(this.getColDim(), ElementView2D::column, receiver);
        } else {
            super.reduceColumns(aggregator, receiver);
        }
    }

    @Override
    public void reduceRows(final Aggregator aggregator, final Mutate1D receiver) {
        if (aggregator == Aggregator.SUM) {
            this.supplySums(this.getRowDim(), ElementView2D::row, receiver);
        } else {
            super.reduceRows(aggregator, receiver);
        }
    }

    @Override
    public TransformableRegion<N> regionByColumns(final int... columns) {
        return new Subregion2D.ColumnsRegion<>(this.synchronised(), myMultiplier, columns);
    }

    @Override
    public TransformableRegion<N> regionByLimits(final int rowLimit, final int columnLimit) {
        return new Subregion2D.LimitRegion<>(this.synchronised(), myMultiplier, rowLimit, columnLimit);
    }

    @Override
    public TransformableRegion<N> regionByOffsets(final int rowOffset, final int columnOffset) {
        return new Subregion2D.OffsetRegion<>(this.synchronised(), myMultiplier, rowOffset, columnOffset);
    }

    @Override
    public TransformableRegion<N> regionByRows(final int... rows) {
        return new Subregion2D.RowsRegion<>(this.synchronised(), myMultiplier, rows);
    }

    @Override
    public TransformableRegion<N> regionByTransposing() {
        return new Subregion2D.TransposedRegion<>(this.synchronised(), myMultiplier);
    }

    @Override
    public void reset() {
        myElements.reset();
        Arrays.fill(myFirsts, this.getColDim());
        Arrays.fill(myLimits, 0);
    }

    @Override
    public void set(final int row, final int col, final double value) {
        myElements.set(Structure2D.index(myFirsts.length, row, col), value);
        this.updateNonZeros(row, col);
    }

    @Override
    public void set(final long row, final long col, final Comparable<?> value) {
        myElements.set(Structure2D.index(myFirsts.length, row, col), value);
        this.updateNonZeros(row, col);
    }

    @Override
    public void supplyTo(final TransformableRegion<N> receiver) {

        receiver.reset();

        myElements.supplyNonZerosTo(receiver);
    }

    @Override
    public R064CSC toCSC() {

        int nbRows = this.getRowDim();
        int nbCols = this.getColDim();
        int nnz = myElements.countNonzeros();

        double[] values = new double[nnz];
        int[] rowIndices = new int[nnz];
        int[] colPointers = new int[nbCols + 1];

        int pos = 0;
        int currentCol = 0;
        colPointers[0] = 0;

        for (NonzeroView<N> nz : myElements.nonzeros()) {
            long index = nz.index();
            int row = Structure2D.row(index, nbRows);
            int col = Structure2D.column(index, nbRows);

            // If we've moved to a new column, fill colPointers
            while (currentCol < col) {
                colPointers[++currentCol] = pos;
            }

            values[pos] = nz.doubleValue();
            rowIndices[pos] = row;
            pos++;
        }

        // Fill remaining colPointers
        while (currentCol < nbCols) {
            colPointers[++currentCol] = pos;
        }

        return new R064CSC(nbRows, nbCols, values, rowIndices, colPointers);
    }

    @Override
    public R064CSR toCSR() {

        int nbRows = this.getRowDim();
        int nbCols = this.getColDim();

        int nnz = 0;
        // First pass: count nonzeros per row
        int[] rowCounts = new int[nbRows];
        for (ElementView2D<N, ?> element : this.nonzeros()) {
            int row = Math.toIntExact(element.row());
            rowCounts[row]++;
            nnz++;
        }
        double[] values = new double[nnz];
        int[] colIndices = new int[nnz];
        int[] rowPointers = new int[nbRows + 1];
        // Compute rowPointers
        int pos = 0;
        for (int i = 0; i < nbRows; i++) {
            rowPointers[i] = pos;
            pos += rowCounts[i];
        }
        rowPointers[nbRows] = nnz;
        // Second pass: fill values and colIndices
        int[] next = new int[nbRows];
        System.arraycopy(rowPointers, 0, next, 0, nbRows);
        for (ElementView2D<N, ?> element : this.nonzeros()) {
            int row = Math.toIntExact(element.row());
            int col = Math.toIntExact(element.column());
            double value = element.doubleValue();
            int idx = next[row]++;
            values[idx] = value;
            colIndices[idx] = col;
        }

        return new R064CSR(nbRows, nbCols, values, colIndices, rowPointers);
    }

    /**
     * All the elements that are not stored are visited as one single zero.
     */
    @Override
    public void visitColumn(final long row, final long col, final VoidFunction<N> visitor) {

        long structure = this.countRows();
        long first = Structure2D.index(structure, row, col);
        long limit = Structure2D.index(structure, 0, col + 1L);

        myElements.visitRange(first, limit, visitor);
    }

    /**
     * All the elements that are not stored are visited as one single zero.
     */
    @Override
    public void visitRow(final long row, final long col, final VoidFunction<N> visitor) {
        int counter = 0;
        if (this.isPrimitive()) {
            for (ElementView2D<N, ?> nzv : this.nonzeros()) {
                if (nzv.row() == row && nzv.column() >= col) {
                    visitor.accept(nzv.doubleValue());
                    counter++;
                }
            }
        } else {
            for (ElementView2D<N, ?> nzv : this.nonzeros()) {
                if (nzv.row() == row && nzv.column() >= col) {
                    visitor.accept(nzv.get());
                    counter++;
                }
            }
        }
        if (col + counter < this.countColumns()) {
            visitor.accept(0.0);
        }
    }

    /**
     * Sums the elements with the same (row or column) index, and sets the sums on the receiver.
     */
    private void supplySums(final int nbSums, final ToLongFunction<ElementView2D<N, ?>> index, final Mutate1D receiver) {

        long limit = Math.min(nbSums, receiver.count());

        if (this.isPrimitive()) {

            double[] sums = new double[nbSums];
            for (ElementView2D<N, ?> element : this.nonzeros()) {
                sums[(int) index.applyAsLong(element)] += element.doubleValue();
            }

            for (int i = 0; i < limit; i++) {
                receiver.set(i, sums[i]);
            }

        } else {

            BasicArray<N> sums = this.physical().array().make(nbSums);
            for (ElementView2D<N, ?> element : this.nonzeros()) {
                sums.add(index.applyAsLong(element), element.get());
            }

            for (long i = 0L; i < limit; i++) {
                receiver.set(i, sums.get(i));
            }
        }
    }

    private void updateNonZeros(final long row, final long col) {
        this.updateNonZeros((int) row, (int) col);
    }

    SparseArray<N> getElements() {
        return myElements;
    }

    void updateNonZeros(final int row, final int col) {
        myFirsts[row] = Math.min(col, myFirsts[row]);
        myLimits[row] = Math.max(col + 1, myLimits[row]);
    }

}
