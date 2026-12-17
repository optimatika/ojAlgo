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

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;
import org.ojalgo.netio.CharacterRing.RingLogger;

public class BasicLoggerTest extends NetioTests {

    @Test
    public void testColumns() {

        RingLogger logger = CharacterRing.newRingLogger();

        logger.columns(7, "123", "1234", "12345", "123456", "1234567");

        StringBuilder receiver = new StringBuilder();
        logger.flush(receiver);
        String string = receiver.toString();

        TestUtils.assertEquals(7 * 5 + 1, string.length()); // +1 for the newline at the end

        // Values of width - 1 or more are cut, so the columns never run into each other
        TestUtils.assertTrue(string.startsWith("123    1234   12345  123456 123456 "));
    }

    /**
     * Initialising {@link BasicLogger} must not initialise {@link BasicLogger.BasicWriter}, or any superclass
     * of it that implements {@link BasicLogger}. Initialising such a class initialises BasicLogger, as it has
     * default methods. With a dependency in both directions, one thread initialising BasicLogger and another
     * initialising BasicWriter at the same time could deadlock.
     */
    @Test
    public void testInitialisationDoesNotNeedBasicWriter() {

        for (BasicLogger logger : new BasicLogger[] { BasicLogger.DEBUG, BasicLogger.ERROR, BasicLogger.NULL }) {
            for (Class<?> type = logger.getClass(); type != null; type = type.getSuperclass()) {
                if (BasicLogger.class.isAssignableFrom(type)) {
                    TestUtils.assertFalse(type.getName(), type.isAssignableFrom(BasicLogger.BasicWriter.class));
                }
            }
        }
    }

}
