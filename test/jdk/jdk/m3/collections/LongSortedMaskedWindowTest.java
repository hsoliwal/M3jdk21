// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Masked windows of sorted long snapshots agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongSortedMaskedWindowContract.java LongSortedMaskedWindowTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LongSortedMaskedWindowTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Same checked scalar oracle for the original Maven/Java21 collections owner. */
final class LongSortedMaskedWindowTest {
    @Test void javaIndexedSortedWindowContracts() {
        assertTrue(LongSortedMaskedWindowContract.run(
                IndexMaskCompactor.Backend.JAVA) >= 6000);
    }

    @Test void explicitNativeIndexedSortedWindowContracts() {
        if (Boolean.getBoolean("m3.test.native")) {
            assertTrue(IndexMaskCompactor.nativeAvailable(),
                    "explicit JNI verification requires the native library");
            assertTrue(LongSortedMaskedWindowContract.run(
                    IndexMaskCompactor.Backend.NATIVE_REQUIRED) >= 6000);
        }
    }
}
