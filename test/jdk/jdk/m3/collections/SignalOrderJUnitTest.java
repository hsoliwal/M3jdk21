/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Stable filtered signal order keeps exact Java semantics
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SignalOrderContract.java SignalOrderJUnitTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.SignalOrderJUnitTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Runs the same deterministic source-level oracle under the owning Maven/JUnit lifecycle. */
final class SignalOrderJUnitTest {
    @Test
    void stableFilteredSignalOrderPreservesExactJavaSemantics() {
        SignalOrderContract.main(new String[0]);
    }
}
