// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary LL(1) recognition in all four token forms against a bracket counter, the stack and
 *          budget guards, and the complete token cursor of a session
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          GrammarPredictiveParseTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.GrammarPredictiveParseTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LL(1) recognition through all four token-source forms against an independent reference (a
 * depth counter for balanced brackets), the parse-stack and work-budget guards, and the
 * complete token cursor of a grammar session.
 */
class GrammarPredictiveParseTest {
    private static final int OPEN = 1;
    private static final int CLOSE = 2;

    /** S -> ( S ) S | epsilon: the balanced bracket sequences. */
    private static final GrammarSpecification DYCK = GrammarSpecification.compile("dyck", "1",
            List.of(literal("(", OPEN), literal(")", CLOSE)), List.of(), -1,
            List.of(new GrammarSpecification.Production(-1, new int[] {OPEN, -1, CLOSE, -1}),
                    new GrammarSpecification.Production(-1, new int[0])));

    private static StaticGrammarLexicon.Literal literal(String spelling, int tokenId) {
        return new StaticGrammarLexicon.Literal(spelling, tokenId, false);
    }

    /** The reference: never below depth zero, and back at zero at the end. */
    private static boolean balanced(int[] tokens) {
        int depth = 0;
        for (int token : tokens) {
            depth += token == OPEN ? 1 : -1;
            if (depth < 0) return false;
        }
        return depth == 0;
    }

    private static boolean streamed(GrammarSpecification grammar, int[] tokens) {
        int[] next = {0};
        return grammar.accepts(() -> next[0] < tokens.length ? tokens[next[0]++] : 0);
    }

    private static void assertAllForms(boolean expected, int[] tokens) {
        String label = Arrays.toString(tokens);
        assertEquals(expected, DYCK.accepts(tokens), label);
        assertEquals(expected, DYCK.accepts(IntBuffer.wrap(tokens)), label);
        assertEquals(expected, DYCK.accepts(tokens.length, at -> tokens[(int) at]), label);
        assertEquals(expected, streamed(DYCK, tokens), label);
    }

    @Test
    void recognizesExactlyTheBalancedSequences() {
        for (int length = 0; length <= 14; length++) {
            for (int bits = 0; bits < 1 << length; bits++) {
                int[] tokens = new int[length];
                for (int i = 0; i < length; i++) tokens[i] = (bits >>> i & 1) == 0 ? OPEN : CLOSE;
                assertAllForms(balanced(tokens), tokens);
            }
        }
        // Nesting deeper than the parser's initial 16-entry stack.
        int[] deep = new int[80];
        Arrays.fill(deep, 0, 40, OPEN);
        Arrays.fill(deep, 40, 80, CLOSE);
        assertAllForms(true, deep);
        assertAllForms(false, Arrays.copyOf(deep, 79));
        int[] twice = Arrays.copyOf(deep, 160);
        System.arraycopy(deep, 0, twice, 80, 80);
        assertAllForms(true, twice);
    }

    @Test
    void parseStackLimitFailsClosed() {
        // Each open bracket leaves two entries on the stack, so 600,000 pass 1,048,576.
        int[] opens = new int[600_000];
        Arrays.fill(opens, OPEN);
        assertEquals("predictive parse stack limit exceeded", assertThrows(
                IllegalStateException.class, () -> DYCK.accepts(opens)).getMessage());
        assertEquals("predictive parse stack limit exceeded", assertThrows(
                IllegalStateException.class, () -> streamed(DYCK, opens)).getMessage());
        int[] nested = new int[200_000];
        Arrays.fill(nested, 0, 100_000, OPEN);
        Arrays.fill(nested, 100_000, 200_000, CLOSE);
        assertTrue(DYCK.accepts(nested));
        assertTrue(streamed(DYCK, nested));
        assertFalse(DYCK.accepts(Arrays.copyOf(nested, 199_999)));
    }

    @Test
    void workBudgetFailsClosed() {
        // S -> B x 5000, B -> epsilon: 5,001 expansions before the end marker is matched.
        int[] nullables = new int[5_000];
        Arrays.fill(nullables, -2);
        GrammarSpecification spec = GrammarSpecification.compile("nullable", "1",
                List.of(literal("x", 1)), List.of(), -1,
                List.of(new GrammarSpecification.Production(-1, nullables),
                        new GrammarSpecification.Production(-2, new int[0])));
        assertEquals("predictive parse budget exhausted", assertThrows(
                IllegalStateException.class, () -> spec.accepts(new int[0])).getMessage());
        assertEquals("non-consuming syntax expansion budget exceeded", assertThrows(
                IllegalStateException.class, () -> spec.accepts(() -> 0)).getMessage());
        // A token the start symbol cannot predict is refused at the first decision.
        assertFalse(spec.accepts(new int[] {1}));
        assertFalse(spec.accepts(() -> 1));
    }

    private static int[] units(TokenCursor cursor) {
        int[] out = new int[cursor.totalLength()];
        if (out.length == 0) return out;
        cursor.seek(0);
        do {
            for (int i = 0; i < cursor.chunkLength(); i++) {
                out[cursor.offset() + i] = cursor.unit(i);
            }
        } while (cursor.advance());
        return out;
    }

    @Test
    void sessionCursorMatchesPreparedProjection() {
        GrammarSpecification spec = GrammarSpecification.compile("cursor", "1",
                List.of(literal("if", 1), literal("else", 2)),
                List.of(new GrammarSpecification.RegexRule(3, "[a-z]+", 0, 1),
                        new GrammarSpecification.RegexRule(4, "[0-9]+", 0, 0)),
                0, List.of());
        String source = "if abc else 42";
        int[] starts = {0, 3, 7, 12};
        int[] ends = {2, 6, 11, 14};
        byte[] admission = {1, 1, 1, 1};
        TokenCursor session = spec.bind(source).projectCompleteCursor(starts, ends, admission);
        TokenCursor prepared = GrammarTokenProjection.projectPreparedCompleteCursor(spec, source,
                starts, ends, admission);
        // Exact literals win over the identifier rule; the rest are classified by the regexes.
        assertArrayEquals(new int[] {1, 3, 2, 4}, units(session));
        assertArrayEquals(units(session), units(prepared));
        assertTrue(session.stableFactsForMatcher());
        assertTrue(prepared.stableFactsForMatcher());

        String unknown = "if %";
        int[] unknownStarts = {0, 3};
        int[] unknownEnds = {2, 4};
        byte[] both = {1, 1};
        assertEquals("incomplete grammar token at index 1", assertThrows(
                IllegalArgumentException.class, () -> spec.bind(unknown).projectCompleteCursor(
                        unknownStarts, unknownEnds, both)).getMessage());
        assertEquals("incomplete grammar token at index 1", assertThrows(
                IllegalArgumentException.class, () -> GrammarTokenProjection
                        .projectPreparedCompleteCursor(spec, unknown, unknownStarts, unknownEnds,
                                both)).getMessage());
    }
}
