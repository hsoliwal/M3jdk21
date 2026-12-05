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
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 */

/*
 * @test
 * @summary Flat needles over M3 sources with the exact-trigram gate (A42): indexOf(String),
 *          indexOf(String, from), lastIndexOf(String), lastIndexOf(String, from) and contains
 *          over atoms, tuples and slices of texts over five alphabets of 0..40000 units on both
 *          sides of the 2048..32768 gate band, with present needles (at random places, at the
 *          first and the last unit, of 3..40 units), absent needles, needles whose end trigrams
 *          are present and whose middle one is not (and the other way round), needles of 0..2
 *          units, needles with surrogates; every search three times on the same source (the
 *          first use registers it, the second builds its trigram facts, the third probes them);
 *          against the flat String on every call. -XX:+UseM3StringStorage runs the VM in
 *          interpreted mode only, so its actions split the same corpus into twelve shards of
 *          (length, alphabet, shape) cells that together run exactly the 172,125 searches of the
 *          plain action; M3FlatNeedleGateBudgetTest checks the split and each shard's work.
 * @modules java.base/java.lang:+open
 *          java.base/jdk.internal.misc
 * @run main M3FlatNeedleGateTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3FlatNeedleGateTest interpreted 0/12
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3FlatNeedleGateTest interpreted 1/12
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3FlatNeedleGateTest interpreted 2/12
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3FlatNeedleGateTest interpreted 3/12
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3FlatNeedleGateTest interpreted 4/12
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3FlatNeedleGateTest interpreted 5/12
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3FlatNeedleGateTest interpreted 6/12
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3FlatNeedleGateTest interpreted 7/12
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3FlatNeedleGateTest interpreted 8/12
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3FlatNeedleGateTest interpreted 9/12
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3FlatNeedleGateTest interpreted 10/12
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3FlatNeedleGateTest interpreted 11/12
 */

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import jdk.internal.misc.Unsafe;

public class M3FlatNeedleGateTest {

    private static final Unsafe UNSAFE = Unsafe.getUnsafe();
    private static final int[] LENGTHS = {0, 1, 2, 3, 8, 255, 256, 257, 1000, 1024, 2047, 2048, 2049, 4096, 20000, 32768, 32769, 40000};
    private static final int[] NEEDLE_LENGTHS = {3, 4, 5, 8, 17, 40};
    private static final long EXPECTED_SEARCH_CHECKS = 172_125L;
    private static final int KINDS = 5;
    private static final int REPEATS = 3;
    private static final int OPERATIONS = 5;
    private static long checks;
    private static long fixtureChecks;
    private static ThreadLocal<Boolean> admitting;
    private static int contextLength;
    private static int contextKind;
    private static int contextShape;
    private static int contextNeedle;
    private static Method internChars;
    private static Method concat;
    private static Method slice;
    private static long valueOffset;
    private static long coderOffset;
    private static long m3Offset;

    /**
     * No arguments: the whole corpus. {@code interpreted <k>/<n>}: only the cells of shard k of an
     * n-way split, under -XX:+UseM3StringStorage in interpreted mode; every cell still draws its
     * random numbers, so each cell sees the same text, needles, shapes and from indexes as in the
     * whole corpus. {@code plan <n>}: print every cell and its shard without searching.
     */
    public static void main(String[] args) throws Exception {
        if (args.length == 2 && args[0].equals("plan")) {
            plan(Integer.parseInt(args[1]));
            return;
        }
        boolean interpreted = args.length == 2 && args[0].equals("interpreted");
        if (args.length != 0 && !interpreted) {
            throw new IllegalArgumentException("usage: [interpreted <k>/<n> | plan <n>]");
        }
        int shard = 0;
        int shards = 1;
        if (interpreted) {
            String[] split = args[1].split("/", -1);
            if (split.length != 2) throw new IllegalArgumentException("shard must be <k>/<n>: " + args[1]);
            shard = Integer.parseInt(split[0]);
            shards = Integer.parseInt(split[1]);
            if (shards < 1 || shard < 0 || shard >= shards) {
                throw new IllegalArgumentException("no such shard: " + args[1]);
            }
        }
        int[][][] owners = shards(shards);
        long expectedChecks = 0;
        for (int l = 0; l < LENGTHS.length; l++) {
            for (int kind = 0; kind < KINDS; kind++) {
                for (int s = 0; s < owners[l][kind].length; s++) {
                    if (owners[l][kind][s] == shard) expectedChecks += cellChecks(LENGTHS[l]);
                }
            }
        }
        if (!interpreted) {
            fixture(expectedChecks == EXPECTED_SEARCH_CHECKS, "search corpus plan changed");
        }
        bind();
        if (interpreted) {
            fixture(m3StorageRequested(), "interpreted shards must run with -XX:+UseM3StringStorage");
            fixture(System.getProperty("java.vm.info", "").startsWith("interpreted mode"),
                    "-XX:+UseM3StringStorage no longer forces interpreted mode: revisit the split");
        }
        flatFixtureStates();
        Random random = new Random(0x4e4545444c45L);
        for (int l = 0; l < LENGTHS.length; l++) {
            int length = LENGTHS[l];
            for (int kind = 0; kind < KINDS; kind++) {
                String text = flat(spell(random, length, kind).toCharArray());
                List<String> needles = needles(text, random, kind);
                // Fixture representation must not depend on optional VM admission.
                for (int n = 0; n < needles.size(); n++) {
                    needles.set(n, flat(needles.get(n).toCharArray()));
                }
                Object oracleValue = UNSAFE.getReference(text, valueOffset);
                Object[] shapes = shapes(text, random);
                for (int s = 0; s < shapes.length; s++) {
                    if (owners[l][kind][s] != shard) {
                        skip(random, length, needles.size());
                        continue;
                    }
                    String m3 = shaped(text, shapes[s]);
                    Object sourceValue = UNSAFE.getReference(m3, valueOffset);
                    for (int n = 0; n < needles.size(); n++) {
                        contextLength = length;
                        contextKind = kind;
                        contextShape = s;
                        contextNeedle = n;
                        String needle = needles.get(n);
                        Object needleValue = UNSAFE.getReference(needle, valueOffset);
                        int from = length == 0 ? 0 : random.nextInt(length + 1);
                        for (int repeat = 0; repeat < REPEATS; repeat++) {
                            search(text, m3, needle, from, repeat);
                        }
                        fixture(UNSAFE.getReference(text, m3Offset) == null,
                                "oracle must remain flat");
                        fixture(UNSAFE.getReference(needle, m3Offset) == null,
                                "needle must remain flat");
                        fixture(UNSAFE.getReference(m3, m3Offset) == shapes[s],
                                "canonical source storage must remain unchanged");
                        fixture(UNSAFE.getReference(m3, valueOffset) == sourceValue,
                                "canonical source shadow must remain unchanged");
                        fixture(UNSAFE.getReference(text, valueOffset) == oracleValue,
                                "flat oracle payload must remain unchanged");
                        fixture(UNSAFE.getReference(needle, valueOffset) == needleValue,
                                "flat needle payload must remain unchanged");
                    }
                }
            }
        }
        fixture(checks == expectedChecks, "search corpus count changed");
        System.out.println("M3FlatNeedleGateTest checks=" + checks
                + (interpreted ? " shard=" + shard + "/" + shards : ""));
        System.out.println("M3FlatNeedleGateTest fixtureChecks=" + fixtureChecks);
    }

    /** A cell of another shard: draw its random numbers as its searches would, and search nothing. */
    private static void skip(Random random, int length, int needles) {
        for (int n = 0; n < needles; n++) {
            if (length != 0) random.nextInt(length + 1);
        }
    }

    /** The shapes() count for a text of this length: one slice of an empty text, else three. */
    static int shapeCount(int length) {
        return length == 0 ? 1 : 3;
    }

    /** The needles() count for a text of this length, which does not depend on its units. */
    static int needleCount(int length) {
        int count = 3;
        for (int needleLength : NEEDLE_LENGTHS) {
            count++;
            if (needleLength <= length) {
                count += 6;
                if (needleLength >= 4 && length >= 2 * needleLength) count++;
            }
        }
        return length >= 3 ? count + 3 : count;
    }

    /** The search checks of one (length, alphabet, shape) cell. */
    static long cellChecks(int length) {
        return (long) needleCount(length) * REPEATS * OPERATIONS;
    }

    /** At most the source units the cell's checks scan: its source once per check on each side. */
    static long cellWork(int length) {
        return 2L * length * cellChecks(length);
    }

    /**
     * The shard of every (length, alphabet, shape) cell for an n-way split, longest processing time
     * first: cells by decreasing cellWork (corpus order among equals, the sort is stable), each to the
     * least loaded shard (the lowest index among equals). With n = 1 every cell is in shard 0.
     */
    static int[][][] shards(int shards) {
        int[][][] owners = new int[LENGTHS.length][KINDS][];
        List<int[]> cells = new ArrayList<>();
        for (int l = 0; l < LENGTHS.length; l++) {
            for (int kind = 0; kind < KINDS; kind++) {
                owners[l][kind] = new int[shapeCount(LENGTHS[l])];
                for (int s = 0; s < owners[l][kind].length; s++) {
                    cells.add(new int[] {l, kind, s});
                }
            }
        }
        cells.sort((a, b) -> Long.compare(cellWork(LENGTHS[b[0]]), cellWork(LENGTHS[a[0]])));
        long[] load = new long[shards];
        for (int[] cell : cells) {
            int least = 0;
            for (int k = 1; k < shards; k++) {
                if (load[k] < load[least]) least = k;
            }
            owners[cell[0]][cell[1]][cell[2]] = least;
            load[least] += cellWork(LENGTHS[cell[0]]);
        }
        return owners;
    }

    /** Prints every cell with its shard, needles, checks and work for an n-way split; searches nothing. */
    private static void plan(int shards) {
        int[][][] owners = shards(shards);
        for (int l = 0; l < LENGTHS.length; l++) {
            for (int kind = 0; kind < KINDS; kind++) {
                for (int s = 0; s < owners[l][kind].length; s++) {
                    System.out.println("PLAN cell " + LENGTHS[l] + " " + kind + " " + s
                            + " shard " + owners[l][kind][s] + " needles " + needleCount(LENGTHS[l])
                            + " repeats " + REPEATS + " operations " + OPERATIONS
                            + " checks " + cellChecks(LENGTHS[l]) + " work " + cellWork(LENGTHS[l]));
                }
            }
        }
    }

    private static boolean m3StorageRequested() throws Exception {
        return (Boolean) accessible(String.class.getDeclaredMethod("m3StorageRequested")).invoke(null);
    }

    private static void bind() throws Exception {
        Class<?> pool = Class.forName("java.lang.M3StringPool");
        Class<?> m3 = Class.forName("java.lang.M3String");
        Field admission = m3.getDeclaredField("ADMITTING");
        admission.setAccessible(true);
        @SuppressWarnings("unchecked")
        ThreadLocal<Boolean> threadAdmission =
                (ThreadLocal<Boolean>) admission.get(null);
        admitting = threadAdmission;
        internChars = accessible(pool.getDeclaredMethod("internChars", char[].class, int.class, int.class));
        concat = accessible(m3.getDeclaredMethod("concat", m3));
        slice = accessible(m3.getDeclaredMethod("slice", int.class, int.class));
        valueOffset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("value"));
        coderOffset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("coder"));
        m3Offset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("m3"));
    }

    private static void search(String flat, String m3, String needle, int from, int repeat) {
        int needleLength = needle.length();
        int expected = flat.indexOf(needle);
        int actual = m3.indexOf(needle);
        check(actual, expected, "indexOf", from, repeat, needleLength);
        expected = flat.indexOf(needle, from);
        actual = m3.indexOf(needle, from);
        check(actual, expected, "indexOf from", from, repeat, needleLength);
        expected = flat.lastIndexOf(needle);
        actual = m3.lastIndexOf(needle);
        check(actual, expected, "lastIndexOf", from, repeat, needleLength);
        expected = flat.lastIndexOf(needle, from);
        actual = m3.lastIndexOf(needle, from);
        check(actual, expected, "lastIndexOf from", from, repeat, needleLength);
        // Preserve the original contains call order: canonical source before flat oracle.
        actual = m3.contains(needle) ? 1 : 0;
        expected = flat.contains(needle) ? 1 : 0;
        check(actual, expected, "contains", from, repeat, needleLength);
    }

    private static List<String> needles(String text, Random random, int kind) {
        List<String> out = new ArrayList<>();
        int length = text.length();
        out.add("");
        out.add(spell(random, 1, kind));
        out.add(spell(random, 2, kind));
        for (int needleLength : NEEDLE_LENGTHS) {
            out.add(spell(random, needleLength, kind));
            if (needleLength <= length) {
                int at = random.nextInt(length - needleLength + 1);
                String present = text.substring(at, at + needleLength);
                out.add(present);
                out.add(text.substring(0, needleLength));
                out.add(text.substring(length - needleLength));
                out.add(mutate(present, needleLength / 2, random));
                out.add(mutate(present, 0, random));
                out.add(mutate(present, needleLength - 1, random));
                if (needleLength >= 4 && length >= 2 * needleLength) {
                    int other = random.nextInt(length - needleLength + 1);
                    out.add(present.substring(0, needleLength / 2) + text.substring(other, other + needleLength - needleLength / 2));
                }
            }
        }
        if (length >= 3) {
            out.add(text.substring(0, 3) + "𐐀");
            out.add("\ud801" + text.substring(length - 3));
            out.add(text.substring(length / 2, Math.min(length, length / 2 + 3)) + text.substring(0, Math.min(length, 2)));
        }
        return out;
    }

    private static String mutate(String needle, int at, Random random) {
        char unit = needle.charAt(at);
        char replacement = switch (random.nextInt(4)) {
            case 0 -> (char) (unit ^ 1);
            case 1 -> (char) ('a' + random.nextInt(26));
            case 2 -> (char) (0x4e00 + random.nextInt(0x1000));
            default -> '\udc00';
        };
        return needle.substring(0, at) + replacement + needle.substring(at + 1);
    }

    private static Object[] shapes(String text, Random random) throws Exception {
        if (text.isEmpty()) return new Object[] {slice.invoke(atom("padend"), 3, 3)};
        String padded = (random.nextBoolean() ? "一pad" : "pad") + text + "endé";
        Object whole = random.nextBoolean() ? atom(padded) : tupleOf(padded, random, 2);
        int begin = padded.length() - 4 - text.length();
        return new Object[] {atom(text), tupleOf(text, random, 1 + random.nextInt(3)), slice.invoke(whole, begin, begin + text.length())};
    }

    private static String spell(Random random, int length, int kind) {
        StringBuilder out = new StringBuilder(length + 1);
        while (out.length() < length) {
            switch (kind) {
                case 0 -> out.append((char) ((random.nextBoolean() ? 'A' : 'a') + random.nextInt(26)));
                case 1 -> out.append((char) random.nextInt(0x100));
                case 2 -> out.append((char) (random.nextInt(4) == 0 ? 0x4e00 + random.nextInt(0x1000) : 'a' + random.nextInt(26)));
                case 3 -> out.append((char) (0x100 + random.nextInt(0xd700)));
                default -> {
                    if (random.nextInt(6) == 0) {
                        out.append(random.nextBoolean() ? "𐐀" : "\ud801");
                    } else {
                        out.append((char) ('a' + random.nextInt(4)));
                    }
                }
            }
        }
        out.setLength(length);
        return out.toString();
    }

    private static Object atom(String text) throws Exception {
        char[] chars = text.toCharArray();
        return internChars.invoke(null, chars, 0, chars.length);
    }

    private static Object tupleOf(String text, Random random, int depth) throws Exception {
        if (depth == 0 || text.length() < 2) return atom(text);
        int cut = 1 + random.nextInt(text.length() - 1);
        return concat.invoke(tupleOf(text.substring(0, cut), random, depth - 1), tupleOf(text.substring(cut), random, depth - 1));
    }

    /**
     * Construct a physical flat fixture using the existing test-thread admission guard.
     * The flat String lane may still share lower-level matchers with canonical search.
     */
    private static String flat(char[] units) {
        Boolean previous = admitting.get();
        admitting.set(Boolean.TRUE);
        String value;
        try {
            value = new String(units);
        } finally {
            if (previous == null) admitting.remove();
            else admitting.set(previous);
        }
        fixture(UNSAFE.getReference(value, m3Offset) == null,
                "flat fixture unexpectedly admitted");
        return value;
    }

    /** Exercise restoration without consuming any of the deterministic corpus's random draws. */
    private static void flatFixtureStates() {
        Boolean previous = admitting.get();
        char[] units = {'A', 0, '\u00ff', '\u0100', '\ud800', '\udc00', '\uffff'};
        try {
            admitting.remove();
            String unset = flat(units);
            fixture(admitting.get() == null, "unset admission state must be restored");
            exceptionalFlatState();
            admitting.set(Boolean.FALSE);
            String falseState = flat(units);
            fixture(admitting.get() == Boolean.FALSE, "false admission state must be restored");
            exceptionalFlatState();
            admitting.set(Boolean.TRUE);
            String trueState = flat(units);
            fixture(admitting.get() == Boolean.TRUE, "true admission state must be restored");
            exceptionalFlatState();
            for (int index = 0; index < units.length; index++) {
                fixture(unset.charAt(index) == units[index], "unset fixture UTF-16 unit");
                fixture(falseState.charAt(index) == units[index], "false fixture UTF-16 unit");
                fixture(trueState.charAt(index) == units[index], "true fixture UTF-16 unit");
            }
        } finally {
            if (previous == null) admitting.remove();
            else admitting.set(previous);
        }
    }

    /** The constructor's failure must restore the same thread-local state as success. */
    private static void exceptionalFlatState() {
        Boolean previous = admitting.get();
        try {
            flat(null);
            throw new AssertionError("null flat fixture must fail");
        } catch (NullPointerException expected) {
            // The String(char[]) constructor owns the validation.
        }
        fixture(admitting.get() == previous, "exceptional admission state must be restored");
    }

    /** Fixture guards are separate from the historical search-comparison count. */
    private static void fixture(boolean ok, String message) {
        fixtureChecks++;
        if (!ok) throw new AssertionError(message);
    }

    private static String shaped(String flat, Object storage) throws Exception {
        fixture(storage != null, "canonical pool declined source fixture");
        String out = (String) UNSAFE.allocateInstance(String.class);
        UNSAFE.putReference(out, valueOffset, UNSAFE.getReference(flat, valueOffset));
        UNSAFE.putByte(out, coderOffset, UNSAFE.getByte(flat, coderOffset));
        UNSAFE.putReference(out, m3Offset, storage);
        return out;
    }

    private static Method accessible(Method method) {
        method.setAccessible(true);
        return method;
    }

    /** Format diagnostics only on failure, outside successful search/admission work. */
    private static void check(int actual, int expected, String operation,
            int from, int repeat, int needleLength) {
        checks++;
        if (actual != expected) {
            throw new AssertionError("length " + contextLength + " kind " + contextKind
                    + " shape " + contextShape + " needle " + contextNeedle
                    + " repeat " + repeat + " needle " + needleLength + " units "
                    + operation + " from " + from + " " + actual + " vs " + expected);
        }
    }
}
