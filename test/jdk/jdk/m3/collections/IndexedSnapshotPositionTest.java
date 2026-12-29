/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Indexed snapshot positions agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexedSnapshotPositionProof.java IndexedSnapshotPositionTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.IndexedSnapshotPositionTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Maven/JUnit adapter delegates to the identical standalone Java21/JNI oracle. */
final class IndexedSnapshotPositionTest {
    @Test void javaAndOptionalNativePositions() {
        IndexedSnapshotPositionProof.main(new String[0]);
    }
}
