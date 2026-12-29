/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Signal queries keep their results under cancellation and progress reporting
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SignalExecutionPressureSelfTest.java SignalExecutionPressureTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.SignalExecutionPressureTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Product-owning executable Java21 JUnit endpoint, no test-framework replacement. */
final class SignalExecutionPressureTest {
    @Test void cancellationAndProgressPreserveExactQueryContracts() {
        SignalExecutionPressureSelfTest.main(new String[0]);
    }
}
