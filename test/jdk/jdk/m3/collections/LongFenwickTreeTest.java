// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary The long Fenwick tree answers exactly and refuses negative points and overflow
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongFenwickTreeTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LongFenwickTreeTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import jdk.m3.collections.range.LongFenwickTree;

final class LongFenwickTreeTest {
    @Test
    void exactQueriesAndMutationsMatchTheDocumentedFenwickContract() {
        LongFenwickTree tree = new LongFenwickTree(new long[] {1, 2, 3, 4, 5});
        assertEquals(5, tree.size());
        assertEquals(3, tree.point(2));
        assertEquals(6, tree.prefixSum(3));
        assertEquals(9, tree.rangeSum(1, 4));
        assertEquals(15, tree.total());

        assertEquals(0, tree.lowerBound(1));
        assertEquals(1, tree.lowerBound(2));
        assertEquals(1, tree.lowerBound(3));
        assertEquals(2, tree.lowerBound(4));
        assertEquals(4, tree.lowerBound(15));
        assertEquals(5, tree.lowerBound(16));

        tree.add(2, 7);
        assertEquals(10, tree.point(2));
        assertEquals(22, tree.total());
        tree.set(4, 1);
        assertEquals(18, tree.total());

        tree.clear();
        assertEquals(0, tree.total());
        assertEquals(0, tree.point(0));
        assertEquals(0, tree.point(4));
    }

    @Test
    void lowerBoundRejectsNegativePoints() {
        LongFenwickTree tree = new LongFenwickTree(new long[] {1, 2});
        tree.set(0, -1);
        assertThrows(IllegalStateException.class, () -> tree.lowerBound(1));
    }

    @Test
    void mutationOverflowIsFailureAtomic() {
        LongFenwickTree tree = new LongFenwickTree(new long[] {Long.MAX_VALUE, 0});
        assertThrows(ArithmeticException.class, () -> tree.add(1, 1));
        assertEquals(Long.MAX_VALUE, tree.point(0));
        assertEquals(0, tree.point(1));
        assertEquals(Long.MAX_VALUE, tree.total());
    }
}
