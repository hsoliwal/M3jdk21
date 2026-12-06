// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Mutable per-derivation state of the anti-unifier: variables (type table plus data variables
 * created on the fly), keys (per-variant, semantic, auto keys), and line normalisation.
 */
final class FamilyState {
  private static final Pattern HASH_SUB =
      Pattern.compile("\\b(?=[0-9a-f]*[a-f])[0-9a-f]{12,}\\b", Pattern.UNICODE_CHARACTER_CLASS);
  private static final Pattern VAR = Pattern.compile("\\$([A-Za-z0-9_\\-]+)\\$");

  /**
   * A key that selects a member subset, possibly negated.
   *
   * @param key key name
   * @param negated true when {@code !key} selects the subset
   */
  record KeyHit(String key, boolean negated) {
    String spelled() {
      return (negated ? "!" : "") + key;
    }
  }

  final List<String> ids;
  final Map<String, Map<String, String>> vars = new LinkedHashMap<>();
  final Map<String, Set<String>> keys = new LinkedHashMap<>();
  final List<String> semanticKeys;
  final Map<String, Map<String, String>> dataVars = new LinkedHashMap<>();
  final Map<String, Set<String>> autoKeys = new LinkedHashMap<>();
  private final Map<String, List<Pattern>> normRes = new LinkedHashMap<>();

  FamilyState(List<FamilySpec.Variant> variants, AntiUnifier.Options options) {
    this.ids = variants.stream().map(FamilySpec.Variant::id).toList();
    this.semanticKeys = List.copyOf(options.semanticKeys());
    variants.forEach(v -> vars.put(v.id(), new LinkedHashMap<>(v.vars())));
    variants.forEach(v -> keys.put(v.id(), new LinkedHashSet<>(v.keys())));
    ids.forEach(id -> normRes.put(id, normPatterns(vars.get(id), options.normNames())));
  }

  private static List<Pattern> normPatterns(Map<String, String> vars, List<String> names) {
    record Pat(int len, String regex) {
    }
    List<Pat> pats = new ArrayList<>();
    names.stream().map(vars::get).filter(v -> v != null && v.length() >= 3)
        .forEach(v -> pats.add(new Pat(v.length(), normRegex(v))));
    pats.sort(Comparator.comparingInt(p -> -p.len()));
    return pats.stream().map(p -> Pattern.compile(p.regex(), Pattern.UNICODE_CHARACTER_CLASS)).toList();
  }

  private static String normRegex(String val) {
    String q = Pattern.quote(val);
    if (Character.isUpperCase(val.codePointAt(0)) && PyText.isLower(val.substring(1))) {
      return q + "(?![a-z])";
    }
    if (PyText.isUpper(val)) {
      return "(?<![A-Z])" + q + "(?![A-Z])";
    }
    return "\\b" + q + "\\b";
  }

  /**
   * Type-normalised line: every type spelling of the variant becomes U+0001, lineage hashes U+0002.
   */
  String norm(String vid, String line) {
    String out = line;
    for (Pattern p : normRes.get(vid)) {
      out = p.matcher(out).replaceAll("\u0001");
    }
    return HASH_SUB.matcher(out).replaceAll("\u0002");
  }

  String variantKey(String vid) {
    return vars.get(vid).get("__key__");
  }

  Set<String> keyMembers(String key, Collection<String> members) {
    if (autoKeys.containsKey(key)) {
      Set<String> s = new HashSet<>(autoKeys.get(key));
      s.retainAll(members);
      return s;
    }
    return members.stream().filter(m -> keys.get(m).contains(key)).collect(Collectors.toSet());
  }

  List<String> keyUniverse(List<String> members) {
    Set<String> out = new LinkedHashSet<>(semanticKeys);
    members.forEach(m -> out.add(variantKey(m)));
    out.addAll(new TreeSet<>(autoKeys.keySet()));
    return new ArrayList<>(out);
  }

  /** {@code find_key}: a key selecting exactly {@code subset} within {@code members}. */
  Optional<KeyHit> findKey(Collection<String> subset, List<String> members) {
    Set<String> sub = new HashSet<>(subset);
    Set<String> rest = new HashSet<>(members);
    rest.removeAll(sub);
    List<String> uni = keyUniverse(members);
    Optional<KeyHit> pos = uni.stream().filter(k -> keyMembers(k, members).equals(sub)).findFirst()
        .map(k -> new KeyHit(k, false));
    if (pos.isPresent() || rest.isEmpty()) {
      return pos;
    }
    return uni.stream().filter(k -> keyMembers(k, members).equals(rest)).findFirst().map(k -> new KeyHit(k, true));
  }

  /** {@code expand_vars}: replace every {@code $name$}; an unknown name is an error, as in Python. */
  String expandVars(String text, String vid) {
    Map<String, String> map = vars.get(vid);
    return VAR.matcher(text).replaceAll(m -> {
      String v = map.get(m.group(1));
      if (v == null) {
        throw new IllegalStateException("undefined variable " + m.group(1) + " for " + vid);
      }
      return java.util.regex.Matcher.quoteReplacement(v);
    });
  }
}
