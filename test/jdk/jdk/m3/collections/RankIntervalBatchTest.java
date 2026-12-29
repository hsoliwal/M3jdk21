// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Half-open signed long interval batches agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/RankIntervalBatchContract.java RankIntervalBatchTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.RankIntervalBatchTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.RankIntervalBatchContract;

/** Original owner Java/JNI interval-batch JUnit adapter. */
final class RankIntervalBatchTest {
    @Test void halfOpenSignedLongJniAndJavaParity() throws Exception {
        RankIntervalBatchContract.main(new String[0]);
    }
}
