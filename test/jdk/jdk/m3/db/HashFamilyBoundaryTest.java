// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.db;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

/** Distances, lanes and signatures at their limits, and the arguments they refuse. */
final class HashFamilyBoundaryTest {
    private static final long[] NONE = {};

    /** The summary test is a main program; run it here so that Maven runs it too. */
    @Test
    void chunkSimHashSelfTest() {
        ChunkSimHashTest.main(new String[0]);
    }

    @Test
    void hammingCountsDifferingBits() {
        assertEquals(0, HashDistances.hamming(5L, 5L));
        assertEquals(64, HashDistances.hamming(0L, -1L));
        assertArrayEquals(new int[] {0, 1, 2}, HashDistances.hammingAll(0L, new long[] {0L, 1L, 3L, 7L}, 3));
        assertArrayEquals(new int[0], HashDistances.hammingAll(9L, NONE, 0));
    }

    @Test
    void jaccardOfTwoEmptyLanesIsOne() {
        assertEquals(1.0, HashDistances.jaccard(NONE, 0, NONE, 0));
        assertEquals(0.0, HashDistances.jaccard(new long[] {1L}, 1, NONE, 0));
        assertEquals(1.0 / 3.0, HashDistances.jaccard(new long[] {1L, 2L}, 2, new long[] {2L, 3L}, 2));
    }

    @Test
    void lhashSimilarityAddsTheWeightOfEachEqualLevel() {
        long[] left = {1L, 2L, 3L, 4L};
        assertEquals(1.0, HashDistances.lhashSimilarity(left, NONE, new long[] {1L, 0L, 0L, 0L}, NONE));
        assertEquals(0.0, HashDistances.lhashSimilarity(left, NONE, new long[] {9L, 9L, 9L, 9L}, NONE));
        assertEquals(0.4, HashDistances.lhashSimilarity(left, NONE, new long[] {9L, 2L, 9L, 9L}, NONE), 1e-12);
        assertEquals(0.3, HashDistances.lhashSimilarity(left, NONE, new long[] {9L, 9L, 3L, 9L}, NONE), 1e-12);
        assertEquals(0.2, HashDistances.lhashSimilarity(left, NONE, new long[] {9L, 9L, 9L, 4L}, NONE), 1e-12);
        // windows are compared as sets: {5, 6} against {6, 7} share one of three
        assertEquals(0.9 + 0.1 / 3.0, HashDistances.lhashSimilarity(left, new long[] {6L, 5L, 5L},
                new long[] {9L, 2L, 3L, 4L}, new long[] {7L, 6L}), 1e-12);
    }

    @Test
    void laneBytesAreBigEndianAndBounded() {
        assertArrayEquals(ByteBuffer.allocate(16).putLong(1L).putLong(-2L).array(),
                HashLanes.bytes(new long[] {1L, -2L, 3L}, 2));
        assertArrayEquals(ByteBuffer.allocate(8).putInt(1).putInt(-2).array(),
                HashLanes.bytes(new int[] {1, -2, 3}, 2));
        assertArrayEquals(new byte[0], HashLanes.bytes(NONE, 0));
        assertArrayEquals(new byte[0], HashLanes.bytes(new int[0], 0));
    }

    @Test
    void charactersHashLikeTheirCodeUnits() {
        assertEquals(LaneFnv1a.OFFSET, LaneFnv1a.ofChars(""));
        String text = "aé😀";
        assertEquals(LaneFnv1a.ofInts(text.chars().toArray(), 0, text.length()), LaneFnv1a.ofChars(text));
    }

    @Test
    void signaturesMustMatchInLengthAndBands() {
        assertEquals(1.0, MinHash.jaccardEstimate(NONE, NONE));
        assertEquals(0.5, MinHash.jaccardEstimate(new long[] {1L, 2L}, new long[] {1L, 3L}));
        assertThrows(IllegalArgumentException.class, () -> MinHash.jaccardEstimate(new long[1], new long[2]));
        assertEquals(2, MinHashLsh.keys(new long[6], 2, 3).length);
        assertThrows(IllegalArgumentException.class, () -> MinHashLsh.keys(new long[6], 2, 2));
        assertThrows(IllegalArgumentException.class, () -> HammingTopK.fromDistances(new int[1], new long[1], -1));
    }

    @Test
    void featureDomainsAreBoundedPrintableAndStripped() {
        assertEquals("d", ChunkSimHash.empty("d").featureDomain());
        assertEquals(256, ChunkSimHash.empty("d".repeat(256)).featureDomain().length());
        for (String invalid : new String[] {"", " ", " d", "d ", "a\u0007b", "d".repeat(257)}) {
            assertThrows(IllegalArgumentException.class, () -> ChunkSimHash.empty(invalid));
        }
        ChunkSimHash some = ChunkSimHash.fromFeatures("d", new long[] {-1L}, 0, new int[] {2}, 0, 1);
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

    /** Length of the number token that starts {@code text}: the longest prefix that is one token on its own. */
    private static int firstNumberLength(String text) {
        int length = 0;
        for (int end = 1; end <= text.length(); end++) {
            LHashTokens.Tokens tokens = LHashTokens.tokenize(text.substring(0, end));
            if (tokens.size() == 1 && tokens.ids()[0] == LHashTokens.NUMBER) length = end;
        }
        return length;
    }
}
