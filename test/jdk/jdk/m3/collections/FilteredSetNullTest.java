/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Read-only filtered sets handle null members as their oracle does
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredSetNullContract.java FilteredSetNullTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.FilteredSetNullTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** JUnit adapter for the independent readonly set interior-null oracle. */
final class FilteredSetNullTest {
    @Test void readonlySetNullContract() {
        FilteredSetNullContract.runAll();
    }
}
