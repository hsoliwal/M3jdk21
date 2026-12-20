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
 * @summary GapContent.findMarkAdjustIndex answers as the JDK 21 walk over a run of equal
 *          marks, without -Dm3.swing.viewport=true (the walk itself) and with it (a binary
 *          search), on sorted marks and on the marks of edited content.
 * @modules java.desktop/javax.swing.text
 * @compile --patch-module java.desktop=${test.src} MarkAdjustDifferential.java
 * @run main/othervm --patch-module java.desktop=${test.classes}
 *      javax.swing.text.MarkAdjustDifferential
 * @run main/othervm --patch-module java.desktop=${test.classes}
 *      -Dm3.swing.viewport=true javax.swing.text.MarkAdjustDifferential
 */
package javax.swing.text;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class MarkAdjustDifferential {
    private static final Field MARKS = field("marks");
    private static final Field SEARCH = field("search");
    private static final long SEED = 20261218L;
    private static long checks;

    private MarkAdjustDifferential() { }

    private static Field field(String name) {
        try {
            Field result = GapContent.class.getDeclaredField(name);
            result.setAccessible(true);
            return result;
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    /** Which path GapContent takes in this run; checks that it follows the property. */
    private static String path() throws Exception {
        boolean on = Boolean.getBoolean("m3.swing.viewport");
        Field gate;
        try {
            gate = GapContent.class.getDeclaredField("VIEWPORT_SWITCH");
        } catch (NoSuchFieldException absent) {
            return "the only path of a GapContent without the viewport switch";
        }
        gate.setAccessible(true);
        if (gate.getBoolean(null) != on) {
            throw new AssertionError("VIEWPORT_SWITCH is " + gate.getBoolean(null)
                    + " but m3.swing.viewport is " + on);
        }
        return on ? "the binary search" : "the JDK 21 walk";
    }

    private static GapContent.MarkVector marks(GapContent content) throws Exception {
        return (GapContent.MarkVector) MARKS.get(content);
    }

    /** GapContent.findMarkAdjustIndex of JDK 21, applied to the same marks. */
    private static int stockWalk(GapContent content, int searchIndex) throws Exception {
        GapContent.MarkData search = (GapContent.MarkData) SEARCH.get(content);
        search.index = Math.max(searchIndex, 1);
        int index = content.findSortIndex(search);
        GapContent.MarkVector marks = marks(content);
        for (int i = index - 1; i >= 0; i--) {
            GapContent.MarkData d = marks.elementAt(i);
            if (d.index != search.index) {
                break;
            }
            index -= 1;
        }
        return index;
    }

    /** The first mark whose index is at least max(key, 1): what both paths must answer. */
    private static int lowerBound(GapContent.MarkVector marks, int key) {
        int target = Math.max(key, 1);
        int low = 0;
        int high = marks.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (marks.elementAt(middle).index < target) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    private static void requireSorted(GapContent content, String where) throws Exception {
        GapContent.MarkVector marks = marks(content);
        for (int i = 1; i < marks.size(); i++) {
            if (marks.elementAt(i - 1).index > marks.elementAt(i).index) {
                throw new AssertionError(where + ": marks not sorted at " + i);
            }
        }
    }

    private static void compare(GapContent content, int key, String where) throws Exception {
        int actual = content.findMarkAdjustIndex(key);
        int stock = stockWalk(content, key);
        int lower = lowerBound(marks(content), key);
        if (actual != stock || actual != lower) {
            throw new AssertionError(where + ", key " + key + ": findMarkAdjustIndex " + actual
                    + ", JDK 21 walk " + stock + ", first mark at or above the key " + lower);
        }
        checks++;
    }

    /** Every key at, just below and just above each mark index, and the extremes. */
    private static void compareAll(GapContent content, String where) throws Exception {
        GapContent.MarkVector marks = marks(content);
        int[] fixed = {Integer.MIN_VALUE, -1, 0, 1, 2, Integer.MAX_VALUE - 1, Integer.MAX_VALUE};
        for (int key : fixed) {
            compare(content, key, where);
        }
        int previous = Integer.MIN_VALUE;
        for (int i = 0; i < marks.size(); i++) {
            int index = marks.elementAt(i).index;
            if (i > 0 && index == previous) {
                continue;
            }
            previous = index;
            for (int delta = -1; delta <= 1; delta++) {
                long key = (long) index + delta;
                if (key >= Integer.MIN_VALUE && key <= Integer.MAX_VALUE) {
                    compare(content, (int) key, where);
                }
            }
        }
    }

    private static GapContent fixture(int[] offsets) throws Exception {
        GapContent content = new GapContent();
        GapContent.MarkVector marks = new GapContent.MarkVector(offsets.length + 2);
        for (int offset : offsets) {
            marks.addElement(content.new MarkData(offset));
        }
        MARKS.set(content, marks);
        return content;
    }

    /** Every sorted array of up to eight marks over a few values, with all its duplicates. */
    private static void enumerate(int[] offsets, int length, int minimum) throws Exception {
        int[] values = {-1, 0, 1, 2, 3, 5, Integer.MAX_VALUE};
        if (length == offsets.length) {
            compareAll(fixture(offsets), "enumerated");
            return;
        }
        for (int i = minimum; i < values.length; i++) {
            offsets[length] = values[i];
            enumerate(offsets, length + 1, i);
        }
    }

    /** Sorted marks with runs of equal indexes from one to several hundred long. */
    private static void runs(Random random) throws Exception {
        for (int round = 0; round < 400; round++) {
            int size = 1 + random.nextInt(round < 200 ? 64 : 2048);
            int[] offsets = new int[size];
            int value = random.nextInt(3);
            int left = 0;
            for (int i = 0; i < size; i++) {
                if (left == 0) {
                    value += 1 + random.nextInt(3);
                    boolean longRun = random.nextInt(10) == 0;
                    left = 1 + random.nextInt(longRun ? 600 : 4);
                }
                offsets[i] = value;
                left--;
            }
            compareAll(fixture(offsets), "runs, round " + round);
        }
    }

    /**
     * Content with a position at every offset, edited by inserts and removes. The removes
     * collapse positions onto one index; the gap moves call findMarkAdjustIndex. Each
     * position must keep the offset that the JDK 21 rules give it.
     */
    private static void edits(Random random) throws Exception {
        for (int round = 0; round < 60; round++) {
            GapContent content = new GapContent(2 + random.nextInt(64));
            StringBuilder text = new StringBuilder();
            for (int i = 0, n = 1 + random.nextInt(400); i < n; i++) {
                text.append((char) ('a' + random.nextInt(26)));
            }
            content.insertString(0, text.toString());
            List<Position> positions = new ArrayList<>();
            List<Integer> expected = new ArrayList<>();
            for (int i = 0; i <= text.length(); i++) {
                positions.add(content.createPosition(i));
                expected.add(i);
            }
            for (int step = 0; step < 40; step++) {
                int length = content.length() - 1;
                if (length > 0 && random.nextBoolean()) {
                    int where = random.nextInt(length);
                    int count = 1 + random.nextInt(length - where);
                    content.remove(where, count);
                    for (int i = 0; i < expected.size(); i++) {
                        int offset = expected.get(i);
                        if (offset >= where + count) {
                            expected.set(i, offset - count);
                        } else if (offset > where) {
                            expected.set(i, where);
                        }
                    }
                } else {
                    int where = random.nextInt(length + 1);
                    int count = 1 + random.nextInt(8);
                    content.insertString(where, "x".repeat(count));
                    for (int i = 0; i < expected.size(); i++) {
                        int offset = expected.get(i);
                        if (offset != 0 && offset >= where) {
                            expected.set(i, offset + count);
                        }
                    }
                }
                String where = "edits, round " + round + ", step " + step;
                requireSorted(content, where);
                compareAll(content, where);
                for (int i = 0; i < positions.size(); i++) {
                    if (positions.get(i).getOffset() != expected.get(i)) {
                        throw new AssertionError(where + ": position " + i + " at "
                                + positions.get(i).getOffset() + ", expected " + expected.get(i));
                    }
                }
            }
        }
    }

    public static void main(String[] arguments) throws Exception {
        String path = path();
        for (int length = 0; length <= 8; length++) {
            enumerate(new int[length], 0, 0);
        }
        runs(new Random(SEED));
        edits(new Random(SEED + 1));
        System.out.println("findMarkAdjustIndex took " + path + "; equal to the JDK 21 walk in "
                + checks + " searches (seed " + SEED + ")");
    }
}
