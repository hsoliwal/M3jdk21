/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The flat three-entry map keeps its contract
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          Flat3MapContract.java Flat3MapTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.Flat3MapTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Makes the unchanged deterministic collection oracle discoverable by Jupiter. */
final class Flat3MapTest {
    @Test
    void originalContract() throws Exception {
        Flat3MapContract.main(new String[0]);
    }
}
