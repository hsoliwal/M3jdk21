/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 */

/*
 * @test
 * @summary M3LEX001 v3 maps its verified direct-index trailer; refused trailers fall back to the heap build
 * @modules java.base/java.lang:+open
 * @run main/othervm M3LexiconMappedIndexTest
 * @run main/othervm -XX:-CompactStrings M3LexiconMappedIndexTest
 * @run main/othervm -Xint M3LexiconMappedIndexTest
 */

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Exercises the actual java.lang.M3StringPool$Lexicon.open(Path) and
 * java.lang.M3FrozenLexiconIndex. The v3 trailer is built from the geometry
 * that the same VM computes in heap for the equivalent v2 payload, so the
 * mapped and heap owners must answer every lookup identically.
 *
 * <p>Usage: no argument runs the qualification; {@code --measure <words>}
 * prints cold heap-build versus mapped-open time and allocation only.</p>
 */
public class M3LexiconMappedIndexTest {
    private static final long MAGIC = 0x4d334c4558303031L;
    private static final long INDEX_MAGIC = 0x4d334c5849445832L; // M3LXIDX2
    private static final int HEADER = 64;
    private static final int INDEX_HEADER = 64;
    private static final Class<?> LEXICON;
    private static final Class<?> INDEX;
    private static final Method OPEN, FIND_CHAR, FIND_UNIT, FIND_LATIN, FIND_COMPACT, FIND_POINTS;
    private static final Method INDEX_SEED, INDEX_ROWS, INDEX_DISPLACEMENTS, INDEX_AVAILABLE;
    private static final Method HASH_START, HASH_UNIT, HASH_FINISH, CANDIDATE_EXACT;
    private static final Field EXACT_INDEX, EXACT_ROWS, MAPPING, GENERATION;
    private static long checks;

    static {
        try {
            LEXICON = Class.forName("java.lang.M3StringPool$Lexicon");
            INDEX = Class.forName("java.lang.M3FrozenLexiconIndex");
            OPEN = method(LEXICON, "open", Path.class);
            FIND_CHAR = method(LEXICON, "find", char[].class, int.class, int.class);
            FIND_UNIT = method(LEXICON, "findUnit", char.class);
            FIND_LATIN = method(LEXICON, "findLatin1Bytes", byte[].class, int.class, int.class);
            FIND_COMPACT = method(LEXICON, "findCompactBytes",
                    byte[].class, int.class, int.class, byte.class);
            FIND_POINTS = method(LEXICON, "findCodePoints",
                    int[].class, int.class, int.class, int.class);
            INDEX_SEED = method(INDEX, "seed");
            INDEX_ROWS = method(INDEX, "rows");
            INDEX_DISPLACEMENTS = method(INDEX, "displacements");
            INDEX_AVAILABLE = method(INDEX, "available");
            HASH_START = method(INDEX, "exactHashStart", long.class, int.class);
            HASH_UNIT = method(INDEX, "exactHashUnit", long.class, char.class);
            HASH_FINISH = method(INDEX, "exactHashFinish", long.class);
            CANDIDATE_EXACT = method(INDEX, "candidateExact", long.class);
            EXACT_INDEX = field(LEXICON, "exactIndex");
            EXACT_ROWS = field(LEXICON, "exactRows");
            MAPPING = field(LEXICON, "mapping");
            GENERATION = field(LEXICON, "generation64");
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    /** Geometry copied from a heap-built index. */
    private record Geometry(long seed, int[] displacements, int[] rows) { }

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && args[0].equals("--measure")) {
            measure(Integer.parseInt(args[1]));
            return;
        }
        if (args.length != 0) throw new IllegalArgumentException("usage: [--measure <words>]");

        List<String> words = spellings(4096, 20261205L);
        byte[] v2 = encodeV2(words);
        Path v2Path = write("v2", v2);
        Object heap = open(v2Path, "heap v2 owner");
        Object heapIndex = EXACT_INDEX.get(heap);
        Geometry geometry = geometry(heapIndex);
        check(geometry.rows().length >= 2 && geometry.displacements().length >= 1,
                "heap v2 owner has a direct-address geometry to publish");

        byte[] v3 = encodeV3(words, geometry);
        Path v3Path = write("v3", v3);
        Object mapped = open(v3Path, "mapped v3 owner");

        // Structural: the published v3 owner reuses the mapped geometry and holds no heap rebuild.
        Object mappedIndex = EXACT_INDEX.get(mapped);
        check(Boolean.TRUE.equals(method(INDEX, "mapped").invoke(mappedIndex)),
                "v3 owner index is mapped geometry");
        check(((int[]) INDEX_ROWS.invoke(mappedIndex)).length == 0
                && ((int[]) INDEX_DISPLACEMENTS.invoke(mappedIndex)).length == 0,
                "mapped index keeps no heap row or displacement lane (no buildExact rebuild)");
        check(((int[]) EXACT_ROWS.get(mapped)).length == 0, "mapped owner has no heap row view");
        check(Boolean.TRUE.equals(INDEX_AVAILABLE.invoke(mappedIndex)), "mapped index available");
        check(field(INDEX, "mapping").get(mappedIndex) == MAPPING.get(mapped),
                "mapped index retains the owner's exact mapping");
        check((long) INDEX_SEED.invoke(mappedIndex) == geometry.seed(), "mapped seed");
        Method rowSlotCount = method(INDEX, "rowSlotCount");
        Method rowAtSlot = method(INDEX, "rowAtSlot", int.class);
        check((int) rowSlotCount.invoke(mappedIndex) == geometry.rows().length, "mapped slot count");
        for (int slot = 0; slot < geometry.rows().length; slot++) {
            check((int) rowAtSlot.invoke(mappedIndex, slot) == geometry.rows()[slot],
                    "mapped row lane equals heap row lane slot=" + slot);
        }
        check(((int[]) EXACT_ROWS.get(heap)).length == geometry.rows().length
                && !Boolean.TRUE.equals(method(INDEX, "mapped").invoke(heapIndex)),
                "v2 owner keeps its historical heap geometry");
        long generation = (long) GENERATION.get(mapped);
        check(generation == ByteBuffer.wrap(payloadDigest(v3, textEnd(v3))).getLong(),
                "v3 generation is the payload digest prefix");

        // Parity for every fixture key and for misses.
        parity(heap, mapped, words, "mapped");

        // Refused derived trailers: the canonical payload stays admitted, the geometry is rebuilt.
        int indexStart = textEnd(v3);
        int count = words.size();
        int displacementCount = geometry.displacements().length;
        int rowLane = indexStart + INDEX_HEADER + 4 * displacementCount;
        int occupiedSlot = firstSlot(geometry.rows(), true);
        int emptySlot = firstSlot(geometry.rows(), false);
        fallback(heap, words, generation, "no trailer", Arrays.copyOf(v3, indexStart));
        fallback(heap, words, generation, "trailer shorter than its header",
                Arrays.copyOf(v3, indexStart + 32));
        fallback(heap, words, generation, "truncated row lane", Arrays.copyOf(v3, v3.length - 4));
        fallback(heap, words, generation, "trailing bytes after row lane", Arrays.copyOf(v3, v3.length + 4));
        fallback(heap, words, generation, "row lane tampered, binding stale",
                flip(v3, rowLane + 4 * occupiedSlot + 3));
        fallback(heap, words, generation, "displacement lane tampered, binding stale",
                flip(v3, indexStart + INDEX_HEADER + 3));
        fallback(heap, words, generation, "binding digest tampered", flip(v3, indexStart + 40));
        fallback(heap, words, generation, "wrong trailer magic (M3LXIDX1)",
                rebind(putLong(v3, indexStart, 0x4d334c5849445831L)));
        fallback(heap, words, generation, "nonzero flags", rebind(putInt(v3, indexStart + 28, 1)));
        fallback(heap, words, generation, "indexed rows differ from directory",
                rebind(putInt(v3, indexStart + 24, count - 1)));
        fallback(heap, words, generation, "row value above directory",
                rebind(putInt(v3, rowLane + 4 * emptySlot, count + 1)));
        fallback(heap, words, generation, "negative row value",
                rebind(putInt(v3, rowLane + 4 * emptySlot, -1)));
        fallback(heap, words, generation, "extra occupied slot",
                rebind(putInt(v3, rowLane + 4 * emptySlot, 1)));
        fallback(heap, words, generation, "unproven geometry (rows swapped)",
                rebind(swapSlots(v3, rowLane, geometry.rows())));
        fallback(heap, words, generation, "wrong seed", rebind(putLong(v3, indexStart + 8, geometry.seed() + 1)));
        fallback(heap, words, generation, "non-power-of-two slot count",
                rebind(putInt(v3, indexStart + 20, geometry.rows().length - 1)));
        List<String> other = new ArrayList<>(words);
        other.set(other.size() / 2, other.get(other.size() / 2) + "\u0001");
        other.sort(String::compareTo);
        byte[] otherV3 = encodeV3(other, geometry(EXACT_INDEX.get(open(write("other", encodeV2(other)),
                "other heap owner"))));
        fallback(heap, words, generation, "trailer bound to another payload",
                transplantTrailer(v3, otherV3));

        // Container and payload refusals are unchanged: they still throw.
        refuse("version 4", putInt(v3, 8, 4), "unsupported MIndex lexicon version");
        refuse("v3 payload tampered", flip(v3, HEADER + 12 * count), "checksum");
        refuse("v3 sealed over the whole image", sealWholeImage(v3), "checksum");
        refuse("v3 payload beyond image", putLong(v3, 24, (v3.length - HEADER) / 2 + 1L), "dimensions");
        refuse("v3 noncontiguous rows", noncontiguous(v3), "noncontiguous");

        // Empty lexicon: minimal mapped geometry, and the trailer-less heap fallback.
        byte[] emptyV3 = encodeV3(List.of(), new Geometry(0L, new int[] {0}, new int[] {0, 0}));
        Object emptyMapped = open(write("empty-v3", emptyV3), "empty v3 owner");
        check(Boolean.TRUE.equals(method(INDEX, "mapped").invoke(EXACT_INDEX.get(emptyMapped))),
                "empty v3 maps its minimal geometry");
        check(call(FIND_CHAR, emptyMapped, "x".toCharArray(), 0, 1) == -1
                && call(FIND_CHAR, emptyMapped, new char[0], 0, 0) == -1, "empty mapped lexicon misses");
        Object emptyHeap = open(write("empty-v3-bare", Arrays.copyOf(emptyV3, textEnd(emptyV3))),
                "empty trailer-less v3 owner");
        check(!Boolean.TRUE.equals(INDEX_AVAILABLE.invoke(EXACT_INDEX.get(emptyHeap)))
                && call(FIND_CHAR, emptyHeap, "x".toCharArray(), 0, 1) == -1,
                "empty trailer-less v3 keeps the binary path");

        factory();
        lifetime(v3Path, words);
        concurrency(v3Path, heap, words);

        System.out.println("M3_LEXICON_MAPPED_INDEX_PASS checks=" + checks + " words=" + words.size()
                + " slots=" + geometry.rows().length + " buckets=" + displacementCount);
        measure(words, v2Path, v3Path, 5);
    }

    // ------------------------------------------------------------------ owners

    private static Object open(Path path, String label) throws Exception {
        try {
            Object lexicon = OPEN.invoke(null, path);
            check(lexicon != null, "opened " + label);
            return lexicon;
        } catch (InvocationTargetException failed) {
            throw new AssertionError("VM refused " + label + ": " + failed.getCause(), failed.getCause());
        }
    }

    private static Geometry geometry(Object index) throws Exception {
        return new Geometry((long) INDEX_SEED.invoke(index),
                ((int[]) INDEX_DISPLACEMENTS.invoke(index)).clone(),
                ((int[]) INDEX_ROWS.invoke(index)).clone());
    }

    private static void parity(Object heap, Object other, List<String> words, String label) throws Exception {
        for (int row = 0; row < words.size(); row++) {
            String word = words.get(row);
            char[] chars = word.toCharArray();
            int expected = call(FIND_CHAR, heap, chars, 0, chars.length);
            check(expected == row, "heap char[] identity row=" + row);
            check(call(FIND_CHAR, other, chars, 0, chars.length) == row, label + " char[] row=" + row);
            int[] points = word.codePoints().toArray();
            check(call(FIND_POINTS, other, points, 0, points.length, word.length()) == row,
                    label + " code points row=" + row);
            if (word.chars().allMatch(unit -> unit <= 0xff)) {
                byte[] bytes = latin1(word);
                check(call(FIND_LATIN, other, bytes, 0, bytes.length) == row, label + " Latin-1 row=" + row);
                check(call(FIND_COMPACT, other, bytes, 0, bytes.length, (byte) 0) == row,
                        label + " compact Latin-1 row=" + row);
            }
            byte[] utf16 = utf16(word);
            check(call(FIND_COMPACT, other, utf16, 0, word.length(), (byte) 1)
                    == call(FIND_COMPACT, heap, utf16, 0, word.length(), (byte) 1),
                    label + " compact UTF-16 parity row=" + row);
            if (word.length() == 1) {
                check(call(FIND_UNIT, other, word.charAt(0)) == row, label + " single unit row=" + row);
            }
            String near = word + "\u0000";
            check(call(FIND_CHAR, other, near.toCharArray(), 0, near.length())
                    == call(FIND_CHAR, heap, near.toCharArray(), 0, near.length()),
                    label + " near-miss parity row=" + row);
        }
        for (int miss = 0; miss < 2048; miss++) {
            String missing = "M3_NOT_PRESENT_" + miss;
            check(call(FIND_CHAR, other, missing.toCharArray(), 0, missing.length()) == -1,
                    label + " absent char[] " + miss);
            int[] points = missing.codePoints().toArray();
            check(call(FIND_POINTS, other, points, 0, points.length, missing.length()) == -1,
                    label + " absent code points " + miss);
            byte[] bytes = latin1(missing);
            check(call(FIND_LATIN, other, bytes, 0, bytes.length) == -1, label + " absent Latin-1 " + miss);
        }
        for (char unit = 0; unit < 0x300; unit++) {
            check(call(FIND_UNIT, other, unit) == call(FIND_UNIT, heap, unit), label + " unit parity " + (int) unit);
        }
    }

    private static void fallback(Object heap, List<String> words, long generation, String label, byte[] image)
            throws Exception {
        Object owner = open(write("fallback", image), "v3 with " + label);
        Object index = EXACT_INDEX.get(owner);
        check(!Boolean.TRUE.equals(method(INDEX, "mapped").invoke(index)), label + ": trailer refused");
        check(((int[]) EXACT_ROWS.get(owner)).length > 0, label + ": geometry rebuilt in heap");
        check((long) GENERATION.get(owner) == generation, label + ": generation independent of trailer");
        // Every fixture key and a miss sample, against the heap v2 owner.
        for (int row = 0; row < words.size(); row++) {
            char[] chars = words.get(row).toCharArray();
            check(call(FIND_CHAR, owner, chars, 0, chars.length) == row, label + ": char[] row=" + row);
        }
        for (int miss = 0; miss < 256; miss++) {
            String missing = "M3_NOT_PRESENT_" + miss;
            check(call(FIND_CHAR, owner, missing.toCharArray(), 0, missing.length()) == -1,
                    label + ": miss " + miss);
        }
    }

    private static void refuse(String label, byte[] image, String expected) throws Exception {
        Path path = write("refused", image);
        try {
            OPEN.invoke(null, path);
            throw new AssertionError("VM accepted " + label);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            check(cause instanceof IOException && cause.getMessage().contains(expected),
                    label + " refused with " + expected + ": " + cause);
        }
    }

    /** The mapped factory admits only read-only direct buffers with in-bounds power-of-two lanes. */
    private static void factory() throws Exception {
        Method mappedFactory = method(INDEX, "mapped",
                ByteBuffer.class, long.class, int.class, int.class, int.class, int.class);
        ByteBuffer direct = ByteBuffer.allocateDirect(64);
        direct.putInt(0, 0).putInt(4, 1).putInt(8, 0).putInt(12, 0).putInt(16, 0);
        ByteBuffer readOnly = direct.asReadOnlyBuffer();
        Object index = mappedFactory.invoke(null, readOnly, 7L, 0, 1, 4, 4);
        check(Boolean.TRUE.equals(method(INDEX, "mapped").invoke(index))
                && (int) method(INDEX, "rowSlotCount").invoke(index) == 4
                && (int) method(INDEX, "rowAtSlot", int.class).invoke(index, 0) == 1,
                "factory reads big-endian lanes at byte offsets");
        refuseFactory(mappedFactory, "heap buffer", ByteBuffer.wrap(new byte[64]).asReadOnlyBuffer(), 0, 1, 4, 4);
        refuseFactory(mappedFactory, "writable direct buffer", direct, 0, 1, 4, 4);
        refuseFactory(mappedFactory, "non-power-of-two buckets", readOnly, 0, 3, 16, 4);
        refuseFactory(mappedFactory, "single row slot", readOnly, 0, 1, 4, 1);
        refuseFactory(mappedFactory, "negative offset", readOnly, -4, 1, 4, 4);
        refuseFactory(mappedFactory, "row lane past capacity", readOnly, 0, 1, 52, 4);
        refuseFactory(mappedFactory, "displacement lane past capacity", readOnly, 62, 1, 0, 4);
        for (int slot : new int[] {-1, 4}) {
            try {
                method(INDEX, "rowAtSlot", int.class).invoke(index, slot);
                throw new AssertionError("rowAtSlot accepted " + slot);
            } catch (InvocationTargetException expected) {
                check(expected.getCause() instanceof IndexOutOfBoundsException, "rowAtSlot bounds " + slot);
            }
        }
    }

    private static void refuseFactory(Method factory, String label, ByteBuffer buffer, int displacementOffset,
            int displacementCount, int rowOffset, int rowSlotCount) throws Exception {
        try {
            factory.invoke(null, buffer, 0L, displacementOffset, displacementCount, rowOffset, rowSlotCount);
            throw new AssertionError("factory accepted " + label);
        } catch (InvocationTargetException expected) {
            check(expected.getCause() instanceof IllegalArgumentException, "factory refuses " + label);
        }
    }

    /** The index alone keeps its mapping reachable: lookups after the owner is gone stay valid. */
    private static void lifetime(Path v3Path, List<String> words) throws Exception {
        Object index = EXACT_INDEX.get(open(v3Path, "lifetime owner"));
        for (int round = 0; round < 3; round++) {
            System.gc();
            byte[][] churn = new byte[64][];
            for (int i = 0; i < churn.length; i++) churn[i] = new byte[1 << 16];
            Thread.sleep(20);
            for (int row = 0; row < words.size(); row += 3) {
                check((int) CANDIDATE_EXACT.invoke(index, exactKey(index, words.get(row))) == row + 1,
                        "retained mapped index after owner release row=" + row);
            }
        }
    }

    private static void concurrency(Path v3Path, Object heap, List<String> words) throws Exception {
        int threads = 8;
        Object shared = open(v3Path, "shared concurrent owner");
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Long>> results = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            int lane = t;
            results.add(pool.submit(() -> {
                start.await();
                long local = 0;
                for (int round = 0; round < 4; round++) {
                    Object own = OPEN.invoke(null, v3Path);
                    if (!Boolean.TRUE.equals(method(INDEX, "mapped").invoke(EXACT_INDEX.get(own)))) {
                        throw new AssertionError("concurrent open did not map lane=" + lane);
                    }
                    for (int row = (lane + round) % 5; row < words.size(); row += 5) {
                        char[] chars = words.get(row).toCharArray();
                        int ownRow = call(FIND_CHAR, own, chars, 0, chars.length);
                        int sharedRow = call(FIND_CHAR, shared, chars, 0, chars.length);
                        int heapRow = call(FIND_CHAR, heap, chars, 0, chars.length);
                        if (ownRow != row || sharedRow != row || heapRow != row) {
                            throw new AssertionError("concurrent lookup lane=" + lane + " row=" + row
                                    + " own=" + ownRow + " shared=" + sharedRow + " heap=" + heapRow);
                        }
                        local++;
                    }
                }
                return local;
            }));
        }
        start.countDown();
        long lookups = 0;
        for (Future<Long> result : results) lookups += result.get();
        pool.shutdown();
        check(lookups > 0, "concurrent opens and lookups consistent lookups=" + lookups);
    }

    // ------------------------------------------------------------------ measurement (never asserted)

    private static void measure(int wordCount) throws Exception {
        List<String> words = spellings(wordCount, 20261206L);
        Path v2Path = write("measure-v2", encodeV2(words));
        Geometry geometry = geometry(EXACT_INDEX.get(open(v2Path, "measure heap owner")));
        Path v3Path = write("measure-v3", encodeV3(words, geometry));
        measure(words, v2Path, v3Path, 9);
    }

    private static void measure(List<String> words, Path v2Path, Path v3Path, int repeats) throws Exception {
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long[] heapNanos = new long[repeats];
        long[] heapBytes = new long[repeats];
        long[] mappedNanos = new long[repeats];
        long[] mappedBytes = new long[repeats];
        for (int warm = 0; warm < 2; warm++) {
            OPEN.invoke(null, v2Path);
            OPEN.invoke(null, v3Path);
        }
        for (int i = 0; i < repeats; i++) {
            long b0 = threads.getCurrentThreadAllocatedBytes();
            long t0 = System.nanoTime();
            OPEN.invoke(null, v2Path);
            heapNanos[i] = System.nanoTime() - t0;
            heapBytes[i] = threads.getCurrentThreadAllocatedBytes() - b0;
            b0 = threads.getCurrentThreadAllocatedBytes();
            t0 = System.nanoTime();
            OPEN.invoke(null, v3Path);
            mappedNanos[i] = System.nanoTime() - t0;
            mappedBytes[i] = threads.getCurrentThreadAllocatedBytes() - b0;
        }
        System.out.println("M3_LEXICON_MAPPED_INDEX_MEASUREMENT (not asserted) words=" + words.size()
                + " repeats=" + repeats
                + " heap_open_median_us=" + median(heapNanos) / 1000
                + " heap_open_median_alloc_bytes=" + median(heapBytes)
                + " mapped_open_median_us=" + median(mappedNanos) / 1000
                + " mapped_open_median_alloc_bytes=" + median(mappedBytes)
                + " v2_bytes=" + Files.size(v2Path) + " v3_bytes=" + Files.size(v3Path));
    }

    private static long median(long[] values) {
        long[] sorted = values.clone();
        Arrays.sort(sorted);
        return sorted[sorted.length / 2];
    }

    // ------------------------------------------------------------------ images

    private static List<String> spellings(int randomCount, long seed) {
        TreeSet<String> result = new TreeSet<>(List.of(
                "", " ", "A", "Aa", "BB", "AaAa", "BBBB", "AaBB", "BBAa",
                "z", "the", "bank", "bAnk", "\u0000", "é", "é",
                "你好", "\ud800", "\udc00", "🚀", "नमस्ते"));
        char[] alphabet = {'a', 'B', '0', 0, 'é', '你',
                '\ud800', '\udc00', '\ud83d', '\ude80', '‍', 'q', 'Z'};
        Random random = new Random(seed);
        while (result.size() < randomCount + 21) {
            int n = 1 + random.nextInt(24);
            char[] units = new char[n];
            for (int k = 0; k < n; k++) units[k] = alphabet[random.nextInt(alphabet.length)];
            result.add(new String(units));
        }
        return new ArrayList<>(result);
    }

    private static int units(List<String> words) {
        int units = 0;
        for (String word : words) units = Math.addExact(units, word.length());
        return units;
    }

    private static ByteBuffer rows(List<String> words, int version, int size) {
        int units = units(words);
        int payload = HEADER + 12 * words.size();
        ByteBuffer image = ByteBuffer.allocate(size).order(ByteOrder.BIG_ENDIAN);
        image.putLong(0, MAGIC).putInt(8, version).putInt(12, words.size())
                .putLong(16, payload).putLong(24, units);
        int offset = 0;
        for (int row = 0; row < words.size(); row++) {
            String word = words.get(row);
            if (row > 0 && words.get(row - 1).compareTo(word) >= 0) throw new AssertionError("unsorted");
            image.putInt(HEADER + 12 * row, offset).putInt(HEADER + 12 * row + 4, word.length())
                    .putInt(HEADER + 12 * row + 8, word.hashCode());
            for (int i = 0; i < word.length(); i++) {
                char unit = word.charAt(i);
                int at = payload + ((offset + i) << 1);
                image.put(at, (byte) unit).put(at + 1, (byte) (unit >>> 8));
            }
            offset += word.length();
        }
        return image;
    }

    private static byte[] encodeV2(List<String> words) throws Exception {
        int size = HEADER + 12 * words.size() + 2 * units(words);
        byte[] image = rows(words, 2, size).array();
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(image, 0, 32);
        sha.update(image, HEADER, image.length - HEADER);
        System.arraycopy(sha.digest(), 0, image, 32, 32);
        return image;
    }

    private static byte[] encodeV3(List<String> words, Geometry geometry) throws Exception {
        int textEnd = HEADER + 12 * words.size() + 2 * units(words);
        int size = textEnd + INDEX_HEADER + 4 * (geometry.displacements().length + geometry.rows().length);
        ByteBuffer image = rows(words, 3, size);
        byte[] bytes = image.array();
        System.arraycopy(payloadDigest(bytes, textEnd), 0, bytes, 32, 32);
        image.putLong(textEnd, INDEX_MAGIC).putLong(textEnd + 8, geometry.seed())
                .putInt(textEnd + 16, geometry.displacements().length)
                .putInt(textEnd + 20, geometry.rows().length)
                .putInt(textEnd + 24, words.size()).putInt(textEnd + 28, 0);
        int at = textEnd + INDEX_HEADER;
        for (int value : geometry.displacements()) { image.putInt(at, value); at += 4; }
        for (int value : geometry.rows()) { image.putInt(at, value); at += 4; }
        return rebind(bytes);
    }

    private static int textEnd(byte[] image) {
        ByteBuffer header = ByteBuffer.wrap(image).order(ByteOrder.BIG_ENDIAN);
        return Math.toIntExact(header.getLong(16) + 2 * header.getLong(24));
    }

    private static byte[] payloadDigest(byte[] image, int textEnd) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(image, 0, 32);
        sha.update(image, HEADER, textEnd - HEADER);
        return sha.digest();
    }

    /** Recomputes the trailer binding from the stored payload digest (header bytes 32..63). */
    private static byte[] rebind(byte[] image) throws Exception {
        int start = textEnd(image);
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(image, 32, 32);
        sha.update(image, start, 32);
        sha.update(image, start + INDEX_HEADER, image.length - start - INDEX_HEADER);
        System.arraycopy(sha.digest(), 0, image, start + 32, 32);
        return image;
    }

    private static byte[] sealWholeImage(byte[] v3) throws Exception {
        byte[] image = v3.clone();
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(image, 0, 32);
        sha.update(image, HEADER, image.length - HEADER);
        System.arraycopy(sha.digest(), 0, image, 32, 32);
        return image;
    }

    private static byte[] transplantTrailer(byte[] target, byte[] donor) throws Exception {
        int targetEnd = textEnd(target);
        int donorEnd = textEnd(donor);
        byte[] image = Arrays.copyOf(target, targetEnd + donor.length - donorEnd);
        System.arraycopy(donor, donorEnd, image, targetEnd, donor.length - donorEnd);
        ByteBuffer.wrap(image).putInt(targetEnd + 24, ByteBuffer.wrap(target).getInt(12));
        return image; // binding still names the donor payload digest
    }

    private static byte[] noncontiguous(byte[] v3) throws Exception {
        byte[] image = v3.clone();
        ByteBuffer out = ByteBuffer.wrap(image);
        int count = out.getInt(12);
        int row = count - 1;
        int length = out.getInt(HEADER + 12 * row + 4);
        if (length == 0) throw new AssertionError("fixture's last row must be nonempty");
        // Shift the last row by one unit and shorten it, leaving a gap the checksum still covers.
        out.putInt(HEADER + 12 * row, out.getInt(HEADER + 12 * row) + 1);
        out.putInt(HEADER + 12 * row + 4, length - 1);
        int payload = (int) out.getLong(16);
        int offset = out.getInt(HEADER + 12 * row);
        int hash = 0;
        for (int i = 0; i < length - 1; i++) {
            int at = payload + ((offset + i) << 1);
            hash = 31 * hash + (char) ((image[at] & 0xff) | ((image[at + 1] & 0xff) << 8));
        }
        out.putInt(HEADER + 12 * row + 8, hash);
        System.arraycopy(payloadDigest(image, textEnd(image)), 0, image, 32, 32);
        return rebind(image);
    }

    private static byte[] swapSlots(byte[] v3, int rowLane, int[] rows) {
        byte[] image = v3.clone();
        int first = -1;
        for (int slot = 0; slot < rows.length; slot++) {
            if (rows[slot] == 0) continue;
            if (first < 0) { first = slot; continue; }
            ByteBuffer out = ByteBuffer.wrap(image);
            out.putInt(rowLane + 4 * first, rows[slot]).putInt(rowLane + 4 * slot, rows[first]);
            return image;
        }
        throw new AssertionError("fixture needs two occupied slots");
    }

    private static int firstSlot(int[] rows, boolean occupied) {
        for (int slot = 0; slot < rows.length; slot++) if ((rows[slot] != 0) == occupied) return slot;
        throw new AssertionError("no slot with occupied=" + occupied);
    }

    private static byte[] flip(byte[] image, int at) {
        byte[] copy = image.clone();
        copy[at] ^= 1;
        return copy;
    }

    private static byte[] putInt(byte[] image, int at, int value) {
        byte[] copy = image.clone();
        ByteBuffer.wrap(copy).putInt(at, value);
        return copy;
    }

    private static byte[] putLong(byte[] image, int at, long value) {
        byte[] copy = image.clone();
        ByteBuffer.wrap(copy).putLong(at, value);
        return copy;
    }

    private static byte[] latin1(String word) {
        byte[] bytes = new byte[word.length()];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) word.charAt(i);
        return bytes;
    }

    /** String's internal UTF-16 layout uses the platform byte order. */
    private static byte[] utf16(String word) {
        ByteBuffer out = ByteBuffer.allocate(2 * word.length()).order(ByteOrder.nativeOrder());
        for (int i = 0; i < word.length(); i++) out.putChar(word.charAt(i));
        return out.array();
    }

    private static long exactKey(Object index, String word) throws Exception {
        long hash = (long) HASH_START.invoke(null, (long) INDEX_SEED.invoke(index), word.length());
        for (int i = 0; i < word.length(); i++) hash = (long) HASH_UNIT.invoke(null, hash, word.charAt(i));
        return (long) HASH_FINISH.invoke(null, hash);
    }

    private static Path write(String label, byte[] bytes) throws IOException {
        // jtreg cleans its scratch directory after this othervm exits. A mapped file
        // cannot always be deleted on Windows while the test VM is alive.
        Path file = Files.createTempFile(Path.of("."), "m3-lexicon-mapped-" + label + "-", ".m3lex");
        Files.write(file, bytes);
        file.toFile().deleteOnExit();
        return file;
    }

    private static int call(Method method, Object owner, Object... args) throws Exception {
        return (Integer) method.invoke(owner, args);
    }

    private static Method method(Class<?> owner, String name, Class<?>... args)
            throws ReflectiveOperationException {
        Method method = owner.getDeclaredMethod(name, args);
        method.setAccessible(true);
        return method;
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message + " check=" + checks);
    }
}
