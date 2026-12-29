/* Copyright 2026 Hitesh Soliwal and contributors.
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The int hash set grows and keeps stable probe membership
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IntHashSetGrowthSelfTest.java IntHashSetGrowthTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IntHashSetGrowthTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** JUnit bridge for hash-set growth and primitive membership invariants. */
public final class IntHashSetGrowthTest {
    @Test
    void growthAdmissionAndStableProbeMembership() {
        IntHashSetGrowthSelfTest.main(new String[0]);
    }
}
