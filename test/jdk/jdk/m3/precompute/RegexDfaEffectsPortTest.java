// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary The effects of text fragments combine to the effect of the text
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.precompute:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          RegexDfaEffectsProof.java RegexDfaEffectsIndexProof.java RegexDfaEffectsPortTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.precompute.RegexDfaEffectsPortTest
 */

package jdk.m3.precompute;

import org.junit.jupiter.api.Test;

/**
 * Exact, independently authored M3 receiver qualification for Synexia's
 * compositional DFA effects. No java.util.regex replacement or JNI dispatch.
 */
final class RegexDfaEffectsPortTest {
    @Test
    void wholeInputAndFragmentCompositionPreserveIndependentOracles() throws Exception {
        RegexDfaEffectsProof.run(null);
    }

    @Test
    void retainedRangeTreeAndSnapshotReplacePreserveState() throws Exception {
        RegexDfaEffectsIndexProof.run(null);
    }
}
