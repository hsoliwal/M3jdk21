// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.nio.file.Path;
import java.util.List;

/**
 * Catalogue candidate evaluation: runs the {@link DifferentialEngine} over {@link CatalogueCandidates} and writes the
 * capped report (identical in format to the 2026-12-06 prototype) and, optionally, the exact-count report.
 *
 * <p>Command line: {@code CandidateEvaluation <out.tsv> [--exact=EXACT.tsv] [--cap=1000000] [--first=5]
 * [--only=B01,I03]}. Run the JVM with {@code --add-exports java.base/jdk.internal.util=ALL-UNNAMED} to include the
 * growth pair (A05); without it that row is omitted and a note is printed.
 */
public final class CandidateEvaluation {
    private static final int DEFAULT_CAP = 1_000_000;
    private static final int DEFAULT_FIRST = 5;

    private CandidateEvaluation() {
    }

    /**
     * Evaluates pairs in order.
     *
     * @param pairs  the pairs
     * @param engine the engine
     * @return one summary per pair, in order
     */
    public static List<Divergence> evaluate(List<CandidatePair> pairs, DifferentialEngine engine) {
        return pairs.stream().map(engine::evaluate).toList();
    }

    /**
     * Command-line entry point.
     *
     * @param args see the class documentation
     */
    public static void main(String[] args) {
        CliOptions options = CliOptions.parse(args);
        long cap = options.intValue("--cap", DEFAULT_CAP);
        DifferentialEngine engine = new DifferentialEngine(options.intValue("--first", DEFAULT_FIRST),
                DifferentialEngine.DEFAULT_CHUNK);
        List<CandidatePair> pairs = CatalogueCandidates.select(CatalogueCandidates.all(), options.listValue("--only"));
        List<Divergence> results = evaluate(pairs, engine);
        Tsv.write(Path.of(options.positional(0)), Divergence.HEADER, results.stream().map(d -> d.row(cap)).toList());
        options.value("--exact").ifPresent(exact -> Tsv.write(Path.of(exact), Divergence.EXACT_HEADER,
                results.stream().map(Divergence::exactRow).toList()));
        System.out.println("CANDIDATES pairs=" + results.size() + " growth_policy="
                + (JdkGrowthPolicy.available() ? "available" : "UNAVAILABLE (add --add-exports)"));
    }
}
