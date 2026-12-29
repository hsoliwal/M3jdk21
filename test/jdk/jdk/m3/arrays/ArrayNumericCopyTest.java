/* SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Numeric copy of arrays gives the results of the default interface methods
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ArrayNumericCopySelfTest.java ArrayNumericCopyTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.arrays.ArrayNumericCopyTest
 */

package jdk.m3.arrays;

import org.junit.jupiter.api.Test;

final class ArrayNumericCopyTest {
    @Test
    void numericCopyMatchesDefaultInterfaceBehavior() throws InterruptedException {
        ArrayNumericCopySelfTest.runContract();
    }
}
