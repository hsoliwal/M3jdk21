// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary Seek on a multi-lane token cursor finds the right lane for every position, repeated
 *          and adjacent seeks and the end included
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          TokenCursorSeekLocalityProof.java TokenCursorSeekLocalityTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.TokenCursorSeekLocalityTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;

/** Source-sealed real JUnit entry; standalone proof also runs without Maven. */
final class TokenCursorSeekLocalityTest {
    @Test
    void exhaustiveOracle() {
        TokenCursorSeekLocalityProof.main(new String[0]);
    }

    @Test
    void repeatedBoundaryAndAdjacentSeeks() {
        TokenCursor cursor = TokenCursor.lanes(
                new int[][] {{}, {1, 2}, {}, {3}, {4, 5, 6}});
        int[] positions = {0, 1, 2, 3, 5, 6, 2, 0, 6, 5, 3, 1};
        int[] expectedStarts = {0, 0, 2, 3, 3, 3, 2, 0, 3, 3, 3, 0};
        for (int i = 0; i < positions.length; i++) {
            cursor.seek(positions[i]);
            assertEquals(expectedStarts[i], cursor.offset());
        }
        assertThrows(IndexOutOfBoundsException.class, () -> cursor.seek(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> cursor.seek(7));
    }

    @Test
    void emptyCursorAndEndSentinel() {
        TokenCursor empty = TokenCursor.lanes(new int[][] {{}, {}});
        empty.seek(0);
        assertEquals(0, empty.offset());
        TokenCursor single = TokenCursor.of(new int[] {17, 19});
        single.seek(2);
        assertEquals(0, single.offset());
    }
}
