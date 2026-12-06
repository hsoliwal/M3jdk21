// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The three ports against outputs printed by the owner's Python tools (CPython 3.15.2) for the
 * same inputs, and the CLI contract (self-test lines, newline handling, exit status).
 */
class ToolPortsTest {
    private static String run(String input, String... args) {
        QaFirewallCli.Result r = QaFirewallCli.run(args, input.getBytes(StandardCharsets.UTF_8), "\n");
        assertEquals(0, r.exitCode(), r.error());
        return new String(r.stdout(), StandardCharsets.UTF_8);
    }

    @Test
    void ledgerSplitsNormalizesAndLemmatizes() {
        assertEquals(List.of(new ClaimLedger.Sentence("Dr. Smith is here.", 0, 18),
                new ClaimLedger.Sentence("Pi is 3.14 (approx. value).", 18, 46), new ClaimLedger.Sentence("Done!", 46, 52)),
                ClaimLedger.splitSentences("Dr. Smith is here. Pi is 3.14 (approx. value). Done!"));
        assertEquals("the file is large", ClaimLedger.normalize("  The\u00a0\ufb01le  IS\tLARGE "));
        assertEquals(List.of("runn", "used", "box", "is", "cat", "42"),
                List.of("running", "used", "boxes", "is", "cats", "42").stream().map(ClaimLedger::lemma).toList());
        assertEquals(new ClaimLedger.Template(List.of("cache"), "is", List.of("enabled"), true, 1),
                ClaimLedger.matchTemplate(ClaimLedger.tokenize(ClaimLedger.normalize("The cache is not enabled"))));
        assertNull(ClaimLedger.matchTemplate(List.of("is")));
    }

    @Test
    void ledgerGroupsContradictions() {
        String out = run("[{\"document_id\": \"d1\", \"chunk_id\": \"c1\", \"text\": \"The limit is 5 per user. The cache is enabled.\"},"
                + " {\"document_id\": \"d2\", \"chunk_id\": \"c1\", \"text\": \"The limit is 7 per user. The cache is not enabled.\"}]", "ledger");
        assertEquals(String.join("\n",
                "{\"byte_end\": 24, \"byte_start\": 0, \"chunk_id\": \"c1\", \"claim\": \"The limit is 5 per user.\", \"claim_key\": \"0221da6009698a6ade886ece7cb660bf759e38f0925d1d56e20c655214d9eafe\", \"confidence\": 0.3333, \"contradiction_group\": 2, \"document_id\": \"d1\", \"modality\": \"ASSERTED\", \"obj_numeric\": \"5\", \"obj_unit\": \"per\", \"object\": \"5 per user\", \"polarity\": \"POSITIVE\", \"predicate\": \"is\", \"subject\": \"limit\"}",
                "{\"byte_end\": 50, \"byte_start\": 24, \"chunk_id\": \"c1\", \"claim\": \"The cache is not enabled.\", \"claim_key\": \"32ffae6570e252f366f185e170fa81fb1b14b2124f302b38d401e6549e3b85c2\", \"confidence\": 0.3333, \"contradiction_group\": 1, \"document_id\": \"d2\", \"modality\": \"ASSERTED\", \"obj_numeric\": null, \"obj_unit\": \"enabled\", \"object\": \"enabl\", \"polarity\": \"NEGATED\", \"predicate\": \"is\", \"subject\": \"cache\"}",
                "{\"byte_end\": 46, \"byte_start\": 24, \"chunk_id\": \"c1\", \"claim\": \"The cache is enabled.\", \"claim_key\": \"32ffae6570e252f366f185e170fa81fb1b14b2124f302b38d401e6549e3b85c2\", \"confidence\": 0.3333, \"contradiction_group\": 1, \"document_id\": \"d1\", \"modality\": \"ASSERTED\", \"obj_numeric\": null, \"obj_unit\": \"enabled\", \"object\": \"enabl\", \"polarity\": \"POSITIVE\", \"predicate\": \"is\", \"subject\": \"cache\"}",
                "{\"byte_end\": 24, \"byte_start\": 0, \"chunk_id\": \"c1\", \"claim\": \"The limit is 7 per user.\", \"claim_key\": \"a53f45665c939d33018be0149b1e3d6e4d84011d869277e42d3b89baeebc4eef\", \"confidence\": 0.3333, \"contradiction_group\": 2, \"document_id\": \"d2\", \"modality\": \"ASSERTED\", \"obj_numeric\": \"7\", \"obj_unit\": \"per\", \"object\": \"7 per user\", \"polarity\": \"POSITIVE\", \"predicate\": \"is\", \"subject\": \"limit\"}",
                ""), out);
    }

    @Test
    void gateAnswersSupportedQuery() {
        assertEquals("{\"answer_support\": 1.0, \"constraint\": 1.0, \"coverage\": 0.666667, \"decision\": \"ANSWER\", "
                + "\"evidence_sha256\": \"189bd75dbabede1854088fb5fa84e3726a23203b185a9e598f6fbe570b4ed790\", \"idf_coverage\": 0.572544, "
                + "\"negation_ok\": 1, \"proximity\": 0.142857, \"reasons\": [], \"score_millionths\": 676525}\n",
                run("{\"query\": \"What color is the sky today?\", \"answer\": \"blue\", "
                        + "\"evidence\": \"The sky is blue and calm today. Grass is green.\"}", "gate"));
    }

    @Test
    void synthesizerAbstainsOnConflictAndCitesClauses() {
        assertEquals("{\"conflict\": [\"The limit is 5.\", \"The limit is 7.\"], \"status\": \"ABSTAIN_CONFLICT\", "
                + "\"synthesis_hash\": \"d8c56abdc596e499f6c48ca9977c7ddcdb2dd621e1b695b384cb7f085a0f4be0\"}\n",
                run("[" + span("The limit is 5.", "d1", "c1", 0, 15, "0.8") + ", "
                        + span("The limit is 7.", "d2", "c1", 0, 15, "0.75") + "]", "rag"));
        assertEquals("{\"answer\": \"The cache is enabled by default. [d1:c1:0-31] Eviction uses an LRU policy. [d2:c5:50-78]\", "
                + "\"citations\": [\"[d1:c1:0-31]\", \"[d2:c5:50-78]\"], \"clusters\": 2, \"status\": \"ANSWER\", "
                + "\"synthesis_hash\": \"1df99ac8d555e5e14f9a1041e494c70f6c541d8c1e099fc1fe09457a6402619e\"}\n",
                run("[" + span("The cache is enabled by default.", "d1", "c1", 0, 31, "0.9") + ", "
                        + span("The cache is enabled by default.", "d2", "c4", 10, 41, "0.7") + ", "
                        + span("Eviction uses an LRU policy.", "d2", "c5", 50, 78, "0.6") + "]", "rag"));
    }

    private static String span(String text, String doc, String chunk, int start, int end, String score) {
        return "{\"claim_text\": \"" + text + "\", \"doc_id\": \"" + doc + "\", \"chunk_id\": \"" + chunk + "\", \"start\": "
                + start + ", \"end\": " + end + ", \"score\": " + score + "}";
    }

    @Test
    void selfTestsPrintThePythonLines() {
        assertEquals("cpu_claim_ledger --self-test OK | split_sentences count/verbatim/tuple-shape + abbr-guard + deterministic\r\n",
                new String(QaFirewallCli.run(new String[] {"ledger", "--self-test"}, new byte[0], "\r\n").stdout(), StandardCharsets.UTF_8));
        assertEquals("cpu_answerability_gate --self-test OK | missing numeric constraint + empty answer -> ABSTAIN "
                + "(missing_constraint:1999, answer_only_stopwords); evidence_sha256 64-hex; deterministic\n", run("", "gate", "--self-test"));
    }

    @Test
    void failuresExitWithStatusOne() {
        assertEquals(1, QaFirewallCli.run(new String[] {"ledger"}, "[{\"document_id\": \"a\"}]".getBytes(StandardCharsets.UTF_8), "\n").exitCode());
        assertEquals(1, QaFirewallCli.run(new String[] {"gate"}, "{\"query\": 5, \"answer\": \"a\", \"evidence\": \"e\"}"
                .getBytes(StandardCharsets.UTF_8), "\n").exitCode());
        assertEquals(2, QaFirewallCli.run(new String[] {"nope"}, new byte[0], "\n").exitCode());
        assertEquals("", run("{}", "ledger"));
    }
}
