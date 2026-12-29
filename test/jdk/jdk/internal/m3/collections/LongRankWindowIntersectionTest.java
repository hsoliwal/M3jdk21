// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Intersections of sorted long offset windows have exact distinct and multiset sizes
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongRankWindowIntersectionContract.java LongRankWindowIntersectionTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.LongRankWindowIntersectionTest
 */

package jdk.internal.m3.collections;
import org.junit.jupiter.api.Test;
/** Prepared, sorted, signed-long offset windows under the JNI / Java contract. */
final class LongRankWindowIntersectionTest {
    @Test void distinctAndMultisetCardinality() {
        LongRankWindowIntersectionContract.contracts(
                LongRankBatchNative.nativeAvailable());
    }
}
