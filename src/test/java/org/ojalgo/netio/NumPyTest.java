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
package org.ojalgo.netio;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.array.ArrayAnyD;
import org.ojalgo.array.ArrayR064;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.matrix.store.R064Store;

/**
 * The .npz files are QP test problems from qpbenchmark's MPC set (Apache-2.0), resources of the
 * optimisation-models test dependency. They were saved by qpsolvers: entries P, q, G, h, A, b, lb and ub in C
 * order, with absent arrays saved as a pickled None. LIPMWALK0 has P (16x16), q, G (32x16) and h. QUADCMPC3
 * has all eight, with A (192x384) and partly infinite lb and ub. The expected element values were read from
 * the files independently, with plain byte decoding.
 */
public class NumPyTest extends NetioTests {

    private static final List<String> KEYS = List.of("P", "q", "G", "h", "A", "b", "lb", "ub");
    private static final String MPC = "optimisation/qpbenchmark-mpc/";

    private static Map<String, ArrayAnyD<Double>> arrays(final String model) {
        try (InputStream input = NumPyTest.open(model)) {
            return NumPy.parseNPZ(input, ArrayR064.FACTORY);
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    private static byte[] entryBytes(final String model, final String name) throws IOException {
        try (InputStream input = NumPyTest.open(model); ZipInputStream zip = new ZipInputStream(input)) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (entry.getName().equals(name)) {
                    return zip.readAllBytes();
                }
            }
        }
        throw new IllegalArgumentException(name);
    }

    private static Map<String, PhysicalStore<Double>> matrices(final String model) {
        try (InputStream input = NumPyTest.open(model)) {
            return NumPy.parseNPZ(input, R064Store.FACTORY);
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    private static InputStream open(final String model) {

        String resource = MPC + model + ".npz";

        InputStream found = NumPyTest.class.getResourceAsStream("/" + resource);
        if (found == null) {
            found = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource);
        }
        if (found == null) {
            throw new IllegalArgumentException(resource);
        }

        return found;
    }

    /**
     * Several arrays in sequence in one stream, the way repeated np.save to an open file writes them.
     */
    @Test
    public void testDataReaderSequence() throws IOException {

        Map<String, ArrayAnyD<Double>> arrays = NumPyTest.arrays("LIPMWALK0");

        InMemoryFile file = new InMemoryFile();
        try (DataWriter<ArrayAnyD<Double>> writer = DataWriter.of(file, DataInterpreter.newNPY(ArrayR064.FACTORY))) {
            writer.write(arrays.get("P"));
            writer.write(arrays.get("h"));
        }

        try (DataReader<ArrayAnyD<Double>> reader = DataReader.of(file, DataInterpreter.newNPY(ArrayR064.FACTORY))) {
            TestUtils.assertEquals(arrays.get("P"), reader.read());
            TestUtils.assertEquals(arrays.get("h"), reader.read());
            TestUtils.assertNull(reader.read());
        }
    }

    /**
     * A written None is byte for byte what qpsolvers wrote.
     */
    @Test
    public void testNoneIdenticalBytes() throws IOException {

        InMemoryFile file = new InMemoryFile();
        NumPy.writeNPY(null, file);

        TestUtils.assertTrue(java.util.Arrays.equals(NumPyTest.entryBytes("LIPMWALK0", "A.npy"), file.getContentsAsByteArray()));

        TestUtils.assertNull(NumPy.parseNPY(file, ArrayR064.FACTORY));
    }

    /**
     * G is not square, so reading C order as Fortran order, or the transpose, would put other values at these
     * indices.
     */
    @Test
    public void testReadArraysLIPMWALK0() {

        Map<String, ArrayAnyD<Double>> arrays = NumPyTest.arrays("LIPMWALK0");

        TestUtils.assertEquals(KEYS, List.copyOf(arrays.keySet()));

        ArrayAnyD<Double> mtrxP = arrays.get("P");
        TestUtils.assertEquals(new long[] { 16L, 16L }, mtrxP.shape());
        TestUtils.assertEquals(0.04946502777777778, mtrxP.doubleValue(0L, 0L));
        TestUtils.assertEquals(0.017992694444444447, mtrxP.doubleValue(9L, 5L));
        TestUtils.assertEquals(0.01102502777777778, mtrxP.doubleValue(15L, 15L));

        ArrayAnyD<Double> mtrxG = arrays.get("G");
        TestUtils.assertEquals(new long[] { 32L, 16L }, mtrxG.shape());
        TestUtils.assertEquals(0.0053960244648318025, mtrxG.doubleValue(17L, 5L));
        TestUtils.assertEquals(-0.0966039755351682, mtrxG.doubleValue(31L, 0L));
        TestUtils.assertEquals(0.0, mtrxG.doubleValue(31L, 15L));

        ArrayAnyD<Double> vctrH = arrays.get("h");
        TestUtils.assertEquals(new long[] { 32L }, vctrH.shape());
        TestUtils.assertEquals(0.032500000000000015, vctrH.doubleValue(0L));
        TestUtils.assertEquals(-0.9192813640889618, vctrH.doubleValue(31L));

        TestUtils.assertNull(arrays.get("A"));
        TestUtils.assertNull(arrays.get("b"));
        TestUtils.assertNull(arrays.get("lb"));
        TestUtils.assertNull(arrays.get("ub"));
    }

    /**
     * All entries present. A is not square, so reading C order as Fortran order would put -1.0 at (150, 300)
     * and other values at (191, 381) and (191, 382).
     */
    @Test
    public void testReadArraysQUADCMPC3() {

        Map<String, ArrayAnyD<Double>> arrays = NumPyTest.arrays("QUADCMPC3");

        TestUtils.assertEquals(KEYS, List.copyOf(arrays.keySet()));

        ArrayAnyD<Double> mtrxA = arrays.get("A");
        TestUtils.assertEquals(new long[] { 192L, 384L }, mtrxA.shape());
        TestUtils.assertEquals(-1.0, mtrxA.doubleValue(0L, 0L));
        TestUtils.assertEquals(0.0, mtrxA.doubleValue(150L, 300L));
        TestUtils.assertEquals(0.04356345136249395, mtrxA.doubleValue(191L, 381L));
        TestUtils.assertEquals(-0.05520119435704209, mtrxA.doubleValue(191L, 382L));

        TestUtils.assertEquals(new long[] { 192L }, arrays.get("b").shape());

        ArrayAnyD<Double> vctrLB = arrays.get("lb");
        TestUtils.assertEquals(new long[] { 384L }, vctrLB.shape());
        TestUtils.assertEquals(Double.NEGATIVE_INFINITY, vctrLB.doubleValue(0L));
        TestUtils.assertEquals(0.0, vctrLB.doubleValue(383L));

        ArrayAnyD<Double> vctrUB = arrays.get("ub");
        TestUtils.assertEquals(new long[] { 384L }, vctrUB.shape());
        TestUtils.assertEquals(Double.POSITIVE_INFINITY, vctrUB.doubleValue(0L));
        TestUtils.assertEquals(30.0, vctrUB.doubleValue(383L));
    }

    @Test
    public void testReadMatricesLIPMWALK0() {

        Map<String, PhysicalStore<Double>> matrices = NumPyTest.matrices("LIPMWALK0");

        PhysicalStore<Double> mtrxG = matrices.get("G");
        TestUtils.assertEquals(32, mtrxG.getRowDim());
        TestUtils.assertEquals(16, mtrxG.getColDim());
        TestUtils.assertEquals(0.0053960244648318025, mtrxG.doubleValue(17, 5));
        TestUtils.assertEquals(-0.0966039755351682, mtrxG.doubleValue(31, 0));

        PhysicalStore<Double> vctrQ = matrices.get("q");
        TestUtils.assertEquals(16, vctrQ.getRowDim());
        TestUtils.assertEquals(1, vctrQ.getColDim());
        TestUtils.assertEquals(-0.48485306470651324, vctrQ.doubleValue(0, 0));
        TestUtils.assertEquals(-0.11294502083708698, vctrQ.doubleValue(15, 0));

        TestUtils.assertNull(matrices.get("A"));
    }

    @Test
    public void testReadMatricesQUADCMPC3() {

        Map<String, PhysicalStore<Double>> matrices = NumPyTest.matrices("QUADCMPC3");

        PhysicalStore<Double> mtrxA = matrices.get("A");
        TestUtils.assertEquals(192, mtrxA.getRowDim());
        TestUtils.assertEquals(384, mtrxA.getColDim());
        TestUtils.assertEquals(0.0, mtrxA.doubleValue(150, 300));
        TestUtils.assertEquals(0.04356345136249395, mtrxA.doubleValue(191, 381));

        PhysicalStore<Double> vctrUB = matrices.get("ub");
        TestUtils.assertEquals(384, vctrUB.getRowDim());
        TestUtils.assertEquals(1, vctrUB.getColDim());
        TestUtils.assertEquals(Double.POSITIVE_INFINITY, vctrUB.doubleValue(0, 0));
        TestUtils.assertEquals(30.0, vctrUB.doubleValue(383, 0));
    }

    /**
     * Written in Fortran order, read back the same - names, order, values and None entries.
     */
    @Test
    public void testRoundTripNPZ() {

        Map<String, ArrayAnyD<Double>> original = NumPyTest.arrays("LIPMWALK0");

        InMemoryFile file = new InMemoryFile();
        NumPy.writeNPZ(original, file);

        Map<String, ArrayAnyD<Double>> copy = NumPy.parseNPZ(file, ArrayR064.FACTORY);

        TestUtils.assertEquals(KEYS, List.copyOf(copy.keySet()));
        for (String key : KEYS) {
            ArrayAnyD<Double> expected = original.get(key);
            ArrayAnyD<Double> actual = copy.get(key);
            if (expected == null) {
                TestUtils.assertNull(actual);
            } else {
                TestUtils.assertEquals(expected.shape(), actual.shape());
                TestUtils.assertEquals(expected, actual);
            }
        }
    }

    /**
     * A single column or a single row is written as a 1-dimensional array, which reads back as a column. An
     * {@link InMemoryFile}'s written contents can only be read once, so each read gets its own copy.
     */
    @Test
    public void testWriteMatrixShapes() {

        R064Store column = R064Store.FACTORY.column(1.0, 2.0, 3.0);
        R064Store row = R064Store.FACTORY.row(1.0, 2.0, 3.0);
        R064Store matrix = R064Store.FACTORY.rows(new double[][] { { 1.0, 2.0, 3.0 }, { 4.0, 5.0, 6.0 } });

        InMemoryFile file = new InMemoryFile();

        NumPy.writeNPY(column, file);
        byte[] bytes = file.getContentsAsByteArray();
        TestUtils.assertEquals(new long[] { 3L }, NumPy.parseNPY(new InMemoryFile(bytes), ArrayR064.FACTORY).shape());

        NumPy.writeNPY(row, file);
        bytes = file.getContentsAsByteArray();
        TestUtils.assertEquals(new long[] { 3L }, NumPy.parseNPY(new InMemoryFile(bytes), ArrayR064.FACTORY).shape());
        PhysicalStore<Double> readRow = NumPy.parseNPY(new InMemoryFile(bytes), R064Store.FACTORY);
        TestUtils.assertEquals(3, readRow.getRowDim());
        TestUtils.assertEquals(1, readRow.getColDim());
        TestUtils.assertEquals(column, readRow);

        NumPy.writeNPY(matrix, file);
        bytes = file.getContentsAsByteArray();
        TestUtils.assertEquals(new long[] { 2L, 3L }, NumPy.parseNPY(new InMemoryFile(bytes), ArrayR064.FACTORY).shape());
        TestUtils.assertEquals(matrix, NumPy.parseNPY(new InMemoryFile(bytes), R064Store.FACTORY));
    }

}
