// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Paged arrays follow the pressure policy, reuse page containers and sample memory
 *          pressure
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open jdk.management java.management
 * @compile --patch-module jdk.m3.collections=${test.src}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED,jdk.management,java.management
 *          MemoryPressureReportTest.java MemoryPressureSamplingTest.java
 *          PagedArrayBackingReuseTest.java PressurePolicyTest.java PagedArrayResidencyTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED,jdk.management,java.management
 *          jdk.internal.m3.collections.PagedArrayResidencyTest
 */

package jdk.internal.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

/**
 * JUnit endpoints of the relocated PagedArray/MemoryPressure self-test mains (residency fold, recipe
 * residency-paged-array-20261107). The optional JNI sampler (libm3_residency) is deferred, so the sampling self test
 * runs its library-absent mode "java"; its fixture, legacy and native modes need the deferred test-only JNI ABI.
 */
final class PagedArrayResidencyTest {
    @Test
    void pressurePolicyAdmissionCadenceAndPhysicalScaling() throws Exception {
        PressurePolicyTest.main(new String[0]);
    }

    @Test
    void pageContainerReuseRequiredByDefault() throws Exception {
        PagedArrayBackingReuseTest.main(new String[0]);
    }

    @Test
    void pageContainerBehaviourWithoutTheReuseRequirement() throws Exception {
        PagedArrayBackingReuseTest.main(new String[] {"behavior"});
    }

    @Test
    void samplingWithoutTheOptionalLibrary() throws Exception {
        assertFalse(MemoryPressure.nativeAvailable(), "libm3_residency is deferred: no library on this path");
        MemoryPressureSamplingTest.main(new String[] {"java"});
    }

    @Test
    void describeReportsTheRunningJvm() {
        MemoryPressureReportTest.main(new String[0]);
        MemoryPressure.Snapshot sample = MemoryPressure.current();
        assertEquals(Runtime.getRuntime().maxMemory(), sample.maxHeap());
        assertEquals(-1L, sample.physicalAvailable());
        assertEquals(-1L, sample.physicalTotal());
    }
}
