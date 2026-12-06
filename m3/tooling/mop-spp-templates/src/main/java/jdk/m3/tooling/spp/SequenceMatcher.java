// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Longest-matching-block sequence alignment with the exact results of CPython's
 * {@code difflib.SequenceMatcher(None, a, b, autojunk)}.
 *
 * <p>The lane 5 anti-unifier aligns lines with {@code autojunk=False}; {@code difflib.unified_diff}
 * uses the default {@code autojunk=True} (elements of {@code b} occurring more than
 * {@code len(b) // 100 + 1} times are "popular" and only reachable by match extension when
 * {@code len(b) >= 200}). No junk predicate is supported, as in the prototypes.
 *
 * @param <T> element type; equality is {@link Object#equals(Object)}
 */
public final class SequenceMatcher<T> {
  /**
   * A matching block {@code a[a:a+size] == b[b:b+size]}.
   *
   * @param a start in a
   * @param b start in b
   * @param size length
   */
  public record Match(int a, int b, int size) {
  }

  /**
   * One edit operation: tag is {@code equal}, {@code replace}, {@code delete} or {@code insert}.
   *
   * @param tag operation
   * @param i1 start in a
   * @param i2 end in a
   * @param j1 start in b
   * @param j2 end in b
   */
  public record Opcode(String tag, int i1, int i2, int j1, int j2) {
  }

  private final List<T> a;
  private final List<T> b;
  private final Map<T, int[]> b2j;
  private final int[] lenPrev;
  private final int[] lenNext;
  private List<Match> matchingBlocks;

  /**
   * Creates a matcher.
   *
   * @param a first sequence
   * @param b second sequence
   * @param autojunk Python {@code autojunk}
   */
  public SequenceMatcher(List<T> a, List<T> b, boolean autojunk) {
    this.a = List.copyOf(a);
    this.b = List.copyOf(b);
    this.b2j = chainB(this.b, autojunk);
    this.lenPrev = new int[this.b.size() + 1];
    this.lenNext = new int[this.b.size() + 1];
  }

  private static <T> Map<T, int[]> chainB(List<T> b, boolean autojunk) {
    Map<T, List<Integer>> idx = new HashMap<>();
    for (int j = 0; j < b.size(); j++) {
      idx.computeIfAbsent(b.get(j), k -> new ArrayList<>()).add(j);
    }
    int ntest = b.size() / 100 + 1;
    boolean purge = autojunk && b.size() >= 200;
    Map<T, int[]> out = new HashMap<>();
    idx.forEach((k, v) -> {
      if (!(purge && v.size() > ntest)) {
        out.put(k, v.stream().mapToInt(Integer::intValue).toArray());
      }
    });
    return out;
  }

  /**
   * {@code find_longest_match(alo, ahi, blo, bhi)}.
   *
   * @param alo start in a
   * @param ahi end in a
   * @param blo start in b
   * @param bhi end in b
   * @return the longest block, earliest in a then b
   */
  public Match findLongestMatch(int alo, int ahi, int blo, int bhi) {
    int[] best = {alo, blo, 0};
    int[] prev = lenPrev;
    int[] next = lenNext;
    List<Integer> prevTouched = new ArrayList<>();
    for (int i = alo; i < ahi; i++) {
      List<Integer> nextTouched = scanRow(i, blo, bhi, prev, next, best);
      clear(prev, prevTouched);
      int[] t = prev;
      prev = next;
      next = t;
      prevTouched = nextTouched;
    }
    clear(lenPrev, prevTouched);
    clear(lenNext, prevTouched);
    return extend(best[0], best[1], best[2], alo, ahi, blo, bhi);
  }

  private static void clear(int[] arr, List<Integer> idx) {
    idx.forEach(j -> arr[j] = 0);
  }

  private List<Integer> scanRow(int i, int blo, int bhi, int[] prev, int[] next, int[] best) {
    List<Integer> touched = new ArrayList<>();
    for (int j : b2j.getOrDefault(a.get(i), new int[0])) {
      if (j < blo) {
        continue;
      }
      if (j >= bhi) {
        break;
      }
      int k = prev[j] + 1;
      next[j + 1] = k;
      touched.add(j + 1);
      if (k > best[2]) {
        best[0] = i - k + 1;
        best[1] = j - k + 1;
        best[2] = k;
      }
    }
    return touched;
  }

  private Match extend(int besti, int bestj, int size, int alo, int ahi, int blo, int bhi) {
    while (besti > alo && bestj > blo && a.get(besti - 1).equals(b.get(bestj - 1))) {
      besti--;
      bestj--;
      size++;
    }
    while (besti + size < ahi && bestj + size < bhi && a.get(besti + size).equals(b.get(bestj + size))) {
      size++;
    }
    return new Match(besti, bestj, size);
  }

  /**
   * {@code get_matching_blocks()}: non-adjacent blocks plus the {@code (len(a), len(b), 0)} sentinel.
   *
   * @return matching blocks
   */
  public List<Match> matchingBlocks() {
    if (matchingBlocks == null) {
      matchingBlocks = computeMatchingBlocks();
    }
    return matchingBlocks;
  }

  private List<Match> computeMatchingBlocks() {
    Deque<int[]> queue = new ArrayDeque<>();
    queue.push(new int[] {0, a.size(), 0, b.size()});
    List<Match> blocks = new ArrayList<>();
    while (!queue.isEmpty()) {
      int[] q = queue.pop();
      Match x = findLongestMatch(q[0], q[1], q[2], q[3]);
      if (x.size() > 0) {
        blocks.add(x);
        if (q[0] < x.a() && q[2] < x.b()) {
          queue.push(new int[] {q[0], x.a(), q[2], x.b()});
        }
        if (x.a() + x.size() < q[1] && x.b() + x.size() < q[3]) {
          queue.push(new int[] {x.a() + x.size(), q[1], x.b() + x.size(), q[3]});
        }
      }
    }
    blocks.sort(Comparator.comparingInt(Match::a).thenComparingInt(Match::b).thenComparingInt(Match::size));
    return collapse(blocks);
  }

  private List<Match> collapse(List<Match> blocks) {
    List<Match> out = new ArrayList<>();
    int i1 = 0;
    int j1 = 0;
    int k1 = 0;
    for (Match m : blocks) {
      if (i1 + k1 == m.a() && j1 + k1 == m.b()) {
        k1 += m.size();
      } else {
        if (k1 > 0) {
          out.add(new Match(i1, j1, k1));
        }
        i1 = m.a();
        j1 = m.b();
        k1 = m.size();
      }
    }
    if (k1 > 0) {
      out.add(new Match(i1, j1, k1));
    }
    out.add(new Match(a.size(), b.size(), 0));
    return List.copyOf(out);
  }

  /**
   * {@code get_opcodes()}.
   *
   * @return edit operations covering both sequences
   */
  public List<Opcode> opcodes() {
    List<Opcode> out = new ArrayList<>();
    int i = 0;
    int j = 0;
    for (Match m : matchingBlocks()) {
      String tag = i < m.a() && j < m.b() ? "replace" : i < m.a() ? "delete" : j < m.b() ? "insert" : "";
      if (!tag.isEmpty()) {
        out.add(new Opcode(tag, i, m.a(), j, m.b()));
      }
      i = m.a() + m.size();
      j = m.b() + m.size();
      if (m.size() > 0) {
        out.add(new Opcode("equal", m.a(), i, m.b(), j));
      }
    }
    return out;
  }

  /**
   * {@code get_grouped_opcodes(n)}.
   *
   * @param n context size
   * @return hunks of opcodes
   */
  public List<List<Opcode>> groupedOpcodes(int n) {
    List<Opcode> codes = new ArrayList<>(opcodes());
    if (codes.isEmpty()) {
      codes.add(new Opcode("equal", 0, 1, 0, 1));
    }
    Opcode f = codes.get(0);
    if (f.tag().equals("equal")) {
      codes.set(0, new Opcode("equal", Math.max(f.i1(), f.i2() - n), f.i2(), Math.max(f.j1(), f.j2() - n), f.j2()));
    }
    Opcode l = codes.get(codes.size() - 1);
    if (l.tag().equals("equal")) {
      codes.set(codes.size() - 1,
          new Opcode("equal", l.i1(), Math.min(l.i2(), l.i1() + n), l.j1(), Math.min(l.j2(), l.j1() + n)));
    }
    return group(codes, n);
  }

  private static List<List<Opcode>> group(List<Opcode> codes, int n) {
    List<List<Opcode>> out = new ArrayList<>();
    List<Opcode> group = new ArrayList<>();
    for (Opcode c : codes) {
      int i1 = c.i1();
      int j1 = c.j1();
      if (c.tag().equals("equal") && c.i2() - i1 > n + n) {
        group.add(new Opcode("equal", i1, Math.min(c.i2(), i1 + n), j1, Math.min(c.j2(), j1 + n)));
        out.add(group);
        group = new ArrayList<>();
        i1 = Math.max(i1, c.i2() - n);
        j1 = Math.max(j1, c.j2() - n);
      }
      group.add(new Opcode(c.tag(), i1, c.i2(), j1, c.j2()));
    }
    if (!group.isEmpty() && !(group.size() == 1 && group.get(0).tag().equals("equal"))) {
      out.add(group);
    }
    return out;
  }

  /**
   * {@code ratio()}: {@code 2.0 * matches / (len(a) + len(b))}, or 1.0 for two empty sequences.
   *
   * @return similarity in [0, 1]
   */
  public double ratio() {
    int matches = matchingBlocks().stream().mapToInt(Match::size).sum();
    int total = a.size() + b.size();
    return total == 0 ? 1.0 : 2.0 * matches / total;
  }
}
