// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Same-logic-per-primitive file families: spec files (lane 5 {@code families.py}), name-based discovery
 * (lane 5b {@code sweep_l5_modules.py}) and subset exploration (lane 5 {@code explore_subsets.py}).
 *
 * <p>Name discovery: every {@code .java} file under {@code <module>/share/classes} whose name holds a
 * capitalised primitive token ({@code Byte .. Double}, not followed by a lowercase letter) is grouped by
 * (module, package directory, name with that token replaced by {@code {T}}). Groups with at least two
 * members, no repeated type and no member already covered become candidates; each is scored by the best
 * subset under the adoption policy (CPU-only, no Spp run).
 */
public final class FamilyDiscovery {
  private static final Pattern TOK = Pattern.compile("(Byte|Short|Char|Int|Long|Float|Double)(?![a-z])");

  /** Header of spec files read by {@link #readSpecs} and written by {@link #writeSpecs}. */
  public static final List<String> SPEC_HEADER =
      List.of("name", "family_key", "module", "src_root", "path_pattern", "types", "label");

  /** Header of {@link #sweep} rows (lane 5b {@code lane5_modules_unclaimed_families.tsv}). */
  public static final List<String> SWEEP_HEADER = List.of("module", "package_dir", "name_pattern", "types", "members",
      "best_subset", "cond_share", "saved_tokens_est", "policy_pass_unproven");

  /**
   * A name family.
   *
   * @param module module
   * @param dir package directory relative to {@code share/classes} (may be empty)
   * @param pattern file name without {@code .java}, type token as {@code {T}}
   * @param types member types in type-table order
   */
  public record NameFamily(String module, String dir, String pattern, List<String> types) {
    /**
     * Lane 5 template naming: {@code {T}} becomes {@code -X-}, a leading or trailing dash is dropped
     * ({@code {T}ObjectHashMap} gives {@code X-ObjectHashMap}).
     *
     * @return template base name
     */
    public String templateName() {
      String n = pattern.replace("{T}", "-X-");
      return n.substring(n.startsWith("-") ? 1 : 0, n.endsWith("-") ? n.length() - 1 : n.length());
    }

    /**
     * Spec for this family.
     *
     * @param label provenance label
     * @return one-dimensional spec
     */
    public FamilySpec toSpec(String label) {
      return FamilySpec.oneDim(templateName(), module + "/share/classes/",
          (dir.isEmpty() ? "" : dir + "/") + pattern + ".java", types, pattern.replace("{T}", "T"), module, label);
    }
  }

  private FamilyDiscovery() {
  }

  /**
   * Reads a spec file ({@link #SPEC_HEADER}; {@code path_pattern} uses {@code {T}}, {@code types} is comma-separated).
   *
   * @param tsv spec file
   * @return specs in file order
   * @throws IOException on I/O failure
   */
  public static List<FamilySpec> readSpecs(Path tsv) throws IOException {
    return Files.readAllLines(tsv, StandardCharsets.UTF_8).stream().skip(1).filter(l -> !l.isBlank())
        .map(l -> l.split("\t", -1))
        .map(f -> FamilySpec.oneDim(f[0], f[3], f[4], List.of(f[5].split(",")), f[1], f[2], f[6])).toList();
  }

  /**
   * Writes a spec file.
   *
   * @param tsv target
   * @param families name families
   * @param label provenance label
   * @throws IOException on I/O failure
   */
  public static void writeSpecs(Path tsv, List<NameFamily> families, String label) throws IOException {
    List<List<String>> rows = families.stream().map(f -> List.of(f.templateName(), f.pattern().replace("{T}", "T"),
        f.module(), f.module() + "/share/classes/", (f.dir().isEmpty() ? "" : f.dir() + "/") + f.pattern() + ".java",
        String.join(",", f.types()), label)).toList();
    RegenProof.writeTsv(tsv, SPEC_HEADER, rows);
  }

  /**
   * Name families of the given modules not already covered.
   *
   * @param srcRoot {@code src/} directory
   * @param modules modules to scan
   * @param covered member paths (relative to {@code share/classes}) already in a family
   * @return families sorted by (module, dir, pattern)
   * @throws IOException on I/O failure
   */
  public static List<NameFamily> discover(Path srcRoot, List<String> modules, Set<String> covered) throws IOException {
    Map<List<String>, List<String[]>> groups = new TreeMap<>(Comparator.comparing((List<String> k) -> k.get(0))
        .thenComparing(k -> k.get(1)).thenComparing(k -> k.get(2)));
    for (String mod : modules) {
      Path root = srcRoot.resolve(mod + "/share/classes");
      try (Stream<Path> files = Files.walk(root)) {
        files.filter(p -> p.toString().endsWith(".java")).forEach(p -> group(mod, root, p, groups));
      }
    }
    List<NameFamily> out = new ArrayList<>();
    groups.forEach((k, mem) -> candidate(k, mem, covered, out));
    return out;
  }

  private static void group(String mod, Path root, Path file, Map<List<String>, List<String[]>> groups) {
    String rel = root.relativize(file).toString().replace('\\', '/');
    String f = file.getFileName().toString();
    String stem = f.substring(0, f.length() - 5);
    String dir = rel.contains("/") ? rel.substring(0, rel.lastIndexOf('/')) : "";
    Matcher mt = TOK.matcher(stem);
    while (mt.find()) {
      String pat = stem.substring(0, mt.start()) + "{T}" + stem.substring(mt.end());
      groups.computeIfAbsent(List.of(mod, dir, pat), k -> new ArrayList<>())
          .add(new String[] {Primitive.ofCapitalised(mt.group(1)).type(), rel});
    }
  }

  private static void candidate(List<String> k, List<String[]> mem, Set<String> covered, List<NameFamily> out) {
    List<String> types = mem.stream().map(x -> x[0]).toList();
    if (mem.size() < 2 || types.stream().distinct().count() != types.size()
        || mem.stream().anyMatch(x -> covered.contains(x[1]))) {
      return;
    }
    List<String> ordered = Arrays.stream(Primitive.values()).map(Primitive::type).filter(types::contains).toList();
    out.add(new NameFamily(k.get(0), k.get(1), k.get(2), ordered));
  }

  /**
   * Scores each family by its best subset: key (passes policy, size, tokens saved), first maximum wins.
   *
   * @param srcRoot {@code src/} directory
   * @param families name families
   * @param policy adoption policy
   * @return {@link #SWEEP_HEADER} rows
   * @throws IOException on I/O failure
   */
  public static List<List<String>> sweep(Path srcRoot, List<NameFamily> families, AdoptionPolicy policy)
      throws IOException {
    List<List<String>> rows = new ArrayList<>();
    for (NameFamily f : families) {
      FamilySpec spec = f.toSpec("name family");
      Map<String, String> texts = texts(srcRoot, spec);
      DerivedTemplate best = null;
      for (DerivedTemplate d : explore(spec, texts)) {
        if (best == null || better(d, best, policy)) {
          best = d;
        }
      }
      rows.add(List.of(f.module(), f.dir(), f.pattern(), String.join(",", f.types()), Integer.toString(f.types().size()),
          String.join("+", best.ids()), PyText.fixed(best.condShare(), 3), Integer.toString(best.saved()),
          policy.passes(best) ? "yes" : "no"));
    }
    return rows;
  }

  private static boolean better(DerivedTemplate d, DerivedTemplate best, AdoptionPolicy policy) {
    int c = Boolean.compare(policy.passes(d), policy.passes(best));
    c = c != 0 ? c : Integer.compare(d.ids().size(), best.ids().size());
    return (c != 0 ? c : Integer.compare(d.saved(), best.saved())) > 0;
  }

  /**
   * Reads every member of a spec (strict UTF-8).
   *
   * @param srcRoot {@code src/} directory
   * @param spec family
   * @return member id to text
   * @throws IOException on I/O failure
   */
  public static Map<String, String> texts(Path srcRoot, FamilySpec spec) throws IOException {
    Map<String, String> texts = new LinkedHashMap<>();
    for (FamilySpec.Variant v : spec.variants()) {
      texts.put(v.id(), TemplatePipeline.utf8(Files.readAllBytes(srcRoot.resolve(spec.srcRoot() + v.path()))));
    }
    return texts;
  }

  /**
   * Templates for every subset of size at least two, largest first (lane 5 {@code explore_subsets.py}).
   *
   * @param spec family
   * @param texts member texts
   * @return derived templates in enumeration order
   */
  public static List<DerivedTemplate> explore(FamilySpec spec, Map<String, String> texts) {
    return AdoptionPolicy.Subsets.descending(spec.ids()).parallelStream()
        .map(sub -> DerivedTemplate.derive(spec, sub, texts)).toList();
  }

  /**
   * One {@code explore_subsets.py} output line.
   *
   * @param d derived template
   * @return tab-separated metrics
   */
  public static String exploreLine(DerivedTemplate d) {
    return d.spec().name() + "\t" + String.join("+", d.ids()) + "\ttlines=" + d.lines() + "\tcond=" + d.condLines()
        + "\tcond_share=" + PyText.fixed(d.condShare(), 2) + "\thand_tok=" + d.handTokens() + "\ttpl_tok="
        + d.templateTokens() + "\tsaved=" + d.saved();
  }
}
