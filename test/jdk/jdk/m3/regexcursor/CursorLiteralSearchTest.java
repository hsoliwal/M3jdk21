// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary Literal search over chunks gives the results of String.indexOf and lastIndexOf, also
 *          for needles across chunk boundaries
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          RegexCursorFixtures.java CursorLiteralSearchTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.CursorLiteralSearchTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Random;
import org.junit.jupiter.api.Test;

/** Literal search vs {@code String.indexOf/lastIndexOf}, needles spanning chunk boundaries. */
class CursorLiteralSearchTest {
    @Test
    void forwardAndReverseMatchStringSearchOverRandomChunks() {
        Random random = new Random(11);
        int compared = 0;
        for (int round = 0; round < 4000; round++) {
            String text = randomText(random, random.nextInt(48));
            String needle = random.nextInt(4) == 0 && text.length() > 2
                    ? text.substring(random.nextInt(text.length() / 2), text.length() / 2 + 1)
                    : randomText(random, random.nextInt(6));
            CursorLiteralSearch search = CursorLiteralSearch.of(needle);
            ChunkCursor cursor = RegexCursorFixtures.cursor(random, text);
            for (int probe = 0; probe < 6; probe++) {
                int from = random.nextInt(text.length() + 1);
                int to = from + random.nextInt(text.length() - from + 1);
                assertEquals(expectedFirst(text, needle, from, to), search.find(cursor, from, to), needle + " in " + text);
                assertEquals(expectedLast(text, needle, from, to), search.findLast(cursor, from, to), needle + " in " + text);
                compared += 2;
            }
        }
        assertEquals(48_000, compared);
    }

    private static String randomText(Random random, int length) {
        StringBuilder out = new StringBuilder(length);
        for (int index = 0; index < length; index++) out.append("aabĀ".charAt(random.nextInt(4)));
        return out.toString();
    }

    private static int expectedFirst(String text, String needle, int from, int to) {
        int at = text.substring(0, to).indexOf(needle, from);
        return at;
    }

    private static int expectedLast(String text, String needle, int from, int to) {
        int at = text.substring(0, to).lastIndexOf(needle);
        return at >= from ? at : -1;
    }

    @Test
    void accessorsAndBounds() {
        CursorLiteralSearch search = new CursorLiteralSearch(new int[] {'a', 'b'});
        assertEquals(2, search.length());
        assertEquals('b', search.unit(1));
        assertEquals("CursorLiteralSearch[97, 98]", search.toString());
        ChunkCursor cursor = CharSequenceCursor.whole("xxab");
        assertThrows(IndexOutOfBoundsException.class, () -> search.find(cursor, 3, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> search.findLast(cursor, 0, 5));
        assertEquals(2, search.find(cursor, 0, 4));
        assertEquals(-1, search.find(cursor, 0, 3));
        assertEquals(4, CursorLiteralSearch.of("").findLast(cursor, 1, 4));
        assertEquals(1, CursorLiteralSearch.of("").find(cursor, 1, 4));
    }
}
