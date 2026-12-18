// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary Each compile limit of a grammar specification refuses the first input past it and
 *          admits one at it
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          GrammarSpecificationLimitsTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.GrammarSpecificationLimitsTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * The documented size limits of {@link GrammarSpecification#compile}: each one refuses the first
 * input past it with its diagnostic and admits an input exactly at it.
 */
class GrammarSpecificationLimitsTest {
    private static StaticGrammarLexicon.Literal literal(String spelling, int tokenId) {
        return new StaticGrammarLexicon.Literal(spelling, tokenId, false);
    }

    private static GrammarSpecification compile(List<StaticGrammarLexicon.Literal> fixed,
            List<GrammarSpecification.RegexRule> regex, int start,
            List<GrammarSpecification.Production> grammar) {
        return GrammarSpecification.compile("limits", "1", fixed, regex, start, grammar);
    }

    private static String refused(Executable call) {
        return assertThrows(IllegalArgumentException.class, call).getMessage();
    }

    @Test
    void ruleAndProductionCounts() {
        GrammarSpecification.RegexRule digit = new GrammarSpecification.RegexRule(1, "[0-9]", 0, 0);
        assertEquals("lexical rule limit exceeded", refused(() -> compile(List.of(),
                Collections.nCopies(32_769, digit), 0, List.of())));
        assertEquals("lexical rule limit exceeded", refused(() -> compile(
                Collections.nCopies(32_769, literal("a", 1)), List.of(), 0, List.of())));
        // At the limit the count is admitted, and the repeated token ID is the error.
        assertEquals("duplicate/invalid lexical token ID 1", refused(() -> compile(List.of(),
                Collections.nCopies(32_768, digit), 0, List.of())));

        List<StaticGrammarLexicon.Literal> a = List.of(literal("a", 1));
        GrammarSpecification.Production once =
                new GrammarSpecification.Production(-1, new int[] {1});
        assertEquals("grammar production limit exceeded", refused(() -> compile(a, List.of(), -1,
                Collections.nCopies(32_769, once))));
        assertEquals("non-LL(1) grammar conflict: -1 / lookahead 1", refused(() -> compile(a,
                List.of(), -1, Collections.nCopies(32_768, once))));
    }

    /** Literals sharing a 2,047-unit prefix, so the trie stays small while the budget fills. */
    private static List<StaticGrammarLexicon.Literal> longLiterals(int count) {
        String prefix = "a".repeat(2_047);
        List<StaticGrammarLexicon.Literal> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            rows.add(literal(prefix + (char) (0x4e00 + i), i + 1));
        }
        return rows;
    }

    @Test
    void fixedLexemeBudget() {
        // 2,049 x 2,048 units is past 4,194,304; 2,048 x 2,048 is exactly the budget.
        assertEquals("fixed-lexeme budget exceeded",
                refused(() -> compile(longLiterals(2_049), List.of(), 0, List.of())));
        GrammarSpecification atLimit = compile(longLiterals(2_048), List.of(), 0, List.of());
        assertEquals(2_048, atLimit.terminalCount());
        String last = "a".repeat(2_047) + (char) (0x4e00 + 2_047);
        assertEquals(2_048, atLimit.bind(last).classify(0, last.length()));
        assertEquals(0, atLimit.bind(last).classify(0, last.length() - 1));
    }

    @Test
    void regexBudgetCountsEveryExpression() {
        // The budget counts expression characters. In COMMENTS mode the padding is ignored, so
        // the 1,048,576-character expression means [0-9]+ and compiles in linear time (a long
        // literal would spend quadratic time in Pattern's Boyer-Moore table).
        String atLimit = "[0-9]+" + " ".repeat(1_048_570);
        int flags = Pattern.COMMENTS;
        assertEquals("regex specification budget exceeded", refused(() -> compile(List.of(),
                List.of(new GrammarSpecification.RegexRule(1, atLimit + " ", flags, 0)), 0,
                List.of())));
        assertEquals("regex specification budget exceeded", refused(() -> compile(List.of(),
                List.of(new GrammarSpecification.RegexRule(1, atLimit, flags, 0),
                        new GrammarSpecification.RegexRule(2, "b", 0, 1)), 0, List.of())));
        GrammarSpecification one = compile(List.of(),
                List.of(new GrammarSpecification.RegexRule(1, atLimit, flags, 0)), 0, List.of());
        assertEquals(1_048_576, atLimit.length());
        assertEquals(1, one.bind("x 2026").classify(2, 6));
        assertEquals(0, one.bind("x 2026").classify(0, 6));
    }

    @Test
    void productionShapeAndRhsBudget() {
        List<StaticGrammarLexicon.Literal> a = List.of(literal("a", 1));
        assertEquals("nonterminal lhs must be negative", refused(() -> compile(a, List.of(), -1,
                List.of(new GrammarSpecification.Production(-1, new int[] {1}),
                        new GrammarSpecification.Production(0, new int[] {1})))));
        int[] half = new int[524_289];
        Arrays.fill(half, 1);
        // The budget is the total over all productions: 2 x 524,289 > 1,048,576.
        assertEquals("grammar RHS limit exceeded", refused(() -> compile(a, List.of(), -1,
                List.of(new GrammarSpecification.Production(-1, half),
                        new GrammarSpecification.Production(-2, half)))));
        int[] full = new int[1_048_576];
        Arrays.fill(full, 1);
        assertEquals(1_048_576, compile(a, List.of(), -1,
                List.of(new GrammarSpecification.Production(-1, full))).rhsSymbolCount());
    }

    @Test
    void productionOfRhsLimitParses() {
        // The parse stack holds all 1,048,576 symbols of the production above its end marker.
        int[] full = new int[1_048_576];
        Arrays.fill(full, 1);
        GrammarSpecification spec = compile(List.of(literal("a", 1)), List.of(), -1,
                List.of(new GrammarSpecification.Production(-1, full)));
        int[] shorter = Arrays.copyOf(full, full.length - 1);
        int[] longer = Arrays.copyOf(full, full.length + 1);
        longer[full.length] = 1;
        for (int[] tokens : new int[][] {full, shorter, longer}) {
            boolean expected = tokens == full;
            assertEquals(expected, spec.accepts(tokens));
            assertEquals(expected, spec.accepts(IntBuffer.wrap(tokens)));
            assertEquals(expected, spec.accepts(tokens.length, at -> tokens[(int) at]));
            int[] next = {0};
            assertEquals(expected, spec.accepts(
                    () -> next[0] < tokens.length ? tokens[next[0]++] : 0));
        }
    }

    @Test
    void blankLanguageOrRevisionIsRefused() {
        assertEquals("language and revision must be nonblank",
                refused(() -> StaticGrammarLexicon.compile(" ", "1", List.of())));
        assertEquals("language and revision must be nonblank", refused(() ->
                GrammarSpecification.compile("limits", "\t", List.of(), List.of(), 0, List.of())));
    }
}
