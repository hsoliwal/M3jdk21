/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary The merge sort of a vocabulary tree bounds its runs without an int wrap in the pass of
 *          width 2^30, and orders vocabularies as before
 * @modules java.base/jdk.internal.m3.indexstring:+open
 * @run main/othervm -Xmx256m VocabularyMergeRunTest
 */

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import jdk.internal.m3.indexstring.MIndexVocabularySearchTree;

/**
 * More than 2^30 spellings need gigabytes, so the run bounds of the passes over such a length
 * are taken from the private runEnd helper; small vocabularies run the whole sort.
 */
public final class VocabularyMergeRunTest {
    private static int checks;
    private static int failed;

    private VocabularyMergeRunTest() { }

    public static void main(String[] args) throws Exception {
        Method runEnd = null;
        try {
            runEnd = MIndexVocabularySearchTree.class.getDeclaredMethod(
                    "runEnd", int.class, int.class, int.class);
            runEnd.setAccessible(true);
        } catch (NoSuchMethodException missing) {
            check(false, "runEnd: " + missing);
        }
        if (runEnd != null) {
            // In int, start + (width << 1) was Integer.MIN_VALUE in the pass of width 2^30
            for (int length : new int[] {(1 << 30) + 1, 3 << 29, Integer.MAX_VALUE}) {
                pass(runEnd, length, 1 << 30);
                pass(runEnd, length, 1 << 29);
            }
            boolean same = true;
            for (int length = 0; length < 70 && same; length++) {
                for (int width = 1; width < 70 && same; width++) {
                    for (int start = 0; start <= length && same; start++) {
                        same = (Integer) runEnd.invoke(null, start, width, length)
                                == Math.min(start + width, length);
                    }
                }
            }
            check(same, "runEnd is min(start + width, length) wherever that has an int value");
        }

        Random random = new Random(97);
        for (int size : new int[] {0, 1, 2, 3, 17, 1000, 1025, 4097}) sorted(random, size);

        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("VocabularyMergeRunTest PASS checks=" + checks);
    }

    /** The runs of one pass tile [0, length) in pairs of at most width rows each. */
    private static void pass(Method runEnd, int length, int width) throws Exception {
        long start = 0;
        long runs = 0;
        boolean tiled = true;
        while (start < length && tiled) {
            int middle = (Integer) runEnd.invoke(null, (int) start, width, length);
            int end = (Integer) runEnd.invoke(null, middle, width, length);
            tiled = middle == Math.min(start + width, length)
                    && end == Math.min(start + 2L * width, length);
            start = end;
            runs++;
        }
        long expected = (length + 2L * width - 1) / (2L * width);
        check(tiled && start == length && runs == expected,
                "pass of width " + width + " over " + length + " rows: " + runs + " merges to "
                + start);
    }

    private static void sorted(Random random, int size) throws Exception {
        Set<String> distinct = new LinkedHashSet<>();
        while (distinct.size() < size) {
            char[] units = new char[random.nextInt(6)];
            for (int i = 0; i < units.length; i++) {
                int kind = random.nextInt(8);
                units[i] = kind == 0 ? (char) (0xD800 + random.nextInt(0x800))
                        : kind == 1 ? (char) (0x100 + random.nextInt(0x100))
                        : (char) ('a' + random.nextInt(4));
            }
            distinct.add(new String(units));
        }
        List<String> spellings = new ArrayList<>(distinct);
        String what = size + " spellings";
        try {
            MIndexVocabularySearchTree tree = MIndexVocabularySearchTree.compile(spellings);
            check(ordered(rows(tree, "forwardRows"), spellings, false)
                    && ordered(rows(tree, "reverseRows"), spellings, true), what + " in order");
        } catch (RuntimeException | ReflectiveOperationException e) {
            check(false, what + ": " + e);
        }
    }

    private static int[] rows(MIndexVocabularySearchTree tree, String name) throws Exception {
        Field field = MIndexVocabularySearchTree.class.getDeclaredField(name);
        field.setAccessible(true);
        return (int[]) field.get(tree);
    }

    /** A permutation whose spellings rise strictly (forward, or read from their ends). */
    private static boolean ordered(int[] rows, List<String> spellings, boolean reversed) {
        if (rows.length != spellings.size()) return false;
        boolean[] seen = new boolean[rows.length];
        for (int rank = 0; rank < rows.length; rank++) {
            if (seen[rows[rank]]) return false;
            seen[rows[rank]] = true;
            if (rank > 0 && key(spellings.get(rows[rank - 1]), reversed)
                    .compareTo(key(spellings.get(rows[rank]), reversed)) >= 0) {
                return false;
            }
        }
        return true;
    }

    /** The UTF-16 units, last first when reversed (no surrogate pair is kept together). */
    private static String key(String spelling, boolean reversed) {
        if (!reversed) return spelling;
        char[] units = new char[spelling.length()];
        for (int i = 0; i < units.length; i++) units[i] = spelling.charAt(units.length - 1 - i);
        return new String(units);
    }

    private static void check(boolean result, String what) {
        checks++;
        if (!result) {
            failed++;
            System.out.println("failed: " + what);
        } else {
            System.out.println("ok: " + what);
        }
    }
}
