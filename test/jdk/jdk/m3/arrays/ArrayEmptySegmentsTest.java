/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Joined arrays with empty segments keep their coordinates, empty descriptors and native
 *          projection
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ArrayEmptySegmentsSelfTest.java ArrayEmptySegmentsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.arrays.ArrayEmptySegmentsTest
 */

package jdk.m3.arrays;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

final class ArrayEmptySegmentsTest {
    @Test
    void preservesJoinedCoordinatesEmptyDescriptorsAndNativeProjection() {
        String library = System.getProperty("m3.arrays.native.path");
        if (library != null && !library.isBlank()) ArrayNative.load(Path.of(library));
        ArrayEmptySegmentsSelfTest.runContract();
    }
}
