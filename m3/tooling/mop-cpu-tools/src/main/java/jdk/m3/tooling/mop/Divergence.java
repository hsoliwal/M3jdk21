// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * The exact divergence set summary of one {@link CandidatePair} over its whole domain.
 *
 * @param name   the pair name
 * @param domain the domain label
 * @param inputs the number of inputs evaluated (the domain size)
 * @param count  the exact number of divergent inputs
 * @param first  the smallest divergent inputs in domain order, at most the engine's {@code firstK}
 */
public record Divergence(String name, String domain, long inputs, long count, long[] first) {
    /** The TSV header of {@link #row(long)}, identical to the 2026-12-06 prototype report. */
    public static final String HEADER = "rule\tdomain\tinputs\tdivergences\tfirst_divergent_inputs";

    /** The TSV header of {@link #exactRow()}. */
    public static final String EXACT_HEADER = "rule\tdomain\tinputs\tdivergences_exact\tfirst_divergent_inputs";

    /**
     * The report row with the count capped as the prototype printed it: counts at or above the cap appear as
     * {@code >=cap}.
     *
     * @param cap the cap, for example 1,000,000
     * @return the row without a line end
     */
    public String row(long cap) {
        return Tsv.row(name, domain, inputs, count >= cap ? ">=" + cap : Long.toString(count), firstInputs());
    }

    /**
     * The report row with the exact count.
     *
     * @return the row without a line end
     */
    public String exactRow() {
        return Tsv.row(name, domain, inputs, count, firstInputs());
    }

    private String firstInputs() {
        return Arrays.stream(first).mapToObj(Long::toString).collect(Collectors.joining(","));
    }
}
