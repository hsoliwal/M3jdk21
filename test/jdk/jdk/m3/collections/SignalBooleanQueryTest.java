/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Mixed-type AND and OR signal queries agree with brute force
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SignalBooleanQuerySelfTest.java SignalBooleanQueryTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.SignalBooleanQueryTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Owning JUnit entrypoint over the deterministic original-source oracle. */
final class SignalBooleanQueryTest {
    @Test void mixedTypeAndOrAgainstIndependentBruteForce() {
        SignalBooleanQuerySelfTest.main(new String[0]);
    }
}
