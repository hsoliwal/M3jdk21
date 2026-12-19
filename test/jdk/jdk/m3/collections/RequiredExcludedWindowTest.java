// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Required and excluded windows keep all indexed selection contracts, in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          RequiredExcludedWindowContract.java RequiredExcludedWindowTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.RequiredExcludedWindowTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Run the identical oracle in the Maven collections tests and JNI qualification. */
final class RequiredExcludedWindowTest {
    @Test
    void javaReferencePreservesAllIndexedSelectionContracts() {
        assertTrue(RequiredExcludedWindowContract.run(
                IndexMaskCompactor.Backend.JAVA) >= 12_000);
    }

    @Test
    void optionalJniHasTheSameObservableResults() {
        if (Boolean.getBoolean("m3.test.native")) {
            assertTrue(IndexMaskCompactor.nativeAvailable(),
                    "explicit JNI qualification requires loaded library");
        }
        if (IndexMaskCompactor.nativeAvailable()) {
            assertTrue(RequiredExcludedWindowContract.run(
                    IndexMaskCompactor.Backend.NATIVE_REQUIRED) >= 12_000);
        }
    }
}
