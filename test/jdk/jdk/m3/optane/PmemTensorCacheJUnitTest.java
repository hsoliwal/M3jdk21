// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The tensor cache keeps its blocks on a file
 * @modules jdk.m3.io/jdk.m3.optane
 * @compile PmemTensorCacheContractTest.java PmemTensorCacheJUnitTest.java
 * @run junit/othervm test.PmemTensorCacheJUnitTest
 */

package test;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Maven acceptance of the independent FILE and explicitly enabled POSIX contracts. */
public final class PmemTensorCacheJUnitTest {
    @Test void fileContracts() throws Exception {
        PmemTensorCacheContractTest.main(new String[0]);
    }

    @Test void posixContracts() throws Exception {
        assumeTrue(Boolean.getBoolean("pmem.streaming.native"),
                "m3-optane-native profile required");
        PmemTensorCacheContractTest.main(new String[] {"--require-posix"});
    }
}
