// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary The ASCII root table of the literal lexicon finds the same longest literals as the
 *          trie, for every UTF-16 unit and for seeded texts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          AsciiRootPrecomputeProof.java StaticGrammarLexiconNativeProof.java
 *          StaticGrammarLexiconProof.java AsciiRootPrecomputeTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.AsciiRootPrecomputeTest
 */

package jdk.m3.regexcursor;

import org.junit.jupiter.api.Test;

/** JUnit/Maven entry point; native JNI remains an explicit standalone gate. */
class AsciiRootPrecomputeTest {
    @Test
    void exhaustiveUtf16AndSeededMaximalMunchParity() throws Exception {
        AsciiRootPrecomputeProof.verify(40_000);
    }
}
