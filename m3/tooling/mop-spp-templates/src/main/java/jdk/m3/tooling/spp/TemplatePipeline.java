// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Derive / prove pipeline over family specs (Java port of lane 5 {@code run_all.py}, phases A and B).
 *
 * <p>Phase A (pure CPU): full-family template plus adoption-policy subset templates, written to
 * {@code templates/} and {@code work/fullfamily/}. Phase B: real Spp per member, LF host into
 * {@code regen/<id>/} and {@code work/fullregen/<id>/}, native line separator into {@code work/crlf/<id>/}
 * (adopted members). Lab-relative names match lane 5, so REGEN_PROOF.tsv rows are comparable verbatim.
 */
public final class TemplatePipeline {
  /**
   * Pipeline inputs.
   *
   * @param srcRoot the {@code src/} directory of the source tree
   * @param lab output directory
   * @param policy adoption policy
   * @param spp Spp runner
   * @param threads Spp worker threads
   */
  public record Settings(Path srcRoot, Path lab, AdoptionPolicy policy, SppRunner spp, int threads) {
  }

  /**
   * An adopted template.
   *
   * @param name template base name ({@code X-Foo}, then {@code X-Foo-2} ...)
   * @param file written template file
   * @param derived derivation
   */
  public record Adopted(String name, Path file, DerivedTemplate derived) {
  }

  /**
   * Phase A result for one family.
   *
   * @param spec family
   * @param raw member id to checked-in bytes
   * @param full full-family template
   * @param fullFile written full-family template
   * @param adopted adopted templates
   * @param residue members not adopted
   */
  public record FamilyResult(FamilySpec spec, Map<String, byte[]> raw, DerivedTemplate full, Path fullFile,
      List<Adopted> adopted, List<String> residue) {
  }

  /**
   * Phase A and B results.
   *
   * @param families per-family derivations
   * @param outcomes Spp outcomes, job order
   * @param sppLog Spp log records
   */
  public record Run(List<FamilyResult> families, List<RegenProof.Outcome> outcomes, List<String> sppLog) {
  }

  private TemplatePipeline() {
  }

  /**
   * Runs phases A and B.
   *
   * @param s settings
   * @param specs families, in report order
   * @return results
   * @throws IOException on I/O failure
   */
  public static Run run(Settings s, List<FamilySpec> specs) throws IOException {
    List<FamilyResult> fams = new ArrayList<>();
    for (FamilySpec spec : specs) {
      fams.add(derive(s, spec));
    }
    List<String> log = Collections.synchronizedList(new ArrayList<>());
    List<RegenProof.Outcome> outcomes = RegenProof.prove(s.spp(), jobs(s, fams), s.threads(), log);
    List<String> sorted = new ArrayList<>(log);
    Collections.sort(sorted);
    return new Run(fams, outcomes, sorted);
  }

  /**
   * Phase A for one family: reads members, derives full and adopted templates, writes them.
   *
   * @param s settings
   * @param spec family
   * @return derivation result
   * @throws IOException on I/O failure
   */
  public static FamilyResult derive(Settings s, FamilySpec spec) throws IOException {
    Map<String, byte[]> raw = new LinkedHashMap<>();
    Map<String, String> texts = new LinkedHashMap<>();
    for (FamilySpec.Variant v : spec.variants()) {
      byte[] b = Files.readAllBytes(s.srcRoot().resolve(spec.srcRoot() + v.path()));
      raw.put(v.id(), b);
      texts.put(v.id(), utf8(b));
    }
    DerivedTemplate full = DerivedTemplate.derive(spec, spec.ids(), texts);
    Path fullFile = write(s.lab().resolve("work/fullfamily/" + spec.name() + ".java.template"), full.text());
    AdoptionPolicy.Selection sel = s.policy().select(spec, texts);
    List<Adopted> adopted = new ArrayList<>();
    for (int n = 0; n < sel.adopted().size(); n++) {
      String name = spec.name() + (n == 0 ? "" : "-" + (n + 1));
      Path f = write(s.lab().resolve("templates/" + name + ".java.template"), sel.adopted().get(n).text());
      adopted.add(new Adopted(name, f, sel.adopted().get(n)));
    }
    return new FamilyResult(spec, raw, full, fullFile, adopted, sel.residue());
  }

  /**
   * Strict UTF-8 decoding (Python {@code bytes.decode('utf-8')}).
   *
   * @param b bytes
   * @return text
   */
  public static String utf8(byte[] b) {
    try {
      return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString();
    } catch (CharacterCodingException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static Path write(Path p, String text) throws IOException {
    Files.createDirectories(p.getParent());
    Files.writeString(p, text, StandardCharsets.UTF_8);
    return p;
  }

  private static List<RegenProof.Job> jobs(Settings s, List<FamilyResult> fams) {
    List<RegenProof.Job> jobs = new ArrayList<>();
    for (FamilyResult f : fams) {
      String scope = "FULL_FAMILY(cond_share=" + PyText.fixed(f.full().condShare(), 2) + ")";
      String ref = "work/fullfamily/" + f.spec().name() + ".java.template";
      f.full().ids().forEach(id -> jobs.add(job(s, f, f.full(), id, scope, ref, f.fullFile(), false)));
      f.adopted().forEach(a -> a.derived().ids().forEach(id ->
          jobs.add(job(s, f, a.derived(), id, "ADOPT", a.name() + ".java.template", a.file(), true))));
    }
    return jobs;
  }

  private static RegenProof.Job job(Settings s, FamilyResult f, DerivedTemplate d, String id, String scope,
      String templateRef, Path template, boolean adopt) {
    String rel = f.spec().variant(id).path();
    String outRef = (adopt ? "regen/" : "work/fullregen/") + id + "/" + rel;
    Optional<Path> nat = adopt ? Optional.of(s.lab().resolve("work/crlf/" + id + "/" + rel)) : Optional.empty();
    return new RegenProof.Job(f.spec().name(), id, scope, templateRef, template, f.spec().srcRoot() + rel,
        f.raw().get(id), d.args().get(id), s.lab().resolve(outRef), outRef, nat, f.spec().module(), rel);
  }

  /**
   * REGEN_PROOF.tsv rows in lane 5 order: per family, adopted members then full-family members.
   *
   * @param run pipeline run
   * @param gmk gmk replay verdicts ({@code module + "\t" + rel})
   * @return rows
   */
  public static List<List<String>> proofRows(Run run, Map<String, RegenProof.GmkVerdict> gmk) {
    List<List<String>> rows = new ArrayList<>();
    for (FamilyResult f : run.families()) {
      String name = f.spec().name();
      run.outcomes().stream().filter(o -> o.job().family().equals(name) && o.job().scope().equals("ADOPT"))
          .forEach(o -> rows.add(RegenProof.row(o, gmk)));
      run.outcomes().stream().filter(o -> o.job().family().equals(name) && !o.job().scope().equals("ADOPT"))
          .forEach(o -> rows.add(RegenProof.row(o, gmk)));
    }
    return rows;
  }

  /**
   * Adopted templates whose members all regenerated identically, as patch-writer input.
   *
   * @param run pipeline run
   * @return adopted families, in spec order
   */
  public static List<GensrcPatchWriter.AdoptedFamily> provenAdopted(Run run) {
    List<GensrcPatchWriter.AdoptedFamily> out = new ArrayList<>();
    for (FamilyResult f : run.families()) {
      f.adopted().stream().filter(a -> allIdentical(run, f.spec().name(), a.derived().ids()))
          .forEach(a -> out.add(GensrcPatchWriter.AdoptedFamily.of(f.spec(), a.name(), a.derived())));
    }
    return out;
  }

  private static boolean allIdentical(Run run, String family, List<String> ids) {
    return run.outcomes().stream()
        .filter(o -> o.job().family().equals(family) && o.job().scope().equals("ADOPT") && ids.contains(o.job().id()))
        .allMatch(RegenProof.Outcome::identical);
  }

  /**
   * Derivation summary rows (one per full-family and adopted template).
   *
   * @param run pipeline run
   * @return rows for {@code work/derive.tsv}
   */
  public static List<List<String>> deriveRows(Run run) {
    List<List<String>> rows = new ArrayList<>();
    for (FamilyResult f : run.families()) {
      rows.add(deriveRow(f.spec().name(), "FULL", "work/fullfamily/" + f.spec().name() + ".java.template", f.full()));
      f.adopted().forEach(a -> rows.add(deriveRow(f.spec().name(), "ADOPT", "templates/" + a.name() + ".java.template",
          a.derived())));
      if (!f.residue().isEmpty()) {
        rows.add(List.of(f.spec().name(), "RESIDUE", "-", String.join("+", f.residue()), "-", "-", "-", "-", "-", "-",
            "-", "-", "-", "-", "-"));
      }
    }
    return rows;
  }

  /** Header of {@link #deriveRows}. */
  public static final List<String> DERIVE_HEADER = List.of("family", "scope", "template", "ids", "lines",
      "cond_lines", "cond_share", "hand_tokens", "tpl_tokens", "saved", "used_vars", "used_keys", "data_vars",
      "auto_keys", "template_sha256");

  private static List<String> deriveRow(String family, String scope, String tpl, DerivedTemplate d) {
    return List.of(family, scope, tpl, String.join("+", d.ids()), Integer.toString(d.lines()),
        Integer.toString(d.condLines()), PyText.fixed(d.condShare(), 3), Integer.toString(d.handTokens()),
        Integer.toString(d.templateTokens()), Integer.toString(d.saved()), String.join(",", d.usedVars()),
        String.join(",", d.usedKeys()), String.join(",", d.dataVars().keySet()),
        d.autoKeys().isEmpty() ? "-" : d.autoKeys().toString(), PyText.sha256(d.text()));
  }
}
