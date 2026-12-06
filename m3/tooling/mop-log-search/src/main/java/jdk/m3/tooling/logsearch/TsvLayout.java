/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Header-driven mapping of TSV rows (BLLSE rows, lane STATUS / VERIFY_CONTRACT / OUTPUT_CONTRACT,
 * STEPS and any other TSV) to typed fields. Explicit columns win; the free-text classifier fills the rest.
 */
record TsvLayout(int severity, int tool, int rule, int file, int line, int column, int message, int time) {
    private static final List<String> SEVERITY = List.of("severity", "level", "status", "result", "verdict",
            "outcome", "state", "gate", "decision");
    private static final List<String> TOOL = List.of("tool");
    private static final List<String> COMPILERS = List.of("javac", "maven", "gcc", "msvc");
    private static final List<String> RULE = List.of("rule", "rule_id", "check", "code", "category");
    private static final List<String> FILE = List.of("file", "file_path", "filepath", "path", "source");
    private static final List<String> LINE = List.of("line", "line_no", "lineno");
    private static final List<String> COLUMN = List.of("column", "col");
    private static final List<String> MESSAGE = List.of("message", "msg", "detail", "details", "evidence",
            "reason", "note");
    private static final List<String> TIME = List.of("timestamp", "time", "ts", "utc", "started", "start",
            "finished", "end", "date");

    static TsvLayout of(String header) {
        List<String> h = Arrays.stream(header.split("\t", -1)).map(c -> c.strip().toLowerCase(Locale.ROOT))
                .toList();
        return new TsvLayout(idx(h, SEVERITY), idx(h, TOOL), idx(h, RULE), idx(h, FILE), idx(h, LINE),
                idx(h, COLUMN), idx(h, MESSAGE), idx(h, TIME));
    }

    private static int idx(List<String> header, List<String> names) {
        return names.stream().mapToInt(header::indexOf).filter(i -> i >= 0).findFirst().orElse(-1);
    }

    LogRecord record(String row, String kind) {
        String[] c = row.split("\t", -1);
        String msg = col(c, message).isEmpty() ? row.replace('\t', ' ') : col(c, message);
        LogRecord base = LineClassifier.classify(msg, kind);
        boolean whole = col(c, message).isEmpty();
        String sev = Severity.normalize(col(c, severity));
        sev = !sev.isEmpty() ? sev : !base.severity().isEmpty() || whole ? base.severity() : Severity.scan(row);
        String tl = or(col(c, tool), base.tool());
        String rl = or(col(c, rule), base.rule().isEmpty() && compiler(tl) ? Signature.compilerRule(msg) : base.rule());
        long ts = time >= 0 ? Timestamps.find(col(c, time)) : -1;
        return new LogRecord(sev, tl, rl, or(col(c, file), base.file()), num(col(c, line), base.line()),
                num(col(c, column), base.column()), msg, sev.isEmpty() ? base.signature() : Signature.of(msg),
                ts >= 0 ? ts : base.timestamp() >= 0 || whole ? base.timestamp() : Timestamps.find(row));
    }

    private static boolean compiler(String tool) {
        return COMPILERS.contains(tool.toLowerCase(Locale.ROOT));
    }

    private static String col(String[] c, int i) {
        return i >= 0 && i < c.length ? c[i].strip() : "";
    }

    private static String or(String a, String b) {
        return a.isEmpty() ? b : a;
    }

    private static int num(String v, int fallback) {
        return !v.isEmpty() && v.length() <= 9 && v.chars().allMatch(ch -> ch >= '0' && ch <= '9')
                ? Integer.parseInt(v) : fallback;
    }
}
