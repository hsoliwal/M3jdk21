// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The semantic identity of a text is exact
 * @modules jdk.m3.llm/jdk.m3.llm.projection:+open
 * @compile --patch-module jdk.m3.llm=${test.src} --add-reads jdk.m3.llm=ALL-UNNAMED
 *          M3SemanticIdentitySelfTest.java M3SemanticIdentityTest.java
 * @run junit/othervm --patch-module jdk.m3.llm=${test.classes} --add-reads jdk.m3.llm=ALL-UNNAMED
 *          jdk.m3.llm.projection.M3SemanticIdentityTest
 */

package jdk.m3.llm.projection;

import org.junit.jupiter.api.Test;

class M3SemanticIdentityTest {
  @Test
  void exactIdentityContract() throws Exception {
    M3SemanticIdentitySelfTest.main(new String[0]);
  }
}
