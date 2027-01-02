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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.array.Array1D;
import org.ojalgo.function.PrimitiveFunction;
import org.ojalgo.function.UnaryFunction;
import org.ojalgo.function.constant.ComplexMath;
import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.matrix.MatrixQ128;
import org.ojalgo.matrix.P20030422Case;
import org.ojalgo.matrix.P20030512Case;
import org.ojalgo.matrix.P20030528Case;
import org.ojalgo.matrix.P20050125Case;
import org.ojalgo.matrix.P20050827Case;
import org.ojalgo.matrix.P20061119Case;
import org.ojalgo.matrix.P20071019Case;
import org.ojalgo.matrix.store.GenericStore;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.matrix.store.RawStore;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.random.Normal;
import org.ojalgo.scalar.ComplexNumber;
import org.ojalgo.scalar.Quadruple;
import org.ojalgo.scalar.RationalNumber;
import org.ojalgo.structure.Access2D;
import org.ojalgo.type.context.NumberContext;

public class CaseSingularValue extends MatrixDecompositionTests {

    private static final SingularValue<RationalNumber> IMPL_BIG = SingularValue.Q128.make();
    private static final SingularValue<ComplexNumber> IMPL_COMPLEX = SingularValue.C128.make();
    private static final SingularValue<Double> IMPL_PRIMITIVE = new DenseSingularValue.R064();
    private static final SingularValue<Double> IMPL_RAW = new RawSingularValue();

    private static final MatrixQ128 MTRX_FAT = MatrixQ128.FACTORY.copy(TestUtils.makeRandomComplexStore(7, 9));
    private static final MatrixQ128 MTRX_SQUARE = MatrixQ128.FACTORY.copy(TestUtils.makeRandomComplexStore(8, 8));
    private static final MatrixQ128 MTRX_TALL = MatrixQ128.FACTORY.copy(TestUtils.makeRandomComplexStore(9, 7));

    static final NumberContext CNTXT_CPLX_DECOMP = NumberContext.of(3, 2);
    static final NumberContext CNTXT_CPLX_VALUES = NumberContext.of(7, 7);
    static final NumberContext CNTXT_REAL_DECOMP = NumberContext.of(3, 2);
    static final NumberContext CNTXT_REAL_VALUES = NumberContext.of(7, 10);

    private static void doTestQuadruplePrecision(final MatrixStore<Quadruple> matrix, final int rank, final boolean fullSize) {

        String message = matrix.getRowDim() + "x" + matrix.getColDim() + " rank=" + rank + " fullSize=" + fullSize;

        SingularValue<Quadruple> decomp = SingularValue.R128.make(fullSize);
        decomp.decompose(matrix);

        MatrixStore<Quadruple> mtrxU = decomp.getU();
        MatrixStore<Quadruple> mtrxS = decomp.getS();
        MatrixStore<Quadruple> mtrxV = decomp.getV();

        TestUtils.assertEquals(message, rank, decomp.getRank());
        MatrixDecompositionTests.assertQuadruple(message, matrix, mtrxU.multiply(mtrxS).multiply(mtrxV.transpose()));
        MatrixDecompositionTests.assertQuadruple(message, GenericStore.R128.makeEye(mtrxU.getColDim(), mtrxU.getColDim()), mtrxU.transpose().multiply(mtrxU));
        MatrixDecompositionTests.assertQuadruple(message, GenericStore.R128.makeEye(mtrxV.getColDim(), mtrxV.getColDim()), mtrxV.transpose().multiply(mtrxV));
        MatrixDecompositionTests.assertQuadruple(message, matrix, matrix.multiply(decomp.getSolution(matrix)));
        MatrixDecompositionTests.assertQuadruple(message, matrix, matrix.multiply(decomp.getInverse()).multiply(matrix));

        SingularValue<Quadruple> valuesOnly = SingularValue.R128.make(false);
        valuesOnly.computeValuesOnly(matrix);
        TestUtils.assertEquals(message, rank, valuesOnly.getRank());
        for (int i = 0; i < 4; i++) {
            TestUtils.assertEquals(message, 0.0, valuesOnly.getS().get(i, i).subtract(mtrxS.get(i, i)).doubleValue(), 1E-29);
        }
    }

    private static void doTestTypes(final Access2D<?> original) {

        PhysicalStore<RationalNumber> tmpBigStore = GenericStore.Q128.copy(original);
        PhysicalStore<ComplexNumber> tmpComplexStore = GenericStore.C128.copy(original);
        PhysicalStore<Double> tmpPrimitiveStore = R064Store.FACTORY.copy(original);

        IMPL_BIG.decompose(GenericStore.Q128.copy(original));
        IMPL_COMPLEX.decompose(GenericStore.C128.copy(original));
        IMPL_RAW.decompose(R064Store.FACTORY.copy(original));
        IMPL_PRIMITIVE.decompose(R064Store.FACTORY.copy(original));

        Array1D<Double> tmpBigSingularValues = IMPL_BIG.getSingularValues();
        Array1D<Double> tmpComplexSingularValues = IMPL_COMPLEX.getSingularValues();
        Array1D<Double> tmpJamaSingularValues = IMPL_RAW.getSingularValues();
        Array1D<Double> tmpDirectSingularValues = IMPL_PRIMITIVE.getSingularValues();

        UnaryFunction<Double> tmpPrimitiveRoundFunction = CNTXT_REAL_VALUES.getFunction(PrimitiveFunction.getSet());
        //        tmpBigSingularValues.modifyAll(tmpPrimitiveRoundFunction);
        //        tmpComplexSingularValues.modifyAll(tmpPrimitiveRoundFunction);
        //        tmpJamaSingularValues.modifyAll(tmpPrimitiveRoundFunction);
        //        tmpDirectSingularValues.modifyAll(tmpPrimitiveRoundFunction);

        if (MatrixDecompositionTests.DEBUG) {
            BasicLogger.debug();
            BasicLogger.debug("Big   S: {}.", tmpBigSingularValues);
            BasicLogger.debug("Cmplx S: {}.", tmpComplexSingularValues);
            BasicLogger.debug("Jama  S: {}.", tmpJamaSingularValues);
            BasicLogger.debug("Direc S: {}.", tmpDirectSingularValues);
        }

        if (MatrixDecompositionTests.DEBUG) {
            BasicLogger.debug();
            BasicLogger.debug("Big   rank: {}.", IMPL_BIG.getRank());
            BasicLogger.debug("Cmplx rank: {}.", IMPL_COMPLEX.getRank());
            BasicLogger.debug("Jama  rank: {}.", IMPL_RAW.getRank());
            BasicLogger.debug("Direc rank: {}.", IMPL_PRIMITIVE.getRank());
        }

        if (MatrixDecompositionTests.DEBUG) {
            BasicLogger.debug();
            BasicLogger.debugMatrix("Big   D", IMPL_BIG.getS());
            BasicLogger.debugMatrix("Cmplx D", IMPL_COMPLEX.getS());
            BasicLogger.debugMatrix("Jama  D", IMPL_RAW.getS());
            BasicLogger.debugMatrix("Direc D", IMPL_PRIMITIVE.getS());
        }

        if (MatrixDecompositionTests.DEBUG) {
            BasicLogger.debug();
            BasicLogger.debugMatrix("Big   Q1", IMPL_BIG.getU());
            BasicLogger.debugMatrix("Cmplx Q1", IMPL_COMPLEX.getU());
            BasicLogger.debugMatrix("Jama  Q1", IMPL_RAW.getU());
            BasicLogger.debugMatrix("Direc Q1", IMPL_PRIMITIVE.getU());
        }

        if (MatrixDecompositionTests.DEBUG) {
            BasicLogger.debug();
            BasicLogger.debugMatrix("Big   Q1 unitary", IMPL_BIG.getU().conjugate().multiply(IMPL_BIG.getU()));
            BasicLogger.debugMatrix("Cmplx Q1 unitary", IMPL_COMPLEX.getU().conjugate().multiply(IMPL_COMPLEX.getU()));
            BasicLogger.debugMatrix("Jama  Q1 unitary", IMPL_RAW.getU().conjugate().multiply(IMPL_RAW.getU()));
            BasicLogger.debugMatrix("Direc Q1 unitary", IMPL_PRIMITIVE.getU().conjugate().multiply(IMPL_PRIMITIVE.getU()));
        }

        if (MatrixDecompositionTests.DEBUG) {
            BasicLogger.debug();
            BasicLogger.debugMatrix("Big   Q2", IMPL_BIG.getV());
            BasicLogger.debugMatrix("Cmplx Q2", IMPL_COMPLEX.getV());
            BasicLogger.debugMatrix("Jama  Q2", IMPL_RAW.getV());
            BasicLogger.debugMatrix("Direc Q2", IMPL_PRIMITIVE.getV());
        }

        if (MatrixDecompositionTests.DEBUG) {
            BasicLogger.debug();
            BasicLogger.debugMatrix("Big   Q2 unitary", IMPL_BIG.getV().multiply(IMPL_BIG.getV().conjugate()));
            BasicLogger.debugMatrix("Cmplx Q2 unitary", IMPL_COMPLEX.getV().multiply(IMPL_COMPLEX.getV().conjugate()));
            BasicLogger.debugMatrix("Jama  Q2 unitary", IMPL_RAW.getV().multiply(IMPL_RAW.getV().conjugate()));
            BasicLogger.debugMatrix("Direc Q2 unitary", IMPL_PRIMITIVE.getV().multiply(IMPL_PRIMITIVE.getV().conjugate()));
        }

        tmpPrimitiveRoundFunction = CNTXT_CPLX_VALUES.getFunction(PrimitiveFunction.getSet());
        tmpBigSingularValues.modifyAll(tmpPrimitiveRoundFunction);
        tmpComplexSingularValues.modifyAll(tmpPrimitiveRoundFunction);
        tmpJamaSingularValues.modifyAll(tmpPrimitiveRoundFunction);
        tmpDirectSingularValues.modifyAll(tmpPrimitiveRoundFunction);

        TestUtils.assertEquals(tmpBigSingularValues, tmpComplexSingularValues);
        TestUtils.assertEquals(tmpComplexSingularValues, tmpJamaSingularValues);
        TestUtils.assertEquals(tmpJamaSingularValues, tmpDirectSingularValues);
        TestUtils.assertEquals(tmpDirectSingularValues, tmpBigSingularValues);

        if (MatrixDecompositionTests.DEBUG) {
            BasicLogger.debug();
            BasicLogger.debugMatrix("Big   Recreated", IMPL_BIG.reconstruct());
            BasicLogger.debugMatrix("Cmplx Recreated", IMPL_COMPLEX.reconstruct());
            BasicLogger.debugMatrix("Jama  Recreated", IMPL_RAW.reconstruct());
            BasicLogger.debugMatrix("Direc Recreated", IMPL_PRIMITIVE.reconstruct());
        }

        if (MatrixDecompositionTests.DEBUG) {
            BasicLogger.debug();
            BasicLogger.debugMatrix("Big   inverse", IMPL_BIG.getInverse());
            BasicLogger.debugMatrix("Cmplx inverse", IMPL_COMPLEX.getInverse());
            BasicLogger.debugMatrix("Jama  inverse", IMPL_RAW.getInverse());
            BasicLogger.debugMatrix("Direc inverse", IMPL_PRIMITIVE.getInverse());
        }

        TestUtils.assertEquals(tmpBigStore, IMPL_BIG, CNTXT_REAL_DECOMP);
        TestUtils.assertEquals(tmpComplexStore, IMPL_COMPLEX, CNTXT_CPLX_DECOMP); // Fails too often...
        TestUtils.assertEquals(tmpPrimitiveStore, IMPL_RAW, CNTXT_REAL_DECOMP);
        TestUtils.assertEquals(tmpPrimitiveStore, IMPL_PRIMITIVE, CNTXT_REAL_DECOMP);
    }

    @Override
    @BeforeEach
    public void minimiseAllBranchLimits() {
        TestUtils.minimiseAllBranchLimits();
    }

    @Test
    public void testBasicMatrixP20030422Case() {
        CaseSingularValue.doTestTypes(P20030422Case.getProblematic());
    }

    @Test
    public void testBasicMatrixP20030512Case() {
        CaseSingularValue.doTestTypes(P20030512Case.getProblematic());
    }

    @Test
    public void testBasicMatrixP20030528Case() {
        CaseSingularValue.doTestTypes(P20030528Case.getProblematic());
    }

    @Test
    public void testBasicMatrixP20050125Case() {
        CaseSingularValue.doTestTypes(P20050125Case.getProblematic());
    }

    @Test
    public void testBasicMatrixP20050827Case() {
        CaseSingularValue.doTestTypes(MatrixQ128.FACTORY.copy(P20050827Case.getProblematic()));
    }

    @Test
    public void testBasicMatrixP20061119Case() {
        CaseSingularValue.doTestTypes(P20061119Case.getProblematic());
    }

    @Test
    public void testBasicMatrixP20071019FatCase() {
        CaseSingularValue.doTestTypes(P20071019Case.getFatProblematic());
    }

    @Test
    public void testBasicMatrixP20071019TallCase() {
        CaseSingularValue.doTestTypes(P20071019Case.getTallProblematic());
    }

    /**
     * http://en.wikipedia.org/wiki/Singular_value_decomposition
     */
    @Test
    public void testComplexNumberVersionOfWikipediaCase() {

        PhysicalStore<Double> tmpBaseMtrx = RawStore
                .wrap(new double[][] { { 1.0, 0.0, 0.0, 0.0, 2.0 }, { 0.0, 0.0, 3.0, 0.0, 0.0 }, { 0.0, 0.0, 0.0, 0.0, 0.0 }, { 0.0, 4.0, 0.0, 0.0, 0.0 } });

        double[] data = { 4.0, 3.0, PrimitiveMath.SQRT.invoke(5.0), 0.0 };
        Array1D<Double> tmpExpectedSingularValues = Array1D.R064.copy(data);

        ComplexNumber[] tmpScales = { ComplexNumber.makePolar(1.0, 0.0), ComplexNumber.makePolar(1.0, Math.PI / 2.0),
                ComplexNumber.makePolar(1.0, -Math.PI / 2.0), ComplexNumber.makePolar(1.0, Math.PI / 4.0), ComplexNumber.makePolar(1.0, 4.0 * Math.PI / 3.0) };

        Bidiagonal<ComplexNumber> tmpBidiagonal = Bidiagonal.C128.make();
        SingularValue<ComplexNumber> tmpSVD = SingularValue.C128.make();

        for (ComplexNumber tmpScale : tmpScales) {

            PhysicalStore<ComplexNumber> tmpOriginalMtrx = GenericStore.C128.transpose(tmpBaseMtrx);
            tmpOriginalMtrx.modifyAll(ComplexMath.MULTIPLY.first(tmpScale));

            tmpBidiagonal.decompose(tmpOriginalMtrx);
            MatrixStore<ComplexNumber> tmpReconstructed = tmpBidiagonal.reconstruct();
            if (MatrixDecompositionTests.DEBUG) {
                BasicLogger.debug();
                BasicLogger.debugMatrix("Scale = {}", tmpScale);
                BasicLogger.debugMatrix("A", tmpOriginalMtrx);
                BasicLogger.debugMatrix("Q1", tmpBidiagonal.getLQ());
                BasicLogger.debugMatrix("D", tmpBidiagonal.getD());
                BasicLogger.debugMatrix("Q2", tmpBidiagonal.getRQ());
                BasicLogger.debugMatrix("Reconstructed", tmpReconstructed);
            }
            TestUtils.assertEquals(tmpOriginalMtrx, tmpReconstructed, NumberContext.of(7, 6));
        }

        for (ComplexNumber tmpScale : tmpScales) {

            if (MatrixDecompositionTests.DEBUG) {
                BasicLogger.debug();
                BasicLogger.debugMatrix("Scale = {}", tmpScale);
            }

            PhysicalStore<ComplexNumber> tmpOriginalMtrx = GenericStore.C128.copy(tmpBaseMtrx);
            tmpOriginalMtrx.modifyAll(ComplexMath.MULTIPLY.first(tmpScale));

            tmpBidiagonal.decompose(tmpOriginalMtrx.conjugate());
            tmpSVD.decompose(tmpOriginalMtrx);

            Array1D<Double> tmpActualSingularValues = tmpSVD.getSingularValues();
            if (MatrixDecompositionTests.DEBUG) {
                BasicLogger.debug("Expected = {}", tmpExpectedSingularValues);
                BasicLogger.debug("Actual = {}", tmpActualSingularValues);
            }
            TestUtils.assertEquals(tmpExpectedSingularValues, tmpActualSingularValues, NumberContext.of(7, 6));

            MatrixStore<ComplexNumber> tmpReconstructed = tmpSVD.reconstruct();
            if (MatrixDecompositionTests.DEBUG) {
                BasicLogger.debugMatrix("Original", tmpOriginalMtrx);
                BasicLogger.debugMatrix("Reconstructed", tmpReconstructed);
            }
            TestUtils.assertEquals(tmpOriginalMtrx, tmpReconstructed, NumberContext.of(7, 6));
        }

    }

    @Test
    public void testGetCovariance() {

        R064Store original = R064Store.FACTORY.makeFilled(9, 3, new Normal());

        for (SingularValue<Double> decomp : MatrixDecompositionTests.getPrimitiveSingularValue()) {

            decomp.decompose(original);

            MatrixStore<Double> covariance = decomp.getCovariance();

            decomp.decompose(original.premultiply(original.transpose()));

            MatrixStore<Double> inverse = decomp.getInverse();

            TestUtils.assertEquals(inverse, covariance);
        }

    }

    /**
     * A matrix with an element that is NaN or infinite: the singular values are NaN, and so are the inverse
     * and the solution.
     */
    @Test
    public void testNotFinite() {
        for (double value : new double[] { Double.NaN, Double.POSITIVE_INFINITY }) {
            for (double other : new double[] { 0.0, 1.0 }) {
                for (int[] size : new int[][] { { 2, 2 }, { 5, 3 }, { 3, 5 }, { 20, 20 } }) {
                    for (SingularValue<Double> decomp : MatrixDecompositionTests.getPrimitiveSingularValue()) {

                        R064Store matrix = R064Store.FACTORY.make(size[0], size[1]);
                        matrix.fillAll(other);
                        matrix.set(1, 1, value);

                        R064Store rhs = R064Store.FACTORY.make(size[0], 2);
                        rhs.fillAll(1.0);

                        TestUtils.assertTrue(decomp.computeValuesOnly(matrix));
                        TestUtils.assertTrue(Double.isNaN(decomp.getSingularValues().doubleValue(0)));

                        TestUtils.assertTrue(decomp.decompose(matrix));
                        TestUtils.assertTrue(Double.isNaN(decomp.getSingularValues().doubleValue(0)));
                        TestUtils.assertTrue(Double.isNaN(decomp.getSolution(rhs.columns(0).collect(R064Store.FACTORY)).doubleValue(0)));
                        TestUtils.assertTrue(Double.isNaN(decomp.getSolution(rhs).doubleValue(0)));
                        TestUtils.assertTrue(Double.isNaN(decomp.getInverse().doubleValue(0)));
                    }
                }
            }
        }
    }

    /**
     * https://stackoverflow.com/questions/56752647/huge-difference-between-svd-solution-output-of-commons-math3-and-ojalgo-librarie
     */
    @Test
    public void testPseudoinverseSolve() {

        double[][] olsColumns = { { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 },
                { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 },
                { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 },
                { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 },
                { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 },
                { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 },
                { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 },
                { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 },
                { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 },
                { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 }, { 1.0, 1.0 } };
        RawStore body = RawStore.wrap(olsColumns);

        double[] observationVector = { 1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0 };
        R064Store rhs = R064Store.FACTORY.column(observationVector);

        double expected = 0.0161290322580645;
        MatrixStore<Double> actual;
        MatrixStore<Double> inverse;

        for (SingularValue<Double> decomp : MatrixDecompositionTests.getPrimitiveSingularValue()) {

            decomp.reset();
            decomp.decompose(body);

            actual = decomp.getSolution(rhs);
            TestUtils.assertEquals(2, actual.count());
            TestUtils.assertEquals(expected, actual.doubleValue(0));
            TestUtils.assertEquals(expected, actual.doubleValue(1));

            decomp.reset();
            decomp.decompose(body);

            actual = decomp.getSolution(rhs, decomp.preallocate(body, rhs));
            TestUtils.assertEquals(2, actual.count());
            TestUtils.assertEquals(expected, actual.doubleValue(0));
            TestUtils.assertEquals(expected, actual.doubleValue(1));

            decomp.reset();
            decomp.decompose(body);

            inverse = decomp.getInverse();
            actual = inverse.multiply(rhs);
            TestUtils.assertEquals(2, actual.count());
            TestUtils.assertEquals(expected, actual.doubleValue(0));
            TestUtils.assertEquals(expected, actual.doubleValue(1));

            decomp.reset();
            decomp.decompose(body);

            inverse = decomp.getInverse(decomp.preallocate(body));
            actual = inverse.multiply(rhs);
            TestUtils.assertEquals(2, actual.count());
            TestUtils.assertEquals(expected, actual.doubleValue(0));
            TestUtils.assertEquals(expected, actual.doubleValue(1));
        }
    }

    /**
     * Everything returned as {@link Quadruple} has that precision, and the rank is right when some of the
     * singular values are 0.
     */
    @Test
    public void testQuadruplePrecision() {

        GenericStore<Quadruple> full = GenericStore.R128.make(6, 4);
        GenericStore<Quadruple> left = GenericStore.R128.make(6, 2);
        GenericStore<Quadruple> right = GenericStore.R128.make(2, 4);
        for (int i = 0; i < 6; i++) {
            for (int j = 0; j < 4; j++) {
                full.set(i, j, 1.0 / (1 + (i + 2 * j) % 7));
            }
            for (int j = 0; j < 2; j++) {
                left.set(i, j, 1.0 / (1 + i + 2 * j));
            }
        }
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 4; j++) {
                right.set(i, j, 1.0 / (1 + i + (2 * i + 1) * j));
            }
        }

        for (boolean fullSize : new boolean[] { false, true }) {
            CaseSingularValue.doTestQuadruplePrecision(full, 4, fullSize);
            CaseSingularValue.doTestQuadruplePrecision(full.transpose(), 4, fullSize);
            CaseSingularValue.doTestQuadruplePrecision(left.multiply(right), 2, fullSize);
            CaseSingularValue.doTestQuadruplePrecision(left.multiply(right).transpose(), 2, fullSize);
        }
    }

    @Test
    public void testRandomActuallyComplexCase() {

        PhysicalStore<ComplexNumber> tmpOriginal = TestUtils.makeRandomComplexStore(4, 4);

        SingularValue<ComplexNumber> tmpDecomposition = SingularValue.C128.make();

        tmpDecomposition.decompose(tmpOriginal);

        MatrixStore<ComplexNumber> tmpReconstructed = tmpDecomposition.reconstruct();

        if (!Access2D.equals(tmpOriginal, tmpReconstructed, NumberContext.of(7, 6))) {
            BasicLogger.error("Recreation failed for: {}", tmpDecomposition.getClass().getName());
        }
        if (!SingularValue.equals(tmpOriginal, tmpDecomposition, NumberContext.of(7, 6))) {
            BasicLogger.error("Decomposition not correct for: {}", tmpDecomposition.getClass().getName());
        }
        if (MatrixDecompositionTests.DEBUG) {
            BasicLogger.debug();
            BasicLogger.debug(tmpDecomposition.toString());
            BasicLogger.debugMatrix("Original", tmpOriginal);
            BasicLogger.debugMatrix("Q1", tmpDecomposition.getU());
            BasicLogger.debugMatrix("D", tmpDecomposition.getS());
            BasicLogger.debugMatrix("Q2", tmpDecomposition.getV());
            BasicLogger.debugMatrix("Reconstructed", tmpReconstructed);
            PhysicalStore<ComplexNumber> tmpCopy = tmpOriginal.copy();
            // tmpCopy.maxpy(ComplexNumber.NEG, tmpReconstructed);
            tmpReconstructed.axpy(-1, tmpCopy);
            BasicLogger.debugMatrix("Diff", tmpCopy);
        }

        TestUtils.assertEquals(tmpOriginal, tmpReconstructed, NumberContext.of(7, 6));
        TestUtils.assertEquals(tmpOriginal, tmpDecomposition, NumberContext.of(7, 6));

    }

    @Test
    public void testRandomFatCase() {
        CaseSingularValue.doTestTypes(MTRX_FAT);
    }

    @Test
    public void testRandomSquareCase() {
        CaseSingularValue.doTestTypes(MTRX_SQUARE);
    }

    @Test
    public void testRandomTallCase() {
        CaseSingularValue.doTestTypes(MTRX_TALL);
    }

    @Test
    public void testRecreationFat() {

        PhysicalStore<Double> tmpOriginal = R064Store.FACTORY.copy(MTRX_FAT);

        this.testRecreation(tmpOriginal);
    }

    @Test
    public void testRecreationSquare() {

        PhysicalStore<Double> tmpOriginal = R064Store.FACTORY.copy(MTRX_SQUARE);

        this.testRecreation(tmpOriginal);
    }

    @Test
    public void testRecreationTall() {

        PhysicalStore<Double> tmpOriginal = R064Store.FACTORY.copy(MTRX_TALL);

        this.testRecreation(tmpOriginal);
    }

    /**
     * A single right-hand side column, solved directly on the arrays of the factors: the same as the general
     * solution, for square, tall and fat matrices, of full rank or not, economy and full size, and with the
     * solution overwriting the right-hand side.
     */
    @Test
    public void testSolveSingleColumn() {

        NumberContext accuracy = NumberContext.of(12);

        int[][] shapes = { { 1, 1 }, { 2, 2 }, { 5, 3 }, { 3, 5 }, { 8, 8 }, { 20, 20 }, { 30, 12 }, { 12, 30 } };

        for (int[] shape : shapes) {

            int m = shape[0];
            int n = shape[1];

            for (int rank : new int[] { Math.min(m, n), (Math.min(m, n) + 1) / 2 }) {

                R064Store left = R064Store.FACTORY.makeFilled(m, rank, new Normal());
                R064Store right = R064Store.FACTORY.makeFilled(rank, n, new Normal());
                MatrixStore<Double> body = left.multiply(right);
                R064Store rhs = R064Store.FACTORY.makeFilled(m, 1, new Normal());

                for (boolean fullSize : new boolean[] { false, true }) {

                    DenseSingularValue.R064 decomp = new DenseSingularValue.R064(fullSize);
                    decomp.decompose(body);

                    String message = m + "x" + n + " rank " + rank + " full size " + fullSize;
                    TestUtils.assertEquals(message + " rank", rank, decomp.getRank());

                    // A view of rhs is not an R064Store: the general solution
                    MatrixStore<Double> expected = decomp.getSolution(rhs.limits(m, 1), decomp.preallocate(body, rhs)).copy();

                    MatrixStore<Double> actual = decomp.getSolution(rhs, decomp.preallocate(body, rhs));
                    TestUtils.assertEquals(message, expected, actual, accuracy);

                    if (m == n) {
                        R064Store inPlace = rhs.copy();
                        decomp.getSolution(inPlace, inPlace);
                        TestUtils.assertEquals(message + " in place", expected, inPlace, accuracy);
                    }

                    // Last, since the inverse is cached and then used for every solution
                    TestUtils.assertEquals(message + " pseudoinverse", decomp.getInverse().multiply(rhs), actual, accuracy);
                }
            }
        }
    }

    /**
     * {@link SingularValue.Factory#makeValuesOnly(int, int)}: for square, tall and fat matrices – also of
     * deficient rank – the singular values, and what follows from them (the contract), are the same as from a
     * full decomposition. The other factories also choose as make does.
     */
    @Test
    public void testValuesOnlyFactory() {

        NumberContext accuracy = NumberContext.of(10);

        // The typical size is not a limit – this instance is reused for all sizes and shapes
        SingularValue<Double> reused = SingularValue.R064.makeValuesOnly(10, 10);

        for (int[] shape : new int[][] { { 10, 10 }, { 30, 20 }, { 20, 30 }, { 100, 100 }, { 150, 90 } }) {

            int m = shape[0], n = shape[1];
            for (int rank : new int[] { Math.min(m, n), Math.min(m, n) / 2 }) {

                R064Store matrix = R064Store.FACTORY.makeFilled(m, rank, new Normal()).multiply(R064Store.FACTORY.makeFilled(rank, n, new Normal()))
                        .collect(R064Store.FACTORY);

                SingularValue<Double> full = SingularValue.R064.make(m, n);
                SingularValue<Double> valuesOnly = SingularValue.R064.makeValuesOnly(m, n);

                full.decompose(matrix);
                TestUtils.assertTrue(valuesOnly.computeValuesOnly(matrix));
                TestUtils.assertTrue(valuesOnly.isComputed());

                String message = m + "x" + n + " rank " + rank;
                TestUtils.assertEquals(message, full.getSingularValues(), valuesOnly.getSingularValues(), accuracy);
                double[] values = new double[Math.min(m, n)];
                valuesOnly.getSingularValues(values);
                for (int i = 0; i < values.length; i++) {
                    TestUtils.assertEquals(message, full.getSingularValues().doubleValue(i), values[i], accuracy);
                }
                TestUtils.assertEquals(message, full.getRank(), valuesOnly.getRank());
                TestUtils.assertEquals(message, full.isFullRank(), valuesOnly.isFullRank());
                TestUtils.assertEquals(message, rank == Math.min(m, n), valuesOnly.isFullRank());
                TestUtils.assertEquals(message, full.getRankThreshold(), valuesOnly.getRankThreshold(), accuracy);
                TestUtils.assertEquals(message, full.getOperatorNorm(), valuesOnly.getOperatorNorm(), accuracy);
                TestUtils.assertEquals(message, full.getFrobeniusNorm(), valuesOnly.getFrobeniusNorm(), accuracy);
                TestUtils.assertEquals(message, full.getTraceNorm(), valuesOnly.getTraceNorm(), accuracy);
                TestUtils.assertEquals(message, full.getKyFanNorm(3), valuesOnly.getKyFanNorm(3), accuracy);
                if (rank == Math.min(m, n)) {
                    TestUtils.assertEquals(message, full.getCondition(), valuesOnly.getCondition(), NumberContext.of(6));
                }

                TestUtils.assertTrue(reused.computeValuesOnly(matrix));
                TestUtils.assertEquals(message, full.getSingularValues(), reused.getSingularValues(), accuracy);
                TestUtils.assertEquals(message, full.getRank(), reused.getRank());

                valuesOnly.reset();
                TestUtils.assertFalse(valuesOnly.isComputed());
            }
        }

        TestUtils.assertEquals(SingularValue.C128.make(10, 10).getClass(), SingularValue.C128.makeValuesOnly(10, 10).getClass());
        TestUtils.assertEquals(SingularValue.R064.make(10, 10).getClass(), SingularValue.R064.makeValuesOnly(10, 10).getClass());
    }

    private void testRecreation(final PhysicalStore<Double> aMtrx) {

        SingularValue<Double>[] tmpImpls = MatrixDecompositionTests.getPrimitiveSingularValue();

        for (SingularValue<Double> tmpImpl : tmpImpls) {

            tmpImpl.decompose(aMtrx);
            final SingularValue<Double> decomposition = tmpImpl;
            MatrixStore<Double> tmpReconstructed = decomposition.reconstruct();
            if (!Access2D.equals(aMtrx, tmpReconstructed, NumberContext.of(7, 6))) {
                BasicLogger.error("Recreation failed for: {}", tmpImpl.getClass().getName());
            }
            if (!SingularValue.equals(aMtrx, tmpImpl, NumberContext.of(7, 6))) {
                BasicLogger.error("Decomposition not correct for: {}", tmpImpl.getClass().getName());
            }
            if (MatrixDecompositionTests.DEBUG) {
                BasicLogger.debug();
                BasicLogger.debug(tmpImpl.toString());
                BasicLogger.debugMatrix("Original", aMtrx);
                BasicLogger.debugMatrix("Q1", tmpImpl.getU());
                BasicLogger.debugMatrix("D", tmpImpl.getS());
                BasicLogger.debugMatrix("Q2", tmpImpl.getV());
                BasicLogger.debugMatrix("Reconstructed", tmpReconstructed);
                PhysicalStore<Double> tmpCopy = aMtrx.copy();
                // tmpCopy.maxpy(-1.0, tmpReconstructed);
                tmpReconstructed.axpy(-1, tmpCopy);
                BasicLogger.debugMatrix("Diff", tmpCopy);
            }

        }
    }

}
