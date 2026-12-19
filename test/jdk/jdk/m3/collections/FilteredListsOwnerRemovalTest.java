// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Removal through filtered lists acts on the right owner slots
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/FilteredListsOwnerRemovalContract.java
 *          FilteredListsOwnerRemovalTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.FilteredListsOwnerRemovalTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.FilteredListsOwnerRemovalContract;

/** JUnit receiver for actual indexed/cursor owner-slot differential checks. */
final class FilteredListsOwnerRemovalTest {
    @Test void ownerMutationContracts() {
        assertTrue(FilteredListsOwnerRemovalContract.runAll() > 300_000L);
    }
}
