/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Signal domain policies keep certified progressive bounds and ranking
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SignalDomainPolicySelfTest.java SignalDomainPolicyTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.SignalDomainPolicyTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Owning M3JDK 21 collections JUnit entrypoint, not a replacement JDK API. */
final class SignalDomainPolicyTest {
    @Test
    void certifiedProgressiveBoundsAndDomainRanking() throws Exception {
        SignalDomainPolicySelfTest.main(new String[0]);
    }
}
