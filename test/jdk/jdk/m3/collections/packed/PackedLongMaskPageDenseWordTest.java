/* SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary Packed mask page selection preserves dense, sparse, tail, offset and alias contracts
 * @modules jdk.m3.collections
 * @compile --patch-module jdk.m3.collections=${test.src}
 *          PackedLongMaskPageDenseWordTest.java
 * @run main/othervm --patch-module jdk.m3.collections=${test.classes}
 *      jdk.m3.collections.packed.PackedLongMaskPageDenseWordTest
 */
package jdk.m3.collections.packed;

import java.util.Arrays;
import java.util.Random;
import jdk.internal.m3.collections.packed.PackedLongMaskPage;
import jdk.internal.m3.collections.packed.PackedLongMaskPageNative;

public final class PackedLongMaskPageDenseWordTest {
    private static long checks;
    private static boolean nativeEnabled;

    private PackedLongMaskPageDenseWordTest() { }

    public static void main(String[] args) {
        checks = 0;
        nativeEnabled = false;
        String nativePath = System.getProperty("m3.native.path");
        if (nativePath != null && !nativePath.isBlank()) {
            System.load(nativePath);
            nativeEnabled = true;
        } else if (args.length == 1 && "--native".equals(args[0])) {
            System.loadLibrary("m3_collections_packed");
            nativeEnabled = true;
        } else if (Boolean.getBoolean("m3.collections.all.native.required")) {
            throw new AssertionError("required native library path missing");
        }
        Random random = new Random(0x6d3370616765L);
        int[] ranges = {0, 1, 2, 31, 63, 64, 65, 66, 127, 128, 129, 193};
        int[] budgets = {0, 1, 2, 63, 64, 65, 127, 128, 200, Integer.MAX_VALUE};
        for (int range : ranges) {
            for (int pattern = 0; pattern < 7; pattern++) {
                long[] mask = mask(range, pattern, random);
                for (int from : new int[] {0, 1, 7}) {
                    long[] source = data(from + range + 12, random);
                    for (int skip : budgets) {
                        for (int limit : budgets) {
                            valid(source, from, range, mask, skip, limit, false, 3);
                            valid(source, from, range, mask, skip, limit, true, from);
                            valid(source, from, range, mask, skip, limit, true, 0);
                        }
                    }
                }
            }
        }
        for (int i = 0; i < 2_000; i++) {
            int range = random.nextInt(1025);
            int from = random.nextInt(17);
            long[] source = data(from + range + 12, random);
            long[] mask = mask(range, random.nextInt(7), random);
            int skip = random.nextInt(range + 2);
            int limit = random.nextInt(range + 2);
            valid(source, from, range, mask, skip, limit, false, random.nextInt(8));
            valid(source, from, range, mask, skip, limit, true, random.nextInt(from + 1));
        }
        invalid();
        System.out.println("PackedLongMaskPage dense/sparse checks=" + checks
                + " native=" + nativeEnabled);
    }

    private static long[] data(int length, Random random) {
        long[] values = new long[length];
        for (int i = 0; i < length; i++) {
            values[i] = switch (i % 7) {
                case 0 -> Long.MIN_VALUE;
                case 1 -> Long.MAX_VALUE;
                case 2 -> 0L;
                default -> random.nextLong();
            };
        }
        return values;
    }

    private static long[] mask(int range, int pattern, Random random) {
        long[] words = new long[(range + 63) / 64 + 1];
        for (int i = 0; i < words.length; i++) {
            words[i] = switch (pattern) {
                case 0 -> 0L;
                case 1 -> -1L;
                case 2 -> 0x5555555555555555L;
                case 3 -> i % 2 == 0 ? -1L : 0L;
                case 4 -> i % 2 == 0 ? random.nextLong() : -1L;
                case 5 -> 1L << (i % 64);
                default -> random.nextLong();
            };
        }
        // Out-of-range high bits and extra words must never produce payload.
        int tail = range % 64;
        if (tail != 0) words[range / 64] |= -1L << tail;
        words[words.length - 1] = -1L;
        return words;
    }

    private static void valid(long[] original, int from, int range, long[] mask,
            int skip, int limit, boolean alias, int offset) {
        long[] expected = alias ? original.clone() : new long[range + offset + 7];
        if (!alias) Arrays.fill(expected, 0x123456789abcdefL);
        long[] javaSource = original.clone();
        long[] nativeSource = original.clone();
        long[] javaOut = alias ? javaSource : expected.clone();
        long[] nativeOut = alias ? nativeSource : expected.clone();
        long[] originalMask = mask.clone();
        int omitted = 0;
        int count = 0;
        // Independent scalar oracle: no popcount, trailing-zero scan or bulk copy.
        for (int i = 0; i < range && count < limit; i++) {
            if ((mask[i / 64] & (1L << (i % 64))) != 0) {
                if (omitted < skip) omitted++;
                else expected[offset + count++] = original[from + i];
            }
        }
        int javaCount = PackedLongMaskPage.copyPage(javaSource, from, from + range,
                mask, skip, limit, javaOut, offset);
        int nativeCount = nativeEnabled
                ? PackedLongMaskPageNative.copyPage(nativeSource, from, from + range,
                        mask, skip, limit, nativeOut, offset)
                : count;
        check(javaCount == count && nativeCount == count, "count");
        check(Arrays.equals(javaOut, expected), "Java payload or sentinels");
        if (nativeEnabled) {
            check(Arrays.equals(nativeOut, expected), "JNI payload or sentinels");
        }
        check(Arrays.equals(mask, originalMask), "borrowed mask mutated");
        if (!alias) {
            check(Arrays.equals(javaSource, original), "Java source mutated");
            if (nativeEnabled) {
                check(Arrays.equals(nativeSource, original), "JNI source mutated");
            }
        }
    }

    private static void invalid() {
        long[] source = {11, 22, 33, 44};
        long[] mask = {-1L};
        long[] out = {91, 92, 93, 94};
        expect(NullPointerException.class, null, 0, 1, mask, 0, 1, out, 0);
        expect(NullPointerException.class, source, 0, 1, null, 0, 1, out, 0);
        expect(NullPointerException.class, source, 0, 1, mask, 0, 1, null, 0);
        expect(IndexOutOfBoundsException.class, source, -1, 1, mask, 0, 1, out, 0);
        expect(IndexOutOfBoundsException.class, source, 2, 1, mask, 0, 1, out, 0);
        expect(IndexOutOfBoundsException.class, source, 0, 5, mask, 0, 1, out, 0);
        expect(IndexOutOfBoundsException.class, source, 0, 4, mask, -1, 1, out, 0);
        expect(IndexOutOfBoundsException.class, source, 0, 4, mask, 0, -1, out, 0);
        expect(IndexOutOfBoundsException.class, source, 0, 4, mask, 0, 4, out, 1);
        expect(IndexOutOfBoundsException.class, source, 0, 4, mask, 0, 0, out, 5);
        expect(IndexOutOfBoundsException.class, source, 0, 4, new long[0], 0, 0, out, 0);
        expect(IllegalArgumentException.class, source, 0, 4, mask, 0, 1, source, 1);
        expect(IllegalArgumentException.class, source, 0, 4, source, 0, 1, out, 0);
        expect(IllegalArgumentException.class, source, 0, 4, mask, 0, 1, mask, 0);
    }

    private static void expect(Class<? extends RuntimeException> type,
            long[] source, int from, int to, long[] mask, int skip, int limit,
            long[] out, int offset) {
        long[] oldSource = source == null ? null : source.clone();
        long[] oldMask = mask == null ? null : mask.clone();
        long[] oldOut = out == null ? null : out.clone();
        boolean[] backends = nativeEnabled ? new boolean[] {false, true}
                : new boolean[] {false};
        for (boolean nativeCall : backends) {
            try {
                if (nativeCall) PackedLongMaskPageNative.copyPage(source, from, to,
                        mask, skip, limit, out, offset);
                else PackedLongMaskPage.copyPage(source, from, to, mask, skip, limit, out, offset);
                throw new AssertionError("expected " + type.getName());
            } catch (RuntimeException ex) {
                check(ex.getClass() == type, "exception class: " + ex);
            }
            check(Arrays.equals(source, oldSource), "source changed on refusal");
            check(Arrays.equals(mask, oldMask), "mask changed on refusal");
            check(Arrays.equals(out, oldOut), "output changed on refusal");
        }
    }

    private static void check(boolean condition, String description) {
        checks++;
        if (!condition) throw new AssertionError(description);
    }
}
