// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Output of the four-way LZ index round-trips through every decoder
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.internal.m3.compression:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          CompressionDecoderAgreement.java CompressionFormatOracle.java
 *          CompressionSpecDecoders.java LzFourWayEncodingProbe.java LzFourWayEncodingProbeTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.internal.m3.compression.LzFourWayEncodingProbeTest
 */

package jdk.internal.m3.compression;

import org.junit.jupiter.api.Test;

/** Runs the four-way encoding probe (encoder twin over both indexes; four-way wires through every decoder). */
final class LzFourWayEncodingProbeTest {
    @Test
    void fourWayIndexOutputRoundTrips() throws Throwable {
        System.out.print(LzFourWayEncodingProbe.runAll());
    }
}
