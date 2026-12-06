// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Regeneration with the real Spp ({@code -Dspp.classpath=<dir holding build/tools/spp/Spp.class>}).
 * The negative tests prove that identity is not vacuous: a perturbed checked-in file or template must fail.
 */
final class RegenProofTest {
  @TempDir Path temp;
  private String sppCp;

  @BeforeEach void requireSpp() {
    sppCp = System.getProperty("spp.classpath", "");
    assumeTrue(!sppCp.isBlank() && Files.isRegularFile(Path.of(sppCp, "build/tools/spp/Spp.class")),
        "spp.classpath not set");
  }

  private Path srcTree() throws Exception {
    Path src = temp.resolve("src");
    Files.createDirectories(src.resolve("m/share/classes/p"));
    Files.writeString(src.resolve("m/share/classes/p/IntBox.java"), AntiUnifierTest.INT_BOX);
    Files.writeString(src.resolve("m/share/classes/p/LongBox.java"), AntiUnifierTest.LONG_BOX);
    return src;
  }

  private static final FamilySpec BOX = FamilySpec.oneDim("X-Box", "m/share/classes/", "p/{T}Box.java",
      List.of("int", "long"), "TBox", "m", "name family");

  private TemplatePipeline.Run pipeline(Path src, SppRunner.Mode mode) throws Exception {
    SppRunner spp = new SppRunner(SppRunner.currentJava(), sppCp, mode);
    return TemplatePipeline.run(new TemplatePipeline.Settings(src, temp.resolve("lab-" + mode), new AdoptionPolicy(0.20),
        spp, 4), List.of(BOX));
  }

  @Test void pipelineRegeneratesEveryMemberIdentically() throws Exception {
    TemplatePipeline.Run run = pipeline(srcTree(), SppRunner.Mode.PROCESS);
    List<List<String>> rows = TemplatePipeline.proofRows(run, Map.of());
    assertEquals(4, rows.size());
    rows.forEach(r -> assertEquals("yes", r.get(4), r.toString()));
    rows.forEach(r -> assertEquals(r.get(2), r.get(3)));
    assertEquals(List.of("ADOPT", "ADOPT"), rows.subList(0, 2).stream().map(r -> r.get(5)).toList());
    assertEquals("FULL_FAMILY(cond_share=0.14)", rows.get(2).get(5));
    assertEquals("yes", rows.get(0).get(9));
    assertEquals(1, TemplatePipeline.provenAdopted(run).size());
  }

  @Test void inProcessModeMatchesProcessMode() throws Exception {
    Path src = srcTree();
    TemplatePipeline.Run a = pipeline(src, SppRunner.Mode.PROCESS);
    TemplatePipeline.Run b = pipeline(src, SppRunner.Mode.IN_PROCESS);
    for (int i = 0; i < a.outcomes().size(); i++) {
      assertArrayEquals(a.outcomes().get(i).lf().output(), b.outcomes().get(i).lf().output());
      assertTrue(b.outcomes().get(i).identical());
    }
  }

  @Test void perturbedCheckedInFileBreaksIdentity() throws Exception {
    Path src = srcTree();
    TemplatePipeline.Run run = pipeline(src, SppRunner.Mode.PROCESS);
    RegenProof.Job good = run.outcomes().get(0).job();
    byte[] perturbed = new String(good.existing(), StandardCharsets.UTF_8).replace("v;", "v ;")
        .getBytes(StandardCharsets.UTF_8);
    RegenProof.Job bad = new RegenProof.Job(good.family(), good.id(), good.scope(), good.templateRef(), good.template(),
        good.existingPath(), perturbed, good.args(), temp.resolve("neg/out.java"), "neg/out.java", Optional.empty(),
        good.module(), good.rel());
    List<RegenProof.Outcome> out = RegenProof.prove(new SppRunner(SppRunner.currentJava(), sppCp,
        SppRunner.Mode.PROCESS), List.of(bad), 1, new ArrayList<>());
    assertFalse(out.get(0).identical());
    List<String> row = RegenProof.row(out.get(0), Map.of());
    assertEquals("no", row.get(4));
    assertNotEquals(row.get(2), row.get(3));
  }

  @Test void perturbedTemplateBreaksIdentity() throws Exception {
    Path src = srcTree();
    DerivedTemplate d = DerivedTemplate.derive(BOX, BOX.ids(), FamilyDiscovery.texts(src, BOX));
    Path tpl = temp.resolve("bad.java.template");
    Files.writeString(tpl, d.text().replace("#if[long]", "#if[!long]"));
    SppRunner spp = new SppRunner(SppRunner.currentJava(), sppCp, SppRunner.Mode.PROCESS);
    SppRunner.Result r = spp.run(d.args().get("long"), tpl, temp.resolve("neg/LongBox.java"), true);
    assertEquals(0, r.exitCode());
    assertFalse(java.util.Arrays.equals(r.output(), AntiUnifierTest.LONG_BOX.getBytes(StandardCharsets.UTF_8)));
    Path broken = Files.writeString(temp.resolve("broken.java.template"), d.text().replace("#if[long]", "#if[int]"));
    SppRunner.Result b = spp.run(d.args().get("long"), broken, temp.resolve("neg2/LongBox.java"), true);
    assertNotEquals(0, b.exitCode());
    assertEquals(0, b.output().length);
    SppRunner.Result ok = spp.run(d.args().get("long"), writeTemplate(d),
        temp.resolve("pos/LongBox.java"), true);
    assertArrayEquals(AntiUnifierTest.LONG_BOX.getBytes(StandardCharsets.UTF_8), ok.output());
  }

  private Path writeTemplate(DerivedTemplate d) throws Exception {
    return Files.writeString(temp.resolve("good.java.template"), d.text());
  }

  @Test void nativeRunDiffersOnlyByCarriageReturns() throws Exception {
    Path src = srcTree();
    TemplatePipeline.Run run = pipeline(src, SppRunner.Mode.PROCESS);
    RegenProof.Outcome o = run.outcomes().stream().filter(x -> x.nativeRun().isPresent()).findFirst().orElseThrow();
    assertEquals("yes", o.nativeIdenticalModuloCr());
    assertEquals(System.lineSeparator().equals("\r\n"),
        new String(o.nativeRun().get().output(), StandardCharsets.ISO_8859_1).contains("\r\n"));
  }
}
