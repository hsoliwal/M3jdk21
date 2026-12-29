/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Filtered navigable set ranges keep nullable comparators and bounded navigation
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/FilteredNavigableSetRangeContract.java
 *          FilteredNavigableSetRangeTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.FilteredNavigableSetRangeTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.FilteredNavigableSetRangeContract;

final class FilteredNavigableSetRangeTest {
    @Test
    void comparatorNullableBackingAndBoundedNavigation() {
        FilteredNavigableSetRangeContract.run();
    }
}
