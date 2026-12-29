// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Index order windows keep stable physical order and mask windows
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexOrderWindowContract.java IndexOrderWindowTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IndexOrderWindowTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Runs the frozen projection/window oracle against the actual available owner backend. */
class IndexOrderWindowTest {
    @Test
    void stablePhysicalOrderAndMaskWindowContracts() throws Exception {
        IndexOrderWindowContract.main(new String[] {
            IndexMaskCompactor.nativeAvailable() ? "--native" : "--java"
        });
    }
}
