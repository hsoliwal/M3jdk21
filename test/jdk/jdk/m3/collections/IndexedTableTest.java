/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Indexed tables keep slots, rows, columns, masks and state
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexedTableSelfTest.java IndexedTableTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IndexedTableTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Uses the actual target module's M3 primitive owners and JUnit engine. */
final class IndexedTableTest {
    @Test void arraySlotRowColumnMasksAndState() {
        IndexedTableSelfTest.main(new String[0]);
    }
}
