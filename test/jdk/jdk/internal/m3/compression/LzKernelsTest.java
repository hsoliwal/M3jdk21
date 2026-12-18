// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The LZ kernels agree with a regression oracle, and with the native library when it is
 *          configured
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.internal.m3.compression:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED LzSelfTest.java
 *          LzKernelsTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.internal.m3.compression.LzKernelsTest
 */

package jdk.internal.m3.compression;

import org.junit.jupiter.api.Test;

//FLLDCIM: RELOCATE - donor https://github.com/hsoliwal/com.synexia/blob/6fdee5330b8ab005005785aeff0d1105ba40d12c/synexia-algo/src/test/java/com/synexia/algorithms/compression/M3LzKernelsTest.java blob 02b0acaa959f; recipe m3/compression/recipe/compression-20261106/relocate.py v3
final class LzKernelsTest {
    @Test
    void regressionOracleAndNativeWhenConfigured() throws Exception {
        LzSelfTest.runAll();
    }
}
