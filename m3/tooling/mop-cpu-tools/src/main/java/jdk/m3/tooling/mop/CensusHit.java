// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.Comparator;

/**
 * One source line covered by a match of one census rule, the unit ripgrep counts with {@code -U -n}: a match that
 * spans three lines yields three hits, and two matches on one line yield one.
 *
 * @param rule  the rule identifier
 * @param owner the owner of the file
 * @param path  the repository-relative path with {@code /} separators
 * @param line  the 1-based line
 */
public record CensusHit(String rule, String owner, String path, int line) {
    /** The TSV header matching {@link #toTsv()}. */
    public static final String HEADER = "rule\towner\tpath\tline";

    /** Report order: rule, then path, then line. */
    public static final Comparator<CensusHit> ORDER = Comparator.comparing(CensusHit::rule)
            .thenComparing(CensusHit::path).thenComparingInt(CensusHit::line);

    /**
     * Renders the hit as one TSV row.
     *
     * @return the row without a line end
     */
    public String toTsv() {
        return Tsv.row(rule, owner, path, line);
    }
}
