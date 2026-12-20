/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary The indexed list grows its slot lanes by half again also past 1,431,655,765 slots,
 *          where the sum wrapped in int and the lanes were cut to nine slots
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @run main IndexedListGrowthTest
 */

import java.lang.reflect.Method;
import java.util.ListIterator;
import jdk.internal.m3.collections.IndexedList;

public class IndexedListGrowthTest {
    private static final int MAX_CAPACITY = Integer.MAX_VALUE - 8;

    private static int checks;
    private static int failed;

    public static void main(String[] args) throws ReflectiveOperationException {
        Method nextCapacity = IndexedList.class.getDeclaredMethod("nextCapacity", int.class);
        nextCapacity.setAccessible(true);
        for (int previous = -1; previous <= 1 << 16; previous++) {
            capacity(nextCapacity, previous);
        }
        int[] large = {1 << 20, 1_000_000_000, 1_431_655_764, 1_431_655_765, 1_431_655_766,
                1_431_655_767, 1_500_000_000, 2_000_000_000, MAX_CAPACITY - 1};
        for (int previous : large) {
            capacity(nextCapacity, previous);
        }
        list();
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("IndexedListGrowthTest PASS checks=" + checks);
    }

    /** 8 for no slots, else previous + previous / 2 + 1, at least 8 and at most MAX_CAPACITY. */
    private static void capacity(Method nextCapacity, int previous)
            throws ReflectiveOperationException {
        long expected = previous < 0 ? 8
                : Math.min(MAX_CAPACITY, Math.max(8L, (long) previous + (previous >> 1) + 1));
        Object actual = nextCapacity.invoke(null, previous);
        check(Integer.valueOf((int) expected).equals(actual),
                "nextCapacity(" + previous + "): expected " + expected + " but was " + actual);
    }

    /** The list keeps every element across its growths. */
    private static void list() {
        IndexedList<Integer> list = new IndexedList<>();
        int count = 100_000;
        for (int i = 0; i < count; i++) {
            list.add(i);
        }
        list.add(0, -1);
        check(list.size() == count + 1, "size " + list.size());
        boolean same = list.get(0) == -1;
        ListIterator<Integer> cursor = list.listIterator(1);
        for (int i = 0; i < count && same; i++) {
            same = cursor.next() == i;
        }
        check(same, "the list lost or reordered elements");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            failed++;
            System.out.println("failed: " + message);
        }
    }
}
