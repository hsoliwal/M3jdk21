// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The extractive summary keeps the sentence of the most frequent words also when its
 *          score sums more than Integer.MAX_VALUE word frequencies
 * @modules jdk.m3.llm
 * @run main RepeatedWordSummaryTest
 */

import jdk.m3.llm.extract.ExtractiveSummarizer;

/** Every check runs; the failures are reported together at the end. */
public class RepeatedWordSummaryTest {
    private static int checks;
    private static int failed;

    public static void main(String[] args) {
        ExtractiveSummarizer summarizer = new ExtractiveSummarizer();
        // A sentence of n equal words scores n * n frequencies over the root of n words. Up to
        // 46,340 words the sum fits an int; 46,341, 50,000, 60,000 and 65,000 words wrapped it
        // negative, and the summary of one sentence picked the other one.
        for (int words : new int[] {1, 10, 1_000, 46_340, 46_341, 50_000, 60_000, 65_000}) {
            String sentence = "x ".repeat(words).trim() + ".";
            String summary = summarizer.summarize(sentence + " Tiny.", 1);
            check(summary.equals(sentence), words + " words: the summary is "
                    + (summary.length() > 20 ? summary.substring(0, 20) + "..." : summary));
        }
        // The long sentence wins in second place too. It starts with a capital letter: after
        // "Tiny. " a lowercase word continues the same sentence, so "Tiny. x x ... x." is one
        // sentence and comes back whole.
        String sentence = "X" + " x".repeat(49_999) + ".";
        check(summarizer.summarize("Tiny. " + sentence, 1).equals(sentence), "sentence second");
        // A limit of two keeps both sentences
        check(summarizer.summarize("Tiny. Small one.", 2).equals("Tiny. Small one."), "limit 2");
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("RepeatedWordSummaryTest PASS checks=" + checks);
    }

    private static void check(boolean condition, String what) {
        checks++;
        if (!condition) {
            failed++;
            System.out.println("failed: " + what);
        }
    }
}
