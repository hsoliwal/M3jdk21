/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Bounded filtered sets and maps agree with the JDK sorted and navigable collections
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          BoundedFilteredNavigationContract.java BoundedFilteredNavigationTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.BoundedFilteredNavigationTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Actual owner behavior against JDK 21 sorted/navigable interfaces. */
final class BoundedFilteredNavigationTest {
    @Test void boundedSetAndMapDifferential() {
        BoundedFilteredNavigationContract.run();
    }
}
