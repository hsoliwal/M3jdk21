/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary SDK partitions, bags and filters keep their recovered contracts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SdkRecoverySelfTest.java SdkRecoveryTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.SdkRecoveryTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** JUnit adapter for the reusable M3 SDK partition/bag/filter contract oracle. */
final class SdkRecoveryTest {
    @Test void exactSdkRecoveryContract() {
        SdkRecoverySelfTest.main(new String[0]);
    }
}
