// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Type-specialisation families inside one file (nested classes such as {@code PrimitiveDeques.ByteDeque},
 * or primitive overloads of one method): per-member diffs against the first member, raw and after type
 * normalisation (Java port of lane 5 {@code nested.py}). Nothing is templated or forced here; rows are
 * mechanical candidates in the style of lane 5b {@code NESTED_PROPOSALS.tsv}.
 */
public final class NestedFamilyAnalyzer {
  private static final int FLAGS = Pattern.UNICODE_CHARACTER_CLASS;
  private static final List<String> TW = List.of("Boolean", "Byte", "Short", "Char", "Int", "Long", "Float", "Double",
      "Object");
  private static final String PRIMS = "boolean|byte|short|char|int|long|float|double";
  private static final Pattern TW_RE = Pattern.compile("(" + String.join("|", TW) + ")(?![a-z])");
  private static final Pattern PRIM_RE = Pattern.compile("\\b(" + PRIMS + ")\\b", FLAGS);
  private static final String TW_ALT = "(?:" + String.join("|", TW) + ")";

  /**
   * One fingerprint row.
   *
   * @param wasted wasted tokens
   * @param copies copy count
   * @param familyKey family key
   * @param firstMember {@code path#Symbol}
   */
  public record FamilyRow(int wasted, int copies, String familyKey, String firstMember) {
  }

  /**
   * Analysis of one member set.
   *
   * @param row input row
   * @param kind {@code NESTED_CLASS} or {@code METHOD_OVERLOADS}
   * @param memberSet member-set label
   * @param members member labels found
   * @param sharedWith pattern of an earlier identical nested set, or empty
   * @param diff unified diffs of members against the first
   * @param rawDiffLines changed lines in {@code diff}
   * @param residual changed lines per member after type normalisation
   * @param memberLines line count per member
   */
  public record MemberSet(FamilyRow row, String kind, String memberSet, List<String> members, String sharedWith,
      String diff, int rawDiffLines, List<Integer> residual, List<Integer> memberLines) {
    /**
     * Lane 5 writes a diff file (possibly empty) for every non-shared set with at least two members.
     *
     * @return true when a diff file belongs to this set
     */
    public boolean hasDiffFile() {
      return sharedWith.isEmpty() && members.size() >= 2;
    }
  }

  private record Member(String name, String params, String text) {
  }

  private final Path wt;
  private final Set<String> wholeFileKeys;

  /**
   * Creates an analyzer.
   *
   * @param wt checkout root (parent of {@code src/})
   * @param wholeFileKeys family keys handled as whole-file families (skipped)
   */
  public NestedFamilyAnalyzer(Path wt, Set<String> wholeFileKeys) {
    this.wt = wt;
    this.wholeFileKeys = Set.copyOf(wholeFileKeys);
  }

  /**
   * Reads {@code TYPE_SPECIALIZATION_FAMILIES.tsv} rows ({@code wasted, copies, tokens, family, first}).
   *
   * @param tsv file
   * @return rows
   * @throws IOException on I/O failure
   */
  public static List<FamilyRow> readRows(Path tsv) throws IOException {
    return Files.readAllLines(tsv, StandardCharsets.UTF_8).stream().filter(l -> !l.isBlank()).map(l -> l.split("\t"))
        .map(f -> new FamilyRow(Integer.parseInt(f[0]), Integer.parseInt(f[1]), f[3], f[4])).toList();
  }

  /**
   * Analyses every row that is not a whole-file family.
   *
   * @param rows fingerprint rows
   * @return member sets in row order
   * @throws IOException on I/O failure
   */
  public List<MemberSet> analyse(List<FamilyRow> rows) throws IOException {
    List<MemberSet> out = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (FamilyRow r : rows) {
      if (!wholeFileKeys.contains(r.familyKey())) {
        out.add(analyse(r, seen));
      }
    }
    return out;
  }

  private MemberSet analyse(FamilyRow r, Set<String> seen) throws IOException {
    String path = r.firstMember().split("#", 2)[0];
    String sym = r.firstMember().split("#", 2)[1];
    String src = Files.readString(wt.resolve(path), StandardCharsets.UTF_8);
    String m = JavaSourceMask.mask(src);
    String head = sym.contains("(") ? sym.substring(0, sym.indexOf('(')) : sym;
    String params = sym.contains("(") ? sym.substring(sym.indexOf('(') + 1) : "";
    List<String> parts = List.of(head.split("\\.", -1));
    List<String> nested = parts.subList(1, parts.size() - 1).stream().filter(p -> TW_RE.matcher(p).find()).toList();
    if (!nested.isEmpty()) {
      return nestedClasses(r, path, src, m, nested.get(0), seen);
    }
    return overloads(r, src, m, parts.get(parts.size() - 1), params);
  }

  private MemberSet nestedClasses(FamilyRow r, String path, String src, String m, String first, Set<String> seen) {
    String pat = TW_RE.matcher(first).replaceFirst(Matcher.quoteReplacement(TW_ALT));
    Matcher decl = Pattern.compile("\\b(?:class|record|interface|enum)\\s+(" + pat + ")\\b", FLAGS).matcher(m);
    Set<String> found = new LinkedHashSet<>();
    while (decl.find()) {
      found.add(decl.group(1));
    }
    List<String> names = found.stream().sorted(Comparator.comparingInt((String n) -> twIndex(n))
        .thenComparing(Comparator.naturalOrder())).toList();
    String label = first + "~" + pat;
    if (!seen.add(path + "\u0000" + pat)) {
      return new MemberSet(r, "NESTED_CLASS", label, names, pat, "", 0, List.of(), List.of());
    }
    List<Member> texts = names.stream().map(n -> classText(src, m, n)).flatMap(java.util.Optional::stream).toList();
    return diffs(r, "NESTED_CLASS", label, texts);
  }

  private static int twIndex(String n) {
    Matcher t = TW_RE.matcher(n);
    return t.find() ? TW.indexOf(t.group(1)) : TW.size();
  }

  private static java.util.Optional<Member> classText(String src, String m, String name) {
    Matcher mt = Pattern.compile("\\b(?:class|record|interface|enum)\\s+(" + Pattern.quote(name) + ")\\b", FLAGS)
        .matcher(m);
    while (mt.find()) {
      int ob = m.indexOf('{', mt.end());
      int cb = ob < 0 ? -1 : JavaSourceMask.matchClose(m, ob, '{', '}');
      if (ob >= 0 && cb >= 0) {
        return java.util.Optional.of(new Member(name, "", src.substring(JavaSourceMask.lineStart(src, mt.start()),
            JavaSourceMask.lineEnd(src, cb))));
      }
    }
    return java.util.Optional.empty();
  }

  private MemberSet overloads(FamilyRow r, String src, String m, String meth, String params) {
    String mpat = TW_RE.matcher(meth).find()
        ? TW_RE.matcher(pyEscape(meth).replace("\\", "")).replaceFirst(Matcher.quoteReplacement(TW_ALT))
        : pyEscape(meth);
    List<String> plist = params.endsWith(")")
        ? List.of(params.substring(0, params.length() - 1).split(",", -1)).stream().map(String::strip)
            .filter(t -> !t.isEmpty()).toList()
        : List.of();
    String want = "(" + plist.stream().map(t -> PRIM_RE.matcher(t.replaceAll("<.*>", "")).replaceAll("P"))
        .collect(Collectors.joining(",")) + ")";
    List<Member> texts = new ArrayList<>();
    for (MethodScanner.Method c : MethodScanner.methods(src, m, mpat)) {
      if (c.params().equals(want)) {
        texts.add(new Member(c.name() + c.params() + "#" + (texts.size() + 1), c.params(), c.text()));
      }
    }
    return diffs(r, "METHOD_OVERLOADS", meth + want, texts);
  }

  /** Python {@code re.escape} (3.7+): escapes every character that is special in a pattern. */
  static String pyEscape(String s) {
    StringBuilder sb = new StringBuilder();
    s.codePoints().forEach(cp -> {
      if ("()[]{}?*+-|^$\\.&~# \t\n\r\u000b\f".indexOf(cp) >= 0) {
        sb.append('\\');
      }
      sb.appendCodePoint(cp);
    });
    return sb.toString();
  }

  private static MemberSet diffs(FamilyRow r, String kind, String label, List<Member> texts) {
    List<String> names = texts.stream().map(Member::name).toList();
    if (texts.size() < 2) {
      return new MemberSet(r, kind, label, names, "", "", 0, List.of(), List.of());
    }
    Member base = texts.get(0);
    StringBuilder diff = new StringBuilder();
    List<Integer> resid = new ArrayList<>();
    for (Member t : texts.subList(1, texts.size())) {
      diff.append(String.join("", UnifiedDiff.unifiedDiff(PyText.splitLines(base.text(), true),
          PyText.splitLines(t.text(), true), base.name(), t.name(), 0, "\n")));
      resid.add(changed(UnifiedDiff.unifiedDiff(PyText.splitLines(normText(base.text()), false),
          PyText.splitLines(normText(t.text()), false), "", "", 0, "")));
    }
    String d = diff.toString();
    int raw = changed(PyText.splitLines(d, false));
    List<Integer> lines = texts.stream().map(t -> (int) t.text().chars().filter(c -> c == '\n').count()).toList();
    return new MemberSet(r, kind, label, names, "", d, raw, resid, lines);
  }

  /** Python {@code l[:1] in '+-' and not l.startswith(('+++', '---'))} (an empty line counts too). */
  private static int changed(List<String> diffLines) {
    return (int) diffLines.stream().filter(l -> (l.isEmpty() || l.startsWith("+") || l.startsWith("-"))
        && !l.startsWith("+++") && !l.startsWith("---")).count();
  }

  private static String normText(String t) {
    return TW_RE.matcher(PRIM_RE.matcher(t).replaceAll("P")).replaceAll("T");
  }

  /**
   * Lane 5 diff file name: {@code <family>/<File>.<member-set with [^A-Za-z0-9_.~-] as _, 120 chars>.diff}.
   *
   * @param s member set
   * @return relative path
   */
  public static String diffName(MemberSet s) {
    String file = s.row().firstMember().split("#", 2)[0];
    String base = file.substring(file.lastIndexOf('/') + 1, file.length() - 5);
    String safe = s.memberSet().replaceAll("[^A-Za-z0-9_.~-]", "_");
    safe = safe.length() > 120 ? safe.substring(0, 120) : safe;
    return s.row().familyKey() + "/" + base + "." + safe + ".diff";
  }

  /** Header of {@link #row}. */
  public static final List<String> HEADER = List.of("set_id", "family_key", "kind", "member_set", "path", "copies",
      "members_found", "members", "member_lines", "raw_diff_lines", "residual_after_type_norm", "proposal",
      "diff_file");

  /**
   * NESTED_PROPOSALS-style row. Proposal: {@code SHARED_WITH_EARLIER_SET}, {@code MEMBERS_UNRESOLVED} (fewer
   * than two members located), {@code TYPE_TOKENS_ONLY} (every member equals the first after type
   * normalisation) or {@code DIVERGENT} (some member differs beyond type tokens).
   *
   * @param id set id
   * @param s member set
   * @param diffFile diff file as written in the row
   * @return columns
   */
  public static List<String> row(String id, MemberSet s, String diffFile) {
    String proposal = !s.sharedWith().isEmpty() ? "SHARED_WITH_EARLIER_SET"
        : s.members().size() < 2 ? "MEMBERS_UNRESOLVED"
        : s.residual().stream().allMatch(x -> x == 0) ? "TYPE_TOKENS_ONLY" : "DIVERGENT";
    return List.of(id, s.row().familyKey(), s.kind(), s.memberSet(), s.row().firstMember().split("#", 2)[0],
        Integer.toString(s.row().copies()), Integer.toString(s.members().size()), String.join(",", s.members()),
        join(s.memberLines()), Integer.toString(s.rawDiffLines()), join(s.residual()), proposal,
        s.hasDiffFile() ? diffFile : "-");
  }

  private static String join(List<Integer> xs) {
    return xs.isEmpty() ? "-" : xs.stream().map(String::valueOf).collect(Collectors.joining(","));
  }
}
