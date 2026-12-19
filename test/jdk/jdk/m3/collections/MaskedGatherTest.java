// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Masked gathers agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          MaskedGatherContract.java MaskedGatherTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.MaskedGatherTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Fused masked gather: standalone Java/native differential oracle. */
//FLLDCIM: RELOCATE - donor blob 88ce86d76bfd at d5ad5090d87e; recipe m3/collections/qualification/census2-t1-20261106/relocate.py v5
final class MaskedGatherTest {
    @Test
    void nativeAndJavaMaskedIndexParity() {
        MaskedGatherContract.main(new String[0]);
    }
}
