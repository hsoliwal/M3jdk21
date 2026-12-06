// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Gensrc proposal writer (Java port of lane 5 {@code gen_gmk_patch.py}): {@code GensrcM3Spp.gmk}
 * (type table + {@code SetupM3SppGen} macro), one {@code Gensrc.gmk} per module, a {@code Java.gmk}
 * note, the templates, and deletion of the hand-written copies, as one {@code git apply}-able patch.
 *
 * <p>{@link #incrementalPatch} extends a tree where that proposal is already applied: new
 * {@code SetupM3SppGen} sections are inserted before {@code TARGETS += $(GENSRC_M3_SPP)} of each module's
 * existing {@code Gensrc.gmk} (added lines keep that file's line terminator), new templates are added
 * (LF) and the hand-written copies deleted. PROPOSAL ONLY: the writer returns text and never touches a tree.
 */
public final class GensrcPatchWriter {
  private static final String COPYRIGHT = "#\n# SPDX-License-Identifier: Apache-2.0\n"
      + "# Copyright 2026 Hitesh Soliwal and contributors\n#\n";
  private static final String TARGETS = "TARGETS += $(GENSRC_M3_SPP)";

  /**
   * Header and provenance text.
   *
   * @param lane lane id written into make comments
   * @param baseRef base revision named in the patch header
   * @param generator generator named in the patch header
   * @param inventory proof inventory named in the patch header
   */
  public record Settings(String lane, String baseRef, String generator, String inventory) {
  }

  /**
   * One generated class.
   *
   * @param id member id (primitive type)
   * @param rel path relative to the module source root
   * @param srcPath path relative to {@code src/}
   * @param dataArgs per-file Spp data arguments ({@code -Dblob=...})
   */
  public record Member(String id, String rel, String srcPath, List<String> dataArgs) {
  }

  /**
   * One adopted, proven template.
   *
   * @param module gensrc module
   * @param familyKey family key
   * @param label provenance label ({@code fingerprint family} / {@code name family})
   * @param templateName template base name
   * @param templateText template text
   * @param members generated classes
   */
  public record AdoptedFamily(String module, String familyKey, String label, String templateName,
      String templateText, List<Member> members) {
    /**
     * Builds the patch input from a derivation.
     *
     * @param spec family
     * @param name template base name
     * @param d derived template
     * @return adopted family
     */
    public static AdoptedFamily of(FamilySpec spec, String name, DerivedTemplate d) {
      List<Member> ms = d.ids().stream().map(id -> new Member(id, spec.variant(id).path(),
          spec.srcRoot() + spec.variant(id).path(), dataArgs(d.args().get(id), d))).toList();
      return new AdoptedFamily(spec.module(), spec.familyKey(), spec.label(), name, d.text(), ms);
    }

    private static List<String> dataArgs(List<String> args, DerivedTemplate d) {
      return args.stream().filter(a -> a.startsWith("-D") && d.dataVars().containsKey(a.substring(2).split("=", 2)[0]))
          .toList();
    }

    String pkg() {
      String rel = members.get(0).rel();
      int slash = rel.lastIndexOf('/');
      return slash < 0 ? "" : rel.substring(0, slash);
    }

    String templateRel() {
      return pkg() + "/" + templateName + ".java.template";
    }
  }

  private final Settings settings;

  /**
   * Creates a writer.
   *
   * @param settings provenance settings
   */
  public GensrcPatchWriter(Settings settings) {
    this.settings = settings;
  }

  /**
   * {@code make/common/modules/GensrcM3Spp.gmk}.
   *
   * @return file text
   */
  public String commonGmk() {
    try (InputStream in = GensrcPatchWriter.class.getResourceAsStream("GensrcM3Spp.gmk.txt")) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("@LANE@", settings.lane());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * The full proposal patch against a base without any of it.
   *
   * @param fams adopted families (spec order)
   * @param base base file text by repository path ({@code Java.gmk}, deleted sources)
   * @return patch text
   */
  public String fullPatch(List<AdoptedFamily> fams, Function<String, String> base) {
    Map<String, List<AdoptedFamily>> byMod = byModule(fams);
    Map<String, String> files = new LinkedHashMap<>();
    files.put("make/common/modules/GensrcM3Spp.gmk", commonGmk());
    byMod.forEach((mod, fs) -> files.put("make/modules/" + mod + "/Gensrc.gmk", moduleGensrc(mod, fs)));
    StringBuilder sb = new StringBuilder(head());
    files.forEach((p, t) -> sb.append(hunkAdd(p, t)));
    byMod.keySet().forEach(mod -> {
      String jp = "make/modules/" + mod + "/Java.gmk";
      sb.append(hunkAppend(jp, base.apply(jp), javaGmkNote()));
    });
    byMod.forEach((mod, fs) -> fs.forEach(a -> sb.append(templateAndDeletions(mod, a, base))));
    return sb.toString();
  }

  /**
   * Incremental patch on a tree that already carries this proposal.
   *
   * @param fams new adopted families (spec order)
   * @param base base file text by repository path; empty when the file does not exist
   * @return patch text
   */
  public String incrementalPatch(List<AdoptedFamily> fams, Function<String, Optional<String>> base) {
    Map<String, List<AdoptedFamily>> byMod = byModule(fams);
    StringBuilder sb = new StringBuilder(head());
    byMod.forEach((mod, fs) -> sb.append(extendGensrc(mod, fs, base)));
    byMod.forEach((mod, fs) -> fs.forEach(a -> sb.append(templateAndDeletions(mod, a, p -> base.apply(p).orElseThrow()))));
    return sb.toString();
  }

  private String extendGensrc(String mod, List<AdoptedFamily> fs, Function<String, Optional<String>> base) {
    String path = "make/modules/" + mod + "/Gensrc.gmk";
    Optional<String> old = base.apply(path);
    if (old.isEmpty()) {
      return hunkAdd(path, moduleGensrc(mod, fs));
    }
    List<String> a = List.of(old.get().split("\n", -1)).subList(0, old.get().split("\n", -1).length - 1);
    String eol = a.stream().allMatch(l -> l.endsWith("\r")) ? "\r" : "";
    int at = lastIndexOfTargets(a);
    List<String> b = new ArrayList<>(a.subList(0, at));
    String sections = String.join("", fs.stream().map(this::section).toList());
    PyText.splitLf(sections.substring(0, sections.length() - 1)).forEach(l -> b.add(l + eol));
    b.addAll(a.subList(at, a.size()));
    return "diff --git a/" + path + " b/" + path + "\n--- a/" + path + "\n+++ b/" + path + "\n"
        + String.join("", UnifiedDiff.gitHunks(a, b, 3));
  }

  private static int lastIndexOfTargets(List<String> lines) {
    for (int i = lines.size() - 1; i >= 0; i--) {
      if (lines.get(i).strip().equals(TARGETS)) {
        return i;
      }
    }
    throw new IllegalArgumentException("no '" + TARGETS + "' line in the base Gensrc.gmk");
  }

  private static Map<String, List<AdoptedFamily>> byModule(List<AdoptedFamily> fams) {
    Map<String, List<AdoptedFamily>> m = new TreeMap<>();
    fams.forEach(a -> m.computeIfAbsent(a.module(), k -> new ArrayList<>()).add(a));
    return m;
  }

  private String head() {
    return "PROPOSAL (not applied): TmOP Spp generation of proven M3 primitive-specialisation families.\n"
        + "Base: M3JDK21 " + settings.baseRef() + ". Generated by " + settings.generator() + " from "
        + settings.inventory() + ".\n"
        + "Apply check: git apply --check (see STATUS.tsv). Proof: REGEN_PROOF.tsv.\n\n";
  }

  private String javaGmkNote() {
    return "\n# TmOP (proposal " + settings.lane() + "): primitive-specialisation classes are generated by Gensrc.gmk\n"
        + "# into the gensrc root, which FindModuleSrcDirs lists before share/classes. No EXCLUDE_FILES entry is\n"
        + "# needed (or allowed: its %<file> pattern would also drop the generated class); the hand-written\n"
        + "# copies are deleted instead and Gensrc.gmk fails if one reappears.\n";
  }

  /**
   * {@code make/modules/<module>/Gensrc.gmk}.
   *
   * @param module module
   * @param fams adopted families of the module
   * @return file text
   */
  public String moduleGensrc(String module, List<AdoptedFamily> fams) {
    StringBuilder sb = new StringBuilder(COPYRIGHT)
        .append("\n# PROPOSAL (TmOP lane ").append(settings.lane()).append("; not applied).\n")
        .append("# ").append(module).append(": primitive-specialisation families generated by Spp, one template per family.\n")
        .append("# Proof of behavioural neutrality = source identity: each generated class is sha256-identical to\n")
        .append("# the hand-written copy this change deletes (REGEN_PROOF.tsv); javac sees the same bytes.\n\n")
        .append("include GensrcCommon.gmk\ninclude GensrcM3Spp.gmk\n\n");
    fams.forEach(a -> sb.append(section(a)));
    return sb.append(TARGETS).append('\n').toString();
  }

  private String section(AdoptedFamily a) {
    StringBuilder sb = new StringBuilder("################################################################################\n")
        .append("# ").append(a.templateName()).append(" (").append(a.label()).append(' ').append(a.familyKey())
        .append("): ").append(String.join(", ", a.members().stream().map(Member::id).toList())).append('\n');
    for (Member m : a.members()) {
      String cls = m.rel().substring(m.rel().lastIndexOf('/') + 1, m.rel().length() - 5);
      sb.append("$(eval $(call SetupM3SppGen,M3SPP_").append(cls).append(", \\\n    ").append(a.templateRel())
          .append(", \\\n    ").append(m.rel()).append(", ").append(m.id()).append(", ")
          .append(String.join(" ", m.dataArgs())).append("))\n");
    }
    return sb.append('\n').toString();
  }

  private static String templateAndDeletions(String mod, AdoptedFamily a, Function<String, String> base) {
    StringBuilder sb = new StringBuilder(hunkAdd("src/" + mod + "/share/classes/" + a.templateRel(), a.templateText()));
    a.members().forEach(m -> sb.append(hunkDel("src/" + m.srcPath(), base.apply("src/" + m.srcPath()))));
    return sb.toString();
  }

  /**
   * New-file hunk.
   *
   * @param path repository path
   * @param text file text ending with LF
   * @return diff text
   */
  public static String hunkAdd(String path, String text) {
    List<String> lines = PyText.splitLf(text).subList(0, PyText.splitLf(text).size() - 1);
    return "diff --git a/" + path + " b/" + path + "\nnew file mode 100644\n--- /dev/null\n+++ b/" + path + "\n"
        + "@@ -0,0 +1," + lines.size() + " @@\n" + String.join("", lines.stream().map(l -> "+" + l + "\n").toList());
  }

  /**
   * Deleted-file hunk.
   *
   * @param path repository path
   * @param text current file text ending with LF
   * @return diff text
   */
  public static String hunkDel(String path, String text) {
    List<String> lines = PyText.splitLf(text).subList(0, PyText.splitLf(text).size() - 1);
    return "diff --git a/" + path + " b/" + path + "\ndeleted file mode 100644\n--- a/" + path + "\n+++ /dev/null\n"
        + "@@ -1," + lines.size() + " +0,0 @@\n" + String.join("", lines.stream().map(l -> "-" + l + "\n").toList());
  }

  /**
   * Append-at-end hunk with three context lines.
   *
   * @param path repository path
   * @param old current file text ending with LF
   * @param extra appended text
   * @return diff text
   */
  public static String hunkAppend(String path, String old, String extra) {
    List<String> lines = PyText.splitLf(old).subList(0, PyText.splitLf(old).size() - 1);
    List<String> all = PyText.splitLf(extra);
    List<String> add = extra.endsWith("\n") ? all.subList(0, all.size() - 1) : all;
    List<String> ctx = lines.subList(Math.max(0, lines.size() - 3), lines.size());
    int s = lines.size() - ctx.size() + 1;
    return "diff --git a/" + path + " b/" + path + "\n--- a/" + path + "\n+++ b/" + path + "\n@@ -" + s + ","
        + ctx.size() + " +" + s + "," + (ctx.size() + add.size()) + " @@\n"
        + String.join("", ctx.stream().map(l -> " " + l + "\n").toList())
        + String.join("", add.stream().map(l -> "+" + l + "\n").toList());
  }
}
