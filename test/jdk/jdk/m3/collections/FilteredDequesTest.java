// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Filtered deques are live, follow their owner and remove physically
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredDequeContract.java FilteredDequeOwnerMembershipContract.java
 *          FilteredDequesTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.FilteredDequesTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.junit.jupiter.api.Test;

final class FilteredDequesTest {
    @Test void liveFilteredDequeContracts() {
        FilteredDequeContract.main(new String[0]);
    }

    @Test void backingOwnerMembershipAndPhysicalRemoval() {
        FilteredDequeOwnerMembershipContract.main(new String[0]);
    }

    @Test void existingPackedM3LinkedListIsTheOnlyPayloadOwner() {
        var backing = new M3LinkedList<Integer>();
        backing.addLast(1);
        backing.addLast(2);
        backing.addLast(3);
        backing.addLast(4);
        var selected = FilteredDeques.filtered(backing, n -> (n & 1) == 0);
        assertEquals(List.of(2, 4), new ArrayList<>(selected));
        Iterator<Integer> cursor = selected.iterator();
        assertEquals(2, cursor.next());
        assertTrue(cursor.hasNext()); // prefetched element must not be removed
        cursor.remove();
        assertEquals(List.of(1, 3, 4), new ArrayList<>(backing));
        assertEquals(4, selected.reversed().getFirst());
        assertFalse(selected.isEmpty());
        selected.clear();
        assertEquals(List.of(1, 3), new ArrayList<>(backing));
    }
}
