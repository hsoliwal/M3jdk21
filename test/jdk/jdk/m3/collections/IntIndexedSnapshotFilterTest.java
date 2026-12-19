/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Filters of int indexed snapshots keep their contracts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IntIndexedSnapshotFilterSelfTest.java IntIndexedSnapshotFilterTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.IntIndexedSnapshotFilterTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

final class IntIndexedSnapshotFilterTest {
    @Test void retainedSnapshotFilterContracts() {
        IntIndexedSnapshotFilterSelfTest.main(new String[0]);
    }
}
