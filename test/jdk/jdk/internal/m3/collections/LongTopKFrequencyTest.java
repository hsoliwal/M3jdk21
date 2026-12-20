// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The top k frequent values of long runs agree with a reference
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongTopKFrequencyContract.java LongTopKFrequencyTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.LongTopKFrequencyTest
 */

package jdk.internal.m3.collections;

import org.junit.jupiter.api.Test;

/** Actual module JUnit adapter; independent executable JNI acceptance also required. */
final class LongTopKFrequencyTest {
    @Test void signedLongRunTopKMatchesReference() {
        LongTopKFrequencyContract.contracts(false);
    }
}
