/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Signal top k over bounded domains keeps stable physical order
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SignalTopKSelfTest.java SignalTopKTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.SignalTopKTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Original M3JDK 21 owning Maven/JUnit strict domain policy differential. */
final class SignalTopKTest {
    @Test
    void boundedDomainTopKAndStablePhysicalOccurrenceOrder() {
        SignalTopKSelfTest.main(new String[0]);
    }
}
