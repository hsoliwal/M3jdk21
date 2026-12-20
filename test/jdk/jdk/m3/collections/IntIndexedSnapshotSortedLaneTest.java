/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Sorted and distinct lanes of int indexed snapshots agree with a stable-sort oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IntIndexedSnapshotSortedLaneSelfTest.java IntIndexedSnapshotSortedLaneTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.IntIndexedSnapshotSortedLaneTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Maven/JUnit entrypoint for the standalone primitive stable-sort oracle. */
public final class IntIndexedSnapshotSortedLaneTest {
    @Test
    void randomizedSortedAndDistinctContracts() {
        IntIndexedSnapshotSortedLaneSelfTest.main(new String[0]);
    }
}
