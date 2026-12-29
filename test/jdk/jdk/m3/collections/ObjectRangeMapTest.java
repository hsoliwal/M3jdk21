/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary The object range map agrees with reference ranges and full-width masks
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ObjectRangeMapSelfTest.java ObjectRangeMapTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.ObjectRangeMapTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Owning M3 JDK21 module JUnit regression gate, no provider adapters. */
final class ObjectRangeMapTest {
    @Test void referenceRangesAndFullWidthMasks() {
        ObjectRangeMapSelfTest.main(new String[0]);
    }
}
