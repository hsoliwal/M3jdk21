/* Copyright 2026 Hitesh Soliwal and contributors.
 * SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary HyperLogLog registers and estimates agree, and the cached estimate is invalidated only
 *          when needed
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections.sketch:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          HllEstimateCacheOracle.java HllEstimateCacheStructural.java HllEstimateCacheTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.sketch.HllEstimateCacheTest
 */

package jdk.m3.collections.sketch;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** JUnit entry to the register oracle and the cache transition witness of LongHyperLogLog. */
class HllEstimateCacheTest {
    @Test
    void exactRegisterAndEstimatorParityAcrossMutationAndMerging() {
        assertEquals("assertions=24651,operations=16248,estimates=6457,changed=5748,"
                + "unchangedAdds=7508,sha256="
                + "f1d2615f134a4170ee79c9cbc16d4b7db2dfaa6416536f81e86842026f19fb2b",
                HllEstimateCacheOracle.run());
    }

    @Test
    void cachedEstimateInvalidatesOnlyWhenNecessary() {
        assertEquals(13, HllEstimateCacheStructural.run());
    }
}
