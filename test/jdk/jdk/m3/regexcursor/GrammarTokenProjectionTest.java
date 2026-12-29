// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Token lane projection matches an exact-span oracle, refuses bad input and is safe
 *          under concurrency
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          GrammarTokenProjectionProof.java GrammarTokenProjectionTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.GrammarTokenProjectionTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

/** JUnit entrance for source-generation token lane projection; JNI has a separate explicit gate. */
final class GrammarTokenProjectionTest {
    @Test
    void exactSpanOracleWithRefusalsAndConcurrency() throws Exception {
        assertTrue(GrammarTokenProjectionProof.verify(5_000) > 20_000);
    }
}
