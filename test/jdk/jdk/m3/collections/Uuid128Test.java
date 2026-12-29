/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary The 128-bit UUID record parses, orders, indexes and hashes as specified
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/Uuid128SelfTest.java Uuid128Test.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.Uuid128Test
 */

package jdk.m3.collections;
import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.Uuid128SelfTest;
/** Owning-module JUnit test of the relocated 128-bit UUID record, vector and hash index (recipe immutable-pools-20261106). */
final class Uuid128Test {
    @Test void parseBytesOrderVectorIndexAndFootprint() throws Exception {
        Uuid128SelfTest.main(new String[0]);
    }
}
