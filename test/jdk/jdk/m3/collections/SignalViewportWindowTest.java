/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Signal viewport windows agree with a Boolean oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SignalViewportWindowSelfTest.java SignalViewportWindowTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.SignalViewportWindowTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Run original-source window pagination and independent Boolean oracle. */
final class SignalViewportWindowTest {
    @Test void exactWindows() {
        SignalViewportWindowSelfTest.main(new String[0]);
    }
}
