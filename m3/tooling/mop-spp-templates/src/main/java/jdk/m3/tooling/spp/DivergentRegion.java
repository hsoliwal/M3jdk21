// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.stream.Collectors;

/**
 * Divergent regions of the anti-unifier (lane 5 {@code Family.region} and {@code Family.chain}): members are
 * grouped by type-normalised content (then exact content), groups whose blocks anti-unify line by line are
 * merged, each group is built recursively, and the groups are emitted as an
 * {@code #if[key]/#else[key]/#end[key]} chain. A group no declared key selects gets an auto key
 * {@code Set<Ids>}, declared for the family.
 */
final class DivergentRegion {
  private record Group(List<String> members, List<String> lines) {
  }

  private final FamilyState st;
  private final LineUnifier lu;
  private final BiFunction<Map<String, List<String>>, List<String>, List<String>> build;

  DivergentRegion(FamilyState st, LineUnifier lu,
      BiFunction<Map<String, List<String>>, List<String>, List<String>> build) {
    this.st = st;
    this.lu = lu;
    this.build = build;
  }

  /** Template lines for one divergent region ({@code rb}: member to its lines in the region). */
  List<String> resolve(Map<String, List<String>> rb, List<String> members) {
    List<List<String>> part = partition(members, m -> rb.get(m).stream().map(l -> st.norm(m, l)).toList());
    if (part.size() == 1) {
      part = partition(members, rb::get);
      if (part.size() == 1) {
        return new ArrayList<>(rb.get(members.get(0)));
      }
    }
    while (part.size() > 1 && mergeOnce(part, rb)) {
      // merged two groups whose blocks anti-unify line by line; retry from the start
    }
    List<Group> groups = new ArrayList<>();
    for (List<String> g : part) {
      Map<String, List<String>> sub = new LinkedHashMap<>();
      g.forEach(m -> sub.put(m, rb.get(m)));
      groups.add(new Group(g, g.size() > 1 ? build.apply(sub, g) : new ArrayList<>(rb.get(g.get(0)))));
    }
    return chain(groups, members);
  }

  private static List<List<String>> partition(List<String> members,
      java.util.function.Function<String, List<String>> key) {
    Map<List<String>, List<String>> by = new LinkedHashMap<>();
    members.forEach(m -> by.computeIfAbsent(key.apply(m), k -> new ArrayList<>()).add(m));
    return new ArrayList<>(by.values());
  }

  private boolean mergeOnce(List<List<String>> part, Map<String, List<String>> rb) {
    for (int a = 0; a < part.size(); a++) {
      for (int b = a + 1; b < part.size(); b++) {
        List<String> ga = part.get(a);
        List<String> gb = part.get(b);
        if (rb.get(ga.get(0)).size() != rb.get(gb.get(0)).size()) {
          continue;
        }
        List<String> union = new ArrayList<>(ga);
        union.addAll(gb);
        if (unifiesLineWise(union, rb)) {
          part.set(a, union);
          part.remove(b);
          return true;
        }
      }
    }
    return false;
  }

  private boolean unifiesLineWise(List<String> union, Map<String, List<String>> rb) {
    int n = rb.get(union.get(0)).size();
    for (int li = 0; li < n; li++) {
      Map<String, String> lines = new LinkedHashMap<>();
      int l = li;
      union.forEach(m -> lines.put(m, rb.get(m).get(l)));
      if (lu.auLine(lines, union, false).isEmpty()) {
        return false;
      }
    }
    return true;
  }

  private List<String> chain(List<Group> groups, List<String> r) {
    if (groups.size() == 1) {
      return groups.get(0).lines();
    }
    List<Group> cand = new ArrayList<>(groups);
    cand.sort(Comparator.comparing((Group g) -> g.lines().isEmpty()).thenComparingInt(g -> -g.members().size()));
    Group g = null;
    FamilyState.KeyHit hit = null;
    for (Group c : cand) {
      Optional<FamilyState.KeyHit> h = st.findKey(c.members(), r);
      if (h.isPresent()) {
        g = c;
        hit = h.get();
        break;
      }
    }
    if (g == null) {
      g = groups.stream().reduce((x, y) -> y.members().size() < x.members().size() ? y : x).get();
      hit = autoKey(g);
    }
    if (hit.negated() && groups.size() == 2) {
      Group picked = g;
      g = groups.stream().filter(x -> x != picked).findFirst().get();
      hit = new FamilyState.KeyHit(hit.key(), false);
    }
    return emitChain(groups, r, g, hit);
  }

  private FamilyState.KeyHit autoKey(Group g) {
    String name = "Set" + g.members().stream().sorted().map(st::variantKey)
        .map(k -> k.isEmpty() ? k : k.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + k.substring(1))
        .collect(Collectors.joining());
    st.autoKeys.put(name, new java.util.HashSet<>(g.members()));
    return new FamilyState.KeyHit(name, false);
  }

  private List<String> emitChain(List<Group> groups, List<String> r, Group g, FamilyState.KeyHit hit) {
    List<Group> rest = groups.stream().filter(x -> x != g).toList();
    List<String> restLines = chain(rest, r.stream().filter(m -> !g.members().contains(m)).toList());
    String k = hit.spelled();
    String nk = (hit.negated() ? "" : "!") + hit.key();
    List<String> out = new ArrayList<>();
    if (g.lines().isEmpty()) {
      out.add("#if[" + nk + "]");
      out.addAll(restLines);
      out.add("#end[" + nk + "]");
    } else {
      out.add("#if[" + k + "]");
      out.addAll(g.lines());
      if (!restLines.isEmpty()) {
        out.add("#else[" + k + "]");
        out.addAll(restLines);
      }
      out.add("#end[" + k + "]");
    }
    return out;
  }
}
