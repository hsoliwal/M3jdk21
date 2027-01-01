// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

/**
 * One structured build-log diagnostic (BLLSE record).
 *
 * @param log      the log the diagnostic was read from, as named by the caller
 * @param severity the severity the tool printed
 * @param tool     the tool dialect that matched, for example {@code javac}, {@code maven}, {@code gcc}
 * @param file     the file the tool named, as printed; empty for location-less diagnostics
 * @param line     the 1-based line, or 0 when the tool printed none
 * @param column   the 1-based column, or 0 when the tool printed none
 * @param rule     the tool's rule identifier, or a deterministic identifier derived from the message head
 * @param message  the message text, without the location prefix
 */
public record BuildIssue(String log, Severity severity, String tool, String file, int line, int column, String rule,
        String message) {
    /** The TSV header matching {@link #toTsv()}. */
    public static final String HEADER = "log\tseverity\ttool\tfile\tline\tcolumn\trule\tmessage";

    /**
     * Tells whether the tool printed a source location.
     *
     * @return true when a line number is present
     */
    public boolean located() {
        return line > 0;
    }

    /**
     * The deduplication identity. Located diagnostics are identified by {@code (file, line, rule)}; location-less ones
     * have no position, so they are identified by {@code (log, rule, message)} instead and are never merged with each
     * other merely because both lack a position.
     *
     * @return the identity text
     */
    public String dedupKey() {
        return located() ? String.join("\u0000", file, Integer.toString(line), rule)
                : String.join("\u0000", "", log, rule, message);
    }

    /**
     * Renders the record as one TSV row; absent line and column are empty cells.
     *
     * @return the row without a line end
     */
    public String toTsv() {
        return Tsv.row(Tsv.cell(log), severity, tool, Tsv.cell(file), position(line), position(column),
                Tsv.cell(rule), Tsv.cell(message));
    }

    private static String position(int value) {
        return value > 0 ? Integer.toString(value) : "";
    }
}
