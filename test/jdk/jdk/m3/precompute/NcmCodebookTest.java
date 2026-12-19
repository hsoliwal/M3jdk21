// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The nearest codes agree with an exact reference
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.precompute:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          NcmCodebookParity.java NcmCodebookTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.precompute.NcmCodebookTest
 */

package jdk.m3.precompute;

import org.junit.jupiter.api.Test;

final class NcmCodebookTest {
  @Test
  void exactOracleAndNativeParity() throws Exception {
    if (Boolean.getBoolean("m3.precompute.requireLegacyNative")) {
      org.junit.jupiter.api.Assertions.assertTrue(NativePrecomputeOps.available(),
          "legacy precompute ABI must load");
      org.junit.jupiter.api.Assertions.assertTrue(NativePrecomputeOps.tuplesAvailable(),
          "legacy tuple ABI must load");
      org.junit.jupiter.api.Assertions.assertFalse(NativePrecomputeOps.ncmCodebookAvailable(),
          "legacy library must lack NCM feature");
    }
    NcmCodebookParity.verify(Boolean.getBoolean("m3.precompute.requireNcmNative"),
        Boolean.getBoolean("m3.precompute.forbidNcmNative"));
  }
}
