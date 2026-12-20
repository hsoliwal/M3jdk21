// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The JNI and Java LZ prefix kernels agree when -Dm3.lz.library names a built library
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.internal.m3.compression:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          CompressionFormatOracle.java CompressionSpecDecoders.java LzNativeParityProbe.java
 *          LzNativeParityProbeTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.internal.m3.compression.LzNativeParityProbeTest
 */

package jdk.internal.m3.compression;

import org.junit.jupiter.api.Test;

/** Runs the native parity probe when m3.lz.library names a built library (-Pnative-linux); prints SKIPPED otherwise. */
final class LzNativeParityProbeTest {
    @Test
    void jniAndJavaPrefixKernelsAgree() throws Exception {
        System.out.print(LzNativeParityProbe.runIfConfigured());
    }
}
