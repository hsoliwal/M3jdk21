// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Prepared three-way lane partitions agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/LanePartition3PreparedContract.java
 *          LanePartition3PreparedTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LanePartition3PreparedTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.LanePartition3PreparedContract;

/** Java/JNI primitive three-way partition contract, preserving the Java owner. */
//FLLDCIM: RELOCATE - donor blob 6c25241f09af at d5ad5090d87e; recipe m3/collections/qualification/census2-t1-20261106/relocate.py v5
final class LanePartition3PreparedTest {
    @Test void javaAndNativePreparedPartition3() {
        LanePartition3PreparedContract.contracts();
    }
}
