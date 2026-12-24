// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Compiled bit routes match the Java operation oracle for every primitive width
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          AddressedBitsSelfTest.java AddressedBitsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.arrays.AddressedBitsTest
 */

package jdk.m3.arrays;

import org.junit.jupiter.api.Test;

/** JUnit entry point for the deterministic million-operation-route differential proof. */
final class AddressedBitsTest {
    @Test
    void compiledRoutesMatchTheJavaOracle() {
        AddressedBitsSelfTest.main(new String[0]);
    }
}
