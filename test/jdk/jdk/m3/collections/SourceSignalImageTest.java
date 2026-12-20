/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Source signal images keep their seals and type relationships
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SourceSignalImageSelfTest.java SourceSignalImageTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.SourceSignalImageTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Original owning Java 21 M3 collections JUnit entrypoint. */
final class SourceSignalImageTest {
    @Test
    void sourceSealsAndPrimitiveKnownTypeRelationshipDifferential() throws Exception {
        SourceSignalImageSelfTest.main(new String[0]);
    }
}
