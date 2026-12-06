// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.util.ArrayList;
import java.util.List;

/**
 * CPython {@code difflib.unified_diff} (default {@code autojunk=True} matcher), used for residue
 * and nested member-set diffs, plus git-style hunks for patch modifications.
 */
public final class UnifiedDiff {
  private UnifiedDiff() {
  }

  /**
   * {@code difflib.unified_diff(a, b, fromfile, tofile, n=n, lineterm=lineterm)} without file dates.
   *
   * @param a old lines (with or without terminators, as the caller chose)
   * @param b new lines
   * @param fromFile old name
   * @param toFile new name
   * @param n context lines
   * @param lineTerm terminator appended to header lines
   * @return the yielded strings, in order
   */
  public static List<String> unifiedDiff(List<String> a, List<String> b, String fromFile, String toFile, int n,
      String lineTerm) {
    List<String> out = new ArrayList<>();
    List<List<SequenceMatcher.Opcode>> groups = new SequenceMatcher<>(a, b, true).groupedOpcodes(n);
    if (!groups.isEmpty()) {
      out.add("--- " + fromFile + lineTerm);
      out.add("+++ " + toFile + lineTerm);
    }
    groups.forEach(g -> out.addAll(hunk(a, b, g, lineTerm)));
    return out;
  }

  /**
   * Hunks only ({@code @@} header and body lines), for a git patch of a modified file.
   *
   * @param a old lines without terminators
   * @param b new lines without terminators
   * @param n context lines
   * @return hunk lines, each terminated by {@code \n}
   */
  public static List<String> gitHunks(List<String> a, List<String> b, int n) {
    List<String> out = new ArrayList<>();
    new SequenceMatcher<>(a, b, false).groupedOpcodes(n).forEach(g -> out.addAll(hunk(a, b, g, "\n")));
    return out.stream().map(l -> l.endsWith("\n") ? l : l + "\n").toList();
  }

  private static List<String> hunk(List<String> a, List<String> b, List<SequenceMatcher.Opcode> group,
      String lineTerm) {
    List<String> out = new ArrayList<>();
    SequenceMatcher.Opcode first = group.get(0);
    SequenceMatcher.Opcode last = group.get(group.size() - 1);
    out.add("@@ -" + range(first.i1(), last.i2()) + " +" + range(first.j1(), last.j2()) + " @@" + lineTerm);
    group.forEach(op -> body(a, b, op, out));
    return out;
  }

  private static void body(List<String> a, List<String> b, SequenceMatcher.Opcode op, List<String> out) {
    if (op.tag().equals("equal")) {
      a.subList(op.i1(), op.i2()).forEach(l -> out.add(" " + l));
      return;
    }
    if (op.tag().equals("replace") || op.tag().equals("delete")) {
      a.subList(op.i1(), op.i2()).forEach(l -> out.add("-" + l));
    }
    if (op.tag().equals("replace") || op.tag().equals("insert")) {
      b.subList(op.j1(), op.j2()).forEach(l -> out.add("+" + l));
    }
  }

  /**
   * {@code difflib._format_range_unified}.
   *
   * @param start 0-based start
   * @param stop 0-based end
   * @return {@code line} or {@code line,length}
   */
  static String range(int start, int stop) {
    int beginning = start + 1;
    int length = stop - start;
    if (length == 1) {
      return Integer.toString(beginning);
    }
    if (length == 0) {
      beginning--;
    }
    return beginning + "," + length;
  }
}
