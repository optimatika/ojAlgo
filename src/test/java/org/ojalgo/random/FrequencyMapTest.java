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
package org.ojalgo.random;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.ojalgo.TestUtils;

public class FrequencyMapTest extends RandomTests {

    @Test
    public void testElementsIsUnmodifiableView() {

        FrequencyMap<String> frequencies = new FrequencyMap<>();
        frequencies.add("A", 6);

        Set<String> elements = frequencies.elements();
        frequencies.add("B", 3);

        TestUtils.assertEquals(Set.of("A", "B"), elements);

        TestUtils.assertThrows(UnsupportedOperationException.class, () -> elements.remove("B"));

        TestUtils.assertEquals(2, frequencies.numberOfKnownKeys());
        TestUtils.assertEquals(9L, frequencies.populationSize());
    }

    @Test
    public void testRetainIfUpdatesPopulationSize() {

        FrequencyMap<String> frequencies = new FrequencyMap<>();
        frequencies.add("A", 6);
        frequencies.add("B", 3);
        frequencies.add("C", 1);

        frequencies.retainIf((element, statistics, frequency) -> frequency > 1);

        TestUtils.assertEquals(2, frequencies.numberOfKnownKeys());
        TestUtils.assertEquals(9L, frequencies.populationSize());
        TestUtils.assertEquals(6.0 / 9.0, frequencies.getRelativeFrequency("A"));
    }

}
