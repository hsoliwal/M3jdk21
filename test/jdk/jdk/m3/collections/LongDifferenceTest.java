// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Sorted difference and symmetric difference of long sets agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/LongDifferenceContract.java LongDifferenceTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LongDifferenceTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.LongDifferenceContract;

/** Existing Maven/Surefire collection owner: LeetCode category JNI parity. */
final class LongDifferenceTest {
    @Test void sortedDifferenceAndSymmetricDifferenceJNIParity() {
        LongDifferenceContract.main(new String[0]);
    }
}
