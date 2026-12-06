// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Token-level anti-unification of one aligned line across family members (lane 5
 * {@code Family.explain}, {@code au_line}, {@code new_data_var}).
 *
 * <p>A varying token is explained, in order, by (a) a whole-token type variable, (b) a substring type
 * variable (one or two variables per token), (c) an inline {@code {#if[key]?a:b}} over a declared key,
 * (d) an existing or new per-family data variable (opaque hex hashes or decimal numbers only).
 * Side effects (data variables) are kept even when the line fails later, exactly as in the prototype.
 */
final class LineUnifier {
  private static final Pattern HASH = Pattern.compile("(?=.*[a-f])[0-9a-f]{7,}");
  private static final Pattern DATA_TOKEN = Pattern.compile("[0-9a-f]{7,}|[0-9]+");

  private final FamilyState st;
  private final List<String> exactOrder;
  private final List<String> substrOrder;
  int inlineIfs;

  LineUnifier(FamilyState st, AntiUnifier.Options options) {
    this.st = st;
    this.exactOrder = List.copyOf(options.exactOrder());
    this.substrOrder = List.copyOf(options.substrOrder());
  }

  /** {@code au_line}: template line for the members' aligned lines, if every varying token is explained. */
  Optional<String> auLine(Map<String, String> lines, List<String> members, boolean allowData) {
    String first = lines.get(members.get(0));
    if (members.stream().allMatch(m -> lines.get(m).equals(first))) {
      return Optional.of(first);
    }
    Map<String, List<String>> toks = new LinkedHashMap<>();
    members.forEach(m -> toks.put(m, PyText.tokens(lines.get(m))));
    int n = toks.get(members.get(0)).size();
    if (members.stream().anyMatch(m -> toks.get(m).size() != n)) {
      return Optional.empty();
    }
    StringBuilder out = new StringBuilder();
    int ndata = 0;
    for (int pos = 0; pos < n; pos++) {
      Map<String, String> tv = column(toks, members, pos);
      String t0 = tv.get(members.get(0));
      if (members.stream().allMatch(m -> tv.get(m).equals(t0))) {
        out.append(t0);
        continue;
      }
      Optional<String> t = explain(tv, members, true, allowData);
      if (t.isEmpty() && allowData && ndata == 0 && allWords(tv, members)) {
        t = newDataVar(toks.get(members.get(0)).subList(0, pos), tv, members);
        ndata++;
      }
      if (t.isEmpty()) {
        return Optional.empty();
      }
      out.append(t.get());
    }
    return Optional.of(out.toString());
  }

  private static Map<String, String> column(Map<String, List<String>> toks, List<String> members, int pos) {
    Map<String, String> tv = new LinkedHashMap<>();
    members.forEach(m -> tv.put(m, toks.get(m).get(pos)));
    return tv;
  }

  private static boolean allWords(Map<String, String> tv, List<String> members) {
    return members.stream().allMatch(m -> PyText.isWord(tv.get(m)));
  }

  /** {@code explain}: template text for one varying token column. */
  Optional<String> explain(Map<String, String> tv, List<String> members, boolean allowInline, boolean allowData) {
    Optional<String> exact = exactOrder.stream()
        .filter(name -> members.stream().allMatch(m -> tv.get(m).equals(st.vars.get(m).get(name))))
        .findFirst().map(name -> "$" + name + "$");
    if (exact.isPresent()) {
      return exact;
    }
    if (allWords(tv, members)) {
      Optional<String> sub = substring(tv, members);
      if (sub.isPresent()) {
        return sub;
      }
    }
    boolean inline = allowInline && !members.stream().allMatch(m -> HASH.matcher(tv.get(m)).matches());
    TreeSet<String> distinct = new TreeSet<>(tv.values());
    if (inline && distinct.size() == 2 && distinct.stream().allMatch(PyText::isWord)) {
      Optional<String> c = inlineIf(tv, members, distinct.first(), distinct.last());
      if (c.isPresent()) {
        inlineIfs++;
        return c;
      }
    }
    if (allowData && allWords(tv, members)) {
      return st.dataVars.entrySet().stream()
          .filter(e -> members.stream().allMatch(m -> tv.get(m).equals(e.getValue().get(m))))
          .findFirst().map(e -> "$" + e.getKey() + "$");
    }
    return Optional.empty();
  }

  private Optional<String> substring(Map<String, String> tv, List<String> members) {
    String first = members.get(0);
    String tok = tv.get(first);
    for (String name : substrOrder) {
      String val = st.vars.get(first).get(name);
      if (val == null || val.length() < 2 || !tok.contains(val)) {
        continue;
      }
      Optional<String> c = singleVar(tv, members, tok, name, val);
      if (c.isPresent()) {
        return c;
      }
    }
    return twoVars(tv, members, tok);
  }

  private Optional<String> singleVar(Map<String, String> tv, List<String> members, String tok, String name,
      String val) {
    String cand = tok.replace(val, "$" + name + "$");
    if (expandsTo(cand, tv, members)) {
      return Optional.of(cand);
    }
    for (int at = tok.indexOf(val); at >= 0; at = tok.indexOf(val, at + val.length())) {
      String c = tok.substring(0, at) + "$" + name + "$" + tok.substring(at + val.length());
      if (expandsTo(c, tv, members)) {
        return Optional.of(c);
      }
    }
    return Optional.empty();
  }

  private Optional<String> twoVars(Map<String, String> tv, List<String> members, String tok) {
    String first = members.get(0);
    for (String n1 : substrOrder) {
      for (String n2 : substrOrder) {
        String v1 = st.vars.get(first).get(n1);
        String v2 = st.vars.get(first).get(n2);
        if (n1.equals(n2) || v1 == null || v1.isEmpty() || v2 == null || v2.isEmpty() || !tok.contains(v1)) {
          continue;
        }
        String c = tok.replace(v1, "\u0000");
        if (!c.contains(v2)) {
          continue;
        }
        c = c.replace(v2, "\u0002").replace("\u0000", "$" + n1 + "$").replace("\u0002", "$" + n2 + "$");
        if (expandsTo(c, tv, members)) {
          return Optional.of(c);
        }
      }
    }
    return Optional.empty();
  }

  private boolean expandsTo(String cand, Map<String, String> tv, List<String> members) {
    return members.stream().allMatch(m -> st.expandVars(cand, m).equals(tv.get(m)));
  }

  private Optional<String> inlineIf(Map<String, String> tv, List<String> members, String low, String high) {
    record Cand(boolean neg, String text) {
    }
    List<Cand> cands = new ArrayList<>();
    for (String[] yn : new String[][] {{high, low}, {low, high}}) {
      String yes = yn[0];
      String no = yn[1];
      List<String> sy = members.stream().filter(m -> tv.get(m).equals(yes)).toList();
      Optional<FamilyState.KeyHit> hit = st.findKey(sy, members);
      if (hit.isEmpty()) {
        continue;
      }
      String k = hit.get().spelled();
      if (!no.isEmpty() && yes.startsWith(no)) {
        cands.add(new Cand(hit.get().negated(), no + "{#if[" + k + "]?" + yes.substring(no.length()) + "}"));
      } else if (!(!yes.isEmpty() && no.startsWith(yes))) {
        cands.add(new Cand(hit.get().negated(), "{#if[" + k + "]?" + yes + ":" + no + "}"));
      }
    }
    cands.sort(Comparator.comparing(Cand::neg));
    return cands.stream().findFirst().map(Cand::text);
  }

  /** {@code new_data_var}: a per-family variable for opaque data tokens, named after the preceding word. */
  Optional<String> newDataVar(List<String> prefixTokens, Map<String, String> tv, List<String> members) {
    if (!members.stream().allMatch(m -> DATA_TOKEN.matcher(tv.get(m)).matches())) {
      return Optional.empty();
    }
    List<String> ctx = prefixTokens.stream()
        .filter(t -> PyText.isWord(t) && !t.equals("code") && !t.equals("link") && !PyText.isDigits(t)).toList();
    String base = ctx.isEmpty() ? "data" : ctx.get(ctx.size() - 1).replaceAll("[^A-Za-z0-9]", "");
    String root = base.isEmpty() ? "data" : base;
    String name = root;
    for (int i = 2; nameTaken(name, members); i++) {
      name = root + i;
    }
    Map<String, String> values = new LinkedHashMap<>();
    members.forEach(m -> values.put(m, tv.get(m)));
    st.dataVars.put(name, values);
    String key = name;
    st.ids.forEach(m -> st.vars.get(m).putIfAbsent(key, values.getOrDefault(m, "")));
    members.forEach(m -> st.vars.get(m).put(key, tv.get(m)));
    return Optional.of("$" + name + "$");
  }

  private boolean nameTaken(String name, List<String> members) {
    return st.dataVars.containsKey(name) || members.stream().anyMatch(m -> st.vars.get(m).containsKey(name));
  }
}
