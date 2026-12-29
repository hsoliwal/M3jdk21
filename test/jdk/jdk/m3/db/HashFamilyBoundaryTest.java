// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The hash lanes and signatures at their limits
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.db:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          ChunkSimHashTest.java HashFamilyBoundaryTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.db.HashFamilyBoundaryTest
 */

package jdk.m3.db;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

/** Distances, lanes and signatures at their limits, and the arguments they refuse. */
final class HashFamilyBoundaryTest {
    private static final long[] NONE = {};

    private static int[] ints(int... values) {
        return values;
    }

    private static long[] longs(long... values) {
        return values;
    }

    /** The summary test is a main program; run it here so that Maven runs it too. */
    @Test
    void chunkSimHashSelfTest() {
        ChunkSimHashTest.main(new String[0]);
    }

    @Test
    void hammingCountsDifferingBits() {
        assertEquals(0, HashDistances.hamming(5L, 5L));
        assertEquals(64, HashDistances.hamming(0L, -1L));
        assertArrayEquals(ints(0, 1, 2), HashDistances.hammingAll(0L, longs(0L, 1L, 3L, 7L), 3));
        assertArrayEquals(new int[0], HashDistances.hammingAll(9L, NONE, 0));
    }

    @Test
    void emptyLanesAreEqual() {
        assertEquals(1.0, HashDistances.jaccard(NONE, 0, NONE, 0));
        assertEquals(0.0, HashDistances.jaccard(longs(1L), 1, NONE, 0));
        assertEquals(1.0 / 3.0, HashDistances.jaccard(longs(1L, 2L), 2, longs(2L, 3L), 2));
    }

    @Test
    void equalLevelsAddTheirWeight() {
        long[] left = {1L, 2L, 3L, 4L};
        assertEquals(1.0, HashDistances.lhashSimilarity(left, NONE, longs(1L, 0L, 0L, 0L), NONE));
        assertEquals(0.0, HashDistances.lhashSimilarity(left, NONE, longs(9L, 9L, 9L, 9L), NONE));
        assertEquals(0.4, HashDistances.lhashSimilarity(
                left, NONE, longs(9L, 2L, 9L, 9L), NONE), 1e-12);
        assertEquals(0.3, HashDistances.lhashSimilarity(
                left, NONE, longs(9L, 9L, 3L, 9L), NONE), 1e-12);
        assertEquals(0.2, HashDistances.lhashSimilarity(
                left, NONE, longs(9L, 9L, 9L, 4L), NONE), 1e-12);
        // windows are compared as sets: {5, 6} against {6, 7} share one of three
        assertEquals(0.9 + 0.1 / 3.0, HashDistances.lhashSimilarity(left, longs(6L, 5L, 5L),
                longs(9L, 2L, 3L, 4L), longs(7L, 6L)), 1e-12);
    }

    @Test
    void laneBytesAreBigEndian() {
        assertArrayEquals(ByteBuffer.allocate(16).putLong(1L).putLong(-2L).array(),
                HashLanes.bytes(longs(1L, -2L, 3L), 2));
        assertArrayEquals(ByteBuffer.allocate(8).putInt(1).putInt(-2).array(),
                HashLanes.bytes(ints(1, -2, 3), 2));
        assertArrayEquals(new byte[0], HashLanes.bytes(NONE, 0));
        assertArrayEquals(new byte[0], HashLanes.bytes(new int[0], 0));
    }

    @Test
    void charactersHashLikeTheirCodeUnits() {
        assertEquals(LaneFnv1a.OFFSET, LaneFnv1a.ofChars(""));
        String text = "aé😀";
        assertEquals(LaneFnv1a.ofInts(text.chars().toArray(), 0, text.length()),
                LaneFnv1a.ofChars(text));
    }

    @Test
    void signaturesMustMatchInShape() {
        assertEquals(1.0, MinHash.jaccardEstimate(NONE, NONE));
        assertEquals(0.5, MinHash.jaccardEstimate(longs(1L, 2L), longs(1L, 3L)));
        assertThrows(IllegalArgumentException.class,
                () -> MinHash.jaccardEstimate(new long[1], new long[2]));
        assertEquals(2, MinHashLsh.keys(new long[6], 2, 3).length);
        assertThrows(IllegalArgumentException.class, () -> MinHashLsh.keys(new long[6], 2, 2));
        assertThrows(IllegalArgumentException.class,
                () -> HammingTopK.fromDistances(new int[1], new long[1], -1));
    }

    @Test
    void featureDomainsAreCanonical() {
        assertEquals("d", ChunkSimHash.empty("d").featureDomain());
        assertEquals(256, ChunkSimHash.empty("d".repeat(256)).featureDomain().length());
        for (String invalid : new String[] {"", " ", " d", "d ", "a\u0007b", "d".repeat(257)}) {
            assertThrows(IllegalArgumentException.class, () -> ChunkSimHash.empty(invalid));
        }
        ChunkSimHash some = ChunkSimHash.fromFeatures("d", longs(-1L), 0, ints(2), 0, 1);
        assertEquals(2, some.totalWeight());
        assertEquals(0, some.repeat(0).featureCount());
        assertEquals(64, some.hammingDistance(ChunkSimHash.empty("d")));
    }

    @Test
    void exponentsNeedDigits() {
        // without digits after the exponent sign, the number ends before the 'e'
        for (String text : new String[] {"1e", "1e+", "1e-", "1e+x"}) {
            assertEquals("1".length(), firstNumberLength(text), text);
        }
        for (String text : new String[] {"1e5", "1e+5", "1E-5", "1.5e10"}) {
            assertEquals(text.length(), firstNumberLength(text), text);
        }
    }

    /** Length of the number token that starts the text: the longest prefix that is one token. */
    private static int firstNumberLength(String text) {
        int length = 0;
        for (int end = 1; end <= text.length(); end++) {
            LHashTokens.Tokens tokens = LHashTokens.tokenize(text.substring(0, end));
            if (tokens.size() == 1 && tokens.ids()[0] == LHashTokens.NUMBER) length = end;
        }
        return length;
    }
}
