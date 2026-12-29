/* SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Filtered primitive sequences over LongArrayList and deques keep their contract
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          PrimitiveFilteredSequencesRuntimeContract.java PrimitiveFilteredSequencesTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.PrimitiveFilteredSequencesTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Actual LongArrayList/Deque receiver integration, not a mocked backing. */
final class PrimitiveFilteredSequencesTest {
    @Test void fullPrimitiveFilteredSequenceContract() {
        PrimitiveFilteredSequencesRuntimeContract.main(new String[0]);
    }
}
