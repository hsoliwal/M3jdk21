/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

/*
 * @test
 * @summary The monitored operations and the range copy of Vector, Hashtable and
 *          CopyOnWriteArrayList stay correct while another thread changes the collection
 * @run junit MonitoredThreadSafeCollections
 */

import java.util.Hashtable;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Vector;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ProgressMonitor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MonitoredThreadSafeCollections {

    /** After the first element, lets a second thread write and gives it time to finish. */
    private static final class Intruder implements ProgressMonitor {
        private final Object owner;
        private final CountDownLatch written = new CountDownLatch(1);
        private final Thread writer;

        Intruder(Object owner, Runnable write) {
            this.owner = owner;
            writer = new Thread(() -> {
                write.run();
                written.countDown();
            });
            writer.setDaemon(true);
        }

        @Override
        public void worked(long units) {
            if (writer.getState() != Thread.State.NEW) return;
            writer.start();
            boolean locked = Thread.holdsLock(owner);
            try {
                // With the lock held the writer cannot finish, so waiting would only cost time.
                assertEquals(!locked, written.await(locked ? 0 : 60, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        }

        void finish() throws InterruptedException {
            assertTrue(written.await(60, TimeUnit.SECONDS), "the writer did not run");
        }
    }

    private static Vector<String> letters() {
        return new Vector<>(List.of("a", "b", "c"));
    }

    @Test
    void vectorSearches() throws InterruptedException {
        Vector<String> forward = letters();
        Intruder first = new Intruder(forward, () -> forward.add("x"));
        assertEquals(-1, forward.indexOfMonitored("x", first));
        first.finish();
        assertEquals(4, forward.size());

        Vector<String> backward = letters();
        Intruder last = new Intruder(backward, () -> backward.add("x"));
        assertEquals(0, backward.lastIndexOfMonitored("a", last));
        last.finish();
        assertEquals(3, backward.lastIndexOfMonitored("x", new ProgressMonitor() { }));
    }

    @Test
    void vectorTraversal() throws InterruptedException {
        Vector<String> vector = letters();
        Intruder visit = new Intruder(vector, () -> vector.add("x"));
        StringBuilder seen = new StringBuilder();
        vector.forEachMonitored(seen::append, visit);
        visit.finish();
        assertEquals("abc", seen.toString());
    }

    @Test
    void vectorRangeCopy() {
        Vector<String> vector = new Vector<>(List.of("a", "b", "c")) {
            private static final long serialVersionUID = 1L;

            // Both are not synchronized here, to show whether the copy holds the lock.
            @Override
            public int size() {
                assertTrue(Thread.holdsLock(this), "size read without the lock");
                return super.size();
            }

            @Override
            public ListIterator<String> listIterator(int index) {
                assertTrue(Thread.holdsLock(this), "elements read without the lock");
                return super.listIterator(index);
            }
        };
        Object[] target = new Object[4];
        vector.copyRangeToArray(1, 2, target, 1);
        assertArrayEquals(new Object[] {null, "b", "c", null}, target);
    }

    @Test
    void hashtableValueSearch() throws InterruptedException {
        Hashtable<Integer, String> table = new Hashtable<>(Map.of(1, "a", 2, "b", 3, "c"));
        Intruder search = new Intruder(table, () -> table.put(4, "x"));
        assertFalse(table.containsValueMonitored("y", search));
        search.finish();
        assertTrue(table.containsValueMonitored("x", new ProgressMonitor() { }));
    }

    /** Every size read is followed at once by a removal, as another thread could do it. */
    private static CopyOnWriteArrayList<String> shrinking() {
        return new CopyOnWriteArrayList<>(List.of("a", "b")) {
            private static final long serialVersionUID = 1L;

            @Override
            public int size() {
                int size = super.size();
                clear();
                return size;
            }
        };
    }

    @Test
    void copyOnWriteUsesOneSnapshot() {
        assertEquals(1, shrinking().lastIndexOfMonitored("b", new ProgressMonitor() { }));
        Object[] target = new Object[2];
        shrinking().copyRangeToArray(0, 2, target, 0);
        assertArrayEquals(new Object[] {"a", "b"}, target);
        assertThrows(IndexOutOfBoundsException.class,
                () -> new CopyOnWriteArrayList<>(List.of("a")).copyRangeToArray(1, 1, target, 0));
    }

    @Test
    void copyOnWriteViewsUseOneSnapshot() throws InterruptedException {
        useView(new CopyOnWriteArrayList<String>().subList(0, 0));
        useView(new CopyOnWriteArrayList<String>().reversed());
    }

    private static void useView(List<String> view) throws InterruptedException {
        ProgressMonitor quiet = new ProgressMonitor() { };
        List<String> elements = List.of("a", "b", "c", "a");
        view.addAll(elements);
        assertEquals(1, view.lastIndexOfMonitored("b", quiet));
        assertEquals(-1, view.lastIndexOfMonitored("x", quiet));
        Object[] target = new Object[4];
        view.copyRangeToArray(1, 2, target, 1);
        assertArrayEquals(new Object[] {null, "b", "c", null}, target);
        assertThrows(IndexOutOfBoundsException.class,
                () -> view.copyRangeToArray(3, 2, target, 0));

        AtomicBoolean done = new AtomicBoolean();
        Thread writer = new Thread(() -> {
            while (!done.get()) {
                view.clear();
                view.addAll(elements);
            }
        });
        writer.start();
        try {
            for (int read = 0; read < 100_000; read++) {
                int last = view.lastIndexOfMonitored("a", quiet);
                assertTrue(last == 3 || last == -1, "index " + last);
                try {
                    view.copyRangeToArray(0, 4, target, 0);
                    assertArrayEquals(elements.toArray(), target);
                } catch (IndexOutOfBoundsException empty) {
                    // The view had no elements at that moment.
                }
            }
        } finally {
            done.set(true);
            writer.join();
        }
    }
}
