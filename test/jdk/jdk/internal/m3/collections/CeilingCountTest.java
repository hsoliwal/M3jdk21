/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Chunk, page, state-word and sample counts that round a quotient up are right also
 *          when the two operands add up past Integer.MAX_VALUE
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 *          jdk.m3.collections/jdk.internal.m3.collections.packed:+open
 *          jdk.m3.collections/jdk.m3.collections.packed:+open
 * @run main CeilingCountTest
 */

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.LongStream;
import jdk.internal.m3.collections.ArrayTable;
import jdk.internal.m3.collections.ScatterGatherIO;
import jdk.internal.m3.collections.packed.PackedLongLongPagedSortedMap;
import jdk.internal.m3.collections.packed.PackedLongPagedSortedSet;
import jdk.m3.collections.packed.EliasFanoLongList;

/**
 * Every check runs; the failures are reported together at the end. Inputs that need more than
 * about 1 GB of heap (a table of 2^31 - 60 cells, an Elias-Fano list of 2^31 - 100 values, a
 * paged set or map of 2^30 + 2 values) are not built here: their page count is checked on the
 * private divideCeiling of the two paged owners, and the other two at small sizes only.
 */
public class CeilingCountTest {
    private static final int MAX = Integer.MAX_VALUE;
    private static final List<String> FAILURES = new ArrayList<>();
    private static int checks;

    public static void main(String[] args) throws Exception {
        scatterChunks();
        pageCounts(PackedLongPagedSortedSet.class);
        pageCounts(PackedLongLongPagedSortedMap.class);
        pagedOwnersKeepEveryValue();
        tableStateWords();
        eliasFanoSamples();
        System.out.println(checks + " checks, " + FAILURES.size() + " failed");
        if (!FAILURES.isEmpty()) {
            throw new AssertionError(FAILURES.size() + " of " + checks + " checks failed:\n"
                    + String.join("\n", FAILURES));
        }
    }

    /** remaining + chunkSize - 1 wrapped: a negative array size, or no chunk at all. */
    private static void scatterChunks() {
        scatter(10, 3, 3, 3, 3, 1);
        scatter(10, 10, 10);
        scatter(10, 11, 10);
        scatter(0, 5);
        scatter(2, MAX, 2); // was NegativeArraySizeException: (2 + MAX - 1) / MAX = -1
        scatter(4, MAX, 4); // was no chunk: (4 + MAX - 1) / MAX = 0, the 4 bytes were dropped
        scatter(4, MAX - 1, 4);
        scatter(1 << 20, MAX - (1 << 19), 1 << 20);
        try {
            ScatterGatherIO.scatter(ByteBuffer.allocate(3), 0);
            fail("scatter(3 bytes, 0): no exception");
        } catch (ArithmeticException expected) {
            checks++;
        }
    }

    private static void scatter(int bytes, int chunkSize, int... expected) {
        String what = "scatter(" + bytes + " bytes, " + chunkSize + ")";
        ByteBuffer source = ByteBuffer.allocate(bytes);
        for (int i = 0; i < bytes; i++) {
            source.put(i, (byte) i);
        }
        ByteBuffer[] chunks;
        try {
            chunks = ScatterGatherIO.scatter(source, chunkSize);
        } catch (RuntimeException e) {
            fail(what + " threw " + e);
            return;
        }
        int[] sizes = Arrays.stream(chunks).mapToInt(ByteBuffer::remaining).toArray();
        check(Arrays.equals(expected, sizes),
                what + ": chunk sizes " + Arrays.toString(sizes) + ", expected "
                        + Arrays.toString(expected));
        check(source.remaining() == 0, what + ": " + source.remaining() + " bytes left");
        int next = 0;
        boolean same = true;
        for (ByteBuffer chunk : chunks) {
            while (chunk.hasRemaining()) {
                same &= chunk.get() == (byte) next++;
            }
        }
        check(same && next == bytes, what + ": the chunks hold " + next + " bytes in order");
    }

    /** The page count of a paged owner: (value + divisor - 1) / divisor wrapped. */
    private static void pageCounts(Class<?> owner) throws Exception {
        Method divide = owner.getDeclaredMethod("divideCeiling", int.class, int.class);
        divide.setAccessible(true);
        int[][] cases = { // value, divisor, pages
            {0, 4, 0}, {1, 4, 1}, {4, 4, 1}, {5, 4, 2}, {64, 64, 1}, {65, 64, 2},
            {(1 << 30) + 2, (1 << 30) + 1, 2}, // was -1, so one page of 2^30 + 1 values
            {MAX, 4, 1 << 29}, {MAX, MAX, 1}, {MAX - 10, 20, 107_374_182}, {MAX, 1 << 30, 2},
        };
        for (int[] c : cases) {
            int pages = (Integer) divide.invoke(null, c[0], c[1]);
            check(pages == c[2], owner.getSimpleName() + ".divideCeiling(" + c[0] + ", " + c[1]
                    + ") = " + pages + ", expected " + c[2]);
        }
    }

    /** Small sizes through the rebuild that counts pages: every value stays, in order. */
    private static void pagedOwnersKeepEveryValue() {
        for (int n : new int[] {1, 3, 4, 5, 8, 9, 100}) {
            long[] values = LongStream.range(0, n).map(i -> 3 * i + 1).toArray();
            long[] reversed = LongStream.range(0, n).map(i -> values[n - 1 - (int) i]).toArray();
            int pages = (n + 3) / 4;
            PackedLongPagedSortedSet set = new PackedLongPagedSortedSet(0, 4);
            check(set.addAll(reversed) == n, "set of " + n + ": added count");
            check(Arrays.equals(values, set.toArray()), "set of " + n + ": " + set.size());
            check(set.pageCount() == pages, "set of " + n + ": " + set.pageCount() + " pages");
            PackedLongLongPagedSortedMap map = new PackedLongLongPagedSortedMap(0, 4);
            long[] doubled = Arrays.stream(values).map(v -> 2 * v).toArray();
            check(map.putAllSorted(values, doubled) == n, "map of " + n + ": added count");
            boolean all = map.size() == n;
            for (int i = 0; i < n; i++) {
                all &= map.getOrDefault(values[i], -1) == doubled[i];
            }
            check(all, "map of " + n + ": every mapping");
            check(map.pageCount() == pages, "map of " + n + ": " + map.pageCount() + " pages");
        }
    }

    /** One state word per 64 cells, rounded up; the wrap needs over 2^31 - 64 cells (26 GB). */
    private static void tableStateWords() throws Exception {
        Field words = ArrayTable.class.getDeclaredField("stateMaskWords");
        words.setAccessible(true);
        int[][] shapes = {{0, 0}, {1, 1}, {8, 8}, {5, 13}, {64, 65}, {3, 43}};
        for (int[] shape : shapes) {
            List<Integer> rows = keys(shape[0], 0);
            List<Integer> columns = keys(shape[1], 1000);
            ArrayTable<Integer, Integer, String> table = new ArrayTable<>(rows, columns);
            int cells = shape[0] * shape[1];
            int length = ((long[]) words.get(table)).length;
            check(length == (cells + 63) / 64,
                    cells + " cells: " + length + " state words, expected " + (cells + 63) / 64);
            if (cells > 0) {
                table.set(shape[0] - 1, shape[1] - 1, "last");
                check("last".equals(table.at(shape[0] - 1, shape[1] - 1)),
                        cells + " cells: the last cell");
            }
        }
    }

    /** One select sample per 128 values, rounded up; the wrap needs over 2^31 - 128 values. */
    private static void eliasFanoSamples() throws Exception {
        Field samples = EliasFanoLongList.class.getDeclaredField("selectSamples");
        samples.setAccessible(true);
        for (int n : new int[] {0, 1, 127, 128, 129, 256, 257, 1000}) {
            long[] values = LongStream.range(0, n).map(i -> 5 * i).toArray();
            EliasFanoLongList list = new EliasFanoLongList(values);
            int length = ((int[]) samples.get(list)).length;
            check(length == (n + 127) / 128,
                    n + " values: " + length + " samples, expected " + (n + 127) / 128);
            check(Arrays.equals(values, list.toLongArray()), n + " values: read back");
        }
    }

    private static List<Integer> keys(int count, int from) {
        List<Integer> keys = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            keys.add(from + i);
        }
        return keys;
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            FAILURES.add(message);
        }
    }

    private static void fail(String message) {
        checks++;
        FAILURES.add(message);
    }
}
