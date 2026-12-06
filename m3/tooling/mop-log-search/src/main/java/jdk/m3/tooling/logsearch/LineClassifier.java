/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BLLSE-style line structure extraction (Tier-1 regex, cheap substring prefilters first): javac,
 * Maven compiler and goal failures, gcc/clang, MSVC compiler and linker, Checkstyle, HotSpot hs_err
 * headers, Java exceptions and Surefire summaries. Lines without structure keep only a scanned severity.
 */
final class LineClassifier {
    private static final Pattern JAVAC = Pattern.compile("^(.+?\\.java):(\\d+): (error|warning): (.*)$");
    private static final Pattern MVN_JAVA = Pattern.compile(
            "^\\[(ERROR|WARNING|WARN)\\] (.+?\\.java):\\[(\\d+),(\\d+)\\] (.*)$");
    private static final Pattern MVN_GOAL = Pattern.compile("^\\[ERROR\\] Failed to execute goal "
            + "([\\w.\\-]+):([\\w.\\-]+)(?::[\\w.\\-]+)?:([\\w.\\-]+) \\(([^)]*)\\)(?: on project ([\\w.\\-]+))?: (.*)$");
    private static final Pattern MVN = Pattern.compile("^\\[(ERROR|WARNING|WARN|INFO)\\]\\s*(.*)$");
    private static final Pattern GCC = Pattern.compile("^(.+?\\.(?:c|cc|cpp|cxx|h|hh|hpp|m|mm|s|S)):(\\d+):"
            + "(\\d+): (fatal error|error|warning|note): (.*?)(?: \\[(-W[^\\]]+)\\])?$");
    private static final Pattern MSVC = Pattern.compile("^(.+?\\.(?:c|cc|cpp|cxx|h|hh|hpp))\\((\\d+)(?:,(\\d+))?\\)"
            + "\\s*: (fatal error|error|warning) ([A-Z]+\\d+): (.*)$");
    private static final Pattern LINK =
            Pattern.compile("^(.*?) ?: (fatal error|error|warning) ((?:LNK|LIB|CVT|D)\\d{4}): (.*)$");
    private static final Pattern CHECKSTYLE =
            Pattern.compile("^\\[(WARN|ERROR)\\] (.+?):(\\d+)(?::(\\d+))?: (.*) \\[(\\w+)\\]$");
    private static final Pattern EXCEPTION = Pattern.compile("^(?:Exception in thread \"[^\"]*\" |Caused by: )?"
            + "((?:[a-zA-Z_$][\\w$]*\\.)+[A-Z][\\w$]*(?:Exception|Error|Throwable))(?::\\s?(.*))?$");
    private static final Pattern SUREFIRE =
            Pattern.compile("Tests run: (\\d+), Failures: (\\d+), Errors: (\\d+), Skipped: (\\d+)");

    private LineClassifier() {
    }

    static LogRecord classify(String rawLine, String kind) {
        String s = rawLine.strip();
        LogRecord r = structured(s, kind).orElse(LogRecord.EMPTY);
        r = r.severity().isEmpty() ? r.withSeverity(Severity.scan(s)) : r;
        r = r.message().isEmpty() ? r.withMessage(s, r.severity().isEmpty() ? "" : Signature.of(s)) : r;
        long ts = Timestamps.find(s);
        return ts >= 0 ? r.withTimestamp(ts) : r;
    }

    private static Optional<LogRecord> structured(String s, String kind) {
        return javac(s).or(() -> maven(s)).or(() -> gcc(s)).or(() -> msvc(s))
                .or(() -> HsErr.parse(s, kind)).or(() -> exception(s)).or(() -> surefire(s));
    }

    private static Optional<LogRecord> javac(String s) {
        Matcher m = s.contains(".java:") ? JAVAC.matcher(s) : null;
        return m != null && m.matches() ? Optional.of(diag(m.group(3), "javac", Signature.compilerRule(m.group(4)),
                m.group(1), m.group(2), "", m.group(4))) : Optional.empty();
    }

    private static Optional<LogRecord> maven(String s) {
        return !s.startsWith("[") ? Optional.empty()
                : find(MVN_JAVA, s).map(m -> diag(m.group(1), "maven", Signature.compilerRule(m.group(5)),
                        m.group(2), m.group(3), m.group(4), m.group(5)))
                .or(() -> find(CHECKSTYLE, s).map(m -> diag(m.group(1), "checkstyle", m.group(6), m.group(2),
                        m.group(3), m.group(4) == null ? "" : m.group(4), m.group(5))))
                .or(() -> find(MVN_GOAL, s).map(m -> diag("ERROR", "maven", m.group(2) + ":" + m.group(3),
                        m.group(5) == null ? "" : m.group(5), "", "", m.group(6))))
                .or(() -> find(MVN, s).map(m -> diag(m.group(1), "maven", "", "", "", "", m.group(2))));
    }

    private static Optional<LogRecord> gcc(String s) {
        return !(s.contains(": error") || s.contains(": warning") || s.contains(": note")
                || s.contains(": fatal error")) ? Optional.empty()
                : find(GCC, s).map(m -> diag(m.group(4), "gcc",
                        m.group(6) != null ? m.group(6) : Signature.compilerRule(m.group(5)),
                        m.group(1), m.group(2), m.group(3), m.group(5)));
    }

    private static Optional<LogRecord> msvc(String s) {
        return !(s.contains(": error ") || s.contains(": warning ") || s.contains(": fatal error "))
                ? Optional.empty()
                : find(MSVC, s).map(m -> diag(m.group(4), "msvc", m.group(5), m.group(1), m.group(2),
                        m.group(3) == null ? "" : m.group(3), m.group(6)))
                .or(() -> find(LINK, s).map(m -> diag(m.group(2), "msvc-link", m.group(3), m.group(1), "",
                        "", m.group(4))));
    }

    private static Optional<LogRecord> exception(String s) {
        return !(s.contains("Exception") || s.contains("Error") || s.contains("Throwable")) ? Optional.empty()
                : find(EXCEPTION, s).map(m -> diag("ERROR", "java", m.group(1), "", "", "",
                        m.group(2) == null ? m.group(1) : m.group(1) + ": " + m.group(2)));
    }

    private static Optional<LogRecord> surefire(String s) {
        Matcher m = s.contains("Tests run: ") ? SUREFIRE.matcher(s) : null;
        return m != null && m.find() ? Optional.of(diag(
                Long.parseLong(m.group(2)) + Long.parseLong(m.group(3)) > 0 ? "FAIL" : "PASS",
                "surefire", "TESTS_RUN", "", "", "", s)) : Optional.empty();
    }

    static Optional<Matcher> find(Pattern p, String s) {
        Matcher m = p.matcher(s);
        return m.matches() ? Optional.of(m) : Optional.empty();
    }

    static LogRecord diag(String level, String tool, String rule, String file, String line, String col,
                          String message) {
        return new LogRecord(Severity.normalize(level), tool, rule, file, num(line), num(col), message,
                Signature.of(message), -1);
    }

    private static int num(String v) {
        return v.isEmpty() || v.length() > 9 ? -1 : Integer.parseInt(v);
    }
}
