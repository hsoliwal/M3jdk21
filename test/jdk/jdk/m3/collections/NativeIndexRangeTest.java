/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Native index range snapshots keep their contracts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open java.management
 * @compile --patch-module jdk.m3.collections=${test.src}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED,java.management NativeIndexRangeSelfTest.java
 *          NativeIndexRangeTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED,java.management
 *          jdk.m3.collections.NativeIndexRangeTest
 */

package jdk.m3.collections;
import org.junit.jupiter.api.Test;
final class NativeIndexRangeTest {
    @Test void snapshotContracts() throws Exception {
        NativeIndexRangeSelfTest.main(new String[]{
                IndexMaskCompactor.nativeAvailable() ? "legacy" : "none", "sharing"});
    }
}
