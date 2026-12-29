// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Index mask lane kernels agree with a Java 21 oracle, and natively when configured
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexMaskLaneKernelProof.java IndexMaskLaneKernelTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IndexMaskLaneKernelTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

//FLLDCIM: RELOCATE - donor blob 53671cc7b5f8 at ac5feec00a6d; recipe m3/collections/recipe/entryless-lane-kernel-20261106/relocate.py v3
class IndexMaskLaneKernelTest {
    @Test void deterministicJava21OracleAndNativeWhenConfigured() {
        IndexMaskLaneKernelProof.main(new String[0]);
    }
}
