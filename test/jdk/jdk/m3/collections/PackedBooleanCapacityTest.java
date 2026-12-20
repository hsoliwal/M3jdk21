/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The capacity of a packed boolean list is Integer.MAX_VALUE when its words hold 2^31
 *          bits or more, after construction and after growth, and the word count otherwise
 * @modules jdk.m3.collections
 * @run main/othervm -Xmx1g PackedBooleanCapacityTest
 */

import java.util.Objects;

import jdk.m3.collections.packed.PackedBooleanList;

public class PackedBooleanCapacityTest {
    private static int checks;
    private static int failed;

    public static void main(String[] args) {
        for (int bits : new int[] {0, 1, 63, 64, 65, 1000, 1 << 20}) {
            long words = (bits + 63L) >>> 6;
            PackedBooleanList list = new PackedBooleanList(bits);
            same((int) (words << 6), list.capacity(), "capacity of " + bits + " bits");
            same(words * Long.BYTES, list.payloadBytes(), "payload of " + bits + " bits");
        }

        // 2^25 - 1 words hold Integer.MAX_VALUE - 63 bits; 2^25 words hold 2^31, past an int
        check(Integer.MAX_VALUE - 63, Integer.MAX_VALUE - 63, (1L << 25) - 1);
        check(Integer.MAX_VALUE - 62, Integer.MAX_VALUE, 1L << 25);
        check(Integer.MAX_VALUE, Integer.MAX_VALUE, 1L << 25);

        // growth by half: 22,500,000 words become 33,750,001, more than 2^25
        PackedBooleanList grown = new PackedBooleanList(1_440_000_000);
        same(1_440_000_000, grown.capacity(), "capacity before growth");
        grown.ensureCapacity(1_440_000_001);
        same(33_750_001L * Long.BYTES, grown.payloadBytes(), "payload after growth");
        same(Integer.MAX_VALUE, grown.capacity(), "capacity after growth");
        grown.add(true);
        same(1, grown.size(), "size after an add");
        same(true, grown.get(0), "value after an add");

        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("PackedBooleanCapacityTest PASS checks=" + checks);
    }

    private static void check(int bits, int capacity, long words) {
        PackedBooleanList list = new PackedBooleanList(bits);
        same(capacity, list.capacity(), "capacity of " + bits + " bits");
        same(words * Long.BYTES, list.payloadBytes(), "payload of " + bits + " bits");
        same(0, list.size(), "size of " + bits + " bits");
    }

    private static void same(Object expected, Object actual, String what) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            failed++;
            System.out.println("failed: " + what + ": expected " + expected + " but was " + actual);
        }
    }
}
