/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Deque and columnar arrays grow and copy as before, also at the overflow boundaries
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          M3ArrayDequeGrowthContract.java
 *          ../../internal/m3/collections/ColumnarGrowthContract.java ArrayExpansionTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.ArrayExpansionTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.ColumnarGrowthContract;

/** Owning-module regression entry points; all oracles also run without JUnit. */
final class ArrayExpansionTest {
    @Test void dequeGrowthAndCopyContracts() throws Exception {
        M3ArrayDequeGrowthContract.run();
    }

    @Test void columnarOrdinaryBehavior() {
        ColumnarGrowthContract.runOrdinary();
    }

    @Test void columnarOverflowBoundaries() {
        ColumnarGrowthContract.runBoundary();
    }
}
