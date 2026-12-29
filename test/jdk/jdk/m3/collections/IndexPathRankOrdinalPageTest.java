/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Source-ordinal bitmap pages of index paths agree for sparse and strided bitmaps
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexPathRankOrdinalPageSelfTest.java IndexPathRankOrdinalPageTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.IndexPathRankOrdinalPageTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Maven/JUnit entrypoint for source-ordinal bitmap paging regressions. */
public final class IndexPathRankOrdinalPageTest {
    @Test
    void randomizedSparseAndStridedBitmapPages() {
        IndexPathRankOrdinalPageSelfTest.main(new String[0]);
    }
}
