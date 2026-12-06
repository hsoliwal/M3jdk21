/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation. This file is subject to the
 * "Classpath" exception as provided in the LICENSE file that accompanied
 * this code.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 */

/*
 * @test
 * @summary Match Java and required libjava mask extraction across clipped input and output chunk boundaries
 * @compile --patch-module java.base=${test.src} M3CollectionMaskChunkParity.java
 * @run main/othervm -Xcheck:jni --patch-module java.base=${test.classes} java.util.M3CollectionMaskChunkParity
 * @run main/othervm -Xint -Xcheck:jni -Djdk.m3.collectionMasks.native=true --patch-module java.base=${test.classes} java.util.M3CollectionMaskChunkParity
 */
package java.util;

public class M3CollectionMaskChunkParity {
    private static int checks;
    private M3CollectionMaskChunkParity() { }

    public static void main(String[] args) {
        // Standalone qualification may preload a library compiled from the exact
        // product C owner. The installed jtreg path resolves its libjava export.
        if (args.length == 1) {
            System.load(args[0]);
        }
        var random = new Random(0x4d334a444bL);
        int[] boundary = {0, 1, 31, 63, 64, 65, 255, 256, 257,
                8_191, 8_192, 8_193, 8_255, 8_256, 8_257, 16_384, 16_511};
        long[] words = new long[258];
        for (int style = 0; style < 7; style++) {
            for (int i = 0; i < words.length; i++) {
                words[i] = switch (style) {
                    case 0 -> 0L;
                    case 1 -> -1L;
                    case 2 -> Long.MIN_VALUE | 1L;
                    case 3 -> i % 4 == 0 ? 1L : -1L; // full words cross a partially filled output chunk
                    case 4 -> i % 127 == 0 ? 0L : -1L;
                    case 5 -> random.nextLong();
                    default -> i % 2 == 0 ? 0x5555555555555555L : 0xaaaaaaaaaaaaaaaaL;
                };
            }
            for (int from : boundary) {
                for (int to : boundary) {
                    if (from <= to) {
                        test(words, from, to);
                    }
                }
            }
            for (int delta = -1; delta <= 1; delta++) {
                test(words, 65, 65 + 128 * 64 + delta);
                test(words, 127, 127 + 256 + delta);
            }
        }
        expect(NullPointerException.class, () -> M3CollectionMasks.selected0(null, 0, 0));
        expect(IndexOutOfBoundsException.class, () -> M3CollectionMasks.selected0(words, -1, 0));
        expect(IndexOutOfBoundsException.class, () -> M3CollectionMasks.selected0(words, 64, 63));
        expect(IndexOutOfBoundsException.class, () ->
                M3CollectionMasks.selected0(words, 1, words.length * 64 + 1));
        expect(IndexOutOfBoundsException.class, () ->
                M3CollectionMasks.selected0(words, Integer.MAX_VALUE, Integer.MAX_VALUE));
        test(new long[0], 0, 0);
        System.out.println("M3CollectionMaskChunkParity checks=" + checks);
    }

    private static void test(long[] words, int from, int to) {
        long[] immutableWitness = words.clone();
        int[] expected = new int[to - from];
        int count = 0;
        for (int bit = from; bit < to; bit++) {
            if ((words[bit / 64] & (1L << (bit % 64))) != 0L) {
                expected[count++] = bit;
            }
        }
        expected = Arrays.copyOf(expected, count);
        equal(expected, M3CollectionMasks.selectedJava(words, from, to), "Java", from, to);
        int[] nativeResult = M3CollectionMasks.selectedNative(words, from, to);
        equal(expected, nativeResult, "required JNI", from, to);
        if (count != 0) {
            nativeResult[0] = -1;
        }
        equal(expected, M3CollectionMasks.selected(words, from, to), "dispatch", from, to);
        if (!Arrays.equals(words, immutableWitness)) {
            throw new AssertionError("mask changed");
        }
        checks++;
    }

    private static void equal(int[] expected, int[] actual, String lane, int from, int to) {
        if (!Arrays.equals(expected, actual)) {
            throw new AssertionError(lane + " did not match scalar oracle for [" + from + ", " + to + ")");
        }
        checks++;
    }

    private static void expect(Class<? extends RuntimeException> type, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException failure) {
            if (failure.getClass() == type) {
                checks++;
                return;
            }
            throw failure;
        }
        throw new AssertionError("expected " + type.getName());
    }
}
