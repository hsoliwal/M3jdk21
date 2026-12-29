// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The compressed chunk cache agrees with a LinkedHashMap model over seeded operations
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.internal.m3.compression:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          CompressedChunkCacheModel.java CompressedChunkCacheModelTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.internal.m3.compression.CompressedChunkCacheModelTest
 */

package jdk.internal.m3.compression;

import org.junit.jupiter.api.Test;

/** Runs the reference-model oracle of the chunk cache (5 configurations x 40,000 seeded operations). */
final class CompressedChunkCacheModelTest {
    @Test
    void cacheAgreesWithTheLinkedHashMapModel() throws Throwable {
        System.out.print(CompressedChunkCacheModel.runAll());
    }
}
