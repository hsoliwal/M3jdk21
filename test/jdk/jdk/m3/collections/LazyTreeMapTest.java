// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// Modified 2026 by Hitesh Soliwal and Contributors to the Synexia Project: Synexia-to-M3 package/type adaptation.
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The lazy tree map keeps the packed tree provider contract
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LazyTreeMapSelfTest.java LazyValueStateSelfTest.java LazyTreeMapTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LazyTreeMapTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

final class LazyTreeMapTest {
    @Test void actualPackedTreeProviderContract() throws Exception {
        LazyTreeMapSelfTest.main(new String[0]);
    }
}
