/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Array-backed generic queues and deques agree with the JDK 21 owners
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          GenericReferenceOwnersProof.java GenericReferenceOwnersTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.GenericReferenceOwnersTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Actual Maven/JUnit contract on M3 array-backed generic Queue/Deque owners. */
final class GenericReferenceOwnersTest {
    @Test void jdk21ReferenceOwnerDifferential() {
        GenericReferenceOwnersProof.main(new String[0]);
    }
}
