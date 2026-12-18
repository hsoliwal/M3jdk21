// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The zero-mask fast path of arrays, indexes and state masks gives the same results
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ZeroMaskArrayFastPathProof.java ZeroMaskArrayFastPathTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.ZeroMaskArrayFastPathTest
 */

package jdk.m3.collections;
import org.junit.jupiter.api.Test;

/** Maven/JUnit adapter for actual M3 array/index/state-mask contract proof. */
final class ZeroMaskArrayFastPathTest {
    @Test void noOpWindowAndPrimitiveMaskCompactionStayContractIdentical() {
        ZeroMaskArrayFastPathProof.main(new String[0]);
    }
}
