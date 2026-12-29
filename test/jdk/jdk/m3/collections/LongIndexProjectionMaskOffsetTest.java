// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Long index projections keep offsets, sorting and native masks
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongIndexProjectionMaskOffsetProof.java LongIndexProjectionMaskOffsetTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.LongIndexProjectionMaskOffsetTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Maven/JUnit authority for the independent M3 physical index/mask projection oracle. */
final class LongIndexProjectionMaskOffsetTest {
    @Test void composableOffsetSortedAndNativeMaskContracts() {
        LongIndexProjectionMaskOffsetProof.main(new String[0]);
    }
}
