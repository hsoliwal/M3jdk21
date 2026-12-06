// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import jdk.m3.tooling.py2java.rewrite.RewriteRunner;
import org.junit.jupiter.api.Test;

/** The committed generated class is exactly the current transpiler output (CLI path and OpenRewrite path). */
class TranspileGoldenTest {
    private static final Path FIXTURES = Path.of("src/test/resources");
    private static final Path AST = Path.of("jdk/m3/tooling/py2java/cpu_answerability_gate.pyast.json");
    private static final Path GOLDEN = Path.of("src/test/java/jdk/m3/tooling/py2java/generated/CpuAnswerabilityGate.java");
    private static final String PKG = "jdk.m3.tooling.py2java.generated";

    @Test
    void cliOutputEqualsGoldenAndHasNoResidue() throws IOException {
        String ast = Files.readString(FIXTURES.resolve(AST), StandardCharsets.UTF_8);
        Py2Java.Result first = Py2Java.transpile(ast, PKG);
        Py2Java.Result second = Py2Java.transpile(ast, PKG);
        assertEquals(Files.readString(GOLDEN, StandardCharsets.UTF_8), first.java());
        assertEquals(first.java(), second.java(), "deterministic");
        assertEquals(0, first.report().residues().size(), "residue rows");
        assertTrue(first.java().chars().allMatch(c -> c < 0x80 && c != '\r'), "ASCII, LF only");
    }

    @Test
    void openRewriteRecipeGeneratesGoldenAndReachesFixedPoint() throws IOException {
        RewriteRunner.Outcome o = RewriteRunner.run(PKG, FIXTURES, List.of(AST));
        assertEquals(1, o.generated().size());
        assertEquals("jdk/m3/tooling/py2java/CpuAnswerabilityGate.java", o.generated().get(0)[0]);
        assertEquals(Files.readString(GOLDEN, StandardCharsets.UTF_8), o.generated().get(0)[1]);
        assertEquals(0, o.secondRunResults(), "second recipe run changes nothing");
    }
}
