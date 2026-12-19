/*
 * Copyright 2026 Hitesh Soliwal and contributors.
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Bulk rank windows of index paths agree with the scalar ones and refuse the same input
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexPathRankBulkSelfTest.java IndexPathRankBulkTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IndexPathRankBulkTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Existing product class and original Maven reactor exercise the new bulk rank atom. */
final class IndexPathRankBulkTest {
    @Test
    void boundedBulkWindowsAndRefusalDifferential() {
        IndexPathRankBulkSelfTest.main(new String[0]);
    }
}
