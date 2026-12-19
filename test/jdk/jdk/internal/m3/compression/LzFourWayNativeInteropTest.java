// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The native four-way LZ candidate prefix agrees with the Java one
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.internal.m3.compression:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          LzFourWayNativeInteropSelfTest.java LzFourWayNativeInteropTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.internal.m3.compression.LzFourWayNativeInteropTest
 */

package jdk.internal.m3.compression;

import org.junit.jupiter.api.Test;

//FLLDCIM: RELOCATE - donor https://github.com/hsoliwal/com.synexia/blob/6fdee5330b8ab005005785aeff0d1105ba40d12c/synexia-algo/src/test/java/com/synexia/algorithms/compression/M3LzFourWayNativeInteropTest.java blob 5016af674383; recipe m3/compression/recipe/compression-20261106/relocate.py v3
final class LzFourWayNativeInteropTest {
    @Test
    void candidatePrefixDifferential() throws Exception {
        LzFourWayNativeInteropSelfTest.runAll();
    }
}
