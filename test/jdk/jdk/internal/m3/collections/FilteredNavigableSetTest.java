// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Filtered navigable set views keep order, ranges, live changes and read-only refusals
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredNavigableSetTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.FilteredNavigableSetTest
 */

package jdk.internal.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NavigableSet;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class FilteredNavigableSetTest {
    @Test
    void preservesOrderingRangeSemanticsAndLiveBackingChanges() {
        NavigableSet<Integer> backing = new TreeSet<>(List.of(1, 2, 3, 4, 5, 6, 7, 8));
        NavigableSet<Integer> even = FilteredNavigableSet.view(backing, x -> x % 2 == 0);
        assertEquals(List.of(2, 4, 6, 8), new ArrayList<>(even));
        assertEquals(4, even.size());
        assertEquals(2, even.first());
        assertEquals(8, even.last());
        assertEquals(4, even.lower(5));
        assertEquals(4, even.floor(5));
        assertEquals(6, even.ceiling(5));
        assertEquals(6, even.higher(5));
        assertEquals(List.of(6, 4, 2), new ArrayList<>(even.headSet(7, false).descendingSet()));
        assertEquals(List.of(4, 6), new ArrayList<>(even.subSet(3, true, 7, false)));
        backing.add(10);
        assertEquals(10, even.last());
        backing.remove(2);
        assertEquals(4, even.first());
        assertFalse(even.contains(3));
        assertTrue(even.contains(10));
    }

    @Test
    void readOnlyViewsRejectAllMutatorsIncludingIteratorRemove() {
        NavigableSet<Integer> backing = new TreeSet<>(List.of(1, 2, 3));
        NavigableSet<Integer> view = FilteredNavigableSet.view(backing, x -> x > 1);
        assertThrows(UnsupportedOperationException.class, () -> view.add(4));
        assertThrows(UnsupportedOperationException.class, () -> view.remove(2));
        assertThrows(UnsupportedOperationException.class, view::pollFirst);
        assertThrows(UnsupportedOperationException.class, view::pollLast);
        assertThrows(UnsupportedOperationException.class, view::clear);
        assertThrows(UnsupportedOperationException.class, () -> view.removeIf(x -> true));
        assertThrows(UnsupportedOperationException.class, () -> view.addAll(List.of(5)));
        assertThrows(UnsupportedOperationException.class, () -> view.removeAll(List.of(2)));
        assertThrows(UnsupportedOperationException.class, () -> view.retainAll(List.of(2)));
        var iterator = view.iterator();
        iterator.next();
        assertThrows(UnsupportedOperationException.class, iterator::remove);
        assertEquals(List.of(1, 2, 3), new ArrayList<>(backing));
    }

    @Test
    void reversedComparatorAndEmptyResultsKeepNavigableContracts() {
        NavigableSet<Integer> reversed = new TreeSet<>(Comparator.reverseOrder());
        reversed.addAll(List.of(1, 2, 3, 4, 5, 6));
        NavigableSet<Integer> even = FilteredNavigableSet.view(reversed, x -> x % 2 == 0);
        assertEquals(List.of(6, 4, 2), new ArrayList<>(even));
        assertEquals(List.of(2, 4, 6), new ArrayList<>(even.descendingSet()));
        assertEquals(6, even.first());
        assertEquals(2, even.last());
        assertEquals(6, even.lower(5));
        assertEquals(4, even.higher(5));
        NavigableSet<Integer> none = FilteredNavigableSet.view(reversed, x -> x < 0);
        assertTrue(none.isEmpty());
        assertThrows(java.util.NoSuchElementException.class, none::first);
        assertThrows(java.util.NoSuchElementException.class, none::last);
        assertEquals(null, none.lower(4));
    }

    @Test
    void comparatorEquivalentDifferentObjectsRemainMembers() {
        NavigableSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.add("Alpha");
        NavigableSet<String> view = FilteredNavigableSet.view(names, x -> true);
        assertTrue(view.contains("ALPHA"));
    }
}
