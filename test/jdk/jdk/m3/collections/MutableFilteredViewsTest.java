/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Mutable filtered navigable views stay live and keep their contracts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          MutableFilteredViewsContract.java MutableFilteredViewsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.MutableFilteredViewsTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Same oracle as the standalone strict-Java-21 execution, under the canonical JUnit lane. */
final class MutableFilteredViewsTest {
    @Test void liveMutableNavigableContracts() {
        MutableFilteredViewsContract.main(new String[0]);
    }
}
