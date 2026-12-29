// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// Modified for M3JDK: attributed package relocation and product module integration.
// Derivation: AUTHORED_JUNIT_ADAPTER_FOR_EXTRACTED_GROUPS; see SOURCE_PROVENANCE.tsv.
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary An extractive projection keeps the spans of its source
 * @modules jdk.m3.llm/jdk.m3.llm.projection:+open
 * @compile --patch-module jdk.m3.llm=${test.src} --add-reads jdk.m3.llm=ALL-UNNAMED
 *          ExtractiveProjectionSelfTest.java ExtractiveProjectionTest.java
 * @run junit/othervm --patch-module jdk.m3.llm=${test.classes} --add-reads jdk.m3.llm=ALL-UNNAMED
 *          jdk.m3.llm.projection.ExtractiveProjectionTest
 */

package jdk.m3.llm.projection;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** JUnit host for the fourteen retained incumbent projection contract groups. */
final class ExtractiveProjectionTest {
    @Test
    void existingProjectionContracts(@TempDir Path directory) throws Exception {
        ExtractiveProjectionSelfTest.main(new String[] {directory.toString()});
    }
}
