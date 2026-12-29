// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Progress percentages over long ranges are exact and keep their callbacks
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ProgressAdaptersPercentageSelfTest.java ProgressAdaptersPercentageTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.ProgressAdaptersPercentageTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Retains the long-range percentage regression in the original owning Maven module. */
final class ProgressAdaptersPercentageTest {
    @Test void exactLongPercentageAndCallbackContracts() throws Exception {
        ProgressAdaptersPercentageSelfTest.verify();
    }
}
