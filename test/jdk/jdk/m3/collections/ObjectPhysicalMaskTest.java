// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Physical object masks agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ObjectPhysicalMaskSelfTest.java ObjectPhysicalMaskTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.ObjectPhysicalMaskTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Source-sealed Maven/JUnit adapter for the independent Java/JNI parity contract. */
final class ObjectPhysicalMaskTest {
    @Test void contracts() {
        ObjectPhysicalMaskSelfTest.main(new String[0]);
    }
}
