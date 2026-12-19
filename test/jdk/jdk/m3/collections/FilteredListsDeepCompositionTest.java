// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Deep filtered list chains short-circuit and keep JDK 21 list order, also with sorted
 *          lists
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/FilteredListsDeepCompositionProof.java
 *          FilteredListsDeepCompositionTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.FilteredListsDeepCompositionTest
 */

package jdk.m3.collections;
import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.FilteredListsDeepCompositionProof;
/** JUnit adapter for exact deep composition and JDK 21 List order contracts. */
final class FilteredListsDeepCompositionTest {
    @Test void deepChainShortCircuitAndSortedListInterop() {
        FilteredListsDeepCompositionProof.main(new String[0]);
    }
}
