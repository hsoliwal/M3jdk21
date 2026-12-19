/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The int disjoint set keeps its union-find and component contracts with path halving
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IntDisjointSetSelfTest.java IntDisjointSetStructuralSelfTest.java
 *          IntDisjointSetTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IntDisjointSetTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Existing primitive-module JUnit bridge to protected independent Java21 contracts. */
class IntDisjointSetTest {
    @Test
    void originalUnionFindAndComponentContracts() {
        assertEquals("checks=838808,operations=500000,sha256="
                + "500853dd93feaa2d74bbf201eea9ab0ce847b689c119a73b7ccef2a774c6abb9",
                IntDisjointSetSelfTest.run());
    }

    @Test
    void onePassPathHalvingStructureIsActive() {
        assertEquals(29L, IntDisjointSetStructuralSelfTest.run());
    }
}
