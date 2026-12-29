// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The multiset intersection size of long rank indexes is exact
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongRankIntersectionContract.java LongRankIntersectionTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.LongRankIntersectionTest
 */

package jdk.internal.m3.collections;

import org.junit.jupiter.api.Test;

/** Original M3 long index LeetCode #350 Java and optional batch JNI contract. */
final class LongRankIntersectionTest {
    @Test void primitiveMultisetCardinality() {
        LongRankIntersectionContract.contracts(
                LongRankBatchNative.nativeAvailable());
    }
}
