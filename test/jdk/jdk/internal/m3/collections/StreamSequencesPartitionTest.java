/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary StreamSequences.partition returns every element once, in order, in chunks of the
 *          given size, also when the size or the list is near Integer.MAX_VALUE
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          StreamSequencesPartitionTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.StreamSequencesPartitionTest
 */

package jdk.internal.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class StreamSequencesPartitionTest {

    @Test
    void keepsOrderAndShortLastChunk() {
        List<Integer> seven = List.of(1, 2, 3, 4, 5, 6, 7);
        assertEquals(List.of(List.of(1, 2, 3), List.of(4, 5, 6), List.of(7)),
                StreamSequences.partition(seven, 3));
        assertEquals(List.of(List.of(1, 2, 3), List.of(4, 5, 6)),
                StreamSequences.partition(seven.subList(0, 6), 3));
        assertEquals(List.of(seven), StreamSequences.partition(seven, 7));
        assertEquals(List.of(seven), StreamSequences.partition(seven, 8));
        assertEquals(7, StreamSequences.partition(seven, 1).size());
    }

    /** (3 + size - 1) / size wrapped below zero for these sizes, and no chunk was returned. */
    @Test
    void hugeSizeKeepsEveryElement() {
        List<String> three = List.of("a", "b", "c");
        assertEquals(List.of(three), StreamSequences.partition(three, Integer.MAX_VALUE));
        assertEquals(List.of(three), StreamSequences.partition(three, Integer.MAX_VALUE - 1));
        assertEquals(List.of(three),
                StreamSequences.partition(new LinkedHashSet<>(three), Integer.MAX_VALUE));
    }

    /** 2^30 + 1 elements by 2^30: the old count 2^31 wrapped, and no chunk was returned. */
    @Test
    void sumPastIntMaxStillCuts() {
        int half = 1 << 30;
        List<String> many = Collections.nCopies(half + 1, "x"); // a view without element storage
        List<List<String>> chunks = StreamSequences.partition(many, half);
        assertEquals(2, chunks.size(), "chunks of " + (half + 1) + " elements by " + half);
        assertEquals(half, chunks.get(0).size());
        assertEquals(1, chunks.get(1).size());
    }

    @Test
    void emptyNullAndInvalidSizes() {
        assertEquals(List.of(), StreamSequences.partition(List.of(), 3));
        assertEquals(List.of(), StreamSequences.partition((List<Object>) null, 3));
        assertThrows(IllegalArgumentException.class,
                () -> StreamSequences.partition(List.of(1), 0));
        assertThrows(IllegalArgumentException.class,
                () -> StreamSequences.partition(List.of(1), -1));
    }
}
