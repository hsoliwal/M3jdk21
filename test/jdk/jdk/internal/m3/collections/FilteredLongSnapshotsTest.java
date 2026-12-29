/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Filtered long snapshots agree with a Java oracle, and natively when a library is
 *          supplied
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredLongSnapshotsContract.java FilteredLongSnapshotsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.FilteredLongSnapshotsTest
 */

package jdk.internal.m3.collections;

import org.junit.jupiter.api.Test;

/** JNI is an explicit opt-in lane, never silently claimed by this JUnit test. */
final class FilteredLongSnapshotsTest {
    @Test void pureJavaOracle() {
        FilteredLongSnapshotsContract.run(FilteredLongSnapshots.Backend.JAVA);
    }
    @Test void nativeWhenExplicitlySupplied() {
        String library = System.getProperty("m3.filtered.native.absolutePath");
        if (library != null && !library.isBlank()) {
            System.load(library);
            FilteredLongSnapshotsContract.run(FilteredLongSnapshots.Backend.JNI_REQUIRED);
        }
    }
}
