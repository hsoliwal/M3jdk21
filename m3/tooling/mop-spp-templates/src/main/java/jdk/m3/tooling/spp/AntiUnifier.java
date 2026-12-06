// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Derives one JDK Spp template ({@code make/jdk/src/classes/build/tools/spp/Spp.java}, {@code -nel}
 * mode) from N per-primitive copies of one logic: Java port of lane 5 {@code antiunify.py}.
 *
 * <p>Method: (1) align all members against the longest one (pivot) with
 * {@link SequenceMatcher} over type-normalised lines; (2) lines paired in every member are
 * anti-unified token by token ({@link LineUnifier}); (3) everything else is a divergent region whose
 * members are grouped by content and emitted as an {@code #if[key]/#else[key]/#end[key]} chain
 * (per-type, semantic, or an auto key {@code Set<Ids>} declared for the family). Correctness is not
 * trusted here: {@link RegenProof} regenerates every member with the real Spp.
 *
 * <p>An instance is single-use and not thread-safe; create one per derivation.
 */
public final class AntiUnifier {
  /**
   * Variable preference and normalisation names.
   *
   * @param exactOrder whole-token variable preference
   * @param substrOrder substring variable preference
   * @param normNames variables blanked for line alignment
   * @param semanticKeys keys tried before per-variant keys
   */
  public record Options(List<String> exactOrder, List<String> substrOrder, List<String> normNames,
      List<String> semanticKeys) {
    private static final List<String> EXACT =
        List.of("type", "Fulltype", "Type", "fulltype", "TYPE", "Streamtype", "streamtype", "x");
    private static final List<String> SUBSTR =
        List.of("Type", "type", "TYPE", "Fulltype", "fulltype", "Streamtype", "streamtype");
    private static final List<String> NORM = List.of("Fulltype", "Type", "TYPE", "fulltype", "type");

    /**
     * Lane 5 defaults for one-dimensional families.
     *
     * @return options
     */
    public static Options oneDim() {
      return new Options(EXACT, SUBSTR, NORM, Primitive.SEMANTIC_ORDER);
    }

    /**
     * Lane 5 {@code explore_subsets} options for key/value families ({@code k}/{@code v} prefixes).
     *
     * @return options
     */
    public static Options twoDim() {
      return new Options(prefixed(EXACT), prefixed(SUBSTR), prefixed(NORM), prefixed(Primitive.SEMANTIC_ORDER));
    }

    private static List<String> prefixed(List<String> names) {
      return java.util.stream.Stream.of("k", "v").flatMap(p -> names.stream().map(n -> p + n)).toList();
    }

    /**
     * Options matching a spec.
     *
     * @param spec family
     * @return {@link #twoDim()} for two-dimensional specs, else {@link #oneDim()}
     */
    public static Options forSpec(FamilySpec spec) {
      return spec.twoDim() ? twoDim() : oneDim();
    }
  }

  private record Slot(boolean gap, int i) {
  }

  private record Alignment(String pivot, Map<String, int[]> pmap, Map<String, List<List<String>>> gaps) {
  }

  private final FamilyState st;
  private final LineUnifier lu;
  private final DivergentRegion regions;

  /**
   * Creates an anti-unifier for the given members.
   *
   * @param variants members, in spec order
   * @param options variable options
   */
  public AntiUnifier(List<FamilySpec.Variant> variants, Options options) {
    this.st = new FamilyState(variants, options);
    this.lu = new LineUnifier(st, options);
    this.regions = new DivergentRegion(st, lu, this::build);
  }

  /**
   * Derives the template text.
   *
   * @param texts member id to file text (LF only, trailing LF required)
   * @return template text ending with LF
   */
  public String template(Map<String, String> texts) {
    Map<String, List<String>> blocks = new LinkedHashMap<>();
    st.ids.forEach(m -> blocks.put(m, splitChecked(m, texts.get(m))));
    return String.join("\n", build(blocks, st.ids)) + "\n";
  }

  private static List<String> splitChecked(String id, String t) {
    if (t.indexOf('\r') >= 0) {
      throw new IllegalArgumentException("CR in " + id);
    }
    if (!t.endsWith("\n")) {
      throw new IllegalArgumentException("no trailing LF in " + id);
    }
    return PyText.splitLf(t.substring(0, t.length() - 1));
  }

  /**
   * Spp arguments for one member: {@code -K} for used keys it has, then {@code -D} for used variables.
   *
   * @param vid member id
   * @param usedVars variables referenced by the template
   * @param usedKeys keys referenced by the template
   * @return arguments in lane 5 order
   */
  public List<String> sppArgs(String vid, Set<String> usedVars, Set<String> usedKeys) {
    List<String> args = new ArrayList<>();
    new TreeSet<>(usedKeys).stream().filter(k -> hasKey(vid, k)).forEach(k -> args.add("-K" + k));
    new TreeSet<>(usedVars).forEach(n -> args.add("-D" + n + "=" + st.vars.get(vid).get(n)));
    return args;
  }

  private boolean hasKey(String vid, String k) {
    return st.autoKeys.containsKey(k) ? st.autoKeys.get(k).contains(vid) : st.keys.get(vid).contains(k);
  }

  /**
   * Data variables created during derivation (name to member values).
   *
   * @return ordered map
   */
  public Map<String, Map<String, String>> dataVars() {
    return st.dataVars;
  }

  /**
   * Auto keys declared during derivation (name to member ids, sorted).
   *
   * @return sorted map
   */
  public Map<String, List<String>> autoKeys() {
    return st.autoKeys.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
        e -> e.getValue().stream().sorted().toList(), (x, y) -> x, TreeMap::new));
  }

  /**
   * Number of inline {@code {#if}} explanations taken (statistics only).
   *
   * @return count
   */
  public int inlineIfCount() {
    return lu.inlineIfs;
  }

  private List<String> build(Map<String, List<String>> blocks, List<String> members) {
    if (members.size() == 1) {
      return new ArrayList<>(blocks.get(members.get(0)));
    }
    Alignment al = align(blocks, members);
    Map<Integer, String> common = commonLines(blocks, members, al);
    return emit(blocks, members, al, common);
  }

  private Alignment align(Map<String, List<String>> blocks, List<String> members) {
    String pivot = members.stream().reduce((x, y) -> blocks.get(y).size() > blocks.get(x).size() ? y : x).get();
    List<String> p = blocks.get(pivot);
    List<String> normP = p.stream().map(l -> st.norm(pivot, l)).toList();
    Map<String, int[]> pmap = new LinkedHashMap<>();
    Map<String, List<List<String>>> gaps = new LinkedHashMap<>();
    pmap.put(pivot, java.util.stream.IntStream.range(0, p.size()).toArray());
    gaps.put(pivot, emptyGaps(p.size()));
    members.stream().filter(m -> !m.equals(pivot)).forEach(m -> alignOne(blocks.get(m), m, normP, pmap, gaps));
    return new Alignment(pivot, pmap, gaps);
  }

  private static List<List<String>> emptyGaps(int n) {
    List<List<String>> g = new ArrayList<>();
    java.util.stream.IntStream.rangeClosed(0, n).forEach(i -> g.add(new ArrayList<>()));
    return g;
  }

  private void alignOne(List<String> b, String m, List<String> normP, Map<String, int[]> pmap,
      Map<String, List<List<String>>> gaps) {
    List<String> normB = b.stream().map(l -> st.norm(m, l)).toList();
    int[] pm = new int[normP.size()];
    java.util.Arrays.fill(pm, -1);
    List<List<String>> gp = emptyGaps(normP.size());
    for (SequenceMatcher.Opcode op : new SequenceMatcher<>(normP, normB, false).opcodes()) {
      boolean same = op.i2() - op.i1() == op.j2() - op.j1();
      if (op.tag().equals("equal") || (op.tag().equals("replace") && same)) {
        java.util.stream.IntStream.range(0, op.i2() - op.i1()).forEach(k -> pm[op.i1() + k] = op.j1() + k);
      } else if (op.tag().equals("insert") || op.tag().equals("replace")) {
        gp.get(op.i1()).addAll(b.subList(op.j1(), op.j2()));
      }
    }
    pmap.put(m, pm);
    gaps.put(m, gp);
  }

  private Map<Integer, String> commonLines(Map<String, List<String>> blocks, List<String> members, Alignment al) {
    Map<Integer, String> common = new LinkedHashMap<>();
    int n = blocks.get(al.pivot()).size();
    for (int i = 0; i < n; i++) {
      int li = i;
      if (members.stream().allMatch(m -> al.pmap().get(m)[li] >= 0)) {
        Map<String, String> lines = new LinkedHashMap<>();
        members.forEach(m -> lines.put(m, blocks.get(m).get(al.pmap().get(m)[li])));
        lu.auLine(lines, members, true).ifPresent(t -> common.put(li, t));
      }
    }
    return common;
  }

  private List<String> emit(Map<String, List<String>> blocks, List<String> members, Alignment al,
      Map<Integer, String> common) {
    int n = blocks.get(al.pivot()).size();
    List<String> out = new ArrayList<>();
    List<Slot> region = new ArrayList<>();
    for (int i = 0; i <= n; i++) {
      int gi = i;
      if (members.stream().anyMatch(m -> !al.gaps().get(m).get(gi).isEmpty())) {
        region.add(new Slot(true, i));
      }
      if (i == n) {
        break;
      }
      if (common.containsKey(i)) {
        flush(blocks, members, al, region, out);
        out.add(common.get(i));
      } else {
        region.add(new Slot(false, i));
      }
    }
    flush(blocks, members, al, region, out);
    return out;
  }

  private void flush(Map<String, List<String>> blocks, List<String> members, Alignment al, List<Slot> region,
      List<String> out) {
    if (region.isEmpty()) {
      return;
    }
    Map<String, List<String>> rb = new LinkedHashMap<>();
    members.forEach(m -> rb.put(m, new ArrayList<>()));
    for (Slot s : region) {
      for (String m : members) {
        int j = s.gap() ? -1 : al.pmap().get(m)[s.i()];
        if (s.gap()) {
          rb.get(m).addAll(al.gaps().get(m).get(s.i()));
        } else if (j >= 0) {
          rb.get(m).add(blocks.get(m).get(j));
        }
      }
    }
    out.addAll(regions.resolve(rb, members));
    region.clear();
  }

}
