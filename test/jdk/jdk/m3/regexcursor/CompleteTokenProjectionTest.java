// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary Complete token projection admits only fully known tokens and agrees with an
 *          independent oracle; zero stays valid only in a sparse projection
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          CompleteTokenProjectionProof.java GrammarTokenProjectionProof.java
 *          CompleteTokenProjectionTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.CompleteTokenProjectionTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Executes the existing independent complete-projection oracle in real Maven/JUnit. */
final class CompleteTokenProjectionTest {
    @Test
    void seededCompleteAdmissionDifferential() throws Exception {
        assertTrue(CompleteTokenProjectionProof.verify(5_000) > 10_000);
    }

    @Test
    void sparseZeroRemainsValidOnlyForSparseProjection() {
        StaticGrammarLexicon grammar = StaticGrammarLexicon.compile(
                "java", "21-junit-complete-admission", GrammarTokenProjectionProof.vocabulary());
        var tokens = GrammarTokenProjectionProof.batch(
                new String[] {"forbidden", "record"}, new byte[] {1, 1});
        assertArrayEquals(new int[] {0, 102}, GrammarTokenProjection.project(
                grammar, tokens.source(), tokens.starts(), tokens.ends(), tokens.modes()));
        assertThrows(IllegalArgumentException.class, () -> GrammarTokenProjection.projectComplete(
                grammar, tokens.source(), tokens.starts(), tokens.ends(), tokens.modes()));
    }
}
