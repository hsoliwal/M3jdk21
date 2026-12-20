/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Filtered sorted views keep their edge behaviour for nullable navigation and entry
 *          callbacks
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredSortedEdgesContract.java FilteredSortedEdgesTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.FilteredSortedEdgesTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** JUnit admission for the independent executable sorted-view edge oracles. */
class FilteredSortedEdgesTest {
    @Test void nullableNavigationWitness() { FilteredSortedEdgesContract.navigationWitness(); }
    @Test void legacyEntryCallbackTrace() { FilteredSortedEdgesContract.entryCompatibilityTrace(); }
    @Test void nullableNavigationMatrix() { FilteredSortedEdgesContract.navigationMatrix(); }
    @Test void liveNestedRanges() { FilteredSortedEdgesContract.liveRanges(); }
    @Test void comparatorMembershipMatrix() { FilteredSortedEdgesContract.membershipMatrix(); }
    @Test void storedCallbacksAndExceptions() { FilteredSortedEdgesContract.callbacksAndExceptions(); }
    @Test void boundedTraversalWork() { FilteredSortedEdgesContract.boundedWork(); }
    @Test void noExtraNaturalComparisons() { FilteredSortedEdgesContract.naturalOrderAbsence(); }
}
