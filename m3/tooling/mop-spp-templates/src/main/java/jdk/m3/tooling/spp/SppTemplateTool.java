// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Command line: {@code run}, {@code incremental}, {@code replay}, {@code discover}, {@code explore},
 * {@code nested}. Options are {@code --name=value}; see README.md.
 */
public final class SppTemplateTool {
  private final List<String> pos = new ArrayList<>();
  private final Map<String, String> opt = new LinkedHashMap<>();
  private final PrintStream out;

  private SppTemplateTool(List<String> args, PrintStream out) {
    this.out = out;
    args.forEach(a -> {
      if (a.startsWith("--")) {
        int eq = a.indexOf('=');
        opt.put(eq < 0 ? a.substring(2) : a.substring(2, eq), eq < 0 ? "true" : a.substring(eq + 1));
      } else {
        pos.add(a);
      }
    });
  }

  /**
   * Entry point.
   *
   * @param args command and arguments
   * @throws IOException on I/O failure
   */
  public static void main(String[] args) throws IOException {
    if (args.length == 0) {
      throw new IllegalArgumentException("usage: run|incremental|replay|discover|explore|nested ...");
    }
    int rc = new SppTemplateTool(Arrays.asList(args).subList(1, args.length), System.out).dispatch(args[0]);
    if (rc != 0) {
      System.exit(rc);
    }
  }

  private int dispatch(String cmd) throws IOException {
    return switch (cmd) {
      case "run" -> run();
      case "incremental" -> incremental();
      case "replay" -> replay();
      case "discover" -> discover();
      case "explore" -> explore();
      case "nested" -> nested();
      default -> throw new IllegalArgumentException("unknown command " + cmd);
    };
  }

  private String opt(String name, String dflt) {
    return opt.getOrDefault(name, dflt);
  }

  private SppRunner spp() {
    return new SppRunner(Path.of(opt("java", SppRunner.currentJava().toString())), opt.get("spp-cp"),
        opt("mode", "process").equals("in-process") ? SppRunner.Mode.IN_PROCESS : SppRunner.Mode.PROCESS);
  }

  private TemplatePipeline.Settings settings(Path src, Path lab) {
    return new TemplatePipeline.Settings(src, lab, new AdoptionPolicy(Double.parseDouble(opt("max-cond-share", "0.20"))),
        spp(), Integer.parseInt(opt("threads", "48")));
  }

  private GensrcPatchWriter writer(String baseRef) {
    return new GensrcPatchWriter(new GensrcPatchWriter.Settings(opt("lane", "mop-java-spp-20261206"), baseRef,
        opt("generator", "jdk.m3.tooling.spp.GensrcPatchWriter"), opt("inventory", "REGEN_PROOF.tsv")));
  }

  /** {@code run <src-root> <specs.tsv> <lab> --spp-cp=CP [--git-dir=G --ref=R]}: derive, prove, patch, replay. */
  private int run() throws IOException {
    Path src = Path.of(pos.get(0));
    Path lab = Path.of(pos.get(2));
    TemplatePipeline.Run run = TemplatePipeline.run(settings(src, lab), FamilyDiscovery.readSpecs(Path.of(pos.get(1))));
    writeLog(lab.resolve("logs/spp-regen.log"), run.sppLog());
    RegenProof.writeTsv(lab.resolve("work/derive.tsv"), TemplatePipeline.DERIVE_HEADER, TemplatePipeline.deriveRows(run));
    Map<String, RegenProof.GmkVerdict> gmk = Map.of();
    if (opt.containsKey("git-dir")) {
      GitBlobs git = new GitBlobs(opt.get("git-dir"), opt("ref", "refs/remotes/origin/master"));
      String patch = writer(git.ref()).fullPatch(TemplatePipeline.provenAdopted(run), p -> text(src, git, p));
      Path pf = lab.resolve(opt("patch", "Gensrc.gmk.proposal.patch"));
      Files.writeString(pf, patch, StandardCharsets.UTF_8);
      gmk = applyAndReplay(src, lab, git, patch, pf, run);
    }
    List<List<String>> rows = TemplatePipeline.proofRows(run, gmk);
    RegenProof.writeTsv(lab.resolve("REGEN_PROOF.tsv"), RegenProof.HEADER, rows);
    return summary(rows);
  }

  private static String text(Path src, GitBlobs git, String path) {
    try {
      byte[] b = path.startsWith("src/") ? Files.readAllBytes(src.resolve(path.substring(4))) : git.require(path);
      return TemplatePipeline.utf8(b);
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  private Map<String, RegenProof.GmkVerdict> applyAndReplay(Path src, Path lab, GitBlobs git, String patch, Path pf,
      TemplatePipeline.Run run) throws IOException {
    Path tree = lab.resolve("work/applytest/tree");
    GensrcReplay.stage(patch, p -> p.startsWith("src/") ? read(src.resolve(p.substring(4))) : git.require(p), tree);
    StringBuilder log = new StringBuilder();
    boolean ok = GensrcReplay.gitApply(tree, pf.toAbsolutePath(), log);
    Files.writeString(lab.resolve("logs/git-apply.log"), log.toString(), StandardCharsets.UTF_8);
    if (!ok) {
      out.println("git apply FAILED (logs/git-apply.log)");
      return Map.of();
    }
    List<String> modules = run.families().stream().map(f -> f.spec().module()).distinct().toList();
    List<GensrcReplay.Call> calls = replayInto(tree, src, lab.resolve("work/gmkcheck"), modules, lab);
    return GensrcReplay.verdicts(calls);
  }

  private List<GensrcReplay.Call> replayInto(Path tree, Path src, Path outDir, List<String> modules, Path logDir)
      throws IOException {
    List<String> log = new ArrayList<>();
    List<GensrcReplay.Call> calls = GensrcReplay.replay(tree, src, outDir, modules, spp(), log);
    writeLog(logDir.resolve("logs/gmk-replay.log"), log);
    RegenProof.writeTsv(outDir.resolveSibling(outDir.getFileName() + ".tsv"), GensrcReplay.HEADER,
        GensrcReplay.rows(calls));
    out.printf("gmk_replay calls=%d lf_identical=%d win_identical=%d handwritten_left=%d%n", calls.size(),
        calls.stream().filter(GensrcReplay.Call::lfIdentical).count(),
        calls.stream().filter(GensrcReplay.Call::winIdentical).count(),
        calls.stream().filter(GensrcReplay.Call::handwrittenLeft).count());
    return calls;
  }

  private static byte[] read(Path p) {
    try {
      return Files.readAllBytes(p);
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  /** {@code incremental <src-root> <specs.tsv> <lab> --spp-cp --git-dir --base-ref=B --out=PATCH}. */
  private int incremental() throws IOException {
    Path src = Path.of(pos.get(0));
    Path lab = Path.of(pos.get(2));
    TemplatePipeline.Run run = TemplatePipeline.run(settings(src, lab), FamilyDiscovery.readSpecs(Path.of(pos.get(1))));
    writeLog(lab.resolve("logs/spp-regen.log"), run.sppLog());
    RegenProof.writeTsv(lab.resolve("work/derive.tsv"), TemplatePipeline.DERIVE_HEADER, TemplatePipeline.deriveRows(run));
    GitBlobs git = new GitBlobs(opt.get("git-dir"), opt.get("base-ref"));
    String patch = writer(opt.get("base-ref") + " (" + git.commit() + ")").incrementalPatch(
        TemplatePipeline.provenAdopted(run), p -> git.read(p).map(TemplatePipeline::utf8));
    Files.writeString(Path.of(opt.get("out")), patch, StandardCharsets.UTF_8);
    List<List<String>> rows = TemplatePipeline.proofRows(run, Map.of());
    RegenProof.writeTsv(lab.resolve("REGEN_PROOF.tsv"), RegenProof.HEADER, rows);
    return summary(rows);
  }

  /** {@code replay <applied-tree> <src-root> <out-dir> --spp-cp --modules=a,b}. */
  private int replay() throws IOException {
    Path outDir = Path.of(pos.get(2));
    List<GensrcReplay.Call> calls = replayInto(Path.of(pos.get(0)), Path.of(pos.get(1)), outDir.resolve("gmkcheck"),
        List.of(opt.get("modules").split(",")), outDir);
    return calls.stream().allMatch(c -> c.lfIdentical() && c.winIdentical() && !c.handwrittenLeft()) ? 0 : 1;
  }

  /** {@code discover <src-root> <out.tsv> --modules=a,b [--covered-specs=S] [--specs-out=F] [--passing-only]}. */
  private int discover() throws IOException {
    Path src = Path.of(pos.get(0));
    Set<String> covered = new HashSet<>();
    if (opt.containsKey("covered-specs")) {
      for (String f : opt.get("covered-specs").split(",")) {
        FamilyDiscovery.readSpecs(Path.of(f)).forEach(s -> s.variants().forEach(v -> covered.add(v.path())));
      }
    }
    AdoptionPolicy policy = new AdoptionPolicy(Double.parseDouble(opt("max-cond-share", "0.20")));
    List<FamilyDiscovery.NameFamily> fams = FamilyDiscovery.discover(src, List.of(opt.get("modules").split(",")), covered);
    List<List<String>> rows = FamilyDiscovery.sweep(src, fams, policy);
    RegenProof.writeTsv(Path.of(pos.get(1)), FamilyDiscovery.SWEEP_HEADER, rows);
    if (opt.containsKey("specs-out")) {
      List<FamilyDiscovery.NameFamily> pass = new ArrayList<>();
      for (int i = 0; i < fams.size(); i++) {
        if (rows.get(i).get(8).equals("yes")) {
          pass.add(fams.get(i));
        }
      }
      FamilyDiscovery.writeSpecs(Path.of(opt.get("specs-out")), pass, "name family");
    }
    out.printf("name_families=%d policy_pass=%d%n", rows.size(), rows.stream().filter(r -> r.get(8).equals("yes")).count());
    return 0;
  }

  /** {@code explore <src-root> <specs.tsv> [family ...]}. */
  private int explore() throws IOException {
    Path src = Path.of(pos.get(0));
    for (FamilySpec spec : FamilyDiscovery.readSpecs(Path.of(pos.get(1)))) {
      if (pos.size() == 2 || pos.subList(2, pos.size()).contains(spec.name())) {
        FamilyDiscovery.explore(spec, FamilyDiscovery.texts(src, spec)).forEach(d -> out.println(FamilyDiscovery.exploreLine(d)));
      }
    }
    return 0;
  }

  /** {@code nested <wt-root> <families.tsv> <out-dir> --whole-file=K1,K2}. */
  private int nested() throws IOException {
    Path outDir = Path.of(pos.get(2));
    Set<String> whole = Set.of(opt("whole-file", "").split(","));
    List<NestedFamilyAnalyzer.MemberSet> sets = new NestedFamilyAnalyzer(Path.of(pos.get(0)), whole)
        .analyse(NestedFamilyAnalyzer.readRows(Path.of(pos.get(1))));
    List<List<String>> rows = new ArrayList<>();
    for (int i = 0; i < sets.size(); i++) {
      NestedFamilyAnalyzer.MemberSet s = sets.get(i);
      String rel = "nested/" + NestedFamilyAnalyzer.diffName(s);
      if (s.hasDiffFile()) {
        Files.createDirectories(outDir.resolve(rel).getParent());
        Files.writeString(outDir.resolve(rel), s.diff(), StandardCharsets.UTF_8);
      }
      rows.add(NestedFamilyAnalyzer.row(String.format("N%02d", i + 1), s, rel));
    }
    RegenProof.writeTsv(outDir.resolve("NESTED_PROPOSALS.tsv"), NestedFamilyAnalyzer.HEADER, rows);
    Map<String, Long> byProposal = rows.stream()
        .collect(Collectors.groupingBy(r -> r.get(11), java.util.TreeMap::new, Collectors.counting()));
    out.println(byProposal);
    return 0;
  }

  private static void writeLog(Path p, List<String> lines) throws IOException {
    Files.createDirectories(p.getParent());
    Files.writeString(p, String.join("", lines), StandardCharsets.UTF_8);
  }

  private int summary(List<List<String>> rows) {
    long adopt = rows.stream().filter(r -> r.get(5).equals("ADOPT")).count();
    long adoptOk = rows.stream().filter(r -> r.get(5).equals("ADOPT") && r.get(4).equals("yes")).count();
    long fullOk = rows.stream().filter(r -> !r.get(5).equals("ADOPT") && r.get(4).equals("yes")).count();
    out.printf("adopt_identical=%d/%d full_identical=%d/%d%n", adoptOk, adopt, fullOk, rows.size() - adopt);
    Optional<List<String>> bad = rows.stream().filter(r -> !r.get(4).equals("yes")).findFirst();
    bad.ifPresent(r -> out.println("NOT IDENTICAL: " + r.get(0) + " " + r.get(1) + " " + r.get(5)));
    return bad.isPresent() ? 1 : 0;
  }
}
