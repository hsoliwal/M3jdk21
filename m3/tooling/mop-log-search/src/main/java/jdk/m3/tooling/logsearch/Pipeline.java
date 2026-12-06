/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Splunk-like pipeline: {@code [search] <lucene query> [| <command> args] [| head N]}. Commands:
 * {@code stats count [dc(f)] [by f1[,f2]]}, {@code top [N] f[,f2]}, {@code rare [N] f[,f2]},
 * {@code timechart span=<n>(s|m|h|d) [field=time|timestamp|mtime] [by f]}, {@code transaction f},
 * {@code count}. Without a command the hits are listed in (path, line_no) order.
 *
 * @param query   Lucene query (StandardQueryParser syntax; default field {@code raw}, default AND)
 * @param command lower-case command, or {@code search}
 * @param args    command arguments split on blanks and commas
 * @param head    row limit (0 = command default)
 */
record Pipeline(String query, String command, List<String> args, int head) {
    private static final Pattern BAR = Pattern.compile("\\|(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");
    private static final Pattern ARGS = Pattern.compile("[\\s,]+");

    static Pipeline parse(String text) {
        List<String> parts = Arrays.stream(BAR.split(text)).map(String::strip).toList();
        String q = parts.get(0).startsWith("search ") ? parts.get(0).substring(7).strip() : parts.get(0);
        List<List<String>> cmds = parts.stream().skip(1).map(p -> List.of(ARGS.split(p))).toList();
        int head = cmds.stream().filter(c -> "head".equalsIgnoreCase(c.get(0)))
                .mapToInt(c -> c.size() > 1 ? Integer.parseInt(c.get(1)) : 10).findFirst().orElse(0);
        Optional<List<String>> main = cmds.stream().filter(c -> !"head".equalsIgnoreCase(c.get(0))).findFirst();
        return new Pipeline(q, main.map(c -> c.get(0).toLowerCase(Locale.ROOT)).orElse("search"),
                main.map(c -> c.subList(1, c.size())).orElse(List.of()), head);
    }

    /** Fields after {@code by}. */
    List<String> byFields() {
        int i = args.indexOf("by");
        return i < 0 ? List.of() : args.subList(i + 1, args.size());
    }

    /** {@code key=value} argument. */
    String option(String key, String fallback) {
        return args.stream().filter(a -> a.startsWith(key + "=")).map(a -> a.substring(key.length() + 1))
                .findFirst().orElse(fallback);
    }

    /** Leading numeric argument (top/rare limit), else {@code fallback}. */
    int limit(int fallback) {
        return args.stream().findFirst().filter(a -> a.matches("\\d+")).map(Integer::parseInt)
                .or(() -> Optional.of(option("limit", "")).filter(v -> !v.isEmpty()).map(Integer::parseInt))
                .orElse(fallback);
    }

    /** Non-option, non-numeric arguments (the fields of top/rare/transaction). */
    List<String> fields() {
        return args.stream().filter(a -> !a.contains("=") && !a.matches("\\d+")).toList();
    }

    /** {@code dc(field)} argument of stats, or empty. */
    String distinct() {
        return args.stream().filter(a -> a.startsWith("dc(") && a.endsWith(")"))
                .map(a -> a.substring(3, a.length() - 1)).findFirst().orElse("");
    }

    static long spanMillis(String span) {
        long n = Long.parseLong(span.substring(0, span.length() - 1));
        return n * switch (span.charAt(span.length() - 1)) {
            case 's' -> 1_000L;
            case 'm' -> 60_000L;
            case 'h' -> 3_600_000L;
            case 'd' -> 86_400_000L;
            default -> throw new IllegalArgumentException("span unit s|m|h|d: " + span);
        };
    }
}
