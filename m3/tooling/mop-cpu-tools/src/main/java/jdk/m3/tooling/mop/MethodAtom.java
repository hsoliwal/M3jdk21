// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.Comparator;

/**
 * One method atom (a method or constructor declaration) with its four fingerprint planes. See
 * {@link JavacAtomScanner} for the exact plane definitions.
 *
 * @param path      the repository-relative file path with {@code /} separators
 * @param symbol    {@code Owner.Nested#name(ParamType,...)}; anonymous owners appear as {@code <anon>}
 * @param line      the 1-based first line of the declaration
 * @param endLine   the 1-based last line of the declaration
 * @param tokens    the number of LOGIC tokens
 * @param exact     SHA-256 of the declaration's source text, CRLF read as LF
 * @param logic     SHA-256 of the normalized logic tokens
 * @param structure SHA-256 of the node kinds
 * @param simhash   SimHash-64 of the logic tokens, 16 hexadecimal digits
 */
public record MethodAtom(String path, String symbol, int line, int endLine, int tokens, String exact, String logic,
        String structure, String simhash) {
    /** The TSV header matching {@link #toTsv()}. */
    public static final String HEADER = "path\tsymbol\tline\tend_line\ttokens\texact\tlogic\tstructure\tsimhash";

    /** Report order: path by bytes, then line, end line and symbol. */
    public static final Comparator<MethodAtom> ORDER = Comparator.comparing(MethodAtom::path, SourceManifest.BYTE_ORDER)
            .thenComparingInt(MethodAtom::line).thenComparingInt(MethodAtom::endLine)
            .thenComparing(MethodAtom::symbol);

    /**
     * Renders the atom as one TSV row.
     *
     * @return the row without a line end
     */
    public String toTsv() {
        return Tsv.row(path, Tsv.cell(symbol), line, endLine, tokens, exact, logic, structure, simhash);
    }

    /**
     * Parses a row written by {@link #toTsv()}.
     *
     * @param cells the nine cells
     * @return the atom
     */
    public static MethodAtom of(String[] cells) {
        return new MethodAtom(cells[0], cells[1], Integer.parseInt(cells[2]), Integer.parseInt(cells[3]),
                Integer.parseInt(cells[4]), cells[5], cells[6], cells[7], cells[8]);
    }

    /**
     * The value of one plane.
     *
     * @param plane the plane
     * @return the plane's hash
     */
    public String plane(Plane plane) {
        return switch (plane) {
            case EXACT -> exact;
            case LOGIC -> logic;
            case STRUCTURE -> structure;
            case SIMHASH -> simhash;
        };
    }

    /** The four fingerprint planes, from strictest to loosest. */
    public enum Plane {
        /** Identical source text. */
        EXACT,
        /** Identical logic up to local renaming and literal values. */
        LOGIC,
        /** Identical tree shape. */
        STRUCTURE,
        /** Identical SimHash-64 (near-duplicate candidates; never a proof of equivalence). */
        SIMHASH
    }
}
