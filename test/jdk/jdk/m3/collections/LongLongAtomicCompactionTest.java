/* SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Long-to-long map compaction is atomic and keeps the exact physical state
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          AtomicDeleteFailureOracle.java LongLongSharedTrace.java
 *          LongMapCompactionSuccessOracle.java LongLongAtomicCompactionTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.LongLongAtomicCompactionTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** JUnit entrypoints for the independently executable Java21 comparison and fault oracles. */
final class LongLongAtomicCompactionTest {
    @Test void deterministicFailureCannotPartiallyDelete() {
        AtomicDeleteFailureOracle.main(new String[0]);
    }

    @Test void forcedTombstoneCompactionRetainsExactPhysicalState() throws Exception {
        LongMapCompactionSuccessOracle.main(new String[0]);
    }

    @Test void seededOperationsRetainExactIncumbentPhysicalState() throws Exception {
        LongLongSharedTrace.main(new String[0]);
    }
}
