// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Reversed read-only sorted and navigable views keep one backing source and refuse
 *          mutation
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredSortedDuplicateMethodRepair20261019Test.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.FilteredSortedDuplicateMethodRepair20261019Test
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.NavigableSet;
import java.util.SortedSet;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * Java 21 read-only sorted/navigable wrapper regression for the canonical
 * single-declaration replay. Backing storage remains the original JDK owner.
 */
final class FilteredSortedDuplicateMethodRepair20261019Test {
    @Test
    void sortedReversedKeepsSingleBackingSourceAndStrictMutationRefusal() {
        TreeSet<Integer> parent = new TreeSet<>(
                List.of(1, 2, 3, 4, 5, 6, 7));
        SortedSet<Integer> filtered = FilteredViews.filter(
                (SortedSet<Integer>) parent, number -> (number & 1) == 0);
        SortedSet<Integer> reversed = filtered.reversed();
        assertEquals(List.of(6, 4, 2), new ArrayList<>(reversed));
        assertEquals(Integer.valueOf(2), filtered.first());
        assertEquals(Integer.valueOf(6), reversed.first());

        parent.add(8);
        assertEquals(List.of(8, 6, 4, 2), new ArrayList<>(reversed));
        assertEquals(Integer.valueOf(8), reversed.first());
        assertThrows(UnsupportedOperationException.class, filtered::removeFirst);
        assertThrows(UnsupportedOperationException.class, filtered::removeLast);
        assertThrows(UnsupportedOperationException.class, reversed::removeFirst);
        assertThrows(UnsupportedOperationException.class, reversed::removeLast);
        assertThrows(UnsupportedOperationException.class, () -> reversed.addFirst(10));
    }

    @Test
    void navigableReversedPreservesRangeMembershipNavigationAndBackingChanges() {
        TreeSet<Integer> parent = new TreeSet<>(
                List.of(1, 2, 3, 4, 5, 6, 7, 8, 9));
        NavigableSet<Integer> filtered = FilteredViews.filter(
                (NavigableSet<Integer>) parent, number -> (number & 1) == 0);
        assertEquals(Integer.valueOf(4), filtered.floor(5));
        assertEquals(Integer.valueOf(4), filtered.lower(6));
        assertEquals(Integer.valueOf(6), filtered.ceiling(5));
        assertEquals(Integer.valueOf(8), filtered.higher(6));

        NavigableSet<Integer> limited = filtered.subSet(2, true, 8, true);
        NavigableSet<Integer> descending = limited.reversed();
        assertEquals(List.of(8, 6, 4, 2), new ArrayList<>(descending));
        assertEquals(Integer.valueOf(8), descending.first());
        assertThrows(UnsupportedOperationException.class, limited::pollFirst);
        assertThrows(UnsupportedOperationException.class, descending::pollLast);
    }
}
