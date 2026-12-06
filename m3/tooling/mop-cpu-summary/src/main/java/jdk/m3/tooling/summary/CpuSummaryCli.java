// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.summary;

import java.io.IOException;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * Command line: {@code java -jar m3-cpu-summary.jar <final|mix|fractal|boundaries|derive|parity> ...}.
 *
 * <p>{@code final}, {@code mix} and {@code fractal} take the flags of {@code cpu_summarizer_final.py},
 * {@code cpu_summary_mix.py} and {@code cpu_summarize_fractal.py} and print the same bytes (text mode
 * newlines follow the platform, as CPython's stdout does). {@code boundaries} and {@code derive} print
 * JSON views of {@code split_by_boundaries} and {@code derive_all}/{@code outline} for parity checks.
 * Exit status: 0 ok, 1 runtime error, 2 usage error.
 */
public final class CpuSummaryCli {
    private static final String USAGE = "usage: m3-cpu-summary {final|mix|fractal|boundaries|derive|parity} [args]";

    private CpuSummaryCli() { }

    /** @param args subcommand and its arguments */
    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /** @return exit status after running {@code args} */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length == 0) {
            PyIO.print(err, USAGE);
            return 2;
        }
        try {
            return switch (args[0]) {
                case "final" -> runFinal(args, out);
                case "mix" -> runMix(args, out);
                case "fractal" -> runFractal(args, out);
                case "boundaries" -> runBoundaries(args, out);
                case "derive" -> runDerive(args, out);
                case "parity" -> ParityCompare.run(args, out);
                default -> throw new CliArgs.UsageError("unknown command " + args[0]);
            };
        } catch (CliArgs.UsageError e) {
            PyIO.print(err, USAGE + "\nerror: " + e.getMessage());
            return 2;
        } catch (IOException | RuntimeException | AssertionError e) {
            PyIO.print(err, e.getClass().getSimpleName() + ": " + e.getMessage());
            return 1;
        }
    }

    private static int runFinal(String[] args, PrintStream out) throws CliArgs.UsageError, IOException {
        CliArgs a = new CliArgs().option("target", "--target", "-n").option("size", "--size")
                .option("ratio", "--ratio").option("query", "--query").flag("json", "--json")
                .flag("self_test", "--self-test").parse(args, 1);
        if (a.flag("self_test")) {
            PyIO.print(out, PyJson.CANONICAL.dumps(CpuSummarizer.selfTest()));
            return 0;
        }
        String text = PyIO.read(a.input().orElse(null), PyIO.Errors.REPLACE);
        OptionalInt size = a.integer("size").map(OptionalInt::of).orElse(OptionalInt.empty());
        OptionalDouble ratio = a.real("ratio").map(OptionalDouble::of).orElse(OptionalDouble.empty());
        SummaryConfig config = SummaryConfig.of(a.integer("target").orElse(9), size, ratio,
                a.string("query").orElse(""));
        Map<String, Object> result = CpuSummarizer.summarizeReceipt(text, config);
        PyIO.print(out, a.flag("json") ? PyJson.PRETTY_SORTED.dumps(result) : (String) result.get("summary"));
        return 0;
    }

    private static int runMix(String[] args, PrintStream out) throws CliArgs.UsageError, IOException {
        CliArgs a = new CliArgs().option("query", "--query").option("target", "--target", "-n").option("k", "--k")
                .flag("json", "--json").flag("self_test", "--self-test").parse(args, 1);
        if (a.flag("self_test")) {
            PyIO.print(out, PyJson.DEFAULT_SORTED.dumps(RankFusionMix.selfTest()));
            return 0;
        }
        String text = PyIO.read(a.input().orElse(null), PyIO.Errors.STRICT);
        Map<String, Object> result = RankFusionMix.mix(text, a.string("query").orElse(""),
                a.integer("target").orElse(5), a.integer("k").orElse(RankFusionMix.DEFAULT_K));
        PyIO.print(out, a.flag("json") ? PyJson.PRETTY_SORTED.dumps(result) : (String) result.get("summary"));
        return 0;
    }

    private static int runFractal(String[] args, PrintStream out) throws CliArgs.UsageError, IOException {
        CliArgs a = new CliArgs().option("ratio", "--target-ratio", "--ratio").option("boundary", "--boundary")
                .option("separator", "--separator").option("max_depth", "--max-depth")
                .option("max_leaves", "--max-leaves").option("min_chunk_chars", "--min-chunk-chars")
                .option("max_chunk_chars", "--max-chunk-chars").option("format", "--format")
                .flag("no_dedupe", "--no-dedupe").flag("self_test", "--self-test").parse(args, 1);
        if (a.flag("self_test")) {
            PyIO.print(out, PyJson.PRETTY_ASCII.dumps(SummaryTree.selfTest()));
            return 0;
        }
        String format = a.string("format").orElse("text");
        if (!List.of("text", "json").contains(format)) {
            throw new CliArgs.UsageError("argument --format: invalid choice: '" + format + "'");
        }
        String text = PyIO.read(a.input().orElse(null), PyIO.Errors.IGNORE);
        FractalSummarizer.Options o = new FractalSummarizer.Options(a.real("ratio").orElse(0.28),
                a.string("boundary").orElse("auto"), a.string("separator").orElse(null),
                a.integer("max_depth").orElse(6), a.integer("max_leaves").orElse(12),
                a.integer("min_chunk_chars").orElse(240), a.integer("max_chunk_chars").orElse(2200),
                !a.flag("no_dedupe"));
        Map<String, Object> result = FractalSummarizer.runSummarize(text, o);
        if ("json".equals(format)) {
            PyIO.print(out, PyJson.PRETTY.dumps(result));
            return 0;
        }
        PyIO.print(out, (String) result.get("summary"));
        PyIO.print(out, "\\n[summary_chars=" + result.get("summary_chars") + " source_chars="
                + result.get("source_chars") + " ratio=" + PyFloat.fixed((Double) result.get("summary_ratio"), 3)
                + " leaves=" + ((List<?>) result.get("leaves")).size() + "]");
        return 0;
    }

    private static int runBoundaries(String[] args, PrintStream out) throws CliArgs.UsageError, IOException {
        CliArgs a = new CliArgs().option("boundaries", "--boundaries").flag("preserve", "--preserve-markers")
                .flag("records", "--records").flag("self_test", "--self-test").parse(args, 1);
        if (a.flag("self_test")) {
            PyIO.print(out, TextUnits.selfTest());
            return 0;
        }
        String text = PyIO.read(a.input().orElse(null), PyIO.Errors.REPLACE);
        boolean records = a.flag("records");
        TextUnits.Split split = TextUnits.splitByBoundaries(text, a.string("boundaries").orElse("sentence"),
                a.flag("preserve"), records);
        List<Object> pair = new ArrayList<>();
        pair.add(new ArrayList<Object>(split.unitsOrRecords(records)));
        pair.add(split.plan());
        PyIO.print(out, PyJson.PRETTY.dumps(pair));
        return 0;
    }

    private static int runDerive(String[] args, PrintStream out) throws CliArgs.UsageError, IOException {
        CliArgs a = new CliArgs().option("top_terms", "--top-terms").parse(args, 1);
        String text = PyIO.read(a.input().orElse(null), PyIO.Errors.REPLACE);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("derive_all", FractalFacets.deriveAll(text, a.integer("top_terms").orElse(1000)));
        result.put("outline", FractalFacets.outline(text));
        PyIO.print(out, PyJson.PRETTY.dumps(result));
        return 0;
    }
}
