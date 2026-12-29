/*******************************************************************************
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Apache License, Version 2.0, or (at your option) the Eclipse
 * Public License 2.0, which are available at
 * https://www.apache.org/licenses/LICENSE-2.0 and
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 *
 * Contributors:
 *     Hitesh Soliwal (Synexia) - initial API and implementation
 *******************************************************************************/

/*
 * @test
 * @summary Read-only filtered sorted views refuse endpoint writes without inspecting an empty
 *          source
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredSortedReadOnlyForward20261019Test.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.FilteredSortedReadOnlyForward20261019Test
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableSet;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Real Java 21 empty-endpoint/reversed/backed filtering contract. */
final class FilteredSortedReadOnlyForward20261019Test {
    @Test void rejectsEndpointWritesWithoutInspectingAnEmptyFilteredSource() {
        TreeSet<Integer> parent = new TreeSet<>(List.of(1, 3, 5));
        AtomicInteger invocations = new AtomicInteger();
        java.util.function.Predicate<Integer> even = n -> {
            invocations.incrementAndGet();
            return (n & 1) == 0;
        };
        SortedSet<Integer> sorted = FilteredViews.filter((SortedSet<Integer>) parent, even);
        NavigableSet<Integer> navigable = FilteredViews.filter(
                (NavigableSet<Integer>) parent, even);

        assertThrows(UnsupportedOperationException.class, sorted::removeFirst);
        assertThrows(UnsupportedOperationException.class, sorted::removeLast);
        assertThrows(UnsupportedOperationException.class, sorted.reversed()::removeFirst);
        assertThrows(UnsupportedOperationException.class, sorted.reversed()::removeLast);
        assertThrows(UnsupportedOperationException.class, navigable::removeFirst);
        assertThrows(UnsupportedOperationException.class, navigable::removeLast);
        assertThrows(UnsupportedOperationException.class, navigable.reversed()::removeFirst);
        assertThrows(UnsupportedOperationException.class, navigable.reversed()::removeLast);
        assertEquals(0, invocations.get(), "rejected writes must not run predicates");
    }

    @Test void sortedReversalAndNavigableRangesRetainOneLiveBackingOwner() {
        TreeSet<Integer> parent = new TreeSet<>(List.of(1, 2, 3, 4, 5, 6, 7));
        SortedSet<Integer> sorted = FilteredViews.filter((SortedSet<Integer>) parent,
                n -> (n & 1) == 0);
        SortedSet<Integer> reverse = sorted.reversed();
        assertEquals(List.of(6, 4, 2), new ArrayList<>(reverse));
        parent.add(8);
        assertEquals(List.of(8, 6, 4, 2), new ArrayList<>(reverse));
        assertEquals(Integer.valueOf(8), reverse.first());
        assertEquals(Integer.valueOf(2), reverse.last());
        assertThrows(UnsupportedOperationException.class, reverse::removeFirst);

        NavigableSet<Integer> selected = FilteredViews.filter(
                (NavigableSet<Integer>) parent, n -> (n & 1) == 0);
        assertEquals(Integer.valueOf(4), selected.floor(5));
        assertEquals(Integer.valueOf(6), selected.ceiling(5));
        NavigableSet<Integer> range = selected.subSet(2, true, 8, true);
        assertEquals(List.of(8, 6, 4, 2), new ArrayList<>(range.reversed()));
        parent.remove(8);
        assertEquals(List.of(6, 4, 2), new ArrayList<>(range.reversed()));
        assertThrows(UnsupportedOperationException.class, range.reversed()::removeFirst);
    }
}
