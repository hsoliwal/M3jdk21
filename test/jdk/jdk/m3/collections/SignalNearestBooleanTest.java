/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Nearest Boolean signal masks over exact integers keep their contract
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SignalNearestBooleanSelfTest.java SignalNearestBooleanTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.SignalNearestBooleanTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Original Maven/JUnit entrypoint over first-party typed source owners. */
final class SignalNearestBooleanTest {
    @Test void originalSourceExactIntegerMaskNearest() {
        SignalNearestBooleanSelfTest.main(new String[0]);
    }
}
