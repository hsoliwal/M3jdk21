/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Compound signals keep their numerical and selection contract
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SignalDimensionsContract.java SignalDimensionsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.SignalDimensionsTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** JUnit entrypoint for the independent numerical/selection differential oracle. */
class SignalDimensionsTest {
    @Test
    void compoundSignalContract() {
        SignalDimensionsContract.main(new String[0]);
    }
}
