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

import java.io.IOException;
import java.math.MathContext;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ojalgo.RecoverableCondition;
import org.ojalgo.TestUtils;
import org.ojalgo.array.Array1D;
import org.ojalgo.array.Array2D;
import org.ojalgo.array.ArrayR064;
import org.ojalgo.function.aggregator.Aggregator;
import org.ojalgo.function.constant.PrimitiveMath;
import org.ojalgo.matrix.MatrixR064;
import org.ojalgo.matrix.P20050125Case;
import org.ojalgo.matrix.P20061119Case;
import org.ojalgo.matrix.decomposition.Eigenvalue.Eigenpair;
import org.ojalgo.matrix.decomposition.Eigenvalue.Generalisation;
import org.ojalgo.matrix.operation.SYEVD;
import org.ojalgo.matrix.store.DiagonalStore;
import org.ojalgo.matrix.store.GenericStore;
import org.ojalgo.matrix.store.MatrixStore;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.matrix.store.RawStore;
import org.ojalgo.matrix.task.SolverTask;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.random.Uniform;
import org.ojalgo.scalar.ComplexNumber;
import org.ojalgo.scalar.Quadruple;
import org.ojalgo.structure.Access1D;
import org.ojalgo.type.context.NumberContext;

/**
 * @author apete
 */
public class CaseEigenvalue extends MatrixDecompositionTests {

    static class EvD {

        DiagonalStore<?, ?> D;

        PhysicalStore<Double> V;

    }

    /**
     * Creates a square symmetric random matrix with the specified eigenvalues.
     */
    public static MatrixStore<Double> newRandom(final double... eigenvalues) {

        int dim = eigenvalues.length;

        R064Store seed = R064Store.FACTORY.makeFilled(dim, dim, Uniform.standard());
        QR<Double> qr = QR.R064.make(seed);
        qr.decompose(seed);

        MatrixStore<Double> mtrxQ = qr.getQ();

        DiagonalStore<Double, ArrayR064> mtrxD = R064Store.FACTORY.makeDiagonal(ArrayR064.wrap(eigenvalues)).get();

        return mtrxQ.multiply(mtrxD).multiply(mtrxQ.conjugate());
    }

    /**
     * The same eigenvalues, in any order: each expected one is compared with the closest actual one that
     * remains.
     */
    private static void assertSameEigenvalues(final Array1D<ComplexNumber> expected, final Array1D<ComplexNumber> actual) {

        int size = expected.size();
        TestUtils.assertEquals(size, actual.size());

        boolean[] matched = new boolean[size];

        for (int i = 0; i < size; i++) {
            ComplexNumber value = expected.get(i);
            int closest = -1;
            double distance = Double.POSITIVE_INFINITY;
            for (int j = 0; j < size; j++) {
                double d = value.subtract(actual.get(j)).norm();
                if (!matched[j] && d < distance) {
                    closest = j;
                    distance = d;
                }
            }
            matched[closest] = true;
            TestUtils.assertEquals("Eigenvalue " + i, value, actual.get(closest));
        }
    }

    private static void doTestEigenvalues(final MatrixStore<Double> matrix, final NumberContext accuracy, final double... expected) {

        TestUtils.assertEquals(expected.length, matrix.getRowDim());
        TestUtils.assertEquals(expected.length, matrix.getColDim());
        TestUtils.assertTrue(matrix.isHermitian());

        Eigenvalue<Double>[] evds = MatrixDecompositionTests.getPrimitiveEigenvalueSymmetric();
        for (Eigenvalue<Double> evd : evds) {

            evd.decompose(matrix);

            Array1D<ComplexNumber> actual = evd.getEigenvalues();

            if (DEBUG) {

                BasicLogger.debug();
                BasicLogger.debug("{}, order={}", evd.getClass(), evd.getOrder());
                BasicLogger.debug("Eigenvalues: {}", actual);
            }

            for (int i = 0; i < expected.length; i++) {
                TestUtils.assertEquals(expected[i], actual.doubleValue(i), accuracy);
                TestUtils.assertEquals(0.0, actual.get(i).i, accuracy);
            }
        }
    }

    private static void doTestEigenvaluesOfGenerated(final double... expected) {

        MatrixStore<Double> generated = CaseEigenvalue.newRandom(expected);

        CaseEigenvalue.doTestEigenvalues(generated, NumberContext.of(7), expected);
    }

    private static void doTestQuadruplePrecision(final MatrixStore<Quadruple> matrix, final int rank) {

        String message = "rank=" + rank;
        int dim = matrix.getRowDim();

        HermitianEvD.R128 decomp = new HermitianEvD.R128();
        decomp.decompose(matrix);

        MatrixStore<Quadruple> mtrxD = decomp.getD();
        MatrixStore<Quadruple> mtrxV = decomp.getV();

        TestUtils.assertEquals(message, rank, decomp.getRank());
        MatrixDecompositionTests.assertQuadruple(message, matrix, mtrxV.multiply(mtrxD).multiply(mtrxV.transpose()));
        MatrixDecompositionTests.assertQuadruple(message, matrix, decomp.getU().multiply(decomp.getS()).multiply(mtrxV.transpose()));
        MatrixDecompositionTests.assertQuadruple(message, GenericStore.R128.makeEye(dim, dim), mtrxV.transpose().multiply(mtrxV));
        MatrixDecompositionTests.assertQuadruple(message, matrix, matrix.multiply(decomp.getSolution(matrix)));
        MatrixDecompositionTests.assertQuadruple(message, matrix, matrix.multiply(decomp.getInverse()).multiply(matrix));

        HermitianEvD.R128 valuesOnly = new HermitianEvD.R128();
        valuesOnly.computeValuesOnly(matrix);
        TestUtils.assertEquals(message, rank, valuesOnly.getRank());
        MatrixDecompositionTests.assertQuadruple(message, mtrxD, valuesOnly.getD());
    }

    private static void doVerifyGeneral(final MatrixStore<Double> matrix) {

        for (Eigenvalue<Double> tmpEigenvalue : MatrixDecompositionTests.getPrimitiveEigenvalueGeneral()) {

            tmpEigenvalue.decompose(matrix);

            TestUtils.assertEquals(matrix, tmpEigenvalue, NumberContext.ofMath(MathContext.DECIMAL32));

            Array1D<ComplexNumber> tmpValues = tmpEigenvalue.getEigenvalues();

            tmpEigenvalue.computeValuesOnly(matrix);
            Array1D<ComplexNumber> tmpEigenvaluesOnly = tmpEigenvalue.getEigenvalues();
            // Unsorted, so they may come in another order
            CaseEigenvalue.assertSameEigenvalues(tmpValues, tmpEigenvaluesOnly);
        }
    }

    @Override
    @BeforeEach
    public void minimiseAllBranchLimits() {
        TestUtils.minimiseAllBranchLimits();
    }

    /**
     * Test case based on problem/example from GitHub issue 442
     *
     * @see "https://github.com/optimatika/ojAlgo/issues/442"
     */
    @Test
    public void testComplexEigenpair() {

        GenericStore<ComplexNumber> matrix = GenericStore.C128.make(2, 2);
        matrix.set(0, 0, ComplexNumber.of(6.0, 0.0));
        matrix.set(1, 0, ComplexNumber.of(-2.0, -1.0));
        matrix.set(0, 1, ComplexNumber.of(-2.0, 1.0));
        matrix.set(1, 1, ComplexNumber.of(5.0, 0.0));

        Eigenvalue<ComplexNumber> evd = Eigenvalue.C128.make(matrix, true);
        evd.decompose(matrix);

        MatrixStore<ComplexNumber> mtrxD = evd.getD();
        MatrixStore<ComplexNumber> mtrxV = evd.getV();

        List<Eigenpair> eigenpairs = evd.getEigenpairs();

        if (DEBUG) {
            BasicLogger.debugMatrix("D", mtrxD);
            BasicLogger.debugMatrix("V", mtrxV);
            for (Eigenpair eigenpair : eigenpairs) {
                BasicLogger.debug("Value: {}", eigenpair.value.toString());
                BasicLogger.debug("Vector: {}", eigenpair.vector.toString());
            }
        }

        // The eigenpairs are in descending order, [D] and [V] in the order of the decomposition
        int[] order = MatrixDecompositionTests.descending(evd, mtrxD);

        Eigenpair pair0 = eigenpairs.get(0);
        TestUtils.assertEquals(mtrxD.get(order[0], order[0]), pair0.value);
        TestUtils.assertEquals(mtrxV.get(0, order[0]), pair0.vector.get(0));
        TestUtils.assertEquals(mtrxV.get(1, order[0]), pair0.vector.get(1));

        Eigenpair pair1 = eigenpairs.get(1);
        TestUtils.assertEquals(mtrxD.get(order[1], order[1]), pair1.value);
        TestUtils.assertEquals(mtrxV.get(0, order[1]), pair1.vector.get(0));
        TestUtils.assertEquals(mtrxV.get(1, order[1]), pair1.vector.get(1));

        TestUtils.assertEquals(matrix, evd, NumberContext.of(8));
    }

    /**
     * Test case based on problem/example from GitHub issue 443
     *
     * @see "https://github.com/optimatika/ojAlgo/issues/443"
     */
    @Test
    public void testGeneralisedComplexEigenvalue() {

        GenericStore<ComplexNumber> mtrxA = GenericStore.C128.make(2, 2);
        mtrxA.set(0, 0, ComplexNumber.of(5.0, 0.0));
        mtrxA.set(1, 0, ComplexNumber.of(0.0, -3.0));
        mtrxA.set(0, 1, ComplexNumber.of(0.0, 3.0));
        mtrxA.set(1, 1, ComplexNumber.of(2.0, 0.0));

        GenericStore<ComplexNumber> mtrxB = GenericStore.C128.make(2, 2);
        mtrxB.set(0, 0, ComplexNumber.of(6.0, 0.0));
        mtrxB.set(1, 0, ComplexNumber.of(-2.0, -1.0));
        mtrxB.set(0, 1, ComplexNumber.of(-2.0, 1.0));
        mtrxB.set(1, 1, ComplexNumber.of(5.0, 0.0));

        if (DEBUG) {
            BasicLogger.debugMatrix("A", mtrxA);
            BasicLogger.debugMatrix("B", mtrxB);
        }

        Eigenvalue.Generalised<ComplexNumber> evd = Eigenvalue.C128.makeGeneralised(mtrxA, Generalisation.A_B);
        evd.decompose(mtrxA, mtrxB); // [A][V]=[B][V][D]

        MatrixStore<ComplexNumber> mtrxD = evd.getD();
        MatrixStore<ComplexNumber> mtrxV = evd.getV();

        List<Eigenpair> eigenpairs = evd.getEigenpairs();

        if (DEBUG) {
            BasicLogger.debugMatrix("D", mtrxD);
            BasicLogger.debugMatrix("V", mtrxV);
            for (Eigenpair eigenpair : eigenpairs) {
                BasicLogger.debug("Value: {}", eigenpair.value.toString());
                BasicLogger.debug("Vector: {}", eigenpair.vector.toString());
            }
        }

        // The eigenpairs are in descending order, [D] and [V] in the order of the decomposition
        int[] order = MatrixDecompositionTests.descending(evd, mtrxD);

        Eigenpair pair0 = eigenpairs.get(0);
        TestUtils.assertEquals(mtrxD.get(order[0], order[0]), pair0.value);
        TestUtils.assertEquals(mtrxV.get(0, order[0]), pair0.vector.get(0));
        TestUtils.assertEquals(mtrxV.get(1, order[0]), pair0.vector.get(1));

        Eigenpair pair1 = eigenpairs.get(1);
        TestUtils.assertEquals(mtrxD.get(order[1], order[1]), pair1.value);
        TestUtils.assertEquals(mtrxV.get(0, order[1]), pair1.vector.get(0));
        TestUtils.assertEquals(mtrxV.get(1, order[1]), pair1.vector.get(1));

        MatrixStore<ComplexNumber> left = mtrxA.multiply(mtrxV);
        MatrixStore<ComplexNumber> right = mtrxB.multiply(mtrxV).multiply(mtrxD);

        if (DEBUG) {
            BasicLogger.debugMatrix("left", left);
            BasicLogger.debugMatrix("right", right);
        }

        TestUtils.assertEquals(left, right);
    }

    @Test
    public void testGenerateRandomAllNegative() {
        CaseEigenvalue.doTestEigenvaluesOfGenerated(-10, -5, -2, -1);
    }

    @Test
    @Tag("unstable")
    public void testGenerateRandomAllPositive() {
        CaseEigenvalue.doTestEigenvaluesOfGenerated(10, 5, 2, 1);
    }

    @Test
    public void testGenerateRandomSomeNegative() {
        CaseEigenvalue.doTestEigenvaluesOfGenerated(10, 5, 2, -1);
    }

    @Test
    public void testGenerateRandomSomeZero() {
        CaseEigenvalue.doTestEigenvaluesOfGenerated(10, 5, 2, 0);
    }

    /**
     * org.ojalgo.matrix.decomposition.EvD2D.hqr2 not converging #366. Following the debugger, it is the
     * method hqr2 that get stuck in a loop
     */
    @Test
    public void testGitHUbIssue366() throws IOException {

        String path = "src/test/resources/org/ojalgo/matrix/decomposition/GitHubIssue366_Mat.txt";
        List<String> lines = Files.lines(Paths.get(path)).collect(Collectors.toList());

        R064Store problematic = R064Store.FACTORY.make(lines.size(), lines.size());

        for (int r = 0; r < lines.size(); r++) {
            String[] line_vec = lines.get(r).split(" ");
            for (int c = 0; c < line_vec.length; c++) {
                double v = Double.parseDouble(line_vec[c]);
                problematic.set(r, c, v);
            }
        }

        CaseEigenvalue.doVerifyGeneral(problematic);
    }

    /**
     * A matrix that was once reported problematic with JAMA (JAMA v1.0.3 contained a fix)
     */
    @Test
    public void testJamaProblem() throws IOException {

        RawStore problematic = RawStore.wrap(new double[][] { { 0, 0, 0, 0, 0 }, { 0, 0, 0, 0, 1 }, { 0, 0, 0, 1, 0 }, { 1, 1, 0, 0, 1 }, { 1, 0, 1, 0, 1 } });

        CaseEigenvalue.doVerifyGeneral(problematic);
    }

    @Test
    public void testP20050125Case() {

        PhysicalStore<Double> tmpOriginalMatrix = R064Store.FACTORY.copy(P20050125Case.getProblematic());

        TestUtils.assertTrue(tmpOriginalMatrix.isHermitian());

        Eigenvalue<Double>[] tmpDecomps = MatrixDecompositionTests.getPrimitiveEigenvalueSymmetric();
        for (Eigenvalue<Double> tmpDecomp : tmpDecomps) {
            tmpDecomp.decompose(tmpOriginalMatrix);
        }

        if (DEBUG) {

            BasicLogger.debug("Eigenvalues");
            for (Eigenvalue<Double> tmpDecomp : tmpDecomps) {
                BasicLogger.debug(tmpDecomp.getClass().getName() + ": " + tmpDecomp.getEigenvalues().toString());
            }

            BasicLogger.debug("D");
            for (Eigenvalue<Double> tmpDecomp : tmpDecomps) {
                BasicLogger.debug(tmpDecomp.getClass().getName() + ": " + R064Store.FACTORY.copy(tmpDecomp.getD()));
            }

            BasicLogger.debug("V");
            for (Eigenvalue<Double> tmpDecomp : tmpDecomps) {
                BasicLogger.debug(tmpDecomp.getClass().getName() + ": " + R064Store.FACTORY.copy(tmpDecomp.getV()));
            }
        }

        for (Eigenvalue<Double> tmpDecomp : tmpDecomps) {
            TestUtils.assertEquals(tmpOriginalMatrix, tmpDecomp, NumberContext.of(7, 6));
        }
    }

    @Test
    public void testP20061119Case() {

        PhysicalStore<Double> tmpOriginalMatrix = R064Store.FACTORY.copy(P20061119Case.getProblematic());

        ComplexNumber tmp00 = ComplexNumber.valueOf(26.14421883828456);
        ComplexNumber tmp11 = ComplexNumber.of(2.727890580857718, 3.6223578444417908);
        ComplexNumber tmp22 = tmp11.conjugate();
        ComplexNumber tmp33 = ComplexNumber.ZERO;
        ComplexNumber tmp44 = tmp33;

        Array1D<ComplexNumber> tmpExpectedDiagonal = Array1D.C128.copy(tmp00, tmp11, tmp22, tmp33, tmp44);
        NumberContext accuracyContext = NumberContext.of(7, 6);

        MatrixStore<Double> tmpRecreatedMatrix;

        Eigenvalue<Double> tmpDecomposition = Eigenvalue.R064.make(tmpOriginalMatrix);
        tmpDecomposition.decompose(tmpOriginalMatrix);

        Array1D<ComplexNumber> tmpEigenvalues = tmpDecomposition.getEigenvalues();
        MatrixStore<Double> tmpD = tmpDecomposition.getD();
        MatrixStore<Double> tmpV = tmpDecomposition.getV();

        if (MatrixDecompositionTests.DEBUG) {
            BasicLogger.debug("Eigenvalues = {}", tmpEigenvalues);
            BasicLogger.debugMatrix("D = {}", tmpD);
            BasicLogger.debugMatrix("V = {}", tmpV);
        }

        tmpRecreatedMatrix = tmpV.multiply(tmpDecomposition.getD()).multiply(tmpV.transpose());
        if (MatrixDecompositionTests.DEBUG) {
            BasicLogger.debugMatrix("Original = {}", tmpOriginalMatrix);
            BasicLogger.debugMatrix("Recreated = {}", tmpRecreatedMatrix);
        }
        TestUtils.assertEquals(tmpOriginalMatrix.multiply(tmpV), tmpV.multiply(tmpDecomposition.getD()), accuracyContext);

        tmpExpectedDiagonal.sortDescending();
        tmpEigenvalues.sortDescending();
        TestUtils.assertEquals(tmpExpectedDiagonal, tmpEigenvalues, accuracyContext);

        tmpDecomposition.computeValuesOnly(tmpOriginalMatrix);
        Array1D<ComplexNumber> tmpEigenvaluesOnly = tmpDecomposition.getEigenvalues();
        TestUtils.assertEquals(tmpExpectedDiagonal, tmpEigenvaluesOnly, accuracyContext);
    }

    @Test
    public void testPaulsMathNote() {

        double[][] tmpData = { { 3, -9 }, { 4, -3 } };
        RawStore tmpA = RawStore.wrap(tmpData);
        int tmpLength = tmpData.length;

        Array1D<ComplexNumber> tmpExpVals = Array1D.C128.make(2);
        tmpExpVals.set(0, ComplexNumber.of(0.0, THREE * PrimitiveMath.SQRT.invoke(THREE)));
        tmpExpVals.set(1, tmpExpVals.get(0).conjugate());

        Array2D<ComplexNumber> tmpExpVecs = Array2D.C128.make(2, 2);
        tmpExpVecs.set(0, 0, ComplexNumber.of(THREE, ZERO));
        tmpExpVecs.set(1, 0, ComplexNumber.of(ONE, -PrimitiveMath.SQRT.invoke(THREE)));
        tmpExpVecs.set(0, 1, ComplexNumber.of(THREE, ZERO));
        tmpExpVecs.set(1, 1, ComplexNumber.of(ONE, PrimitiveMath.SQRT.invoke(THREE)));

        Eigenvalue<Double> tmpEvD = Eigenvalue.R064.make(tmpA, false);
        tmpEvD.decompose(tmpA);

        MatrixStore<Double> tmpD = tmpEvD.getD();
        MatrixStore<Double> tmpV = tmpEvD.getV();

        Array1D<ComplexNumber> tmpValues = tmpEvD.getEigenvalues();
        MatrixStore<ComplexNumber> tmpVectors = tmpEvD.getEigenvectors();

        TestUtils.assertEquals(tmpExpVals, tmpValues);
        for (int j = 0; j < tmpLength; j++) {
            Array1D<ComplexNumber> tmpSliceColumn = tmpExpVecs.sliceColumn(0, j);
            Access1D<ComplexNumber> tmpActual = tmpVectors.sliceColumn(0, j);

            ComplexNumber tmpFactor = tmpActual.get(0).divide(tmpSliceColumn.get(0));

            TestUtils.assertEquals(tmpSliceColumn.get(1).multiply(tmpFactor), tmpActual.get(1));
        }

        GenericStore<ComplexNumber> tmpCmplA = GenericStore.C128.copy(tmpA);
        GenericStore<ComplexNumber> tmpCmplD = GenericStore.C128.copy(tmpD);
        GenericStore<ComplexNumber> tmpCmplV = GenericStore.C128.copy(tmpV);

        MatrixStore<ComplexNumber> tmpExp1 = tmpCmplA.multiply(tmpCmplV);
        MatrixStore<ComplexNumber> tmpAct1 = tmpCmplV.multiply(tmpCmplD);
        TestUtils.assertEquals(tmpExp1, tmpAct1);

        GenericStore<ComplexNumber> tmpComplexD = GenericStore.C128.make(tmpLength, tmpLength);
        GenericStore<ComplexNumber> tmpComplexV = GenericStore.C128.make(tmpLength, tmpLength);
        List<Eigenpair> tmpPairs = tmpEvD.getEigenpairs();
        for (int j = 0; j < tmpLength; j++) {
            Eigenpair tmpPair = tmpPairs.get(j);
            TestUtils.assertEquals(tmpValues.get(j), tmpPair.value);
            tmpComplexD.set(j, j, tmpPair.value);
            tmpComplexV.fillColumn(0, j, tmpPair.vector);
        }

        MatrixStore<ComplexNumber> tmpExp2 = tmpCmplA.multiply(tmpComplexV);
        MatrixStore<ComplexNumber> tmpAct2 = tmpComplexV.multiply(tmpComplexD);
        TestUtils.assertEquals(tmpExp2, tmpAct2);

        tmpEvD.computeValuesOnly(tmpA);
        Array1D<ComplexNumber> tmpEigenvaluesOnly = tmpEvD.getEigenvalues();
        TestUtils.assertEquals(tmpValues, tmpEigenvaluesOnly);

    }

    @Test
    public void testPrimitiveAsComplex() {

        double[][] tmpData = { { 1, 0, 3 }, { 0, 4, 1 }, { -5, 1, 0 } };
        RawStore tmpA = RawStore.wrap(tmpData);

        int tmpLength = tmpData.length;

        Eigenvalue<Double> tmpEvD = Eigenvalue.R064.make(tmpA, false);

        tmpEvD.decompose(tmpA);

        MatrixStore<Double> tmpD = tmpEvD.getD();
        MatrixStore<Double> tmpV = tmpEvD.getV();

        Array1D<ComplexNumber> tmpValues = tmpEvD.getEigenvalues();

        GenericStore<ComplexNumber> tmpCmplA = GenericStore.C128.copy(tmpA);
        GenericStore<ComplexNumber> tmpCmplD = GenericStore.C128.copy(tmpD);
        GenericStore<ComplexNumber> tmpCmplV = GenericStore.C128.copy(tmpV);

        MatrixStore<ComplexNumber> tmpExp1 = tmpCmplA.multiply(tmpCmplV);
        MatrixStore<ComplexNumber> tmpAct1 = tmpCmplV.multiply(tmpCmplD);
        TestUtils.assertEquals(tmpExp1, tmpAct1);

        GenericStore<ComplexNumber> tmpAltD = GenericStore.C128.make(tmpLength, tmpLength);
        GenericStore<ComplexNumber> tmpAltV = GenericStore.C128.make(tmpLength, tmpLength);

        List<Eigenpair> tmpPairs = tmpEvD.getEigenpairs();
        for (int j = 0; j < tmpLength; j++) {
            Eigenpair tmpPair = tmpPairs.get(j);
            TestUtils.assertEquals(tmpValues.get(j), tmpPair.value);
            tmpAltD.set(j, j, tmpPair.value);
            tmpAltV.fillColumn(0, j, tmpPair.vector);
        }

        MatrixStore<ComplexNumber> tmpExp2 = tmpCmplA.multiply(tmpAltV);
        MatrixStore<ComplexNumber> tmpAct2 = tmpAltV.multiply(tmpAltD);
        TestUtils.assertEquals(tmpExp2, tmpAct2);

        tmpEvD.computeValuesOnly(tmpA);
        Array1D<ComplexNumber> tmpEigenvaluesOnly = tmpEvD.getEigenvalues();
        TestUtils.assertEquals(tmpValues, tmpEigenvaluesOnly);
    }

    /**
     * A matrix that has been problematic for another library...
     */
    @Test
    public void testProblemFoundInTheWild() {

        RawStore matrix = RawStore.wrap(new double[][] { { 1, 0, 0 }, { 0.01, 0, -1 }, { 0.01, 1, 0 } });

        CaseEigenvalue.doVerifyGeneral(matrix);
    }

    /**
     * Everything returned as {@link Quadruple} has that precision, also when there are negative eigenvalues,
     * and the rank is right when some of the eigenvalues are 0.
     */
    @Test
    public void testQuadruplePrecision() {

        GenericStore<Quadruple> indefinite = GenericStore.R128.make(5, 5);
        GenericStore<Quadruple> factor = GenericStore.R128.make(5, 2);
        for (int i = 0; i < 5; i++) {
            for (int j = 0; j < 5; j++) {
                indefinite.set(i, j, 1.0 / (1 + i + j) - (i == j ? 0.5 : 0.0));
            }
            for (int j = 0; j < 2; j++) {
                factor.set(i, j, 1.0 / (1 + i + 2 * j));
            }
        }

        CaseEigenvalue.doTestQuadruplePrecision(indefinite, 5);
        CaseEigenvalue.doTestQuadruplePrecision(factor.multiply(factor.transpose()), 2);

        LU<Quadruple> lu = LU.R128.make();
        Eigenvalue<Quadruple> decomp = Eigenvalue.R128.make(true);
        Quadruple difference = decomp.calculateDeterminant(indefinite).subtract(lu.calculateDeterminant(indefinite));
        TestUtils.assertEquals("determinant", 0.0, difference.doubleValue(), 1E-30);
    }

    @Test
    public void testRandomGeneralisedA_B() throws RecoverableCondition {

        NumberContext accuracy = NumberContext.ofMath(MathContext.DECIMAL32);

        for (int dim = 2; dim < 10; dim++) {

            R064Store mtrxA = R064Store.FACTORY.makeSPD(dim);
            R064Store mtrxB = R064Store.FACTORY.makeSPD(dim);

            Cholesky<Double> cholesky = Cholesky.R064.make(mtrxB);
            cholesky.decompose(mtrxB);

            MatrixStore<Double> compL = cholesky.getL();
            MatrixStore<Double> compU = cholesky.getR();

            MatrixStore<Double> mtrxC = SolverTask.R064.solve(compL, SolverTask.R064.solve(compL, mtrxA).transpose());

            Eigenvalue<Double> eigenvalue = Eigenvalue.R064.make(mtrxC, true);
            eigenvalue.decompose(mtrxC);
            TestUtils.assertEquals(mtrxC, eigenvalue, accuracy);

            // The eigenvalues in the order of the columns of [V]
            Access1D<Double> values = eigenvalue.getD().sliceDiagonal();

            MatrixStore<Double> vectorsY = eigenvalue.getV();

            MatrixStore<Double> leftY = mtrxC.multiply(vectorsY);
            MatrixStore<Double> scales = leftY.onMatching(DIVIDE, vectorsY).collect(R064Store.FACTORY);
            MatrixStore<Double> averages = scales.reduceColumns(Aggregator.AVERAGE).collect(R064Store.FACTORY);
            TestUtils.assertEquals(values, averages, accuracy);

            MatrixStore<Double> vectorsZ = SolverTask.R064.solve(compU, vectorsY);

            MatrixStore<Double> leftZ = mtrxA.multiply(vectorsZ);
            MatrixStore<Double> rightZ = mtrxB.multiply(vectorsZ);
            TestUtils.assertEquals(scales, leftZ.onMatching(DIVIDE, rightZ).collect(R064Store.FACTORY), accuracy);

            Eigenvalue.Generalised<Double> generalised = Eigenvalue.R064.makeGeneralised(mtrxA);
            generalised.decompose(mtrxA, mtrxB);

            TestUtils.assertEquals(mtrxC, generalised.reconstruct(), accuracy);
            // Compared in the same order
            int[] order = MatrixDecompositionTests.descending(eigenvalue, eigenvalue.getD());
            int[] orderGeneralised = MatrixDecompositionTests.descending(generalised, generalised.getD());
            TestUtils.assertEquals(vectorsZ.columns(order), generalised.getV().columns(orderGeneralised), accuracy);
            TestUtils.assertEquals(eigenvalue.getD().rows(order).columns(order), generalised.getD().rows(orderGeneralised).columns(orderGeneralised), accuracy);
        }
    }

    @Test
    public void testRandomGeneralisedAB() throws RecoverableCondition {

        NumberContext accuracy = NumberContext.ofMath(MathContext.DECIMAL32);

        for (int dim = 2; dim < 10; dim++) {

            R064Store mtrxA = R064Store.FACTORY.makeSPD(dim);
            R064Store mtrxB = R064Store.FACTORY.makeSPD(dim);

            Cholesky<Double> cholesky = Cholesky.R064.make(mtrxB);
            cholesky.decompose(mtrxB);

            MatrixStore<Double> compL = cholesky.getL();
            MatrixStore<Double> compU = cholesky.getR();

            MatrixStore<Double> mtrxC = compL.transpose().multiply(mtrxA).multiply(compL);

            Eigenvalue<Double> eigenvalue = Eigenvalue.R064.make(mtrxC, true);
            eigenvalue.decompose(mtrxC);
            TestUtils.assertEquals(mtrxC, eigenvalue, accuracy);

            // The eigenvalues in the order of the columns of [V]
            Access1D<Double> values = eigenvalue.getD().sliceDiagonal();

            MatrixStore<Double> vectorsY = eigenvalue.getV();

            MatrixStore<Double> leftY = mtrxC.multiply(vectorsY);
            MatrixStore<Double> scales = leftY.onMatching(DIVIDE, vectorsY).collect(R064Store.FACTORY);
            MatrixStore<Double> averages = scales.reduceColumns(Aggregator.AVERAGE).collect(R064Store.FACTORY);
            TestUtils.assertEquals(values, averages, accuracy);

            MatrixStore<Double> vectorsZ = SolverTask.R064.solve(compU, vectorsY);

            MatrixStore<Double> leftZ = mtrxA.multiply(mtrxB).multiply(vectorsZ);
            MatrixStore<Double> rightZ = vectorsZ;
            TestUtils.assertEquals(scales, leftZ.onMatching(DIVIDE, rightZ).collect(R064Store.FACTORY), accuracy);

            Eigenvalue.Generalised<Double> generalised = Eigenvalue.R064.makeGeneralised(mtrxA, Generalisation.AB);
            generalised.decompose(mtrxA, mtrxB);

            if (DEBUG) {

            }

            TestUtils.assertEquals(mtrxC, generalised.reconstruct(), accuracy);
            // Compared in the same order
            int[] order = MatrixDecompositionTests.descending(eigenvalue, eigenvalue.getD());
            int[] orderGeneralised = MatrixDecompositionTests.descending(generalised, generalised.getD());
            TestUtils.assertEquals(vectorsZ.columns(order), generalised.getV().columns(orderGeneralised), accuracy);
            TestUtils.assertEquals(eigenvalue.getD().rows(order).columns(order), generalised.getD().rows(orderGeneralised).columns(orderGeneralised), accuracy);
        }
    }

    @Test
    public void testRandomGeneralisedBA() throws RecoverableCondition {

        NumberContext accuracy = NumberContext.ofMath(MathContext.DECIMAL32);

        for (int dim = 2; dim < 10; dim++) {

            R064Store mtrxA = R064Store.FACTORY.makeSPD(dim);
            R064Store mtrxB = R064Store.FACTORY.makeSPD(dim);

            Cholesky<Double> cholesky = Cholesky.R064.make(mtrxB);
            cholesky.decompose(mtrxB);

            MatrixStore<Double> compL = cholesky.getL();
            cholesky.getR();

            MatrixStore<Double> mtrxC = compL.transpose().multiply(mtrxA).multiply(compL);

            Eigenvalue<Double> eigenvalue = Eigenvalue.R064.make(mtrxC, true);
            eigenvalue.decompose(mtrxC);
            TestUtils.assertEquals(mtrxC, eigenvalue, accuracy);

            // The eigenvalues in the order of the columns of [V]
            Access1D<Double> values = eigenvalue.getD().sliceDiagonal();

            MatrixStore<Double> vectorsY = eigenvalue.getV();

            MatrixStore<Double> leftY = mtrxC.multiply(vectorsY);
            MatrixStore<Double> scales = leftY.onMatching(DIVIDE, vectorsY).collect(R064Store.FACTORY);
            MatrixStore<Double> averages = scales.reduceColumns(Aggregator.AVERAGE).collect(R064Store.FACTORY);
            TestUtils.assertEquals(values, averages, accuracy);

            MatrixStore<Double> vectorsZ = compL.multiply(vectorsY);

            MatrixStore<Double> leftZ = mtrxB.multiply(mtrxA).multiply(vectorsZ);
            MatrixStore<Double> rightZ = vectorsZ;
            TestUtils.assertEquals(scales, leftZ.onMatching(DIVIDE, rightZ).collect(R064Store.FACTORY), accuracy);

            Eigenvalue.Generalised<Double> generalised = Eigenvalue.R064.makeGeneralised(mtrxA, Generalisation.BA);
            generalised.decompose(mtrxA, mtrxB);

            TestUtils.assertEquals(mtrxC, generalised.reconstruct(), accuracy);
            // Compared in the same order
            int[] order = MatrixDecompositionTests.descending(eigenvalue, eigenvalue.getD());
            int[] orderGeneralised = MatrixDecompositionTests.descending(generalised, generalised.getD());
            TestUtils.assertEquals(vectorsZ.columns(order), generalised.getV().columns(orderGeneralised), accuracy);
            TestUtils.assertEquals(eigenvalue.getD().rows(order).columns(order), generalised.getD().rows(orderGeneralised).columns(orderGeneralised), accuracy);
        }
    }

    @Test
    public void testRandomGeneralisedUnprepared() throws RecoverableCondition {

        NumberContext accuracy = NumberContext.ofMath(MathContext.DECIMAL32);

        for (int dim = 2; dim < 10; dim++) {

            R064Store mtrxA = R064Store.FACTORY.makeSPD(dim);

            Eigenvalue<Double> eigenvalue = Eigenvalue.R064.make(mtrxA, true);
            eigenvalue.decompose(mtrxA);
            TestUtils.assertEquals(mtrxA, eigenvalue, accuracy);

            Eigenvalue.Generalised<Double> generalised = Eigenvalue.R064.makeGeneralised(mtrxA);
            generalised.decompose(mtrxA);
            TestUtils.assertEquals(mtrxA, generalised, accuracy);

            TestUtils.assertEquals(eigenvalue.reconstruct(), generalised.reconstruct(), accuracy);
            // Compared in the same order
            int[] order = MatrixDecompositionTests.descending(eigenvalue, eigenvalue.getD());
            int[] orderGeneralised = MatrixDecompositionTests.descending(generalised, generalised.getD());
            TestUtils.assertEquals(eigenvalue.getV().columns(order), generalised.getV().columns(orderGeneralised), accuracy);
            TestUtils.assertEquals(eigenvalue.getD().rows(order).columns(order), generalised.getD().rows(orderGeneralised).columns(orderGeneralised), accuracy);
        }
    }

    @Test
    public void testRandomSymmetricValuesOnly() {

        NumberContext evaluationContext = NumberContext.ofMath(MathContext.DECIMAL32);

        for (int dim = 1; dim < 10; dim++) {

            int dim1 = dim;
            R064Store matrix = R064Store.FACTORY.makeSPD(dim1);

            for (Eigenvalue<Double> decomp : MatrixDecompositionTests.getPrimitiveEigenvalueSymmetric()) {

                decomp.decompose(matrix);
                TestUtils.assertEquals(matrix, decomp, evaluationContext);

                Array1D<ComplexNumber> expected = decomp.getEigenvalues();
                decomp.computeValuesOnly(matrix);
                Array1D<ComplexNumber> actual = decomp.getEigenvalues();
                TestUtils.assertEquals(expected, actual, evaluationContext);
            }
        }
    }

    /**
     * One instance for several matrices of the same size: symmetric or not, and with or without eigenvectors,
     * in any order.
     */
    @Test
    public void testReuse() {

        NumberContext accuracy = NumberContext.of(8);

        for (int dim : new int[] { 3, 10, 120 }) {

            R064Store general = R064Store.FACTORY.makeFilled(dim, dim, Uniform.standard());
            MatrixStore<Double> symmetric = general.add(general.transpose()).collect(R064Store.FACTORY);

            for (Eigenvalue<Double> reused : List.of(Eigenvalue.R064.make(dim, dim), new RawEigenvalue.Dynamic(), new DynamicEvD.R064())) {

                for (MatrixStore<Double> matrix : List.of(symmetric, general, symmetric)) {

                    TestUtils.assertTrue(reused.decompose(matrix));
                    TestUtils.assertEquals(matrix == symmetric, reused.isHermitian());
                    TestUtils.assertTrue(Eigenvalue.equals(matrix, reused, accuracy));

                    TestUtils.assertTrue(reused.computeValuesOnly(matrix));
                    TestUtils.assertEquals(matrix == symmetric, reused.isHermitian());

                    TestUtils.assertTrue(reused.decompose(matrix));
                    TestUtils.assertTrue(Eigenvalue.equals(matrix, reused, accuracy));
                }
            }
        }
    }

    @Test
    public void testSpecial4by4() {

        RawStore matrix = CaseLDL.newSpecialSchnabelEskow();

        CaseEigenvalue.doTestEigenvalues(matrix, NumberContext.of(2), 8242.869, -0.378, -0.343, -0.248);
    }

    /**
     * RawEigenvalue.Symmetric sorts the eigenvalues as doubles: in the same order as
     * {@link Eigenvalue#getEigenvalues()}, by descending magnitude and the positive first on a tie.
     */
    @Test
    public void testSymmetricEigenvaluesAsDoubles() {

        RawEigenvalue.Symmetric decomp = new RawEigenvalue.Symmetric();

        // Exact ties, from a diagonal matrix
        double[] diagonal = { -2.0, 1.0, 2.0, 0.0, -1.0, 0.5 };
        decomp.computeValuesOnly(R064Store.FACTORY.makeDiagonal(ArrayR064.wrap(diagonal)).get());
        double[] actual = new double[diagonal.length];
        decomp.getEigenvalues(actual, Optional.empty());
        TestUtils.assertEquals(new double[] { 2.0, -2.0, 1.0, -1.0, 0.5, 0.0 }, actual);

        // Only as many as there is room for
        double[] largest = new double[2];
        double[] imaginary = { Double.NaN, Double.NaN, Double.NaN };
        decomp.getEigenvalues(largest, Optional.of(imaginary));
        TestUtils.assertEquals(new double[] { 2.0, -2.0 }, largest);
        TestUtils.assertEquals(0.0, imaginary[0]);
        TestUtils.assertEquals(0.0, imaginary[1]);
        TestUtils.assertTrue(Double.isNaN(imaginary[2]));

        for (int dim = 1; dim <= 12; dim++) {

            // Pairs of (almost) equal magnitude and opposite sign
            double[] eigenvalues = new double[dim];
            for (int i = 0; i < dim; i++) {
                eigenvalues[i] = (i % 2 == 0 ? 1.0 : -1.0) * (1 + i / 2);
            }

            for (MatrixStore<Double> matrix : List.of(R064Store.FACTORY.makeSPD(dim), CaseEigenvalue.newRandom(eigenvalues))) {
                for (boolean valuesOnly : new boolean[] { false, true }) {

                    if (valuesOnly) {
                        decomp.computeValuesOnly(matrix);
                    } else {
                        decomp.decompose(matrix);
                    }

                    Array1D<ComplexNumber> expected = decomp.getEigenvalues();
                    double[] realParts = new double[dim];
                    double[] imaginaryParts = new double[dim];
                    java.util.Arrays.fill(imaginaryParts, Double.NaN);
                    decomp.getEigenvalues(realParts, Optional.of(imaginaryParts));

                    for (int i = 0; i < dim; i++) {
                        TestUtils.assertEquals(dim + " " + valuesOnly + " at " + i, expected.get(i).getReal(), realParts[i]);
                        TestUtils.assertEquals(dim + " " + valuesOnly + " at " + i, 0.0, imaginaryParts[i]);
                    }
                }
            }
        }
    }

    /**
     * {@link Eigenvalue.Factory#makeValuesOnly(int, boolean)}: for a symmetric matrix, R064 chooses
     * {@link HermitianEvD} from a larger size than {@link Eigenvalue.Factory#make(int, boolean)} does, and
     * {@link RawEigenvalue} below that. The eigenvalues, the trace and the determinant are the same. Only
     * those are tested for the values-only instance – the rest is outside its contract. The other factories
     * choose as make does.
     */
    @Test
    public void testValuesOnlyFactory() {

        NumberContext accuracy = NumberContext.of(10);

        // The typical size is not a limit – this instance is reused for all sizes
        Eigenvalue<Double> reused = Eigenvalue.R064.makeValuesOnly(10, true);

        for (int dim : new int[] { 10, 70, 71, 100, 152, 175, 176, 200 }) {

            R064Store matrix = R064Store.FACTORY.makeSPD(dim);

            Eigenvalue<Double> full = Eigenvalue.R064.make(dim, true);
            Eigenvalue<Double> valuesOnly = Eigenvalue.R064.makeValuesOnly(dim, true);

            TestUtils.assertEquals("make " + dim, dim > 70 || SYEVD.isNative(true, dim), full instanceof HermitianEvD);
            TestUtils.assertEquals("makeValuesOnly " + dim, dim > 175 || SYEVD.isNative(false, dim), valuesOnly instanceof HermitianEvD);

            full.computeValuesOnly(matrix);
            TestUtils.assertTrue(valuesOnly.computeValuesOnly(matrix));
            TestUtils.assertTrue(valuesOnly.isComputed());
            TestUtils.assertEquals("eigenvalues " + dim, full.getEigenvalues(), valuesOnly.getEigenvalues(), accuracy);
            TestUtils.assertEquals("trace " + dim, full.getTrace(), valuesOnly.getTrace(), accuracy);
            TestUtils.assertEquals("determinant " + dim, full.getDeterminant(), valuesOnly.getDeterminant(), accuracy);

            double[] realParts = new double[dim];
            double[] imaginaryParts = new double[dim];
            valuesOnly.getEigenvalues(realParts, Optional.of(imaginaryParts));
            for (int i = 0; i < dim; i++) {
                TestUtils.assertEquals("real part " + dim, full.getEigenvalues().get(i).getReal(), realParts[i], accuracy);
                TestUtils.assertEquals("imaginary part " + dim, full.getEigenvalues().get(i).getImaginary(), imaginaryParts[i], accuracy);
            }

            TestUtils.assertTrue(reused.computeValuesOnly(matrix));
            TestUtils.assertEquals("reused " + dim, full.getEigenvalues(), reused.getEigenvalues(), accuracy);

            valuesOnly.reset();
            TestUtils.assertFalse(valuesOnly.isComputed());

            // BasicMatrix computes the eigenvalues only (without a cached decomposition) with makeValuesOnly
            TestUtils.assertEquals("BasicMatrix " + dim, full.getEigenvalues(), MatrixR064.FACTORY.copy(matrix).getEigenvalues(), accuracy);
        }

        TestUtils.assertEquals(Eigenvalue.C128.make(10, true).getClass(), Eigenvalue.C128.makeValuesOnly(10, true).getClass());
        TestUtils.assertEquals(Eigenvalue.R064.make(10, false).getClass(), Eigenvalue.R064.makeValuesOnly(10, false).getClass());
    }

}
