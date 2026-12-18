/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Prepared physical slots of filtered cursors keep selection and revision
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredCursorReadinessSelfTest.java FilteredCursorReadinessTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.FilteredCursorReadinessTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Runs the same bounded Java21 cursor contract under the collection Maven suite. */
//FLLDCIM: RELOCATE - donor blob 6086bc8870f2 at d5ad5090d87e; recipe m3/collections/qualification/filtered-views-owner-20261106/relocate.py v6
final class FilteredCursorReadinessTest {
    @Test void preparedPhysicalSlotsPreserveSelectionAndRevision() {
        FilteredCursorReadinessSelfTest.main(new String[0]);
    }
}
