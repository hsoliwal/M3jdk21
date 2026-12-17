// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The memo store keeps its records on a file
 * @modules jdk.m3.io/jdk.m3.optane
 * @compile PmemMemoStoreSmokeTest.java PmemMemoStoreJUnitTest.java
 * @run junit/othervm test.PmemMemoStoreJUnitTest
 */

package test;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Maven acceptance of the independent FILE and explicitly enabled POSIX contracts. */
public final class PmemMemoStoreJUnitTest {
    @Test void fileContracts() throws Exception {
        PmemMemoStoreSmokeTest.main(new String[0]);
    }

    @Test void posixContracts() throws Exception {
        assumeTrue(Boolean.getBoolean("pmem.streaming.native"),
                "m3-optane-native profile required");
        PmemMemoStoreSmokeTest.main(new String[] {"--require-posix"});
    }
}
