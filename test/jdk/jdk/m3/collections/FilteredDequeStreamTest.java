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
 * @summary Streams of filtered deques follow live demand, and the packed deque stays the only owner
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredDequeStreamContract.java FilteredDequeStreamTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.FilteredDequeStreamTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Java21/JUnit execution and the original M3 packed collection owner. */
final class FilteredDequeStreamTest {
    @Test void adversarialLiveStreamDemand() {
        FilteredDequeStreamContract.main(new String[0]);
    }

    @Test void originalPackedDequeRemainsTheSoleElementOwner() {
        M3LinkedList<Integer> owner = new M3LinkedList<>();
        owner.addLast(1);
        owner.addLast(2);
        owner.addLast(3);
        owner.addLast(4);
        var selected = FilteredDeques.filtered(owner, x -> (x & 1) == 0);
        assertEquals(List.of(2, 4), selected.stream().toList());
        assertEquals(List.of(4, 2), selected.reversed().stream().toList());
        assertEquals(2, selected.pollFirst());
        assertEquals(List.of(1, 3, 4), new ArrayList<>(owner));
        assertTrue(selected.contains(4));
    }
}
