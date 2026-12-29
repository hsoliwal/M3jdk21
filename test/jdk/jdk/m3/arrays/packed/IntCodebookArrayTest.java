// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Codebook int arrays are lossless, and use the native library when it is configured
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays.packed:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IntCodebookSelfTestMain.java IntCodebookArrayTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.arrays.packed.IntCodebookArrayTest
 */

package jdk.m3.arrays.packed;

import org.junit.jupiter.api.Test;

/** JUnit bridge to the standalone Java and optional JNI differential harness. */
final class IntCodebookArrayTest {
    @Test
    void losslessValuesAndRequiredNativeWhenConfigured() {
        IntCodebookSelfTestMain.main(new String[0]);
    }
}
