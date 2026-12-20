/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Key and value callbacks during hash lookups never damage or misdirect the owner
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          HashReentrantLookupSelfTest.java HashReentrantLookupTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.HashReentrantLookupTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Runs the re-entrant key/value callback contract of the hash slot-map owners under the Maven suite. */
//FLLDCIM: MRL - recipe HASH_REENTRANT_GUARD v1, m3/collections/qualification/hash-reentrant-guard-20261107
final class HashReentrantLookupTest {
    @Test void keyAndValueCallbacksNeverDamageOrMisdirectTheOwner() {
        HashReentrantLookupSelfTest.main(new String[0]);
    }
}
