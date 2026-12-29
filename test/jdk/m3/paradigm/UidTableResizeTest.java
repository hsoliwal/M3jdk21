/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Adding and removing a few entries at the size limit of a table does not copy the whole
 *          table each time
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main UidTableResizeTest
 */

import jdk.internal.m3.paradigm.context.UidTable;

public class UidTableResizeTest {
    public static void main(String[] args) {
        UidTable<Integer> table = new UidTable<>();
        int size = 0;
        while (table.capacity() == 8) table.put(0, size, size++);
        check(6, size);

        int resized = 0;
        for (int round = 0; round < 100; round++) {
            int before = table.capacity();
            table.remove(0, --size);
            table.remove(0, --size);
            if (table.capacity() != before) resized++;
            before = table.capacity();
            table.put(0, size, size++);
            table.put(0, size, size++);
            if (table.capacity() != before) resized++;
        }
        check(0, resized);

        // It still grows, keeps every entry, and gives the space back.
        for (int n = size; n < 5_000; n++) table.put(0, n, n);
        check(8192, table.capacity());
        for (int n = 4_999; n >= 0; n--) {
            check(n, table.get(0, n));
            check(n, table.remove(0, n));
            if (table.capacity() > 8 && (n + 2) * 32 < table.capacity() * 5) {
                throw new AssertionError(n + " entries in " + table.capacity());
            }
        }
        check(8, table.capacity());
        check(0, table.size());
    }

    private static void check(Object wanted, Object got) {
        if (!wanted.equals(got)) throw new AssertionError("wanted " + wanted + ", got " + got);
    }
}
