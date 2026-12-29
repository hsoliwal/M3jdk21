// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Primitive count and upper-bound batches agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/RankBatchIntoContract.java RankBatchIntoTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.RankBatchIntoTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.RankBatchIntoContract;

/** Real Java/JNI parity for LeetCode-category primitive count/upper-bound batches. */
final class RankBatchIntoTest {
    @Test
    void primitiveWindowsAndNativeParity() throws Exception {
        RankBatchIntoContract.main(new String[0]);
    }
}
