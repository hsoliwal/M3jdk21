/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary MIndexVocabularySearchTree agrees with a list model, before and after precomputeTries(), on seeded
 *          random UTF-16 vocabularies (duplicates, empty spelling, isolated surrogates): first-occurrence rows,
 *          forward / reverse rank permutations and inverses, exactRow, prefixRows (lexical order), suffixRows
 *          (reverse-lexical order), longest prefix / suffix rows, prefix / suffix rank ranges, affixRows with
 *          length bounds and payload accounting (MOP lane 10 mutation-kill candidate).
 * @modules java.base/jdk.internal.m3.indexstring
 * @run main/othervm MIndexVocabularySearchTreeModelTest
 */

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Random;
import java.util.function.Supplier;
import jdk.internal.m3.indexstring.MIndexTrieNavigation;
import jdk.internal.m3.indexstring.MIndexVocabularySearchTree;

public class MIndexVocabularySearchTreeModelTest {
    private static final String UNITS = "abcé中😀";
    private static long checks;

    public static void main(String[] args) {
        for (long seed = 1; seed <= 60; seed++) {
            run(seed);
        }
        eq("NullPointerException", outcome(() -> MIndexVocabularySearchTree.compile(null)), "null vocabulary");
        eq("NullPointerException", outcome(() -> MIndexVocabularySearchTree.compile(Arrays.asList("a", null))),
                "null element");
        System.out.println("MINDEX_VOCABULARY_SEARCH_TREE_MODEL_PASS checks=" + checks);
    }

    private static String word(Random r, int max) {
        StringBuilder b = new StringBuilder();
        int n = r.nextInt(max + 1);
        String alphabet = r.nextInt(3) == 0 ? UNITS : "ab";
        for (int i = 0; i < n; i++) {
            b.append(alphabet.charAt(r.nextInt(alphabet.length())));
        }
        return b.toString();
    }

    private static String rev(String s) {
        char[] c = s.toCharArray();
        for (int i = 0, j = c.length - 1; i < j; i++, j--) {
            char t = c[i];
            c[i] = c[j];
            c[j] = t;
        }
        return new String(c);
    }

    private static void run(long seed) {
        Random r = new Random(seed);
        List<CharSequence> input = new ArrayList<>();
        int n = 1 + r.nextInt(40);
        for (int i = 0; i < n; i++) {
            String w = word(r, 5);
            input.add(r.nextBoolean() ? w : new StringBuilder(w));
            if (r.nextInt(5) == 0) {
                input.add(w);
            }
        }
        List<String> rows = new ArrayList<>(new LinkedHashSet<>(input.stream().map(CharSequence::toString).toList()));
        MIndexVocabularySearchTree t = MIndexVocabularySearchTree.compile(input);
        String at = "seed=" + seed;
        eq(rows.size(), t.size(), at + " size");
        List<Integer> fwd = new ArrayList<>();
        List<Integer> bwd = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            fwd.add(i);
            bwd.add(i);
            eq(rows.get(i), t.valueAt(i).toString(), at + " valueAt " + i);
        }
        fwd.sort(Comparator.comparing(rows::get));
        bwd.sort(Comparator.comparing(i -> rev(rows.get(i))));
        for (int k = 0; k < rows.size(); k++) {
            eq((int) fwd.get(k), t.rowAtLexicalRank(k), at + " rowAtLexicalRank " + k);
            eq((int) bwd.get(k), t.rowAtReverseRank(k), at + " rowAtReverseRank " + k);
            eq(k, t.lexicalRankOf(fwd.get(k)), at + " lexicalRankOf");
            eq(k, t.reverseRankOf(bwd.get(k)), at + " reverseRankOf");
        }
        eq(16L * rows.size(), t.primitivePayloadBytes(), at + " unprepared payload");
        eq(false, t.hasPrecomputedTries(), at + " not prepared");
        eq("IllegalStateException", outcome(() -> t.prefixRange("a", null)), at + " range requires preparation");
        queries(r, t, rows, fwd, bwd, at + " unprepared", false);
        MIndexVocabularySearchTree.PreparedTries p = t.precomputeTries();
        eq(true, t.hasPrecomputedTries(), at + " prepared");
        eq(p, t.precomputeTries(), at + " preparation is reused");
        eq(16L * rows.size() + p.primitivePayloadBytes(), t.primitivePayloadBytes(), at + " prepared payload");
        eq(rows.size(), p.forward().terminalCount(), at + " forward terminals");
        eq(rows.size(), p.reverse().terminalCount(), at + " reverse terminals");
        queries(r, t, rows, fwd, bwd, at + " prepared", true);
    }

    private static void queries(Random r, MIndexVocabularySearchTree t, List<String> rows, List<Integer> fwd,
                                List<Integer> bwd, String at, boolean prepared) {
        for (int q = 0; q < 80; q++) {
            String s = q < rows.size() ? rows.get(q) : word(r, 6);
            String aq = at + " q=" + s.chars().mapToObj(Integer::toHexString).toList();
            int exact = rows.indexOf(s);
            eq(exact < 0 ? OptionalInt.empty() : OptionalInt.of(exact), t.exactRow(s), aq + " exactRow");
            String pre = s.substring(0, r.nextInt(s.length() + 1));
            String suf = s.substring(r.nextInt(s.length() + 1));
            List<Integer> pr = new ArrayList<>();
            for (int row : fwd) {
                if (rows.get(row).startsWith(pre)) {
                    pr.add(row);
                }
            }
            List<Integer> sr = new ArrayList<>();
            for (int row : bwd) {
                if (rows.get(row).endsWith(suf)) {
                    sr.add(row);
                }
            }
            eq(pr.toString(), Arrays.toString(t.prefixRows(pre)), aq + " prefixRows " + pre.length());
            eq(sr.toString(), Arrays.toString(t.suffixRows(suf)), aq + " suffixRows " + suf.length());
            int lp = -1;
            int lpLen = -1;
            int ls = -1;
            int lsLen = -1;
            for (int i = 0; i < rows.size(); i++) {
                String w = rows.get(i);
                if (s.startsWith(w) && w.length() > lpLen) {
                    lp = i;
                    lpLen = w.length();
                }
                if (s.endsWith(w) && w.length() > lsLen) {
                    ls = i;
                    lsLen = w.length();
                }
            }
            eq(lp < 0 ? OptionalInt.empty() : OptionalInt.of(lp), t.longestPrefixRow(s), aq + " longestPrefixRow");
            eq(ls < 0 ? OptionalInt.empty() : OptionalInt.of(ls), t.longestSuffixRow(s), aq + " longestSuffixRow");
            if (prepared) {
                int pf = pr.isEmpty() ? 0 : fwd.indexOf(pr.get(0));
                eq(new MIndexTrieNavigation.RankRange(pf, pr.isEmpty() ? 0 : pf + pr.size()), t.prefixRange(pre, null),
                        aq + " prefixRange");
                int sf = sr.isEmpty() ? 0 : bwd.indexOf(sr.get(0));
                eq(new MIndexTrieNavigation.RankRange(sf, sr.isEmpty() ? 0 : sf + sr.size()), t.suffixRange(suf, null),
                        aq + " suffixRange");
                int min = r.nextInt(5);
                int max = min + r.nextInt(5);
                List<Integer> ar = new ArrayList<>();
                for (int row : fwd) {
                    String w = rows.get(row);
                    if (w.startsWith(pre) && w.endsWith(suf) && w.length() >= min && w.length() <= max) {
                        ar.add(row);
                    }
                }
                eq(ar.toString(), Arrays.toString(t.affixRows(pre, suf, min, max, null)), aq + " affixRows " + min + ".." + max);
                eq("IllegalArgumentException", outcome(() -> t.affixRows(pre, suf, 3, 2, null)), aq + " bad bounds");
                eq("IllegalArgumentException", outcome(() -> t.affixRows(pre, suf, -1, 2, null)), aq + " negative bound");
            }
        }
        eq("IndexOutOfBoundsException", outcome(() -> t.rowAtLexicalRank(rows.size())), at + " rank oob");
        eq("IndexOutOfBoundsException", outcome(() -> t.valueAt(-1)), at + " valueAt oob");
    }

    private static String outcome(Supplier<?> s) {
        try {
            return "R:" + s.get();
        } catch (RuntimeException e) {
            return e.getClass().getSimpleName();
        }
    }

    private static void eq(Object expected, Object actual, String what) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }
}
