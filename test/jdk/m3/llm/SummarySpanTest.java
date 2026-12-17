/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A summary sentence is anchored at the sentence it was taken from, not at the same
 *          words inside an earlier sentence
 * @modules jdk.m3.llm/jdk.m3.llm.evidence
 * @run main SummarySpanTest
 */

import java.util.List;

import jdk.m3.llm.evidence.MixedModeSummaryConsolidator;
import jdk.m3.llm.evidence.MixedModeSummaryConsolidator.Evidence;
import jdk.m3.llm.evidence.SourceAnchoredSummary;
import jdk.m3.llm.evidence.SourceAnchoredSummary.Span;

public class SummarySpanTest {
    public static void main(String[] args) {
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
