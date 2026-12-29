/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A summary sentence is anchored at the sentence it was taken from, not at the same
 *          words inside an earlier sentence, and the hash of a text with an unpaired surrogate
 *          is not that of another text
 * @modules jdk.m3.llm/jdk.m3.llm.chrome
 *          jdk.m3.llm/jdk.m3.llm.chrome.aix
 *          jdk.m3.llm/jdk.m3.llm.evidence
 *          jdk.m3.llm/jdk.m3.llm.internal
 * @run main SummarySpanTest
 */

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import jdk.m3.llm.chrome.ChromeMlRunner;
import jdk.m3.llm.chrome.ChromeMlRunnerResult;
import jdk.m3.llm.chrome.aix.AiXChromeMlMultipass;
import jdk.m3.llm.chrome.aix.AiXMechanicalPlan;
import jdk.m3.llm.chrome.aix.AiXSourceSnapshot;
import jdk.m3.llm.evidence.MixedModeSummaryConsolidator;
import jdk.m3.llm.evidence.MixedModeSummaryConsolidator.Evidence;
import jdk.m3.llm.evidence.SourceAnchoredSummary;
import jdk.m3.llm.evidence.SourceAnchoredSummary.Span;
import jdk.m3.llm.internal.M3ContractException;
import jdk.m3.llm.internal.PlanHash;
import jdk.m3.llm.internal.Sha256;

public class SummarySpanTest {
    public static void main(String[] args) throws Exception {
        String source = "Outrun run run.  run run run.\r\n Tail\n\n run run run. ";
        spans(source, 1, 17);
        spans(source, 2, 17, 39);
        spans(source, 3, 0, 17, 39);
        spans(source, 9, 0, 17, 32, 39);
        spans("One sentence", 1, 0);
        spans("  ", 1);

        var result = MixedModeSummaryConsolidator.summarize(List.of(
                new Evidence("first", "Outrun run run."),
                new Evidence("second", "run run run.")), 1, 4096, null);
        equal(List.of("second"), result.request().sourceIds());
        equal(List.of("first"), result.request().omittedSourceIds());

        String wrong = "Run \ud800 now.";
        String other = wrong.replace('\ud800', '?');
        if (new Evidence("id", wrong).contentSha256()
                .equals(new Evidence("id", other).contentSha256())) {
            throw new AssertionError("two texts with one evidence hash");
        }
        SourceAnchoredSummary summary = SourceAnchoredSummary.summarize(wrong, 1);
        equal(wrong, summary.render(wrong));
        if (summary.spans().get(0).contentHash().equals(
                SourceAnchoredSummary.summarize(other, 1).spans().get(0).contentHash())) {
            throw new AssertionError("two sentences with one hash");
        }
        try {
            summary.render(other);
            throw new AssertionError("summary of another source was rendered");
        } catch (M3ContractException expected) {
            equal("summary source root mismatch", expected.getMessage());
        }
        // Well-formed text: the SHA-256 of its UTF-8.
        equal(Sha256.digest("\u00e9 \ud83d\ude00".getBytes(StandardCharsets.UTF_8)),
                new Evidence("id", "\u00e9 \ud83d\ude00").contentSha256());

        if (PlanHash.sha256(wrong).equals(PlanHash.sha256(other))) {
            throw new AssertionError("two plans with one hash");
        }
        if (outputHash(wrong).equals(outputHash(other))) {
            throw new AssertionError("two model texts with one hash");
        }
        String text = "\u00e9 \ud83d\ude00";
        equal(Sha256.digest(text.getBytes(StandardCharsets.UTF_8)), PlanHash.sha256(text));
        equal(PlanHash.sha256(text), outputHash(text));
    }

    /** The hash that a summary tree gives to the answer of the model. */
    private static String outputHash(String answer) throws Exception {
        AiXMechanicalPlan.Plan plan = AiXMechanicalPlan.build(
                AiXSourceSnapshot.read(Files.writeString(Path.of("source.txt"), "x")),
                new AiXMechanicalPlan.Limits(256, 256));
        ChromeMlRunner runner = (request, sink) -> new ChromeMlRunnerResult(answer, 1, "", "");
        return AiXChromeMlMultipass.run(plan, runner, AiXChromeMlMultipass.Config.defaults())
                .candidates().getFirst().outputSha256();
    }

    private static void spans(String source, int sentences, int... starts) {
        SourceAnchoredSummary summary = SourceAnchoredSummary.summarize(source, sentences);
        int[] got = summary.spans().stream().mapToInt(Span::startInclusive).toArray();
        equal(java.util.Arrays.toString(starts), java.util.Arrays.toString(got));
        for (Span span : summary.spans()) {
            equal(span.text(), source.substring(span.startInclusive(), span.endExclusive()));
        }
        summary.render(source);
    }

    private static void equal(Object wanted, Object got) {
        if (!wanted.equals(got)) throw new AssertionError("wanted " + wanted + ", got " + got);
    }
}
