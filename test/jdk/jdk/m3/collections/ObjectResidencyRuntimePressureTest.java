// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Residency pressure uses the heap of the running JVM
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ObjectResidencyRuntimePressureTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.ObjectResidencyRuntimePressureTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** JDK receiver oracle for current-Xmx facts; no new memory manager is introduced. */
final class ObjectResidencyRuntimePressureTest {
    @Test
    void targetUsesTheActualRunningJvmHeap() {
        ObjectResidency.HeapSnapshot actual = ObjectResidency.HeapSnapshot.current();
        long maximum = Runtime.getRuntime().maxMemory();
        assertEquals(maximum, actual.maxBytes());
        assertTrue(actual.usedBytes() >= 0);
        assertTrue(actual.committedBytes() >= actual.usedBytes());
        assertEquals(Math.max(0L, maximum - actual.usedBytes()), actual.estimatedHeadroomBytes());
    }
}
