// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary The Cursor bridge preserves the immutable token index and nullable grammar contracts
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open java.base/jdk.internal.mindex
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          CursorOwnerContractTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.CursorOwnerContractTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import jdk.internal.mindex.M3TokenIndex;
import org.junit.jupiter.api.Test;

class CursorOwnerContractTest {
    @Test
    void lifetimeAndSpanOfDefensiveTokenLanes() {
        int[] kinds = {1, 9, 2};
        int[] lexemes = {11, 0, 12};
        long[] starts = {1, 3, 5};
        long[] ends = {3, 4, 5};
        long[] flags = {0, M3TokenIndex.TRIVIA | M3TokenIndex.NEWLINE, 16};
        int[] bindings = {100, 0, 200};
        String[] names = {"scope", "precedence"};
        int[] scope = {3, 4, 5};
        int[][] columns = {scope, {6, 7, 8}};
        M3TokenIndex index = M3TokenIndex.of(17, kinds, lexemes, starts, ends, flags,
                bindings, names, columns);
        kinds[0] = lexemes[0] = bindings[0] = scope[0] = -1;
        starts[0] = ends[0] = flags[0] = -1;
        names[0] = "renamed";
        columns[1] = new int[] {0, 0, 0};

        assertEquals(17L, index.generation());
        assertEquals(3, index.count());
        assertEquals(1, index.kindAt(0));
        assertEquals(11, index.lexemeAt(0));
        assertEquals(1L, index.startAt(0));
        assertEquals(3L, index.endAt(0));
        assertEquals(0L, index.flagsAt(0));
        assertEquals(M3TokenIndex.TRIVIA | M3TokenIndex.NEWLINE, index.flagsAt(1));
        assertEquals(100, index.bindingAt(0));
        assertEquals(0, index.attributeColumn("scope"));
        assertEquals(1, index.attributeColumn("precedence"));
        assertEquals(-1, index.attributeColumn("renamed"));
        assertEquals(3, index.attributeAt(0, 0));
        assertEquals(7, index.attributeAt(1, 1));
        assertEquals(44L * 3, index.retainedPrimitiveBytes());

        assertEquals(1L, index.spanStart(0, 3));
        assertEquals(5L, index.spanEnd(0, 3));
        assertEquals(3L, index.spanStart(1, 1));
        assertEquals(3L, index.spanEnd(1, 1));
        assertEquals(5L, index.spanStart(3, 3));
        assertEquals(5L, index.spanEnd(3, 3));
        assertEquals(2, index.significantCount());
        assertEquals(0, index.significantAt(0));
        assertEquals(2, index.significantAt(1));
        assertEquals(2, index.significantCount());
        assertThrows(IndexOutOfBoundsException.class, () -> index.significantAt(2));
        assertThrows(IndexOutOfBoundsException.class, () -> index.spanEnd(2, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> index.attributeAt(2, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> index.attributeAt(0, 3));
    }

    @Test
    void emptyAndAllTriviaHaveNoSignificantPositions() {
        M3TokenIndex empty = M3TokenIndex.of(0, new int[0], new int[0],
                new long[0], new long[0], new long[0]);
        assertEquals(0L, empty.spanStart(0, 0));
        assertEquals(0L, empty.spanEnd(0, 0));
        assertEquals(0, empty.significantCount());
        assertEquals(-1, empty.attributeColumn("missing"));
        assertEquals(0L, empty.retainedPrimitiveBytes());
        M3TokenIndex trivia = M3TokenIndex.of(0, new int[] {1}, new int[] {0},
                new long[] {7}, new long[] {10}, new long[] {M3TokenIndex.TRIVIA});
        assertEquals(0, trivia.significantCount());
        assertEquals(0, trivia.bindingAt(0));
        assertEquals(10L, trivia.spanEnd(1, 1));
        assertEquals(36L, trivia.retainedPrimitiveBytes());
    }

    @Test
    void inconsistentTokenLanesAreRejectedBeforePublication() {
        int[] ids = {1, 2};
        long[] starts = {0, 2};
        long[] ends = {1, 3};
        long[] bits = {0, 0};
        assertThrows(IllegalArgumentException.class, () ->
                M3TokenIndex.of(0, ids, ids, starts, ends, new long[] {0}));
        assertThrows(IllegalArgumentException.class, () ->
                M3TokenIndex.of(0, ids, ids, new long[] {-1, 2}, ends, bits));
        assertThrows(IllegalArgumentException.class, () ->
                M3TokenIndex.of(0, ids, ids, starts, new long[] {3, 4}, bits));
        assertThrows(IllegalArgumentException.class, () ->
                M3TokenIndex.of(0, ids, ids, starts, new long[] {1, 1}, bits));
        assertThrows(IllegalArgumentException.class, () ->
                M3TokenIndex.of(0, ids, ids, starts, ends, bits, new int[1], null, null));
        assertThrows(IllegalArgumentException.class, () ->
                M3TokenIndex.of(0, ids, ids, starts, ends, bits, null, new String[] {"n"}, null));
        assertThrows(IllegalArgumentException.class, () ->
                M3TokenIndex.of(0, ids, ids, starts, ends, bits, null, null, new int[][] {ids}));
        assertThrows(IllegalArgumentException.class, () ->
                M3TokenIndex.of(0, ids, ids, starts, ends, bits,
                        null, new String[] {"n"}, new int[][] {new int[1]}));
        assertThrows(NullPointerException.class, () ->
                M3TokenIndex.of(0, ids, ids, starts, ends, bits,
                        null, new String[] {null}, new int[][] {ids}));
        assertThrows(NullPointerException.class, () ->
                M3TokenIndex.of(0, ids, ids, starts, ends, bits,
                        null, new String[] {"n"}, new int[][] {null}));
    }

    @Test
    void nullableDecisionWaitsForLaterChildAndPreservesLiteralOwnership() {
        // Sorted IDs put the parent before both prerequisites. The EOF decision for
        // Root -> Left Right must wake up as each prerequisite becomes nullable.
        GrammarSpecification grammar = GrammarSpecification.compile("nullable", "1",
                List.of(new StaticGrammarLexicon.Literal("x", 1, false)), List.of(), -3,
                List.of(new GrammarSpecification.Production(-3, new int[] {-2, -1}),
                        new GrammarSpecification.Production(-2, new int[0]),
                        new GrammarSpecification.Production(-1, new int[0]),
                        new GrammarSpecification.Production(-1, new int[] {1})));
        assertEquals(1, grammar.literalLexicon().exact("x", 0, 1));
        assertTrue(grammar.accepts(new int[0]));
        assertTrue(grammar.accepts(new int[] {1}));
        assertFalse(grammar.accepts(new int[] {1, 1}));
    }
}
