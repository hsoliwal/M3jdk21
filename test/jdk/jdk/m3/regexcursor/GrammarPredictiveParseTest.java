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

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.lang.reflect.Method;
import java.nio.IntBuffer;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.function.BooleanSupplier;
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

    /** S -> B x count, B -> epsilon. */
    private static GrammarSpecification nullablePrefix(int count) {
        int[] nullables = new int[count];
        Arrays.fill(nullables, -2);
        return GrammarSpecification.compile("prefix", "1", List.of(literal("x", 1)), List.of(),
                -1, List.of(new GrammarSpecification.Production(-1, nullables),
                        new GrammarSpecification.Production(-2, new int[0])));
    }

    /** L -> x L B | epsilon, B -> epsilon: every x leaves one B for the end of the input. */
    private static final GrammarSpecification SUFFIX = GrammarSpecification.compile("suffix",
            "1", List.of(literal("x", 1)), List.of(), -1,
            List.of(new GrammarSpecification.Production(-1, new int[] {1, -1, -2}),
                    new GrammarSpecification.Production(-1, new int[0]),
                    new GrammarSpecification.Production(-2, new int[0])));

    /** S -> A1 | x, A1 -> A2 A2, ..., Ak -> epsilon: 2^(k+1) steps if each A were expanded. */
    private static List<GrammarSpecification.Production> doubling(int levels) {
        List<GrammarSpecification.Production> rows = new ArrayList<>();
        rows.add(new GrammarSpecification.Production(-1, new int[] {-2}));
        rows.add(new GrammarSpecification.Production(-1, new int[] {1}));
        for (int level = 1; level < levels; level++) {
            rows.add(new GrammarSpecification.Production(-1 - level,
                    new int[] {-2 - level, -2 - level}));
        }
        rows.add(new GrammarSpecification.Production(-1 - levels, new int[0]));
        return rows;
    }

    private static final List<String> ACCEPTED = List.of("true", "true", "true", "true");
    private static final List<String> REFUSED = List.of("false", "false", "false", "false");
    private static final List<String> OVER_BUDGET = List.of("predictive parse budget exhausted",
            "predictive parse budget exhausted", "predictive parse budget exhausted",
            "non-consuming syntax expansion budget exceeded");

    private static String outcome(BooleanSupplier parse) {
        try {
            return String.valueOf(parse.getAsBoolean());
        } catch (IllegalStateException e) {
            return e.getMessage();
        }
    }

    /** The result of each of the four token forms, or the message of its refusal. */
    private static List<String> allForms(GrammarSpecification grammar, int[] tokens) {
        return List.of(outcome(() -> grammar.accepts(tokens)),
                outcome(() -> grammar.accepts(IntBuffer.wrap(tokens))),
                outcome(() -> grammar.accepts(tokens.length, at -> tokens[(int) at])),
                outcome(() -> streamed(grammar, tokens)));
    }

    /**
     * A -> A | x, with the syntax image decision (A, x) -> A -> A, which loops without consuming
     * a token. compile refuses the left recursion; compileWithSyntaxImage takes the image.
     */
    private static GrammarSpecification selfLoop() throws Exception {
        List<StaticGrammarLexicon.Literal> fixed = List.of(literal("x", 1));
        List<GrammarSpecification.Production> rows = List.of(
                new GrammarSpecification.Production(-1, new int[] {-1}),
                new GrammarSpecification.Production(-1, new int[] {1}));
        Method fingerprint = GrammarSpecification.class.getDeclaredMethod("fingerprint",
                String.class, List.class, int.class, List.class, int[][].class);
        fingerprint.setAccessible(true);
        String digest = (String) fingerprint.invoke(null,
                StaticGrammarLexicon.compile("loop", "1", fixed).grammarSha256(), List.of(), -1,
                rows, new int[][] {{-1}, {1}});
        byte[] legal = GrammarSpecification.compile("loop", "1", fixed, List.of(), -1,
                List.of(rows.get(1))).syntaxImage();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.write(legal, 0, 8); // magic and version
        out.writeBytes(digest);
        for (int value : new int[] {-1, 1, -1, 1, 1, 1}) out.writeInt(value);
        out.writeLong(1L); // nonterminal 0, lookahead x
        out.writeInt(0); // production 0: A -> A
        byte[] body = bytes.toByteArray();
        byte[] image = Arrays.copyOf(body, body.length + 32);
        byte[] seal = MessageDigest.getInstance("SHA-256").digest(body);
        System.arraycopy(seal, 0, image, body.length, seal.length);
        return GrammarSpecification.compileWithSyntaxImage("loop", "1", fixed, List.of(), -1,
                rows, image);
    }

    @Test
    void workBudgetFailsClosed() throws Exception {
        // S -> B x 5000, B -> epsilon: S ends at the end marker without a token, so the parse
        // pops it in one step instead of 5,001 expansions, and all four forms accept.
        GrammarSpecification spec = nullablePrefix(5_000);
        assertEquals(ACCEPTED, allForms(spec, new int[0]));
        // A token the start symbol cannot predict is refused at the first decision.
        assertFalse(spec.accepts(new int[] {1}));
        assertFalse(spec.accepts(() -> 1));
        // A run that cannot end meets the budget: 2 entries + 2 right-hand side units, so
        // each form refuses it at its fifth step.
        assertEquals(OVER_BUDGET, allForms(selfLoop(), new int[] {1}));
    }

    @Test
    void allFormsAcceptRunsThatEnd() {
        // On the empty input, S -> B x count ends at the end marker; after count tokens x,
        // L -> x L B leaves count + 1 entries B that each end there. Each form accepts both
        // runs at every count, also where one form refused them before.
        for (int count : new int[] {63, 64, 4_094, 4_095, 4_096, 4_097, 100_000}) {
            assertEquals(ACCEPTED, allForms(nullablePrefix(count), new int[0]), "prefix " + count);
        }
        for (int count : new int[] {4_094, 4_095, 4_096, 4_097, 100_000, 1_000_000}) {
            int[] xs = new int[count];
            Arrays.fill(xs, 1);
            assertEquals(ACCEPTED, allForms(SUFFIX, xs), "suffix " + count);
        }
    }

    @Test
    void exponentialRunsEndInFewSteps() throws Exception {
        // A1 ends at the end marker without a token, so its 2^(k+1) steps of expansion are
        // one step, in a compiled table, a syntax image and a grammar image alike.
        StaticGrammarLexicon.Literal x = literal("x", 1);
        for (int levels : new int[] {20, 40, 60}) {
            List<GrammarSpecification.Production> rows = doubling(levels);
            GrammarSpecification compiled = GrammarSpecification.compile("doubling", "1",
                    List.of(x), List.of(), -1, rows);
            byte[] image = compiled.image();
            String sha256 = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(image));
            for (GrammarSpecification grammar : List.of(compiled,
                    GrammarSpecification.compileWithSyntaxImage("doubling", "1", List.of(x),
                            List.of(), -1, rows, compiled.syntaxImage()),
                    GrammarSpecification.fromImage(image, sha256))) {
                assertEquals(ACCEPTED, allForms(grammar, new int[0]), "empty " + levels);
                assertEquals(ACCEPTED, allForms(grammar, new int[] {1}), "x " + levels);
                assertEquals(REFUSED, allForms(grammar, new int[] {1, 1}), "x x " + levels);
            }
        }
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
