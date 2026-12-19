// SPDX-License-Identifier: Apache-2.0
// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
/*
 * @test
 * @summary A search of a builder of pieces finds what the search of its String finds, and when
 *          its pieces are long it copies only the units around their seams
 * @modules java.base/java.lang:+open jdk.management
 * @run main/othervm CompositeBuilderSearchCopyTest
 * @run main/othervm -XX:-CompactStrings CompositeBuilderSearchCopyTest
 * @run main/othervm -Xint CompositeBuilderSearchCopyTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *                   CompositeBuilderSearchCopyTest
 */

import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class CompositeBuilderSearchCopyTest {
    private static final int[] SIZES = {1, 2, 5, 9, 17, 33, 200};
    private static final Method PIECE;
    private static long searches;
    private static int sink;

    static {
        try {
            PIECE = Class.forName("java.lang.AbstractStringBuilder")
                    .getDeclaredMethod("m3AppendPiece", String.class, int.class, int.class);
            PIECE.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public static void main(String[] args) throws Exception {
        Random random = new Random(20261218L);
        for (int round = 0; round < 12; round++) {
            CharSequence builder = round % 3 == 2 ? new StringBuffer() : new StringBuilder();
            StringBuilder oracle = new StringBuilder();
            List<Integer> seams = round < 2 ? fixed(builder, oracle, random, round == 1)
                    : fill(builder, oracle, random, round % 2 == 1);
            if (round % 4 == 3) {
                sink += builder.toString().length(); // a composed String may prove absence
            }
            searchAll(builder, oracle.toString(), seams, random);
        }
        copies(new StringBuilder());
        copies(new StringBuffer());
        System.out.println(searches + " searches agree, sink " + sink);
    }

    /**
     * Each kind of span: a long piece whose String starts with it, long flat chunks and pieces
     * that start a little and far into their bytes, short and empty ones.
     */
    private static List<Integer> fixed(CharSequence builder, StringBuilder oracle, Random random,
                                       boolean wide) throws Exception {
        int[][] parts = {{0, 0, 30}, {1, 0, 1100}, {0, 0, 1100}, {1, 100, 1100}, {1, 300, 1100},
                {0, 0, 1100}, {1, 7, 0}, {0, 0, 5}};
        List<Integer> seams = new ArrayList<>();
        for (int[] part : parts) {
            char[] units = text(random, part[1] + part[2] + 9, wide);
            if (part[0] == 1) {
                append(builder, new String(units), part[1], part[1] + part[2]);
            } else {
                append(builder, units, part[1], part[2]);
            }
            oracle.append(units, part[1], part[2]);
            seams.add(oracle.length());
        }
        return seams;
    }

    /** Flat chunks and pieces, short and long, with ranges that start late in their Strings. */
    private static List<Integer> fill(CharSequence builder, StringBuilder oracle, Random random,
                                      boolean wide) throws Exception {
        List<Integer> seams = new ArrayList<>();
        for (int part = 2 + random.nextInt(4); part > 0; part--) {
            int size = random.nextInt(3) == 0 ? random.nextInt(41) : 1030 + random.nextInt(1100);
            char[] units = text(random, size + 400, wide && random.nextInt(3) == 0);
            int start = random.nextBoolean() ? 0 : random.nextInt(400);
            if (random.nextBoolean()) {
                append(builder, new String(units), start, start + size);
            } else {
                append(builder, units, start, size);
            }
            oracle.append(units, start, size);
            seams.add(oracle.length());
        }
        return seams;
    }

    private static char[] text(Random random, int size, boolean wide) {
        char[] units = new char[size];
        for (int i = 0; i < size; i++) {
            int pick = random.nextInt(16);
            units[i] = pick == 0 ? (wide ? 'Ж' : 'c') : pick < 8 ? 'a' : 'b';
        }
        return units;
    }

    private static void append(CharSequence builder, String s, int start, int end)
            throws Exception {
        PIECE.invoke(builder, s, start, end);
    }

    private static void append(CharSequence builder, char[] units, int start, int size) {
        if (builder instanceof StringBuilder b) {
            b.append(units, start, size);
        } else {
            ((StringBuffer) builder).append(units, start, size);
        }
    }

    /** Needles across, before and after each seam, absent ones, and ones of a copy's size. */
    private static void searchAll(CharSequence builder, String expected, List<Integer> seams,
                                  Random random) {
        for (int seam : seams) {
            for (int size : SIZES) {
                for (int at : new int[] {seam - size + 1, seam - 1, seam}) {
                    present(builder, expected, size, at);
                }
                both(builder, expected, "a".repeat(size - 1) + "z",
                        random.nextInt(expected.length() + 1));
            }
        }
        for (int size : new int[] {1023, 1024, 1025}) {
            present(builder, expected, size, random.nextInt(expected.length() + 1));
        }
    }

    /** The needle of {@code size} units of the text at {@code at}, or near it. */
    private static void present(CharSequence builder, String expected, int size, int at) {
        if (size <= expected.length()) {
            int place = Math.max(0, Math.min(at, expected.length() - size));
            both(builder, expected, expected.substring(place, place + size), place);
        }
    }

    private static void both(CharSequence builder, String expected, String needle, int place) {
        for (int from : new int[] {-1, place - 1, place, place + 1, expected.length() + 1}) {
            int found = builder instanceof StringBuilder b ? b.indexOf(needle, from)
                    : ((StringBuffer) builder).indexOf(needle, from);
            int last = builder instanceof StringBuilder b ? b.lastIndexOf(needle, from)
                    : ((StringBuffer) builder).lastIndexOf(needle, from);
            check(found == expected.indexOf(needle, from), "indexOf", needle, from, found);
            check(last == expected.lastIndexOf(needle, from), "lastIndexOf", needle, from, last);
            searches += 2;
        }
    }

    /**
     * Two short flat chunks around a long piece: a search for a needle that is not there copies
     * the units around the two seams, not the text, so it allocates less than an eighth of it.
     */
    private static void copies(CharSequence builder) throws Exception {
        Random random = new Random(7);
        append(builder, text(random, 50, false), 0, 50);
        append(builder, new String(text(random, 4000, false)), 0, 4000);
        append(builder, text(random, 50, false), 0, 50);
        long each = allocatedBySearch(builder, "abababababababababaz");
        if (each > builder.length() / 8) {
            throw new AssertionError("a search of " + builder.length() + " units in "
                    + builder.getClass().getSimpleName() + " allocated " + each + " bytes");
        }
    }

    private static long allocatedBySearch(CharSequence builder, String needle) {
        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        int rounds = 20;
        for (int i = 0; i < 2 * rounds; i++) {
            sink += search(builder, needle); // also loads and links what the searches use
        }
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < rounds; i++) {
            sink += search(builder, needle);
        }
        return (threads.getCurrentThreadAllocatedBytes() - before) / (2 * rounds);
    }

    private static int search(CharSequence builder, String needle) {
        return builder instanceof StringBuilder b
                ? b.indexOf(needle) + b.lastIndexOf(needle)
                : ((StringBuffer) builder).indexOf(needle)
                        + ((StringBuffer) builder).lastIndexOf(needle);
    }

    private static void check(boolean ok, String what, String needle, int from, int got) {
        if (!ok) {
            throw new AssertionError(what + " of " + needle.length() + " units from " + from
                    + " gave " + got);
        }
    }
}
