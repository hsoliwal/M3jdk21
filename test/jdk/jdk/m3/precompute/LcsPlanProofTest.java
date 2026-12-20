// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary LcsPlan agrees with a plain table for 47,614 pairs
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.precompute:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED ProofCapture.java
 *          LcsPlanOracle.java LcsPlanProofTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.precompute.LcsPlanProofTest
 */

package jdk.m3.precompute;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Gate 2 of the UTF-16 atom relocation: the donor proof main
 * of {@link LcsPlanOracle} runs in the test phase (Java
 * mode, no JNI) and must reproduce the figures of the donor crate's PROOF_20261105.md: 47,614 admitted cases (14
 * directed, 1,600 exhaustive three-symbol pairs, 46,000 seeded pairs; the 4 refusals are counted separately) and the
 * SHA-256 answer digest shared by the crate's Java, JNI and interpreted-JNI runs.
 */
final class LcsPlanProofTest {
    private static final String PROOF_PREFIX = "M3_UTF16_LCS_BITVECTOR_V1 cases=47614 answerSha256=";
    private static final String PROOF_DIGEST = "b12c30396266431206d782c55599803d5e05386d748536064302dbb746767fc1";
    private static final String PROOF_SUFFIX = " java=PASS jni=NOT_RUN sourcePromotion=false chromeCalls=0";
    private static final String JAVA_MODE = "--java";
    private static final String NO_LIBRARY = "NO_LIB";

    @Test
    void proofMainReproducesCrateDigest() throws Exception {
        String line = ProofCapture.run(() -> LcsPlanOracle.main(new String[] {JAVA_MODE, NO_LIBRARY}));
        assertEquals(PROOF_PREFIX + PROOF_DIGEST + PROOF_SUFFIX, line);
    }
}
