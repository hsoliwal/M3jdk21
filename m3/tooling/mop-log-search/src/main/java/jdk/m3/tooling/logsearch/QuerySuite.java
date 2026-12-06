/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Measured query latencies: each query of a suite file ({@code id<TAB>name<TAB>pipeline}) runs once cold,
 * {@code warmup} times unmeasured, then {@code reps} measured times; p50/p95 are nearest-rank
 * percentiles of the measured runs. Each query's result table is written to {@code <results>/<id>.tsv}.
 */
final class QuerySuite {
    static final String HEADER = "id\tname\tquery\thits\trows\tms_first\tms_p50\tms_p95\tms_min\tms_max\treps\n";

    /** One suite line. */
    record Entry(String id, String name, String pipeline) {
    }

    /** Measured outcome of one entry. */
    record Outcome(Entry entry, SearchEngine.Result result, double first, double[] sorted) {
        double pct(double p) {
            return sorted[Math.max(0, (int) Math.ceil(p * sorted.length) - 1)];
        }

        String row() {
            return String.format(Locale.ROOT, "%s\t%s\t%s\t%d\t%d\t%.3f\t%.3f\t%.3f\t%.3f\t%.3f\t%d%n", entry.id(),
                    entry.name(), entry.pipeline(), result.hits(), result.rows().size(), first, pct(0.50),
                    pct(0.95), sorted[0], sorted[sorted.length - 1], sorted.length);
        }
    }

    private QuerySuite() {
    }

    static List<Entry> read(Path file) throws IOException {
        return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                .filter(l -> !l.isBlank() && !l.startsWith("#") && !l.startsWith("id\t"))
                .map(l -> l.split("\t", 3)).map(c -> new Entry(c[0], c[1], c[2])).toList();
    }

    static List<Outcome> run(SearchEngine engine, List<Entry> entries, int warmup, int reps, Path results)
            throws IOException {
        Files.createDirectories(results);
        return entries.stream().map(e -> measure(engine, e, warmup, reps, results)).toList();
    }

    private static Outcome measure(SearchEngine engine, Entry e, int warmup, int reps, Path results) {
        long t0 = System.nanoTime();
        SearchEngine.Result first = exec(engine, e.pipeline());
        double firstMs = (System.nanoTime() - t0) / 1e6;
        IntStream.range(0, warmup).forEach(i -> exec(engine, e.pipeline()));
        double[] ms = IntStream.range(0, reps).mapToDouble(i -> timed(engine, e.pipeline())).sorted().toArray();
        write(results.resolve(e.id() + ".tsv"), "# " + e.pipeline() + "\n# hits=" + first.hits() + "\n" + first.tsv());
        return new Outcome(e, first, firstMs, ms);
    }

    private static double timed(SearchEngine engine, String pipeline) {
        long t0 = System.nanoTime();
        exec(engine, pipeline);
        return (System.nanoTime() - t0) / 1e6;
    }

    static SearchEngine.Result exec(SearchEngine engine, String pipeline) {
        try {
            return engine.run(pipeline);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    static void write(Path file, String text) {
        try {
            Files.writeString(file, text, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    static String table(List<Outcome> outcomes) {
        return Stream.concat(Stream.of(HEADER), outcomes.stream().map(Outcome::row)).reduce("", String::concat);
    }

    static double[] all(List<Outcome> outcomes) {
        return outcomes.stream().flatMapToDouble(o -> Arrays.stream(o.sorted())).sorted().toArray();
    }
}
