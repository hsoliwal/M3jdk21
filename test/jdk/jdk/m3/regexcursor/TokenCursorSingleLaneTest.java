// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary A single-lane token cursor keeps the single- and multi-lane contracts; empty input
 *          and the reserved zero stay valid tokens
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open jdk.management
 * @compile --patch-module java.base=${test.src}
 *          --add-reads java.base=ALL-UNNAMED,java.management,jdk.management
 *          TokenCursorSingleLaneProof.java TokenCursorSingleLaneTest.java
 * @run junit/othervm --patch-module java.base=${test.classes}
 *          --add-reads java.base=ALL-UNNAMED,java.management,jdk.management
 *          jdk.m3.regexcursor.TokenCursorSingleLaneTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

/** JUnit/Surefire wrapper for the standalone deterministic constructor oracle. */
final class TokenCursorSingleLaneTest {
    @Test
    void preservesFullSingleLaneAndMultiLaneContracts() {
        long checksum = TokenCursorSingleLaneProof.verifyRandom(20_000);
        assertTrue(checksum != 0L);
    }

    @Test
    void emptyAndReservedZeroAreStillValidGenericTokenSymbols() {
        assertEquals(0, TokenCursor.of(new int[0]).totalLength());
        assertEquals(0, TokenCursor.of(new int[] {0}).unitAt(0));
        assertEquals(0, TokenCursor.lanes(new int[][] {{}, {}}).totalLength());
    }
}
