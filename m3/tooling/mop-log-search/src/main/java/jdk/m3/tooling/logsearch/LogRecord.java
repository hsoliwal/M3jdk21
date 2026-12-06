/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

/**
 * One indexed event: a log line, a TSV row or a Markdown line, with the structured fields the
 * {@link LineClassifier} or {@link TsvLayout} extracted. Absent strings are empty, absent numbers -1.
 *
 * @param severity  normalized severity (FATAL, ERROR, FAIL, HOLD, BLOCKED, WARNING, PASS, INFO, NOTE)
 * @param tool      producer (javac, maven, gcc, msvc, checkstyle, hotspot, java, surefire, or a TSV value)
 * @param rule      rule or category (javac message key, -W flag, MSVC code, hs_err category, exception class)
 * @param file      diagnostic file
 * @param line      diagnostic line
 * @param column    diagnostic column
 * @param message   diagnostic message (the whole line when no structure was found)
 * @param signature normalized message (paths, quoted text, numbers and hex masked) for grouping
 * @param timestamp epoch milliseconds parsed from the line
 */
record LogRecord(String severity, String tool, String rule, String file, int line, int column,
                 String message, String signature, long timestamp) {

    static final LogRecord EMPTY = new LogRecord("", "", "", "", -1, -1, "", "", -1);

    LogRecord withSeverity(String s) {
        return new LogRecord(s, tool, rule, file, line, column, message, signature, timestamp);
    }

    LogRecord withTimestamp(long t) {
        return new LogRecord(severity, tool, rule, file, line, column, message, signature, t);
    }

    LogRecord withMessage(String m, String sig) {
        return new LogRecord(severity, tool, rule, file, line, column, m, sig, timestamp);
    }
}
