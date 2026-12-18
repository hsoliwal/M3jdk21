// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The indexed sorted view of a long-to-long map agrees with TreeMap
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongLongIndexedSortedViewProof.java LongLongIndexedSortedViewTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.LongLongIndexedSortedViewTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Real JUnit wrapper around the primitive differential oracle. */
//FLLDCIM: RELOCATE - donor blob df1a52f6ddf6 at ca1aafc4d94f; recipe m3/collections/qualification/census-g4-20261106/relocate.py v4
final class LongLongIndexedSortedViewTest {
    @Test void sortedFilteredArrayIndexMatchesTreeMap() {
        LongLongIndexedSortedViewProof.main(new String[0]);
    }
}
