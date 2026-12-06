/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Severity normalization. Free text is scanned for upper-case markers (and lower-case {@code error:} /
 * {@code warning:} compiler prefixes); the highest-ranked marker wins. A marker followed by {@code =0}
 * or {@code : 0} is a zero count, not an event.
 */
final class Severity {
    static final List<String> RANK =
            List.of("FATAL", "ERROR", "FAIL", "HOLD", "BLOCKED", "WARNING", "PASS", "INFO", "NOTE");
    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("FATAL", "FATAL"), Map.entry("FATAL ERROR", "FATAL"), Map.entry("ERROR", "ERROR"),
            Map.entry("ERR", "ERROR"), Map.entry("FAIL", "FAIL"), Map.entry("FAILED", "FAIL"),
            Map.entry("FAILURE", "FAIL"), Map.entry("HOLD", "HOLD"), Map.entry("HELD", "HOLD"),
            Map.entry("BLOCKED", "BLOCKED"), Map.entry("WARN", "WARNING"), Map.entry("WARNING", "WARNING"),
            Map.entry("PASS", "PASS"), Map.entry("PASSED", "PASS"), Map.entry("INFO", "INFO"),
            Map.entry("NOTE", "NOTE"));
    private static final Pattern MARK = Pattern.compile(
            "\\b(FATAL|ERROR|FAIL|FAILED|FAILURE|HOLD|BLOCKED|WARN|WARNING|PASS|PASSED|INFO)\\b(?!\\s*[=:]\\s*0\\b)"
                    + "|\\b([Ee]rror|warning)(?=:)");

    private static final Pattern TOKEN_END = Pattern.compile("[\\s,;:()\\[\\]]+");
    private static final List<String> HINTS =
            List.of("FATAL", "ERROR", "FAIL", "HOLD", "BLOCKED", "WARN", "PASS", "INFO", "rror:", "warning:");

    private Severity() {
    }

    /** Normalizes a column value or keyword (first token, upper-cased); empty when not a severity. */
    static String normalize(String value) {
        String v = value.strip().toUpperCase(Locale.ROOT);
        String first = TOKEN_END.split(v, 2)[0];
        return ALIASES.getOrDefault(v, ALIASES.getOrDefault(first, ""));
    }

    /** Highest-ranked marker in free text; empty when none. */
    static String scan(String line) {
        if (HINTS.stream().noneMatch(line::contains)) {
            return "";
        }
        Matcher m = MARK.matcher(line);
        return m.results().map(r -> normalize(r.group(1) != null ? r.group(1) : r.group(2)))
                .min((a, b) -> Integer.compare(RANK.indexOf(a), RANK.indexOf(b))).orElse("");
    }
}
