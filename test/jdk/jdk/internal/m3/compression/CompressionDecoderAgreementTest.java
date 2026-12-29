// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The donor decoders agree with the strict reference decoders on valid, malformed and
 *          fuzzed input
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.internal.m3.compression:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          CompressionDecoderAgreement.java CompressionFormatOracle.java
 *          CompressionSpecDecoders.java CompressionDecoderAgreementTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.internal.m3.compression.CompressionDecoderAgreementTest
 */

package jdk.internal.m3.compression;

import org.junit.jupiter.api.Test;

/** Runs the decoder agreement oracle (donor decoder pair vs the strict reference decoders: valid, malformed, fuzz). */
final class CompressionDecoderAgreementTest {
    @Test
    void donorDecodersAgreeWithReferenceDecoders() throws Throwable {
        System.out.print(CompressionDecoderAgreement.runAll());
    }
}
