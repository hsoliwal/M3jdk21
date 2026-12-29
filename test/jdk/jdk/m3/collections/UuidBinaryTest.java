/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary The other Uuid128 variant round-trips canonically
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/UuidBinarySelfTest.java UuidBinaryTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.UuidBinaryTest
 */

package jdk.m3.collections;
import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.UuidBinarySelfTest;
/** Owning-module JUnit test replaying the second donor Uuid128 variant's round-trip oracle on M3Uuid128 (recipe immutable-pools-20261106). */
final class UuidBinaryTest {
    @Test void canonicalRoundTripOfTheOtherVariant() {
        UuidBinarySelfTest.main(new String[0]);
    }
}
