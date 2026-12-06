// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;

/**
 * One template derived for a member subset, with lane 5 metrics and per-member Spp arguments.
 *
 * @param spec family
 * @param ids members covered, in spec order
 * @param text template text
 * @param lines template line count
 * @param condLines lines inside {@code #if} blocks
 * @param handTokens tokens of the hand-written members
 * @param templateTokens tokens of the template
 * @param usedVars variables referenced
 * @param usedKeys keys referenced
 * @param args member id to Spp arguments
 * @param dataVars data variables referenced (name to member values)
 * @param autoKeys auto keys referenced (name to sorted member ids)
 */
public record DerivedTemplate(FamilySpec spec, List<String> ids, String text, int lines, int condLines,
    int handTokens, int templateTokens, SortedSet<String> usedVars, SortedSet<String> usedKeys,
    Map<String, List<String>> args, Map<String, Map<String, String>> dataVars, Map<String, List<String>> autoKeys) {

  /**
   * Anti-unifies {@code ids} of {@code spec}.
   *
   * @param spec family
   * @param ids member subset
   * @param texts member id to text
   * @return the derived template
   */
  public static DerivedTemplate derive(FamilySpec spec, List<String> ids, Map<String, String> texts) {
    List<FamilySpec.Variant> vs = spec.subset(ids);
    AntiUnifier au = new AntiUnifier(vs, AntiUnifier.Options.forSpec(spec));
    Map<String, String> sub = new LinkedHashMap<>();
    vs.forEach(v -> sub.put(v.id(), texts.get(v.id())));
    String tpl = au.template(sub);
    List<String> tl = PyText.splitLf(tpl.substring(0, tpl.length() - 1));
    SortedSet<String> uv = TemplateMetrics.usedVars(tpl);
    SortedSet<String> uk = TemplateMetrics.usedKeys(tpl);
    Map<String, List<String>> args = new LinkedHashMap<>();
    vs.forEach(v -> args.put(v.id(), au.sppArgs(v.id(), uv, uk)));
    Map<String, Map<String, String>> data = new LinkedHashMap<>();
    au.dataVars().forEach((k, v) -> {
      if (uv.contains(k)) {
        data.put(k, v);
      }
    });
    Map<String, List<String>> auto = new LinkedHashMap<>();
    au.autoKeys().forEach((k, v) -> {
      if (uk.contains(k)) {
        auto.put(k, v);
      }
    });
    int hand = vs.stream().mapToInt(v -> TemplateMetrics.tokenCount(texts.get(v.id()))).sum();
    return new DerivedTemplate(spec, vs.stream().map(FamilySpec.Variant::id).toList(), tpl, tl.size(),
        TemplateMetrics.conditionalLines(tl), hand, TemplateMetrics.tokenCount(tpl), uv, uk, args, data, auto);
  }

  /**
   * Share of template lines inside {@code #if} blocks.
   *
   * @return {@code condLines / lines}
   */
  public double condShare() {
    return (double) condLines / lines;
  }

  /**
   * Tokens eliminated by the template.
   *
   * @return {@code handTokens - templateTokens}
   */
  public int saved() {
    return handTokens - templateTokens;
  }
}
