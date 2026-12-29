/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The original collection owners agree with their source-bound Java backend and refusals
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          M3OriginalOwnersParity.java M3OriginalOwnersParityTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.M3OriginalOwnersParityTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Runs the source-owner parity oracle as an ordinary positive-discovery JUnit test. */
final class M3OriginalOwnersParityTest {
    @Test void sourceBoundJavaBackendAndRefusal() {
        M3OriginalOwnersParity.main(new String[0]);
    }
}
