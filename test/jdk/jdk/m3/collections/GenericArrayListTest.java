/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The generic array list and its indexed snapshot agree with the JDK
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          GenericArrayListSelfTest.java GenericArrayListTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.GenericArrayListTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Run the independent Java 21 differential oracle under the owning Maven test gate. */
public final class GenericArrayListTest {
    @Test public void objectArrayListAndIndexedSnapshot() throws Exception {
        GenericArrayListSelfTest.main(new String[0]);
    }
}
