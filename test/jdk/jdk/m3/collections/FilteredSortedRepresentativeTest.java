/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */
//FLLDCIM: MRL - mergeloss2 leaf 27: origin test restored from origin 01952e935de (PR #1619), dropped by retain merge 1633da209622; recipe qualification/mergeloss2-filtered-views-20261107

/*
 * @test
 * @summary Filtered sorted views keep their stored keys across overloads, ranges and nesting
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredSortedRepresentativeContract.java FilteredSortedRepresentativeTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.FilteredSortedRepresentativeTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

final class FilteredSortedRepresentativeTest {
    @Test void retainedSortedKeysSurviveOverloadsRangesAndPrivateNesting() {
        FilteredSortedRepresentativeContract.run();
    }
}
