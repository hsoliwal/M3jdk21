// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Batch pair distances over longs agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/LongPairDistanceContract.java LongPairDistanceTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LongPairDistanceTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.LongPairDistanceContract;

/** Existing M3JDK 21 collection reactor adapter for JNI/Java pair distance contract. */
//FLLDCIM: RELOCATE - donor blob 7dbc1c1bc8f7 at d5ad5090d87e; recipe m3/collections/qualification/census2-c4-20261106/relocate.py v1
final class LongPairDistanceTest {
    @Test void batchPairDistanceJavaAndJniParity() {
        LongPairDistanceContract.contracts();
    }
}
