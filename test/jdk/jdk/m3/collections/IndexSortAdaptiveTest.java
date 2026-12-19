// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Adaptive primitive index sorting keeps its contract
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexSortAdaptiveContract.java IndexSortAdaptiveTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IndexSortAdaptiveTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Admits the original M3JDK 21 index-only owner under JUnit. */
final class IndexSortAdaptiveTest {
    @Test void adaptivePrimitiveIndexSorting() {
        IndexSortAdaptiveContract.contracts();
    }
}
