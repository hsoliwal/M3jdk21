/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary An incompatible primitive drain target is rejected before an SPMC slot is claimed.
 * @comment The library makes jtreg put JUnit on the boot class path, where module classes use it.
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          PrimitiveSpmcDrainTypeSelfTest.java PrimitiveSpmcDrainTypeTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.PrimitiveSpmcDrainTypeTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

final class PrimitiveSpmcDrainTypeTest {
    @Test
    void incompatibleTargetsDoNotConsumeOrWedgeSlots() {
        assertTrue(PrimitiveSpmcDrainTypeSelfTest.run() >= 8 * 10);
    }
}
