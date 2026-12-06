// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * BLLSE: extracts structured diagnostics from build and linter logs with regular expressions only (CPU tier 1, no
 * model). Each line is trimmed, stripped of ANSI colour escapes, and given to the {@link LogDialect dialects} in
 * order; the first full match becomes one {@link BuildIssue}. Lines no dialect matches are skipped.
 *
 * <p>Command line: {@code BuildLogExtractor <out.tsv> [--dedup] <log>...}. Logs are read in sorted name order and
 * recorded under their names exactly as given; records keep log line order; the output is UTF-8 TSV with
 * {@link BuildIssue#HEADER}.
 */
public final class BuildLogExtractor {
    private static final Pattern ANSI = Pattern.compile("\u001B\\[[0-9;]*[A-Za-z]");
    private final List<LogDialect> dialects;

    /** An extractor over every dialect, in declaration order. */
    public BuildLogExtractor() {
        this(List.of(LogDialect.values()));
    }

    /**
     * An extractor over chosen dialects.
     *
     * @param dialects the dialects, in matching order
     */
    public BuildLogExtractor(List<LogDialect> dialects) {
        this.dialects = List.copyOf(dialects);
    }

    /**
     * Extracts every diagnostic of one log text.
     *
     * @param log  the log name to record
     * @param text the log content
     * @return the records in line order
     */
    public List<BuildIssue> extract(String log, String text) {
        return text.lines().map(BuildLogExtractor::clean).flatMap(l -> parse(log, l).stream()).toList();
    }

    /**
     * Reads a log file as UTF-8 (malformed bytes replaced) and extracts its diagnostics.
     *
     * @param log the log file; its string form is recorded as the log name
     * @return the records in line order
     * @throws UncheckedIOException if the file cannot be read
     */
    public List<BuildIssue> extract(Path log) {
        return extract(log.toString(), read(log));
    }

    /**
     * Parses one cleaned line with the first matching dialect.
     *
     * @param log  the log name to record
     * @param line the cleaned line
     * @return the record, if any dialect matches
     */
    public Optional<BuildIssue> parse(String log, String line) {
        return dialects.stream().map(d -> d.parse(log, line)).flatMap(Optional::stream).findFirst();
    }

    /**
     * Removes duplicate records by {@link BuildIssue#dedupKey()}, keeping the first of each.
     *
     * @param issues the records in order
     * @return the unique records in first-seen order
     */
    public static List<BuildIssue> dedup(List<BuildIssue> issues) {
        LinkedHashMap<String, BuildIssue> unique = new LinkedHashMap<>();
        issues.forEach(i -> unique.putIfAbsent(i.dedupKey(), i));
        return List.copyOf(unique.values());
    }

    /**
     * Command-line entry point.
     *
     * @param args {@code <out.tsv> [--dedup] <log>...}
     */
    public static void main(String[] args) {
        boolean dedup = Arrays.asList(args).contains("--dedup");
        List<String> logs = Arrays.stream(args).skip(1).filter(a -> !a.equals("--dedup")).sorted().toList();
        BuildLogExtractor extractor = new BuildLogExtractor();
        List<BuildIssue> all = logs.stream().map(name -> extractor.extract(name, read(Path.of(name))))
                .flatMap(List::stream).toList();
        List<BuildIssue> issues = dedup ? dedup(all) : all;
        Tsv.write(Path.of(args[0]), BuildIssue.HEADER, issues.stream().map(BuildIssue::toTsv).toList());
        System.out.println("BLLSE logs=" + logs.size() + " issues=" + issues.size() + " errors="
                + count(issues, Severity.ERROR) + " warnings=" + count(issues, Severity.WARNING));
    }

    private static long count(List<BuildIssue> issues, Severity severity) {
        return issues.stream().filter(i -> i.severity() == severity).count();
    }

    private static String read(Path log) {
        try {
            return new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(log.toString(), e);
        }
    }

    private static String clean(String line) {
        return ANSI.matcher(line).replaceAll("").strip();
    }
}
