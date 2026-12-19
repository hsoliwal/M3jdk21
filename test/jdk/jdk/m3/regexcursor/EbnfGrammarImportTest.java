// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary EBNF import: quoted escapes, the language of an imported grammar against
 *          java.util.regex, bad input and limits
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          EbnfGrammarImportTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.EbnfGrammarImportTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * {@link EbnfGrammar#normalize}: quoted-terminal escapes, the language of an imported grammar
 * against the equivalent java.util.regex pattern, and the diagnostics for bad input and limits.
 */
class EbnfGrammarImportTest {
    private static String refused(Executable call) {
        return assertThrows(IllegalArgumentException.class, call).getMessage();
    }

    @Test
    void quotedTerminalEscapes() {
        // The EBNF text is: s = '\\' , '\'' , "\"" , '\n' , '\r' , '\t' ;
        String ebnf = "s = '\\\\' , '\\'' , \"\\\"\" , '\\n' , '\\r' , '\\t' ;";
        Map<String, Integer> terminals =
                Map.of("\\", 1, "'", 2, "\"", 3, "\n", 4, "\r", 5, "\t", 6);
        EbnfGrammar.Normalized normalized = EbnfGrammar.normalize(ebnf, "s", terminals);
        assertEquals(Map.of("s", -1), normalized.nonterminals());
        assertEquals(1, normalized.productions().size());
        assertEquals(-1, normalized.productions().get(0).lhs());
        assertArrayEquals(new int[] {1, 2, 3, 4, 5, 6}, normalized.productions().get(0).rhs());
        assertEquals("unknown quoted escape q at UTF-16 offset 7",
                refused(() -> EbnfGrammar.normalize("s = '\\q' ;", "s", terminals)));
    }

    @Test
    void importedLanguageMatchesItsRegex() {
        // Grouping, alternation, repetition, an escaped optional terminal and a postfix "+".
        String ebnf = "s = \"a\" , { \"b\" | \"c\" } , [ '\\n' ] , \"a\"+ ;";
        Map<String, Integer> terminals = Map.of("a", 1, "b", 2, "c", 3, "\n", 4);
        EbnfGrammar.Normalized normalized = EbnfGrammar.normalize(ebnf, "s", terminals);
        GrammarSpecification spec = GrammarSpecification.compile("ebnf", "1", List.of(
                new StaticGrammarLexicon.Literal("a", 1, false),
                new StaticGrammarLexicon.Literal("b", 2, false),
                new StaticGrammarLexicon.Literal("c", 3, false),
                new StaticGrammarLexicon.Literal("\n", 4, false)), List.of(),
                normalized.startSymbol(), normalized.productions());
        // Token IDs 1..4 are written as the letters a, b, c, n for the reference pattern.
        Pattern reference = Pattern.compile("a[bc]*n?a+");
        String letters = "abcn";
        int checked = 0;
        for (int length = 0; length <= 7; length++) {
            int combinations = 1 << (2 * length);
            for (int code = 0; code < combinations; code++) {
                int[] tokens = new int[length];
                StringBuilder word = new StringBuilder(length);
                for (int i = 0; i < length; i++) {
                    int symbol = code >>> (2 * i) & 3;
                    tokens[i] = symbol + 1;
                    word.append(letters.charAt(symbol));
                }
                assertEquals(reference.matcher(word).matches(), spec.accepts(tokens),
                        word.toString());
                checked++;
            }
        }
        assertEquals(21_845, checked);
    }

    @Test
    void badInputAndLimits() {
        Map<String, Integer> a = Map.of("a", 1);
        assertEquals("EBNF source limit exceeded",
                refused(() -> EbnfGrammar.normalize("s".repeat(1_048_577), "s", a)));
        assertEquals("invalid terminal mapping =1",
                refused(() -> EbnfGrammar.normalize("s = a ;", "s", Map.of("", 1))));
        assertEquals("invalid terminal mapping a=0",
                refused(() -> EbnfGrammar.normalize("s = a ;", "s", Map.of("a", 0))));
        assertEquals("name is both terminal and rule: a",
                refused(() -> EbnfGrammar.normalize("a = b ;", "a", Map.of("a", 1, "b", 2))));

        // One production per alternative: 32,768 are admitted, the next is refused.
        StringBuilder atLimit = new StringBuilder("s = a");
        for (int i = 1; i < 32_768; i++) atLimit.append(" | a");
        String admitted = atLimit + " ;";
        String refusedSource = atLimit + " | a ;";
        assertEquals(32_768, EbnfGrammar.normalize(admitted, "s", a).productions().size());
        assertEquals("EBNF production limit exceeded",
                refused(() -> EbnfGrammar.normalize(refusedSource, "s", a)));
    }
}
