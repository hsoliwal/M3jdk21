// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The vector search gives the same rows as a full sort
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.io/jdk.m3.optane:+open
 * @compile --patch-module jdk.m3.io=${test.src} --add-reads jdk.m3.io=ALL-UNNAMED
 *          PmemVectorSearchSmokeTest.java PmemVectorSearchJUnitTest.java
 * @run junit/othervm --patch-module jdk.m3.io=${test.classes} --add-reads jdk.m3.io=ALL-UNNAMED
 *          jdk.m3.optane.PmemVectorSearchJUnitTest
 */

package jdk.m3.optane;

import org.junit.jupiter.api.Test;

/** Full-sort oracle, input refusal, large offset and close-lease checks. */
public final class PmemVectorSearchJUnitTest {
    @Test void fileVectors() throws Exception { PmemVectorSearchSmokeTest.run(PmemBackend.FILE); }
    @Test void nativeVectors() throws Exception {
        if (Boolean.getBoolean("pmem.streaming.native")) PmemVectorSearchSmokeTest.run(
                PmemBackend.POSIX);
    }
}
