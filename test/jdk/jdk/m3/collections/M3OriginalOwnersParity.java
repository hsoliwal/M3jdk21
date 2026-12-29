/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;

/** Self-contained source-owner parity test; the native shared library is not installed. */
public final class M3OriginalOwnersParity {
    private static long checks;
    private static long scenarios;
    private M3OriginalOwnersParity() { }

    private static void check(boolean ok, String reason) {
        checks++;
        if (!ok) throw new AssertionError(reason + "; scenario=" + scenarios);
    }

    private static int[] expected(byte[] flags, int required, int excluded) {
        int[] slots = new int[flags.length];
        int count = 0;
        for (int i = 0; i < flags.length; i++) {
            int bits = flags[i] & 0xff;
            if ((bits & required) == required && (bits & excluded) == 0) {
                slots[count++] = i;
            }
        }
        return Arrays.copyOf(slots, count);
    }

    private static void selector(int seed, Random random) {
        scenarios++;
        int length = random.nextInt(259);
        byte[] flags = new byte[length];
        random.nextBytes(flags);
        int required = random.nextInt(256);
        int excluded = random.nextInt(256);
        int[] oracle = expected(flags, required, excluded);
        int[] actual = IndexMaskCompactor.selectPositions(flags, required, excluded,
                IndexMaskCompactor.Backend.JAVA);
        check(Arrays.equals(oracle, actual), "required/excluded logical positions");
        check(IndexMaskCompactor.selectedCount(flags, required, excluded) == oracle.length,
                "required/excluded count");
        if (excluded == 0) {
            check(Arrays.equals(IndexMaskCompactor.selectPositions(flags, required,
                    IndexMaskCompactor.Backend.JAVA), oracle), "required-only delegate");
        }
        int offset = 2;
        int cursor = 0;
        ArrayList<Integer> pages = new ArrayList<>();
        while (cursor < length) {
            int[] buffer = new int[12];
            Arrays.fill(buffer, -9876543);
            int budget = 1 + random.nextInt(8);
            long receipt = IndexMaskCompactor.selectPositionsPage(flags, cursor,
                    length - cursor, required, excluded, buffer, offset, budget,
                    IndexMaskCompactor.Backend.JAVA);
            int next = (int) (receipt >>> 32);
            int written = (int) receipt;
            check(next > cursor && next <= length, "page must advance bounded cursor");
            check(written >= 0 && written <= budget, "bounded page output");
            check(buffer[0] == -9876543 && buffer[1] == -9876543
                    && buffer[offset + written] == -9876543,
                    "output prefix and suffix guards");
            for (int i = 0; i < written; i++) pages.add(buffer[offset + i]);
            cursor = next;
        }
        check(pages.size() == oracle.length, "paged count");
        for (int i = 0; i < oracle.length; i++) {
            check(pages.get(i) == oracle[i], "paged selector order");
        }
        if (length != 0) {
            int[] untouched = {-11, -11, -11};
            try {
                IndexMaskCompactor.selectPositionsPage(flags, 0, length,
                        required, excluded, untouched, 1, 0,
                        IndexMaskCompactor.Backend.JAVA);
                throw new AssertionError("zero-capacity nonempty page accepted");
            } catch (IllegalArgumentException expected) {
                check(Arrays.equals(untouched, new int[] {-11,-11,-11}),
                        "refusal output untouched");
            }
        }
        if (!IndexMaskCompactor.nativeAvailable()) {
            try {
                IndexMaskCompactor.selectPositions(flags, required,
                        IndexMaskCompactor.Backend.NATIVE_REQUIRED);
                throw new AssertionError("native requested without native library");
            } catch (UnsatisfiedLinkError expected) {
                checks++;
            }
        }
    }

    private static void deque(Random random) {
        scenarios++;
        int capacity = 1 + random.nextInt(256);
        M3ArrayDeque<String> deque = new M3ArrayDeque<>(capacity);
        for (int i = 0; i < capacity; i++) deque.addLast("record:" + i);
        int rotations = random.nextInt(capacity);
        for (int i = 0; i < rotations; i++) {
            deque.pollFirst();
            deque.addLast("rotated:" + i);
        }
        int retained = random.nextInt(capacity + 1);
        while (deque.size() > retained) deque.pollLast();
        int[] sourceBits = new int[retained];
        for (int i = 0; i < retained; i++) {
            int mask = random.nextInt(128) << 1;
            deque.updateState(i, mask, 0);
            sourceBits[i] = deque.stateAt(i);
        }
        int required = random.nextInt(256);
        int excluded = random.nextInt(256) & ~required;
        ArrayList<Integer> expected = new ArrayList<>();
        for (int i = 0; i < retained; i++) {
            if ((sourceBits[i] & required) == required
                    && (sourceBits[i] & excluded) == 0) {
                expected.add(deque.physicalIndex(i));
            }
        }
        int[] actual = deque.selectedPhysicalIndices(required, excluded,
                IndexMaskCompactor.Backend.JAVA);
        check(actual.length == expected.size(), "original deque selected count");
        for (int i = 0; i < actual.length; i++) {
            check(actual[i] == expected.get(i), "deque selected physical indices");
        }
        check(deque.size() == retained, "selection does not mutate owner");
        check(deque.capacity() == capacity, "selection does not resize owner");
        long epoch = deque.revision();
        try {
            deque.selectedPhysicalIndices(1, 1, IndexMaskCompactor.Backend.JAVA);
            throw new AssertionError("deque must reject contradictory masks");
        } catch (IllegalArgumentException expectedFailure) {
            check(epoch == deque.revision(), "contradictory mask refusal leaves owner unchanged");
        }
        if (!IndexMaskCompactor.nativeAvailable()) {
            try {
                deque.selectedPhysicalIndices(1, 0, IndexMaskCompactor.Backend.NATIVE_REQUIRED);
                throw new AssertionError("deque must reject unavailable required JNI");
            } catch (UnsatisfiedLinkError expectedFailure) {
                check(epoch == deque.revision(), "JNI refusal leaves owner unchanged");
            }
        }
    }

    public static void main(String[] args) {
        Random random = new Random(0x6d334a444b32315aL);
        for (int step = 0; step < 4800; step++) {
            selector(step, random);
            deque(random);
        }
        System.out.println("PASS actual M3JDK21 Java owners: scenarios=" + scenarios
                + " checks=" + checks + " nativeLoaded="
                + IndexMaskCompactor.nativeAvailable());
    }
}
