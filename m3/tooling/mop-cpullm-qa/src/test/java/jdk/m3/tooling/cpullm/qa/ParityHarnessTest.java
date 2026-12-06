// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Parity harness helpers and the fixture contract (inputs named {@code err-*} must exit with status 1). */
class ParityHarnessTest {
    @Test
    void newlineHandlingOnlyFoldsCrLf() {
        assertArrayEquals("a\nb\r".getBytes(StandardCharsets.US_ASCII),
                ParityRunner.lf("a\r\nb\r".getBytes(StandardCharsets.US_ASCII)));
        assertEquals("-", ParityRunner.firstDiff(new byte[] {1, 2}, new byte[] {1, 2}));
        assertEquals("byte 1: py=\"ab\" java=\"a\"", ParityRunner.firstDiff("ab".getBytes(StandardCharsets.US_ASCII),
                "a".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void fixturesRunWithTheExpectedStatus() {
        check("ledger", ParityFixtures.ledger());
        check("gate", ParityFixtures.gate());
        check("rag", ParityFixtures.rag());
    }

    private static void check(String tool, Map<String, String> fixtures) {
        fixtures.forEach((id, json) -> {
            QaFirewallCli.Result r = QaFirewallCli.run(new String[] {tool}, json.getBytes(StandardCharsets.UTF_8), "\n");
            assertEquals(id.startsWith("err-") ? 1 : 0, r.exitCode(), tool + "/" + id + ": " + r.error());
        });
    }

    @Test
    void configsCoverEveryTool() {
        assertEquals(6, ParityRunner.CONFIGS.size());
        assertEquals(Map.of("--docs", "d", "--out", "o"), ParityRunner.options(new String[] {"corpus", "--docs", "d", "--out", "o"}));
    }
}
