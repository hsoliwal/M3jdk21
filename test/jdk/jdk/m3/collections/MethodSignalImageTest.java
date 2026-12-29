/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Method signal images keep their sealed image and graph contracts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          MethodSignalImageSelfTest.java MethodSignalImageTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.MethodSignalImageTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Exercises the original primitive owners and the method-image contract oracle. */
public final class MethodSignalImageTest {
    @Test public void sealedMethodImageAndGraphDifferential() {
        MethodSignalImageSelfTest.runAll();
    }
}
