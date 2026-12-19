// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary A long production that repeats two nullable nonterminals, predicted for each of
 *          many lookaheads, is prepared with at most one table lookup per distinct nonterminal
 *          of the production of each decision, by compile, a syntax image and a grammar image
 * @comment The agent sends the table lookups of GrammarSpecification to binarySearch below,
 *          which counts them; it is in the unnamed package, so it is compiled without the
 *          patch. The bootlib library makes jtreg put JUnit on the boot class path, where the
 *          classes of a JDK module can use it.
 * @library /test/lib /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open java.instrument
 * @compile GrammarTableLookupAgent.java
 * @run driver jdk.test.lib.util.JavaAgentBuilder GrammarTableLookupAgent
 *          GrammarTableLookupAgent.jar
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          GrammarLongNullableProductionTest.java
 * @run junit/othervm -javaagent:GrammarTableLookupAgent.jar
 *          --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.GrammarLongNullableProductionTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;

/**
 * S -> A T, T -> x1 | ... | xk, A -> (B C)^n, B -> epsilon, C -> epsilon. A is predicted for
 * each of the k terminals, and every one of those decisions vanishes. Looking up each of the 2n
 * symbols of A once per decision takes k * 2n table lookups, about 10^8 here. The bound is one
 * lookup per distinct nonterminal of the production of each decision: 2k for the decisions of
 * A, 2k for those of S and none for the others, 4k in all, for each load. Without the agent,
 * as when the folder is built without jtreg, the lookups are not counted and only the answers
 * are checked.
 */
class GrammarLongNullableProductionTest {
    private static final int TERMINALS = 1_024;
    private static final int UNITS = 100_000;
    private static final long BOUND = 4L * TERMINALS;
    private static String load; // the load whose lookups are counted, or null
    private static long lookups;

    /**
     * Arrays.binarySearch(long[], long) for GrammarSpecification, where the agent sends its
     * table lookups. During a load it counts them and fails the load at the first one over
     * the bound, so a load that would take more fails at once.
     */
    static int binarySearch(long[] keys, long key) {
        if (load != null && ++lookups > BOUND) {
            throw new AssertionError(load + ": more than " + BOUND + " table lookups");
        }
        return Arrays.binarySearch(keys, key);
    }

    private static GrammarSpecification counted(String name,
            Callable<GrammarSpecification> loader) throws Exception {
        load = name;
        lookups = 0;
        GrammarSpecification grammar;
        try {
            grammar = loader.call();
        } finally {
            load = null;
        }
        String agent = System.getProperty("GrammarTableLookupAgent");
        if (agent == null) {
            System.out.println(name + ": no agent, the table lookups are not counted");
        } else {
            System.out.println(name + ": " + lookups + " table lookups, bound " + BOUND);
            assertEquals("redirected", agent, "agent");
            assertTrue(lookups >= TERMINALS, name + ": " + lookups + " table lookups counted");
        }
        return grammar;
    }

    private static GrammarSpecification.Production production(int lhs, int... rhs) {
        return new GrammarSpecification.Production(lhs, rhs);
    }

    @Test
    void tableLookupsFollowDistinctNonterminals() throws Exception {
        List<StaticGrammarLexicon.Literal> fixed = new ArrayList<>();
        for (int t = 1; t <= TERMINALS; t++) {
            fixed.add(new StaticGrammarLexicon.Literal("t" + t, t, false));
        }
        int[] pairs = new int[UNITS];
        for (int i = 0; i < UNITS; i++) pairs[i] = i % 2 == 0 ? -3 : -4;
        List<GrammarSpecification.Production> rows = new ArrayList<>();
        rows.add(production(-1, -2, -5));
        rows.add(production(-2, pairs));
        rows.add(production(-3));
        rows.add(production(-4));
        for (int t = 1; t <= TERMINALS; t++) rows.add(production(-5, t));

        GrammarSpecification compiled = counted("compile", () ->
                GrammarSpecification.compile("pairs", "1", fixed, List.of(), -1, rows));
        byte[] image = compiled.image();
        byte[] syntax = compiled.syntaxImage();
        String sha256 = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(image));
        List<GrammarSpecification> grammars = List.of(compiled,
                counted("compileWithSyntaxImage", () -> GrammarSpecification
                        .compileWithSyntaxImage("pairs", "1", fixed, List.of(), -1, rows, syntax)),
                counted("fromImage", () -> GrammarSpecification.fromImage(image, sha256)));
        for (GrammarSpecification grammar : grammars) {
            for (int t : new int[] {1, 2, TERMINALS}) {
                assertTrue(grammar.accepts(new int[] {t}), "x" + t);
                int[] next = {t};
                assertTrue(grammar.accepts(() -> {
                    int token = next[0];
                    next[0] = 0;
                    return token;
                }), "streamed x" + t);
            }
            assertFalse(grammar.accepts(new int[0]), "empty");
            assertFalse(grammar.accepts(new int[] {1, 2}), "x1 x2");
        }
    }
}
