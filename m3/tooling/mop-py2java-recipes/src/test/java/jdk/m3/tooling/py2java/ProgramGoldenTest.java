// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import jdk.m3.tooling.py2java.rewrite.RewriteRunner;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Multi-module programs (lane T2 targets: claim ledger, RAG synthesis with its parity driver, pattern synthesis and
 * pattern template compilers with theirs): the committed generated classes are exactly the transpiler output, via
 * the CLI path and the OpenRewrite recipe path, with zero residue and a fixed point on the second recipe run.
 */
class ProgramGoldenTest {
    private static final Path FIXTURES = Path.of("src/test/resources");
    private static final Path GOLDEN = Path.of("src/test/java/jdk/m3/tooling/py2java/generated");

    private static List<Path> program(String name) throws IOException {
        Path dir = Path.of("jdk/m3/tooling/py2java/programs", name);
        List<Path> out = new ArrayList<>();
        for (String line : Files.readAllLines(FIXTURES.resolve(dir).resolve("program.txt"), StandardCharsets.UTF_8)) {
            out.add(dir.resolve(line.trim()));
        }
        return out;
    }

    @ParameterizedTest
    @ValueSource(strings = {"ledger", "rag", "synthesis", "template", "boundaries", "bm25", "wbp"})
    void cliOutputEqualsGolden(String name) throws IOException {
        List<String> asts = new ArrayList<>();
        for (Path p : program(name)) {
            asts.add(Files.readString(FIXTURES.resolve(p), StandardCharsets.UTF_8));
        }
        String pkg = "jdk.m3.tooling.py2java.generated." + name;
        List<Py2Java.Result> first = Py2Java.transpileProgram(asts, pkg);
        List<Py2Java.Result> second = Py2Java.transpileProgram(asts, pkg);
        for (int i = 0; i < first.size(); i++) {
            Py2Java.Result r = first.get(i);
            assertEquals(Files.readString(GOLDEN.resolve(name).resolve(r.className() + ".java"), StandardCharsets.UTF_8),
                    r.java(), r.className());
            assertEquals(r.java(), second.get(i).java(), "deterministic");
            assertEquals(0, r.report().residues().size(), "residue rows of " + r.className());
            assertTrue(r.java().chars().allMatch(c -> c < 0x80 && c != '\r'), "ASCII, LF only");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"ledger", "rag", "synthesis", "template", "boundaries", "bm25", "wbp"})
    void recipeGeneratesGoldenAndReachesFixedPoint(String name) throws IOException {
        List<Path> asts = program(name);
        RewriteRunner.Outcome o = RewriteRunner.run("jdk.m3.tooling.py2java.generated." + name, FIXTURES, asts);
        assertEquals(asts.size(), o.generated().size());
        for (String[] g : o.generated()) {
            String cls = Path.of(g[0]).getFileName().toString();
            assertEquals(Files.readString(GOLDEN.resolve(name).resolve(cls), StandardCharsets.UTF_8), g[1], cls);
        }
        assertEquals(0, o.secondRunResults(), "second recipe run changes nothing");
    }
}
