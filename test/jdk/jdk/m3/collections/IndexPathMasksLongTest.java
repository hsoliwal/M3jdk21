/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Long index paths keep signed row IDs and masks
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexPathMasksLongSelfTest.java IndexPathMasksLongTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IndexPathMasksLongTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** JUnit adapter for the source-sealed 64-bit index-path oracle. */
final class IndexPathMasksLongTest {
    @Test void longRowIdsPreserveSignedValuesAndMasks() {
        IndexPathMasksLongSelfTest.main(new String[0]);
    }
}
