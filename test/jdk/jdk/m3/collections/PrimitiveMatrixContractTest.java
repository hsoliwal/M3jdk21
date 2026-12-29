/*
 * Copyright 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The primitive matrix keeps all type pairs and both lanes when growth fails
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          PrimitiveMatrixAllocationTest.java PrimitiveMatrixContract.java
 *          PrimitiveMatrixContractTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.PrimitiveMatrixContractTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Owning-module entrypoints for the full matrix and real heap-failure regressions. */
final class PrimitiveMatrixContractTest {
    @Test
    void allPrimitivePairsAndReentrantCallbacks() {
        PrimitiveMatrixContract.main(new String[0]);
    }

    @Test
    void growthFailurePreservesBothLanesAndZeroSidecar() throws Exception {
        PrimitiveMatrixAllocationTest.main(new String[0]);
    }
}
