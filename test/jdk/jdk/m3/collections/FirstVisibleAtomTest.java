// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary First visible results keep callback order, predicate prefixes and failure identity
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FirstVisibleAtomContract.java FirstVisibleAtomTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.FirstVisibleAtomTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Qualifies caller-visible results, directional predicate prefixes and failure identity. */
class FirstVisibleAtomTest {
    @Test
    void preservesFirstVisibleCallbackAndFailureTape() {
        // Near-entry navigation was intentionally changed to preserve comparator
        // failures. The contract checks real JDK results and legal predicate
        // prefixes, then injects both exception kinds at every observed callback.
        FirstVisibleAtomContract.Verification report = FirstVisibleAtomContract.verifyContracts();
        assertEquals(64, report.normalCases(), "complete finite selection matrix");
    }
}
