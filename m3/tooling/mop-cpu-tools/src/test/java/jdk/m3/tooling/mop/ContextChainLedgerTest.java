// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Ledger rows against values computed independently with {@code printf ... | sha256sum} (constants below), for a lab
 * with one verified lane, one sealed lane and one lane that has a contract but no final report yet.
 */
class ContextChainLedgerTest {
    private static final String SEED_SHA = "7bef4068ecdea61fdae7fb4ead4d0f744ac5276c705b08cae42e5f8f1f68f3c2";
    private static final String A_SHA = "c72eaacdd90acc3c7f4c76f73c621f411d9387bbdd4280f06b5da998e78e10a6";
    private static final String B_SHA = "34deb508af8408a9e3cd60ae3c3273474d79c7523bce7d59c4e4ef42127eb024";

    @Test
    void rowsFollowTheZex69Schema(@TempDir Path lab) throws IOException {
        Path seed = Files.writeString(lab.resolve("SEED.tsv"), "artifact\tsha256\nSEED\t0\n");
        seal(lab, "lane-a", "artifact\tsha256\nA\t1\n", true);
        seal(lab, "lane-b", "artifact\tsha256\nB\t2\n", true);
        seal(lab, "lane-c", "artifact\tsha256\nC\t3\n", false);
        List<ContextChainLedger.LaneSpec> lanes = ContextChainLedger.parseLanes(
                Stream.of("# ring", "implementer lane-a", "", "verifier  lane-b", "delivery lane-c"));
        ContextChainLedger.Config config = new ContextChainLedger.Config(1, "mop-x", Sha256.file(seed),
                java.util.Set.of("lane-a"), "D:/lab/");
        List<String> rows = ContextChainLedger.rows(config, lanes, ContextChainLedger.LaneProbe.directories(lab));
        assertEquals(List.of(
                row(1, "implementer", "lane-a", A_SHA, "32dfa5a881b0ad70", "VERIFIED"),
                row(2, "verifier", "lane-b", B_SHA, "99741d0b35ed09a3", "SEALED"),
                row(3, "delivery", "lane-c", "", "9b406b6dc77d6a95", "RUNNING")), rows);
    }

    @Test
    void headerIsTheLedgerSchema() {
        assertEquals(10, ContextChainLedger.HEADER.split("\t").length);
        assertEquals("sequence", ContextChainLedger.HEADER.substring(0, 8));
    }

    private static String row(int position, String role, String lane, String context, String event, String status) {
        return String.join("\t", "1", Integer.toString(position), "mop-x/" + lane, role, lane, SEED_SHA, context, event,
                status, "D:/lab/" + lane);
    }

    private static void seal(Path lab, String lane, String contract, boolean withReport) throws IOException {
        Path slot = Files.createDirectories(lab.resolve(lane));
        Files.writeString(slot.resolve("OUTPUT_CONTRACT.tsv"), contract);
        if (withReport) {
            Files.writeString(slot.resolve("FINAL_REPORT.md"), "# report\n");
        }
    }
}
