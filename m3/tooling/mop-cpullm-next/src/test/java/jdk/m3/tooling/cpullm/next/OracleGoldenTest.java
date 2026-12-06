// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.next;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import jdk.m3.tooling.cpullm.next.ask.AskEngine;
import jdk.m3.tooling.cpullm.next.build.ParagraphRecords;
import jdk.m3.tooling.cpullm.next.build.RepositoryBuilder;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.lsem.JavaLsem;
import jdk.m3.tooling.cpullm.next.qa.QaFirewall;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Golden values produced by the owner's Python oracle ({@code cpullm_next.py} snapshot, PYTHONHASHSEED=0) on the
 * same inputs; only root-independent identities are pinned here (the full contract runs in harness/).
 */
class OracleGoldenTest {
    @TempDir
    Path temp;

    private Path fixture() throws IOException, URISyntaxException {
        Path src = Path.of(OracleGoldenTest.class.getResource("/fixtures/f01/README.md").toURI()).getParent();
        Path dst = temp.resolve("f01");
        try (Stream<Path> walk = Files.walk(src)) {
            for (Path p : walk.toList()) {
                Path target = dst.resolve(src.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(p, target);
                }
            }
        }
        return dst;
    }

    @Test
    void buildAndAskMatchOracle() throws Exception {
        Path root = fixture();
        Path state = temp.resolve("state");
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            RepositoryBuilder.Options o = new RepositoryBuilder.Options(4, 4096, 4, 3, 1600, 24_000, 16_384,
                    "adaptive", 4, RepositoryBuilder.PythonMode.HOLD, true);
            RepositoryBuilder.build(root, state, o, List.of("build"), pool);
            assertEquals("a912a8d5434edc2e909947822af5eec2851078d25fe5c352b964c202f035bbf2",
                    Sha.file(state.resolve("records.jsonl")));
            assertEquals("b83156e4a3aa80c8674535c28c6d99251ac50535f2daf2924cfc7d7aba0ee78e",
                    Sha.file(state.resolve("tree-records.jsonl")));
            assertEquals("37517e5f3dc66819f61f5a7bb8ace1921282415f10551d2defa5c3eb0985b570",
                    Sha.file(state.resolve("diagnostics.json")));
            AskEngine engine = AskEngine.load(state, pool, QaFirewall.reference());
            Map<String, Object> answer = engine.ask("how many entries does the cache have", 24);
            assertEquals("ANSWER", answer.get("status"));
            assertEquals("3af0dd72c34a9b7d43de957cd5706e579ad9b970bcba9c652ce4602c806f1ac4",
                    ((Map<?, ?>) answer.get("synthesis")).get("receipt_sha256"));
            Map<String, Object> empty = engine.ask("what is the", 24);
            assertEquals("ABSTAIN", empty.get("status"));
            assertEquals("bd73dcc23030a83f120a51822cfc6c9e0cc3b61be8cdd18b9a372ede70ce2b38",
                    ((Map<?, ?>) ((Map<?, ?>) empty.get("retrieval_receipt")).get("query_compilation"))
                            .get("receipt_sha256"));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void javaSkeletonMatchesOracle() throws IOException {
        String source;
        try (InputStream in = OracleGoldenTest.class.getResourceAsStream("/fixtures/java/Shapes.java.txt")) {
            source = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Map<String, Object> skeleton = JavaLsem.parseSource(source, "src/a/b/Shapes.java");
        assertEquals("7f1e8e3f75235ca631577c3dffb00f475a6d5ae60602d726fbe6a65a0f0eacbf", skeleton.get("skeleton_sha256"));
    }

    @Test
    void nonUtf8DiagnosticMatchesCPython() {
        byte[] raw = "ok line\nÿþ bad bytes\n".getBytes(StandardCharsets.ISO_8859_1);
        Map<String, Object> d = ParagraphRecords.of("docs/bad.txt", raw).diagnostics().get(0);
        assertEquals("'utf-8' codec can't decode byte 0xff in position 8: invalid start byte", d.get("message"));
        assertEquals(8, d.get("byte_start"));
        assertEquals(9, d.get("byte_end"));
    }
}
