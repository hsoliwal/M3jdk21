// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Counts of smaller values to the right are stable and do not copy the owner's payload
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongCountSmallerRightContract.java LongCountSmallerRightTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.LongCountSmallerRightTest
 */

package jdk.internal.m3.collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

/** Original M3JDK 21 LC315 Java/JNI primitive index-merging contracts. */
//FLLDCIM: RELOCATE - donor blob ce53d077c93d at d5ad5090d87e; recipe m3/collections/qualification/census2-c4-20261106/relocate.py v1
final class LongCountSmallerRightTest {
    @Test
    void countSmallerRightIsStableAndDoesNotCopyOwnerPayload() {
        LongCountSmallerRightContract.main(new String[0]);
        assertArrayEquals(new int[] {2, 1, 1, 0},
                LongRankIndex.countSmallerAfterSelf(new long[] {5, 2, 6, 1}));
    }
}
