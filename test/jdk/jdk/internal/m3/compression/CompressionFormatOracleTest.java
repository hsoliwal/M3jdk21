// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Raw output of both encoders round-trips through the strict reference decoders, for
 *          seeded inputs
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.internal.m3.compression:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          CompressionFormatOracle.java CompressionSpecDecoders.java
 *          CompressionFormatOracleTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.internal.m3.compression.CompressionFormatOracleTest
 */

package jdk.internal.m3.compression;

import org.junit.jupiter.api.Test;

/** Runs the format oracle (100,000 seeded inputs through both encoders and the strict reference decoders). */
final class CompressionFormatOracleTest {
    @Test
    void rawEncodersRoundTripThroughSpecDecoders() throws Throwable {
        System.out.print(CompressionFormatOracle.runAll());
    }
}
