// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary The prepared CPU tool image keeps its behaviour
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.precompute:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          CpuToolPrecomputeSelfTest.java CpuToolPrecomputeTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.precompute.CpuToolPrecomputeTest
 */

package jdk.m3.precompute;

import org.junit.jupiter.api.Test;

/** Maven/JUnit entrypoint for the same native Java21 byte oracle. */
final class CpuToolPrecomputeTest {
    @Test void preparedDagImageAndOperatorsPreserveAllFrozenBehavior() {
        CpuToolPrecomputeSelfTest.runAll();
    }
}
