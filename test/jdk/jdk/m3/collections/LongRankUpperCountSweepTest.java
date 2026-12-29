// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Upper bounds and counts of rank batches keep chunk and signed contracts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/LongRankUpperCountSweepContract.java
 *          LongRankUpperCountSweepTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.LongRankUpperCountSweepTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.LongRankUpperCountSweepContract;

/** JDK 21/JNI scalar-vs-batch rank semantics; native availability remains opt-in. */
final class LongRankUpperCountSweepTest {
    @Test void upperBoundsAndCountsRespectChunkAndSignedContracts() {
        LongRankUpperCountSweepContract.contracts(false);
    }
}
