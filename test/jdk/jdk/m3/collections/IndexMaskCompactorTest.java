/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The index mask compactor keeps stable mask selection
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexMaskCompactorSelfTest.java IndexMaskCompactorTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IndexMaskCompactorTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** JUnit entrypoint for the Java reference contract; JNI parity is a separate opt-in lane. */
final class IndexMaskCompactorTest {
    @Test
    void stableMaskSelectionContract() {
        IndexMaskCompactorSelfTest.main(new String[0]);
    }
}
