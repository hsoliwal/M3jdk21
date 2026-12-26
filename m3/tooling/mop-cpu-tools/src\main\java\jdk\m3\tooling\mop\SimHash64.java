// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.IntStream;

/**
 * SimHash-64 (Charikar) over shingles of {@value #SHINGLE} consecutive tokens. Each shingle (its tokens joined by one
 * space) is hashed with 64-bit FNV-1a over its UTF-8 bytes; bit {@code b} of the result is set when more than half of
 * the shingle hashes have bit {@code b} set. A sequence shorter than one shingle is a single shingle. Similar token
 * sequences give hashes at a small Hamming distance; equal hashes are candidates, never proof of equivalence.
 */
public final class SimHash64 {
    /** Tokens per shingle. */
    public static final int SHINGLE = 3;

    private static final long FNV_OFFSET_BASIS = 0xCBF29CE484222325L;
    private static final long FNV_PRIME = 0x00000100000001B3L;

    private SimHash64() {
    }

    /**
     * Computes the SimHash of a token sequence.
     *
     * @param tokens the tokens
     * @return 16 lower-case hexadecimal digits
     */
    public static String of(List<String> tokens) {
        int windows = Math.max(1, tokens.size() - SHINGLE + 1);
        long[] hashes = IntStream.range(0, windows)
                .mapToLong(i -> fnv1a(String.join(" ", tokens.subList(i, Math.min(tokens.size(), i + SHINGLE)))))
                .toArray();
        long value = IntStream.range(0, Long.SIZE).filter(bit -> 2 * ones(hashes, bit) > hashes.length)
                .mapToLong(bit -> 1L << bit).reduce(0L, (a, b) -> a | b);
        return HexFormat.of().toHexDigits(value);
    }

    /**
     * 64-bit FNV-1a over the UTF-8 bytes of a string.
     *
     * @param text the text
     * @return the hash
     */
    public static long fnv1a(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        return IntStream.range(0, bytes.length).mapToLong(i -> bytes[i] & 0xFFL)
                .reduce(FNV_OFFSET_BASIS, (hash, octet) -> (hash ^ octet) * FNV_PRIME);
    }

    private static long ones(long[] hashes, int bit) {
        return Arrays.stream(hashes).filter(h -> ((h >>> bit) & 1L) == 1L).count();
    }
}
