// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Zero-mask successor windows for int and long agree with the real JNI library
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ZeroMaskSuccessorTest.java ZeroMaskSuccessorIT.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.ZeroMaskSuccessorIT
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** Required-native integration tests, selected explicitly after C17 JNI build. */
@EnabledIfSystemProperty(named = "m3.collections.all.native.required", matches = "(?i)true")
final class ZeroMaskSuccessorIT {
    @Test
    void intZeroMaskRealJniWindows() {
        assertTrue(IndexMaskCompactor.nativeAvailable(), "actual zero-mask JNI binary required");
        ZeroMaskSuccessorTest.verifyInt(IndexMaskCompactor.Backend.NATIVE_REQUIRED);
    }

    @Test
    void longZeroMaskRealJniWindows() {
        assertTrue(IndexMaskCompactor.nativeAvailable(), "actual zero-mask JNI binary required");
        ZeroMaskSuccessorTest.verifyLong(IndexMaskCompactor.Backend.NATIVE_REQUIRED);
    }
}
