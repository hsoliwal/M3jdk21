// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Distinct and consecutive runs of signed longs agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/LongRunStatisticsContract.java LongRunStatisticsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LongRunStatisticsTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.LongRunStatisticsContract;

/** Original owning M3JDK 21 JUnit discovery for primitive rank-run JNI parity. */
final class LongRunStatisticsTest {
    @Test
    void signedLongDistinctAndConsecutiveRuns() {
        LongRunStatisticsContract.contracts(false);
    }
}
