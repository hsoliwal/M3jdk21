// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The long order statistic array grows and clears like its main-based oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          GrowthProbe.java LongOrderStatisticArrayGrowthTest.java
 *          LongOrderStatisticArrayGrowthJUnitTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.LongOrderStatisticArrayGrowthJUnitTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Maven bridge to the original independent main-based Java 21 oracle. */
public final class LongOrderStatisticArrayGrowthJUnitTest {
    @Test
    void fullArrayGrowthAndLogicalClear() throws Exception {
        GrowthProbe.main(new String[0]);
        LongOrderStatisticArrayGrowthTest.main(new String[0]);
    }
}
