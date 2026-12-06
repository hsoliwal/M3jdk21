// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A family of checked-in files holding one logic per primitive type.
 *
 * @param name template base name, e.g. {@code X-PackedMinMaxHeap}
 * @param familyKey fingerprint or name-family key, e.g. {@code PackedTMinMaxHeap}
 * @param module gensrc module, e.g. {@code jdk.m3.collections}
 * @param srcRoot source root relative to {@code src/}, e.g. {@code jdk.m3.collections/share/classes/}
 * @param variants members in spec order
 * @param twoDim true for key/value families ({@code k}/{@code v} prefixed variables)
 * @param label provenance label used in generated make comments, e.g. {@code fingerprint family}
 */
public record FamilySpec(String name, String familyKey, String module, String srcRoot, List<Variant> variants,
    boolean twoDim, String label) {

  /**
   * One member of a family.
   *
   * @param id variant id ({@code int}, or {@code intLong} for two-dimensional families)
   * @param path path relative to the family source root
   * @param vars Spp variables (including {@code __key__})
   * @param keys Spp keys
   */
  public record Variant(String id, String path, Map<String, String> vars, Set<String> keys) {
    /**
     * Defensive copies, insertion order kept.
     *
     * @param id variant id
     * @param path path
     * @param vars variables
     * @param keys keys
     */
    public Variant {
      vars = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(vars));
      keys = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(keys));
    }
  }

  /**
   * Copies the variant list.
   *
   * @param name name
   * @param familyKey key
   * @param module module
   * @param srcRoot source root
   * @param variants variants
   * @param twoDim two-dimensional flag
   * @param label provenance label
   */
  public FamilySpec {
    variants = List.copyOf(variants);
  }

  /**
   * One-dimensional family; {@code relFormat} contains {@code {T}} for the capitalised type.
   *
   * @param name template base name
   * @param srcRoot source root
   * @param relFormat path pattern, e.g. {@code jdk/m3/collections/{T}ObjectHashMap.java}
   * @param types Java keywords in member order
   * @param familyKey family key
   * @param module gensrc module
   * @param label provenance label
   * @return the spec
   */
  public static FamilySpec oneDim(String name, String srcRoot, String relFormat, List<String> types,
      String familyKey, String module, String label) {
    List<Variant> vs = types.stream().map(Primitive::of)
        .map(p -> new Variant(p.type(), relFormat.replace("{T}", p.typeCap()), p.vars(), p.keys())).toList();
    return new FamilySpec(name, familyKey, module, srcRoot, vs, false, label);
  }

  /**
   * Two-dimensional family; {@code relFormat} contains {@code {K}} and {@code {V}}.
   *
   * @param name template base name
   * @param srcRoot source root
   * @param relFormat path pattern
   * @param pairs key/value type pairs
   * @param familyKey family key
   * @param module gensrc module
   * @param label provenance label
   * @return the spec
   */
  public static FamilySpec twoDim(String name, String srcRoot, String relFormat, List<List<String>> pairs,
      String familyKey, String module, String label) {
    List<Variant> vs = pairs.stream().map(p -> pairVariant(relFormat, Primitive.of(p.get(0)), Primitive.of(p.get(1))))
        .toList();
    return new FamilySpec(name, familyKey, module, srcRoot, vs, true, label);
  }

  private static Variant pairVariant(String relFormat, Primitive k, Primitive v) {
    Map<String, String> vars = new LinkedHashMap<>();
    k.vars().forEach((n, val) -> putUnlessKey(vars, "k" + n, val));
    v.vars().forEach((n, val) -> putUnlessKey(vars, "v" + n, val));
    String id = k.type() + v.typeCap();
    vars.put("__key__", id);
    Set<String> keys = new LinkedHashSet<>();
    keys.add(id);
    k.keys().forEach(x -> keys.add("k" + x));
    v.keys().forEach(x -> keys.add("v" + x));
    return new Variant(id, relFormat.replace("{K}", k.typeCap()).replace("{V}", v.typeCap()), vars, keys);
  }

  private static void putUnlessKey(Map<String, String> vars, String name, String val) {
    if (!name.endsWith("__key__")) {
      vars.put(name, val);
    }
  }

  /**
   * Members whose id is in {@code ids}, in spec order.
   *
   * @param ids selected ids
   * @return selected variants
   */
  public List<Variant> subset(java.util.Collection<String> ids) {
    return variants.stream().filter(v -> ids.contains(v.id())).toList();
  }

  /**
   * Variant ids in spec order.
   *
   * @return ids
   */
  public List<String> ids() {
    return variants.stream().map(Variant::id).toList();
  }

  /**
   * Looks a variant up.
   *
   * @param id variant id
   * @return the variant
   */
  public Variant variant(String id) {
    return variants.stream().filter(v -> v.id().equals(id)).findFirst().orElseThrow();
  }
}
