/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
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
 * @bug 8392079
 * @summary A lookup of the next lower key does not return a key that was removed while a
 *          nearer key was still present
 * @modules java.base/java.util.concurrent:open
 * @run main LowerKeyDuringRemovalTest
 */

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Function;

public class LowerKeyDuringRemovalTest {
    private static final int ROUNDS = 200;

    private static final VarHandle HEAD;
    private static final VarHandle NODE;
    private static final VarHandle NEXT;
    private static final VarHandle KEY;
    private static final VarHandle VALUE;

    static {
        try {
            Class<?> map = ConcurrentSkipListMap.class;
            Class<?> index = Class.forName(map.getName() + "$Index");
            Class<?> node = Class.forName(map.getName() + "$Node");
            MethodHandles.Lookup lookup =
                    MethodHandles.privateLookupIn(map, MethodHandles.lookup());
            HEAD = lookup.findVarHandle(map, "head", index);
            NODE = lookup.findVarHandle(index, "node", node);
            NEXT = lookup.findVarHandle(node, "next", node);
            KEY = lookup.findVarHandle(node, "key", Object.class);
            VALUE = lookup.findVarHandle(node, "val", Object.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /**
     * Removes the keys 1 and 2, in this order, while a lookup stands at key 1. The remover of
     * key 1 stops after it has cleared the value and before it marks and unlinks the node.
     */
    private static final class RemovalDuringLookup implements Comparator<Integer> {
        private ConcurrentSkipListMap<Integer, String> map;
        private boolean waiting;
        private boolean removing;

        @Override
        public int compare(Integer key, Integer other) {
            if (waiting && other == 1) {
                waiting = false;
                removing = true;
                check(map.remove(2), "v2", "the removed value");
                removing = false;
                check(map.get(1), null, "the value of key 1");
                check(map.get(2), null, "the value of key 2");
            } else if (removing && key == 2 && other == 2) {
                VALUE.setVolatile(node(map, 1), null);
            }
            return key.compareTo(other);
        }
    }

    public static void main(String[] args) {
        List<Integer> inside = List.of(0, 1, 2, 4);
        List<Integer> atTheEnd = List.of(0, 1, 2);
        zeroIsTheLowerKey("lowerKey", inside, map -> map.lowerKey(4));
        zeroIsTheLowerKey("floorKey", inside, map -> map.floorKey(3));
        zeroIsTheLowerKey("lowerKey, last", atTheEnd, map -> map.lowerKey(4));
        zeroIsTheLowerKey("floorKey, last", atTheEnd, map -> map.floorKey(4));
        zeroIsTheLowerKey("lowerEntry", inside, map -> map.lowerEntry(4).getKey());
        zeroIsTheLowerKey("keySet", inside, map -> map.keySet().lower(4));
        zeroIsTheLowerKey("headMap, last", inside, map -> map.headMap(4).lastKey());
        zeroIsTheLowerKey("headMap", inside, map -> map.headMap(9).lowerKey(4));
        zeroIsTheLowerKey("descendingMap", inside, map -> map.descendingMap().higherKey(4));
    }

    private static void zeroIsTheLowerKey(String name, List<Integer> keys,
            Function<ConcurrentSkipListMap<Integer, String>, Integer> lookup) {
        int removals = 0;
        for (int round = 0; round < ROUNDS; round++) {
            RemovalDuringLookup removal = new RemovalDuringLookup();
            ConcurrentSkipListMap<Integer, String> map = new ConcurrentSkipListMap<>(removal);
            keys.forEach(key -> map.put(key, "v" + key));
            removal.map = map;
            removal.waiting = true;
            Integer found = lookup.apply(map);
            if (removal.waiting) {
                // The random index of this map leads past key 1, so nothing was removed.
                check(found, 2, name + " without a removal");
            } else {
                check(found, 0, name);
                removals++;
            }
        }
        if (removals == 0) {
            throw new AssertionError(name + ": no lookup stopped at key 1");
        }
    }

    private static Object node(ConcurrentSkipListMap<Integer, String> map, int key) {
        Object node = NODE.get(HEAD.getVolatile(map));
        while (!Integer.valueOf(key).equals(KEY.get(node))) {
            node = NEXT.getVolatile(node);
        }
        return node;
    }

    private static void check(Object actual, Object expected, String what) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(what + ": " + actual + ", expected " + expected);
        }
    }
}
