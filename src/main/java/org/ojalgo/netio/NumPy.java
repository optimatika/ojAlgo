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

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.ojalgo.array.ArrayAnyD;
import org.ojalgo.array.ArrayR064;
import org.ojalgo.array.DenseArray;
import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.AccessAnyD;
import org.ojalgo.structure.Mutate1D;
import org.ojalgo.structure.Structure2D;

/**
 * Reads and writes NumPy's binary array files: {@code .npy} holds one array, {@code .npz} is a ZIP archive of
 * named {@code .npy} entries. The {@link DataInterpreter}s {@link DataInterpreter#newNPY(DenseArray.Factory)}
 * and {@link DataInterpreter#newNPZ(DenseArray.Factory)} handle them, and also work with {@link DataReader}
 * and {@link DataWriter}.
 * <p>
 * Reading accepts format versions 1.0, 2.0 and 3.0, both byte orders, C and Fortran element order, and the
 * element types {@code f4}, {@code f8}, {@code i1}, {@code i2}, {@code i4}, {@code i8}, {@code u1},
 * {@code u2}, {@code u4}, {@code u8} and {@code b1}. All values are read as {@code double}. The array has the
 * file's shape and the element at NumPy index (i, j, ...) is at the same index in the {@link ArrayAnyD}. A
 * 0-dimensional array is read with shape (1).
 * <p>
 * Alternatively arrays of rank 0, 1 or 2 can be read as matrices, {@link PhysicalStore}: shape () becomes
 * 1x1, (n) an n x 1 column and (m, n) m x n. Any other rank throws an exception.
 * <p>
 * An object array ({@code |O}) is only accepted when it is 0-dimensional and holds Python's {@code None},
 * which is how absent arrays are commonly saved. It is read as {@code null}. Any other object array throws an
 * exception - its content is a Python pickle.
 * <p>
 * Writing produces format version 1.0 (2.0 for very large headers), little-endian {@code f8} elements in
 * Fortran order, and {@code .npz} archives with uncompressed entries. An {@link AccessAnyD} keeps its shape.
 * A 2-dimensional structure ({@link Structure2D}) is written with shape (m, n), except a single column or a
 * single row, that is written with shape (count) - NumPy's 1-dimensional array has no orientation, and is
 * read back as a column. Anything else is written with shape (count). A {@code null} array is written as a
 * 0-dimensional object array holding {@code None}.
 */
public abstract class NumPy {

    private static final class ArchiveInterpreter<T extends Access1D<?> & Mutate1D> implements DataInterpreter<Map<String, T>> {

        private final Function<long[], T> myConstructor;

        ArchiveInterpreter(final Function<long[], T> constructor) {
            super();
            myConstructor = constructor;
        }

        @Override
        public Map<String, T> deserialize(final DataInput input) throws IOException {
            return NumPy.readArchive(new ZipInputStream(new InputAdapter(input)), myConstructor);
        }

        @Override
        public void serialize(final Map<String, T> data, final DataOutput output) throws IOException {
            ZipOutputStream zip = new ZipOutputStream(new OutputAdapter(output));
            NumPy.writeArchive(data, zip);
            zip.finish();
        }

    }

    private static final class Header {

        final ByteOrder byteOrder;
        final boolean fortranOrder;
        final long[] shape;
        final String type;

        Header(final String type, final ByteOrder byteOrder, final boolean fortranOrder, final long[] shape) {
            super();
            this.type = type;
            this.byteOrder = byteOrder;
            this.fortranOrder = fortranOrder;
            this.shape = shape;
        }

    }

    /**
     * Presents a {@link DataInput} as an {@link InputStream}, ending at EOF.
     */
    private static final class InputAdapter extends InputStream {

        private final DataInput myInput;

        InputAdapter(final DataInput input) {
            super();
            myInput = input;
        }

        @Override
        public int read() throws IOException {
            try {
                return myInput.readUnsignedByte();
            } catch (EOFException end) {
                return -1;
            }
        }

    }

    private static final class Interpreter<T extends Access1D<?> & Mutate1D> implements DataInterpreter<T> {

        private final Function<long[], T> myConstructor;

        Interpreter(final Function<long[], T> constructor) {
            super();
            myConstructor = constructor;
        }

        @Override
        public T deserialize(final DataInput input) throws IOException {
            return NumPy.read(input, myConstructor);
        }

        @Override
        public void serialize(final T data, final DataOutput output) throws IOException {
            NumPy.write(data, output);
        }

    }

    /**
     * Presents a {@link DataOutput} as an {@link OutputStream}.
     */
    private static final class OutputAdapter extends OutputStream {

        private final DataOutput myOutput;

        OutputAdapter(final DataOutput output) {
            super();
            myOutput = output;
        }

        @Override
        public void write(final byte[] bytes, final int offset, final int length) throws IOException {
            myOutput.write(bytes, offset, length);
        }

        @Override
        public void write(final int b) throws IOException {
            myOutput.write(b);
        }

    }

    private static final byte[] MAGIC = { (byte) 0x93, 'N', 'U', 'M', 'P', 'Y' };

    /**
     * The pickled {@code None} (protocol 3) of a 0-dimensional object array.
     */
    private static final byte[] NONE = HexFormat.of()
            .parseHex("8003636e756d70792e636f72652e6d756c746961727261790a5f7265636f6e7374727563740a7100636e756d70790a6e646172"
                    + "7261790a71014b008571024301627103877104527105284b0129636e756d70790a64747970650a710658020000004f3871078988"
                    + "877108527109284b0358010000007c710a4e4e4e4affffffff4affffffff4b3f74710b62895d710c4e6174710d622e");

    private static final Pattern PATTERN_DESCR = Pattern.compile("'descr'\\s*:\\s*'([^']*)'");
    private static final Pattern PATTERN_FORTRAN = Pattern.compile("'fortran_order'\\s*:\\s*(True|False)");
    private static final Pattern PATTERN_SHAPE = Pattern.compile("'shape'\\s*:\\s*\\(([^)]*)\\)");

    private static final String SUFFIX = ".npy";

    /**
     * @return The array, or {@code null} if the file holds {@code None}
     */
    public static ArrayAnyD<Double> parseNPY(final File file) {
        return NumPy.parseNPY(file, ArrayR064.FACTORY);
    }

    public static ArrayAnyD<Double> parseNPY(final File file, final DenseArray.Factory<Double, ?> factory) {
        try (DataReader<ArrayAnyD<Double>> reader = DataReader.of(file, DataInterpreter.newNPY(factory))) {
            return reader.read();
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    public static ArrayAnyD<Double> parseNPY(final InMemoryFile file, final DenseArray.Factory<Double, ?> factory) {
        try (DataReader<ArrayAnyD<Double>> reader = DataReader.of(file, DataInterpreter.newNPY(factory))) {
            return reader.read();
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * Reads one array from the stream, which is not closed.
     */
    public static ArrayAnyD<Double> parseNPY(final InputStream input, final DenseArray.Factory<Double, ?> factory) {
        try {
            return NumPy.read(new DataInputStream(input), NumPy.arrays(factory));
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * @return The matrix, or {@code null} if the file holds {@code None}
     */
    public static PhysicalStore<Double> parseNPY(final File file, final PhysicalStore.Factory<Double, ?> factory) {
        try (DataReader<PhysicalStore<Double>> reader = DataReader.of(file, DataInterpreter.newNPY(factory))) {
            return reader.read();
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    public static PhysicalStore<Double> parseNPY(final InMemoryFile file, final PhysicalStore.Factory<Double, ?> factory) {
        try (DataReader<PhysicalStore<Double>> reader = DataReader.of(file, DataInterpreter.newNPY(factory))) {
            return reader.read();
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * Reads one matrix from the stream, which is not closed.
     */
    public static PhysicalStore<Double> parseNPY(final InputStream input, final PhysicalStore.Factory<Double, ?> factory) {
        try {
            return NumPy.read(new DataInputStream(input), NumPy.matrices(factory));
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * @return The arrays by entry name, without the {@code .npy} suffix, in archive order. An entry that
     *         holds {@code None} maps to {@code null}.
     */
    public static Map<String, ArrayAnyD<Double>> parseNPZ(final File file) {
        return NumPy.parseNPZ(file, ArrayR064.FACTORY);
    }

    public static Map<String, ArrayAnyD<Double>> parseNPZ(final File file, final DenseArray.Factory<Double, ?> factory) {
        try (DataReader<Map<String, ArrayAnyD<Double>>> reader = DataReader.of(file, DataInterpreter.newNPZ(factory))) {
            return reader.read();
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    public static Map<String, ArrayAnyD<Double>> parseNPZ(final InMemoryFile file, final DenseArray.Factory<Double, ?> factory) {
        try (DataReader<Map<String, ArrayAnyD<Double>>> reader = DataReader.of(file, DataInterpreter.newNPZ(factory))) {
            return reader.read();
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * Reads all entries of the archive. The stream is read to its end, not closed.
     */
    public static Map<String, ArrayAnyD<Double>> parseNPZ(final InputStream input, final DenseArray.Factory<Double, ?> factory) {
        try {
            return NumPy.readArchive(new ZipInputStream(input), NumPy.arrays(factory));
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * @return The matrices by entry name, without the {@code .npy} suffix, in archive order. An entry that
     *         holds {@code None} maps to {@code null}.
     */
    public static Map<String, PhysicalStore<Double>> parseNPZ(final File file, final PhysicalStore.Factory<Double, ?> factory) {
        try (DataReader<Map<String, PhysicalStore<Double>>> reader = DataReader.of(file, DataInterpreter.newNPZ(factory))) {
            return reader.read();
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    public static Map<String, PhysicalStore<Double>> parseNPZ(final InMemoryFile file, final PhysicalStore.Factory<Double, ?> factory) {
        try (DataReader<Map<String, PhysicalStore<Double>>> reader = DataReader.of(file, DataInterpreter.newNPZ(factory))) {
            return reader.read();
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * Reads all entries of the archive as matrices. The stream is read to its end, not closed.
     */
    public static Map<String, PhysicalStore<Double>> parseNPZ(final InputStream input, final PhysicalStore.Factory<Double, ?> factory) {
        try {
            return NumPy.readArchive(new ZipInputStream(input), NumPy.matrices(factory));
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * @param array The array to write, or {@code null} for {@code None}
     */
    public static void writeNPY(final Access1D<?> array, final File file) {
        try (OutputStream output = ToFileWriter.output(file)) {
            NumPy.writeNPY(array, output);
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * @param array The array to write, or {@code null} for {@code None}
     */
    public static void writeNPY(final Access1D<?> array, final InMemoryFile file) {
        try (OutputStream output = file.newOutputStream()) {
            NumPy.writeNPY(array, output);
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * Writes one array to the stream, which is flushed but not closed.
     *
     * @param array The array to write, or {@code null} for {@code None}
     */
    public static void writeNPY(final Access1D<?> array, final OutputStream output) {
        try {
            DataOutputStream data = new DataOutputStream(output);
            NumPy.write(array, data);
            data.flush();
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * @param arrays The arrays by entry name, without the {@code .npy} suffix. A {@code null} value is
     *               written as {@code None}.
     */
    public static void writeNPZ(final Map<String, ? extends Access1D<?>> arrays, final File file) {
        try (OutputStream output = ToFileWriter.output(file)) {
            NumPy.writeNPZ(arrays, output);
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * @param arrays The arrays by entry name, without the {@code .npy} suffix. A {@code null} value is
     *               written as {@code None}.
     */
    public static void writeNPZ(final Map<String, ? extends Access1D<?>> arrays, final InMemoryFile file) {
        try (OutputStream output = file.newOutputStream()) {
            NumPy.writeNPZ(arrays, output);
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * Writes the archive to the stream, which is finished but not closed.
     *
     * @param arrays The arrays by entry name, without the {@code .npy} suffix. A {@code null} value is
     *               written as {@code None}.
     */
    public static void writeNPZ(final Map<String, ? extends Access1D<?>> arrays, final OutputStream output) {
        try {
            ZipOutputStream zip = new ZipOutputStream(output);
            NumPy.writeArchive(arrays, zip);
            zip.finish();
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    private static <N extends Comparable<N>> Function<long[], ArrayAnyD<N>> arrays(final DenseArray.Factory<N, ?> denseArray) {
        ArrayAnyD.Factory<N> factory = ArrayAnyD.factory(denseArray);
        return shape -> factory.make(shape.length == 0 ? new long[] { 1L } : shape);
    }

    private static boolean isNone(final byte[] pickle) {

        int pos = pickle.length - 1;

        if (pos < 0 || pickle[pos--] != '.' || pos < 0 || pickle[pos--] != 'b') {
            return false;
        }
        pos = NumPy.skipMemo(pickle, pos);
        if (pos < 0 || pickle[pos--] != 't' || pos < 0 || pickle[pos--] != 'a') {
            return false;
        }
        if (pos < 0 || pickle[pos--] != 'N') {
            return false;
        }
        pos = NumPy.skipMemo(pickle, pos);
        return pos >= 0 && pickle[pos] == ']';
    }

    private static <N extends Comparable<N>> Function<long[], PhysicalStore<N>> matrices(final PhysicalStore.Factory<N, ?> factory) {
        return shape -> switch (shape.length) {
            case 0  -> factory.make(1L, 1L);
            case 1  -> factory.make(shape[0], 1L);
            case 2  -> factory.make(shape[0], shape[1]);
            default -> throw new IllegalArgumentException("Can't read an array of rank " + shape.length + " as a matrix!");
        };
    }

    private static <T extends Mutate1D> T read(final DataInput input, final Function<long[], T> constructor) throws IOException {

        Header header = NumPy.readHeader(input);

        if ("O".equals(header.type)) {
            if (header.shape.length == 0 && NumPy.isNone(NumPy.readRemaining(input))) {
                return null;
            }
            throw new IllegalArgumentException("Object arrays are only supported when they hold None!");
        }

        long[] shape = header.shape;
        int rank = shape.length;

        T retVal = constructor.apply(shape);

        long[] strides = new long[rank];
        long count = 1L;
        for (int d = 0; d < rank; d++) {
            strides[d] = count;
            count *= shape[d];
        }

        byte[] element = new byte[NumPy.size(header.type)];
        ByteBuffer buffer = ByteBuffer.wrap(element).order(header.byteOrder);

        long[] index = new long[rank];
        long target = 0L;

        for (long k = 0L; k < count; k++) {

            input.readFully(element);
            buffer.rewind();
            retVal.set(header.fortranOrder ? k : target, NumPy.readValue(buffer, header.type));

            if (!header.fortranOrder) {
                for (int d = rank - 1; d >= 0; d--) {
                    index[d]++;
                    target += strides[d];
                    if (index[d] < shape[d] || d == 0) {
                        break;
                    }
                    target -= shape[d] * strides[d];
                    index[d] = 0L;
                }
            }
        }

        return retVal;
    }

    private static <T extends Mutate1D> Map<String, T> readArchive(final ZipInputStream zip, final Function<long[], T> constructor) throws IOException {

        Map<String, T> retVal = new LinkedHashMap<>();

        DataInputStream data = new DataInputStream(zip);
        for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
            if (!entry.isDirectory()) {
                String name = entry.getName();
                if (name.endsWith(SUFFIX)) {
                    name = name.substring(0, name.length() - SUFFIX.length());
                }
                retVal.put(name, NumPy.read(data, constructor));
            }
        }

        return retVal;
    }

    private static Header readHeader(final DataInput input) throws IOException {

        byte[] magic = new byte[MAGIC.length];
        input.readFully(magic);
        if (!Arrays.equals(magic, MAGIC)) {
            throw new IllegalArgumentException("Not a .npy file!");
        }

        int major = input.readUnsignedByte();
        input.readUnsignedByte();

        int length;
        if (major == 1) {
            length = input.readUnsignedByte() | input.readUnsignedByte() << 8;
        } else if (major == 2 || major == 3) {
            length = input.readUnsignedByte() | input.readUnsignedByte() << 8 | input.readUnsignedByte() << 16 | input.readUnsignedByte() << 24;
        } else {
            throw new IllegalArgumentException("Unsupported .npy version " + major + "!");
        }

        byte[] bytes = new byte[length];
        input.readFully(bytes);
        String text = new String(bytes, major == 3 ? StandardCharsets.UTF_8 : StandardCharsets.ISO_8859_1);

        Matcher descr = PATTERN_DESCR.matcher(text);
        Matcher fortran = PATTERN_FORTRAN.matcher(text);
        Matcher shape = PATTERN_SHAPE.matcher(text);
        if (!descr.find() || !fortran.find() || !shape.find()) {
            throw new IllegalArgumentException("Can't parse .npy header: " + text.trim());
        }

        String description = descr.group(1);
        ByteOrder byteOrder = description.charAt(0) == '>' ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
        String type = "<>|=".indexOf(description.charAt(0)) >= 0 ? description.substring(1) : description;

        long[] structure = Arrays.stream(shape.group(1).split(",")).map(String::trim).filter(s -> !s.isEmpty()).mapToLong(Long::parseLong).toArray();

        return new Header(type, byteOrder, "True".equals(fortran.group(1)), structure);
    }

    private static byte[] readRemaining(final DataInput input) throws IOException {
        ByteArrayOutputStream retVal = new ByteArrayOutputStream();
        try {
            for (;;) {
                retVal.write(input.readUnsignedByte());
            }
        } catch (EOFException end) {
            return retVal.toByteArray();
        }
    }

    private static double readValue(final ByteBuffer element, final String type) {
        return switch (type) {
            case "f8"       -> element.getDouble();
            case "f4"       -> element.getFloat();
            case "i8"       -> element.getLong();
            case "i4"       -> element.getInt();
            case "i2"       -> element.getShort();
            case "i1"       -> element.get();
            case "u8"       -> {
                long value = element.getLong();
                yield value >= 0L ? value : (value >>> 1) * 2.0 + (value & 1L);
            }
            case "u4"       -> Integer.toUnsignedLong(element.getInt());
            case "u2"       -> Short.toUnsignedInt(element.getShort());
            case "u1", "b1" -> Byte.toUnsignedInt(element.get());
            default         -> throw new IllegalArgumentException("Unsupported .npy element type " + type + "!");
        };
    }

    private static int size(final String type) {
        return switch (type) {
            case "f8", "i8", "u8" -> 8;
            case "f4", "i4", "u4" -> 4;
            case "i2", "u2"       -> 2;
            case "i1", "u1", "b1" -> 1;
            default               -> throw new IllegalArgumentException("Unsupported .npy element type " + type + "!");
        };
    }

    /**
     * Steps back over a pickle memo opcode (BINPUT, LONG_BINPUT or MEMOIZE) ending at pos, if there is one.
     */
    private static int skipMemo(final byte[] pickle, final int pos) {
        if (pos - 1 >= 0 && pickle[pos - 1] == 'q') {
            return pos - 2;
        }
        if (pos - 4 >= 0 && pickle[pos - 4] == 'r') {
            return pos - 5;
        }
        if (pos >= 0 && pickle[pos] == (byte) 0x94) {
            return pos - 1;
        }
        return pos;
    }

    private static void write(final Access1D<?> array, final DataOutput output) throws IOException {
        if (array == null) {
            NumPy.writeHeader("|O", false, new long[0], output);
            output.write(NONE);
        } else {
            long[] shape;
            if (array instanceof AccessAnyD<?>) {
                shape = ((AccessAnyD<?>) array).shape();
            } else if (array instanceof Structure2D) {
                Structure2D matrix = (Structure2D) array;
                if (matrix.isVector()) {
                    shape = new long[] { matrix.count() };
                } else {
                    shape = new long[] { matrix.countRows(), matrix.countColumns() };
                }
            } else {
                shape = new long[] { array.count() };
            }
            NumPy.writeHeader("<f8", true, shape, output);
            for (long i = 0L, limit = array.count(); i < limit; i++) {
                output.writeLong(Long.reverseBytes(Double.doubleToRawLongBits(array.doubleValue(i))));
            }
        }
    }

    private static void writeArchive(final Map<String, ? extends Access1D<?>> arrays, final ZipOutputStream zip) throws IOException {

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream data = new DataOutputStream(buffer);
        CRC32 crc = new CRC32();

        for (Map.Entry<String, ? extends Access1D<?>> entry : arrays.entrySet()) {

            buffer.reset();
            NumPy.write(entry.getValue(), data);
            data.flush();
            byte[] bytes = buffer.toByteArray();

            crc.reset();
            crc.update(bytes);

            ZipEntry zipEntry = new ZipEntry(entry.getKey() + SUFFIX);
            zipEntry.setMethod(ZipEntry.STORED);
            zipEntry.setSize(bytes.length);
            zipEntry.setCompressedSize(bytes.length);
            zipEntry.setCrc(crc.getValue());

            zip.putNextEntry(zipEntry);
            zip.write(bytes);
            zip.closeEntry();
        }
    }

    private static void writeHeader(final String description, final boolean fortranOrder, final long[] shape, final DataOutput output) throws IOException {

        StringBuilder dict = new StringBuilder();
        dict.append("{'descr': '").append(description).append("', 'fortran_order': ").append(fortranOrder ? "True" : "False").append(", 'shape': (");
        for (int d = 0; d < shape.length; d++) {
            if (d > 0) {
                dict.append(", ");
            }
            dict.append(shape[d]);
        }
        if (shape.length == 1) {
            dict.append(',');
        }
        dict.append("), }");

        int prefix = MAGIC.length + 2 + 2;
        int major = 1;
        if (prefix + dict.length() + 1 > 65535) {
            prefix += 2;
            major = 2;
        }
        while ((prefix + dict.length() + 1) % 64 != 0) {
            dict.append(' ');
        }
        dict.append('\n');

        byte[] header = dict.toString().getBytes(StandardCharsets.ISO_8859_1);

        output.write(MAGIC);
        output.writeByte(major);
        output.writeByte(0);
        if (major == 1) {
            output.writeShort(Short.reverseBytes((short) header.length));
        } else {
            output.writeInt(Integer.reverseBytes(header.length));
        }
        output.write(header);
    }

    static <N extends Comparable<N>> DataInterpreter<Map<String, ArrayAnyD<N>>> newArchiveInterpreter(final DenseArray.Factory<N, ?> denseArray) {
        return new ArchiveInterpreter<>(NumPy.arrays(denseArray));
    }

    static <N extends Comparable<N>> DataInterpreter<Map<String, PhysicalStore<N>>> newArchiveInterpreter(final PhysicalStore.Factory<N, ?> factory) {
        return new ArchiveInterpreter<>(NumPy.matrices(factory));
    }

    static <N extends Comparable<N>> DataInterpreter<ArrayAnyD<N>> newInterpreter(final DenseArray.Factory<N, ?> denseArray) {
        return new Interpreter<>(NumPy.arrays(denseArray));
    }

    static <N extends Comparable<N>> DataInterpreter<PhysicalStore<N>> newInterpreter(final PhysicalStore.Factory<N, ?> factory) {
        return new Interpreter<>(NumPy.matrices(factory));
    }

}
