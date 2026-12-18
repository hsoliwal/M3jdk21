// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary The literal lexicon agrees with a reference lookup, with its refusals, contextual
 *          metadata and boundaries
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          StaticGrammarLexiconProof.java StaticGrammarLexiconTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.StaticGrammarLexiconTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Maven/JUnit entry for the same source-sealed Java21 differential contract. */
class StaticGrammarLexiconTest {
    @Test
    void deterministicJava21DifferentialAndRefusals() {
        assertTrue(StaticGrammarLexiconProof.check(25_000) >= 50_000);
    }

    @Test
    void contextualMetadataAndBoundaries() {
        StaticGrammarLexicon grammar = StaticGrammarLexicon.compile("java", "21",
                List.of(new StaticGrammarLexicon.Literal("for", 10, false),
                        new StaticGrammarLexicon.Literal("record", 11, true)));
        assertEquals(10, grammar.exact("for", 0, 3));
        assertEquals(-1, grammar.exact("formal", 0, 6));
        assertFalse(grammar.contextual(10));
        assertTrue(grammar.contextual(11));
    }
}
