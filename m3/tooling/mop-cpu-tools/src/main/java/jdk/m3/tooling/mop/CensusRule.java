// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

/**
 * One row of a census rule table: a hand-rolled idiom, the regular expression that finds it, and the canonical JDK
 * candidate it may be replaced with together with the contract caveat of that replacement. The table is TSV with the
 * header {@code id, category, name, regex, canonical_candidate, contract_caveat}.
 *
 * <p>Expressions are {@link java.util.regex} syntax compiled with {@link Pattern#UNICODE_CHARACTER_CLASS}, which
 * mirrors ripgrep's PCRE2 mode (UTF and UCP on): {@code \w}, {@code \s}, {@code \d} and {@code \b} are Unicode-aware.
 * The rules shipped with this tool are written in the common subset of PCRE2 and {@code java.util.regex}
 * (back-references, lazy and bounded quantifiers, character classes), so the same text runs unchanged in both.
 *
 * @param id                 the stable rule identifier, for example {@code B01}
 * @param category           the idiom family, for example {@code bit-mask}
 * @param name               the idiom name
 * @param pattern            the compiled expression, applied to whole files (matches may span lines)
 * @param canonicalCandidate the canonical replacement candidate
 * @param contractCaveat     where the candidate's contract differs from the idiom
 */
public record CensusRule(String id, String category, String name, Pattern pattern, String canonicalCandidate,
        String contractCaveat) {
    /** The bundled rule table, as a class-path resource next to this class. */
    public static final String DEFAULT_TABLE = "RULES.tsv";

    /**
     * Builds a rule from one table record.
     *
     * @param cells the six cells
     * @param flags the {@link Pattern} flags to compile with
     * @return the rule
     */
    public static CensusRule of(String[] cells, int flags) {
        return new CensusRule(cells[0], cells[1], cells[2], Pattern.compile(cells[3], flags), cells[4], cells[5]);
    }

    /**
     * Loads a rule table file.
     *
     * @param table the TSV file
     * @param flags the {@link Pattern} flags to compile with
     * @return the rules in table order
     */
    public static List<CensusRule> load(Path table, int flags) {
        return Tsv.records(table).stream().map(c -> of(c, flags)).toList();
    }

    /**
     * Loads the bundled rule table with Unicode-aware classes.
     *
     * @return the rules in table order
     * @throws UncheckedIOException if the resource cannot be read
     */
    public static List<CensusRule> defaults() {
        try (InputStream in = CensusRule.class.getResourceAsStream(DEFAULT_TABLE)) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return Tsv.records(text.lines()).stream().map(c -> of(c, Pattern.UNICODE_CHARACTER_CLASS)).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(DEFAULT_TABLE, e);
        }
    }
}
