// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A checkpoint stream is published whole and recovered
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.io/jdk.m3.optane:+open
 * @compile --patch-module jdk.m3.io=${test.src} --add-reads jdk.m3.io=ALL-UNNAMED
 *          PmemCheckpointStreamSmokeTest.java PmemCheckpointStreamJUnitTest.java
 * @run junit/othervm --patch-module jdk.m3.io=${test.classes} --add-reads jdk.m3.io=ALL-UNNAMED
 *          jdk.m3.optane.PmemCheckpointStreamJUnitTest
 */

package jdk.m3.optane;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import test.PmemCheckpointStreamSmokeTest;

/** Product-owned Maven entry points for the checkpoint stream contract oracle. */
final class PmemCheckpointStreamJUnitTest {
    @Test
    void verifiesFilePublicationRecoveryAndStreamOwnership() throws Exception {
        PmemCheckpointStreamSmokeTest.main(new String[0]);
    }

    @Test
    @EnabledIfSystemProperty(named = "pmem.streaming.native", matches = "true")
    void verifiesPosixPublicationRecoveryAndStreamOwnership() throws Exception {
        PmemCheckpointStreamSmokeTest.main(new String[]{"--require-posix"});
    }
}
