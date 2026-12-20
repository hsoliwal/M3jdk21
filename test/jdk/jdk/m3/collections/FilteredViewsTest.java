/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Filtered collection, set, navigable set and navigable map views keep their contracts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredViewsContract.java FilteredViewsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.FilteredViewsTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Focused Maven/JUnit wrappers around the deterministic Java 21 contract oracle. */
final class FilteredViewsTest {
    @Test void collectionAndSet() { FilteredViewsContract.setAndCollectionContracts(); }
    @Test void navigableSet() { FilteredViewsContract.navigableSetContracts(); }
    @Test void navigableMap() { FilteredViewsContract.navigableMapContracts(); }
    @Test void randomizedDivergence() { FilteredViewsContract.randomizedContracts(); }
}
