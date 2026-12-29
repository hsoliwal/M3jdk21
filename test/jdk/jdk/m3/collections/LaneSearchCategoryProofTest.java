// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary All four bounds of the lane search agree with a linear oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/LaneSearchCategoryProof.java
 *          LaneSearchCategoryProofTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.LaneSearchCategoryProofTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.LaneSearchCategoryProof;

/** Runs the independent sorted-lane linear oracle against the actual M3LaneSearch owner. */
final class LaneSearchCategoryProofTest {
    @Test
    void allFourBoundsMatchTheLinearOracle() {
        assertEquals(80_640L, LaneSearchCategoryProof.run());
    }
}
