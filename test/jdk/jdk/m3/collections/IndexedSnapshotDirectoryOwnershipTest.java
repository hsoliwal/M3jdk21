/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Indexed snapshots share an immutable directory and sort fused
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexedSnapshotDirectoryOwnershipSelfTest.java
 *          IndexedSnapshotDirectoryOwnershipTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.IndexedSnapshotDirectoryOwnershipTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Maven adapter for the identical standalone directory-ownership regression. */
final class IndexedSnapshotDirectoryOwnershipTest {
    @Test void immutableDirectorySharingAndFusedSorting() throws Exception {
        IndexedSnapshotDirectoryOwnershipSelfTest.main(new String[0]);
    }
}
