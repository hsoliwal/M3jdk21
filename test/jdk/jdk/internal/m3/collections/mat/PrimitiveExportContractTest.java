/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Primitive exports keep their contracts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections.mat:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          PrimitiveExportContract.java PrimitiveExportContractTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.mat.PrimitiveExportContractTest
 */

package jdk.internal.m3.collections.mat;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Runs the same target contract through the existing collections Maven suite. */
final class PrimitiveExportContractTest {
    @Test
    void primitiveExportsKeepContracts() {
        assertTrue(PrimitiveExportContract.verify() > 211_200L,
                "the retained oracle and the target edge cases must all run");
    }
}
