/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Filtered sorted views keep their contracts, and mask aliases are refused before any
 *          write
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredNavigationReconciliationContract.java IndexPathMasksAliasContract.java
 *          FilteredNavigationReconciliationTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.FilteredNavigationReconciliationTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Owning-module entry points for the independent wrapper and mask contracts. */
final class FilteredNavigationReconciliationTest {
    @Test
    void filteredSortedContracts() {
        FilteredNavigationReconciliationContract.main(new String[0]);
    }

    @Test
    void maskAliasesRefuseBeforeEitherBackendWrites() {
        IndexPathMasksAliasContract.main(IndexPathMasks.nativeAvailable()
                ? new String[] {"--native"} : new String[0]);
    }
}
