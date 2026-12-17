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
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.Writer;
import java.util.Optional;

/**
 * Has the methods needed to implement {@link BasicLogger}, but leaves it to the subclasses to declare that
 * they do. Everything is printed to a {@link PrintWriter}.
 *
 * @author apete
 */
abstract class LogWriter extends Writer {

    /**
     * The type of {@link BasicLogger#DEBUG} and {@link BasicLogger#ERROR}.
     */
    static final class Console extends LogWriter implements BasicLogger {

        Console(final OutputStream out) {
            super(new PrintWriter(out, true));
        }

    }

    private final PrintWriter myPrintWriter;

    LogWriter(final PrintWriter printWriter) {
        super();
        myPrintWriter = printWriter;
    }

    public Optional<Writer> asWriter() {
        return Optional.of(this);
    }

    @Override
    public void close() throws IOException {
        myPrintWriter.close();
    }

    @Override
    public void flush() throws IOException {
        myPrintWriter.flush();
    }

    public void print(final boolean value) {
        myPrintWriter.print(value);
    }

    public void print(final byte value) {
        myPrintWriter.print(value);
    }

    public void print(final char value) {
        myPrintWriter.print(value);
    }

    public void print(final double value) {
        myPrintWriter.print(value);
    }

    public void print(final float value) {
        myPrintWriter.print(value);
    }

    public void print(final int value) {
        myPrintWriter.print(value);
    }

    public void print(final long value) {
        myPrintWriter.print(value);
    }

    public void print(final Object object) {
        myPrintWriter.append(object.toString());
    }

    public void print(final short value) {
        myPrintWriter.print(value);
    }

    public void print(final Throwable throwable) {
        throwable.printStackTrace(myPrintWriter);
    }

    public void printf(final String format, final Object... args) {
        myPrintWriter.printf(format, args);
        myPrintWriter.println();
    }

    public void println() {
        myPrintWriter.println();
    }

    public void println(final Object object) {
        myPrintWriter.println(object);
    }

    @Override
    public void write(final char[] cbuf, final int off, final int len) throws IOException {
        myPrintWriter.write(cbuf, off, len);
    }

}
