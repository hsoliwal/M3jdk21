/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary MIndexTrieNavigation (over MIndexLiteralSearchTree) agrees with a sorted-literal model on seeded random
 *          UTF-16 literal sets (ASCII, Latin-1 supplement, BMP and surrogate units): stateFor / step / parent /
 *          depth / terminal payload, lexical rank intervals, descendant counts, complete-path length bounds,
 *          rank lookups, subtree payload pages, forward / reverse ranged walks, longest-prefix payloads, and
 *          bounded-Levenshtein walk / select / precompute results (plus the machine's accept / dead states)
 *          (MOP lane 10 mutation-kill candidate).
 * @modules java.base/jdk.internal.m3.indexstring
 * @run main/othervm MIndexTrieNavigationModelTest
 */

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Supplier;
import jdk.internal.m3.indexstring.MIndexLiteralSearchTree;
import jdk.internal.m3.indexstring.MIndexTrieNavigation;
import jdk.internal.m3.indexstring.MIndexTrieNavigation.Direction;

public class MIndexTrieNavigationModelTest {
    private static final String UNITS = "abcéā中😀";
    private static long checks;

    public static void main(String[] args) {
        for (long seed = 1; seed <= 60; seed++) {
            run(seed);
        }
        System.out.println("MINDEX_TRIE_NAVIGATION_MODEL_PASS checks=" + checks);
    }

    private static String word(Random r, int max) {
        StringBuilder b = new StringBuilder();
        int n = r.nextInt(max + 1);
        String alphabet = r.nextInt(3) == 0 ? UNITS : UNITS.substring(0, 3);
        for (int i = 0; i < n; i++) {
            b.append(alphabet.charAt(r.nextInt(alphabet.length())));
        }
        return b.toString();
    }

    private static void run(long seed) {
        Random r = new Random(seed);
        TreeMap<String, Integer> lits = new TreeMap<>();
        int n = 1 + r.nextInt(40);
        MIndexLiteralSearchTree.Builder builder = MIndexLiteralSearchTree.builder();
        while (lits.size() < n) {
            String w = word(r, 6);
            if (!lits.containsKey(w)) {
                int payload = r.nextInt(1000);
                lits.put(w, payload);
                builder.add(w, payload);
            }
        }
        MIndexLiteralSearchTree tree = builder.freeze();
        MIndexTrieNavigation nav = tree.navigation();
        String at = "seed=" + seed;
        List<String> sorted = new ArrayList<>(lits.keySet());
        eq(sorted.size(), nav.terminalCount(), at + " terminalCount");
        TreeMap<String, Integer> prefixes = new TreeMap<>();
        for (String w : sorted) {
            for (int i = 0; i <= w.length(); i++) {
                prefixes.put(w.substring(0, i), 0);
            }
        }
        eq(prefixes.size(), nav.stateCount(), at + " stateCount");
        eq(4L * (6L * nav.stateCount() + nav.terminalCount()), nav.primitivePayloadBytes(), at + " payload bytes");
        for (String p : prefixes.keySet()) {
            String ap = at + " prefix=" + esc(p);
            int s = nav.stateFor(p);
            eq(true, s >= 0, ap + " reachable");
            eq(p.length(), nav.depth(s), ap + " depth");
            if (!p.isEmpty()) {
                eq(nav.stateFor(p.substring(0, p.length() - 1)), nav.parentState(s), ap + " parent");
                eq(s, nav.step(nav.stateFor(p.substring(0, p.length() - 1)), p.charAt(p.length() - 1)), ap + " step");
            } else {
                eq(MIndexTrieNavigation.ROOT, s, ap + " root");
            }
            Integer payload = lits.get(p);
            eq(payload != null, nav.terminalPayload(s) >= 0, ap + " terminal");
            if (payload != null) {
                eq((int) payload, nav.terminalPayload(s), ap + " terminalPayload");
            }
            int first = -1;
            int end = -1;
            int min = Integer.MAX_VALUE;
            int max = -1;
            for (int i = 0; i < sorted.size(); i++) {
                if (sorted.get(i).startsWith(p)) {
                    first = first < 0 ? i : first;
                    end = i + 1;
                    min = Math.min(min, sorted.get(i).length());
                    max = Math.max(max, sorted.get(i).length());
                }
            }
            eq(first, nav.firstRank(s), ap + " firstRank");
            eq(end, nav.endRank(s), ap + " endRank");
            eq(end - first, nav.descendantCount(s), ap + " descendantCount");
            eq(new MIndexTrieNavigation.RankRange(first, end), nav.range(s), ap + " range");
            eq(end - first, nav.range(s).size(), ap + " range size");
            eq(min, nav.minimumLength(s), ap + " minimumLength");
            eq(max, nav.maximumLength(s), ap + " maximumLength");
            int off = r.nextInt(end - first + 1);
            int len = r.nextInt(end - first - off + 1);
            int[] exp = new int[len];
            for (int i = 0; i < len; i++) {
                exp[i] = lits.get(sorted.get(first + off + i));
            }
            eq(Arrays.toString(exp), Arrays.toString(nav.payloads(s, off, len, null)), ap + " payloads page");
            for (char u : (UNITS + "z").toCharArray()) {
                String q = p + u;
                eq(prefixes.containsKey(q) ? nav.stateFor(q) : MIndexTrieNavigation.DEAD, nav.step(s, u),
                        ap + " step " + (int) u);
            }
        }
        for (int i = 0; i < sorted.size(); i++) {
            eq(nav.stateFor(sorted.get(i)), nav.stateAtRank(i), at + " stateAtRank " + i);
            eq((int) lits.get(sorted.get(i)), nav.payloadAtRank(i), at + " payloadAtRank " + i);
            eq((int) lits.get(sorted.get(i)), tree.exact(sorted.get(i)), at + " exact " + i);
        }
        eq("IndexOutOfBoundsException", outcome(() -> nav.stateAtRank(sorted.size())), at + " rank oob");
        eq(-1, tree.exact(sorted.get(sorted.size() - 1) + "zz"), at + " exact miss");
        for (int t = 0; t < 60; t++) {
            String q = word(r, 9);
            int b = r.nextInt(q.length() + 1);
            int e = b + r.nextInt(q.length() - b + 1);
            String fwd = q.substring(b, e);
            String aq = at + " query=" + esc(q) + " [" + b + "," + e + ")";
            eq(prefixes.containsKey(fwd) ? nav.stateFor(fwd) : MIndexTrieNavigation.DEAD,
                    nav.stateFor(q, b, e, Direction.FORWARD, null), aq + " stateFor forward");
            String revUnits = reverseUnits(fwd);
            eq(prefixes.containsKey(revUnits) ? nav.stateFor(revUnits) : MIndexTrieNavigation.DEAD,
                    nav.stateFor(q, b, e, Direction.REVERSE, null), aq + " stateFor reverse");
            eq(longest(lits, fwd), nav.longestPrefixPayload(q, b, e, Direction.FORWARD, null), aq + " longest forward");
            eq(longest(lits, revUnits), nav.longestPrefixPayload(q, b, e, Direction.REVERSE, null), aq + " longest reverse");
        }
        for (int t = 0; t < 12; t++) {
            String q = word(r, 5);
            int k = r.nextInt(3);
            List<Integer> exp = new ArrayList<>();
            List<Integer> ranks = new ArrayList<>();
            for (int i = 0; i < sorted.size(); i++) {
                if (lev(q, sorted.get(i)) <= k) {
                    exp.add(lits.get(sorted.get(i)));
                    ranks.add(i);
                }
            }
            String aq = at + " lev q=" + esc(q) + " k=" + k;
            List<Integer> walked = new ArrayList<>();
            MIndexTrieNavigation.WalkStats ws = nav.walk(MIndexTrieNavigation.boundedLevenshtein(q, k), walked::add,
                    MIndexTrieNavigation.WorkLimits.DEFAULT, null);
            eq(exp, walked, aq + " walk");
            eq(exp.size(), ws.matches(), aq + " walk stats matches");
            MIndexTrieNavigation.Selection sel = nav.select(MIndexTrieNavigation.boundedLevenshtein(q, k));
            eq(exp.toString(), Arrays.toString(sel.payloads()), aq + " select");
            eq(exp.size(), sel.size(), aq + " select size");
            MIndexTrieNavigation.PreparedMatches pm = nav.precompute(MIndexTrieNavigation.boundedLevenshtein(q, k));
            eq(exp.size(), pm.size(), aq + " precompute size");
            for (int i = 0; i < pm.size(); i++) {
                eq((int) ranks.get(i), pm.rankAt(i), aq + " rankAt " + i);
                eq((int) exp.get(i), pm.payloadAt(i), aq + " payloadAt " + i);
            }
            for (int i = 0; i < sorted.size(); i++) {
                eq(ranks.contains(i), pm.matchesRank(i), aq + " matchesRank " + i);
                eq(ranks.contains(i), pm.matchesState(nav.stateAtRank(i)), aq + " matchesState " + i);
            }
            int off = r.nextInt(exp.size() + 1);
            int len = r.nextInt(exp.size() - off + 1);
            eq(exp.subList(off, off + len).toString(), Arrays.toString(pm.page(off, len, null)), aq + " page");
            machine(q, k, r, aq);
        }
    }

    private static void machine(String q, int k, Random r, String at) {
        MIndexTrieNavigation.BoundedLevenshteinMachine m = new MIndexTrieNavigation.BoundedLevenshteinMachine(q, k);
        eq(q.length(), m.queryLength(), at + " queryLength");
        eq(k, m.maxEditDistance(), at + " maxEditDistance");
        for (int t = 0; t < 20; t++) {
            String s = word(r, q.length() + 3);
            long st = m.initialState();
            int[] row = new int[q.length() + 1];
            for (int j = 0; j <= q.length(); j++) {
                row[j] = j;
            }
            for (int i = 0; i < s.length(); i++) {
                st = m.transition(st, s.charAt(i));
                int[] next = new int[q.length() + 1];
                next[0] = i + 1;
                for (int j = 1; j <= q.length(); j++) {
                    next[j] = Math.min(Math.min(next[j - 1] + 1, row[j] + 1), row[j - 1] + (q.charAt(j - 1) == s.charAt(i) ? 0 : 1));
                }
                row = next;
                int minRow = Arrays.stream(row).min().getAsInt();
                eq(minRow > k, m.isDead(st), at + " isDead after " + esc(s.substring(0, i + 1)));
                if (minRow > k) {
                    break;
                }
                eq(row[q.length()] <= k, m.isAccepting(st), at + " isAccepting after " + esc(s.substring(0, i + 1)));
            }
        }
    }

    private static String reverseUnits(String s) {
        char[] c = s.toCharArray();
        for (int i = 0, j = c.length - 1; i < j; i++, j--) {
            char t = c[i];
            c[i] = c[j];
            c[j] = t;
        }
        return new String(c);
    }

    private static int longest(Map<String, Integer> lits, String s) {
        int best = lits.getOrDefault("", -1);
        for (int i = 1; i <= s.length(); i++) {
            Integer p = lits.get(s.substring(0, i));
            best = p != null ? p : best;
        }
        return best;
    }

    private static int lev(String a, String b) {
        int[] prev = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            int[] cur = new int[b.length() + 1];
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            }
            prev = cur;
        }
        return prev[b.length()];
    }

    private static String esc(String s) {
        StringBuilder b = new StringBuilder();
        s.chars().forEach(c -> b.append(c < 128 ? Character.toString(c) : String.format("\\u%04x", c)));
        return b.toString();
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
