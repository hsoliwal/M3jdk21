// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Live sorted index spliterators keep the stream contract
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexedLiveSortedSpliteratorContract.java IndexedLiveSortedSpliteratorTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.IndexedLiveSortedSpliteratorTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

final class IndexedLiveSortedSpliteratorTest {
    @Test void sortedIndexStreamContract() {
        IndexedLiveSortedSpliteratorContract.main(new String[0]);
    }
}
