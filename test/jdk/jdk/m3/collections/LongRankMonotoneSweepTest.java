// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Monotone and unsorted rank batches agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/LongRankMonotoneSweepContract.java
 *          LongRankMonotoneSweepTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LongRankMonotoneSweepTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.LongRankMonotoneSweepContract;

/** Original M3JDK 21 JNI batch-oracle product test; JNI is opt-in, never mandatory. */
final class LongRankMonotoneSweepTest {
    @Test void signedMonotoneAndUnsortedBatchParity() {
        LongRankMonotoneSweepContract.contracts(false);
    }
}
