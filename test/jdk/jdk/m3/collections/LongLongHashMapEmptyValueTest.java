/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Lookups of the long-to-long map with an empty value keep their contract
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongLongHashMapEmptyValueProof.java LongLongHashMapEmptyValueTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.LongLongHashMapEmptyValueTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Runs the same unboxed Java oracle under Maven Surefire as the standalone JDK21 gate. */
class LongLongHashMapEmptyValueTest {
    @Test
    void emptyAndNonemptyValueLookupContracts() {
        LongLongHashMapEmptyValueProof.main(new String[0]);
    }
}
