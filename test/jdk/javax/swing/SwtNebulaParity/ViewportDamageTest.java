/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A viewport keeps every damaged rectangle it accepts, also where an edge or the union of
 *          two rectangles leaves the int range
 * @modules java.desktop/jdk.m3.swing.viewport
 *          java.desktop/jdk.m3.swing.web.adapter
 * @run main/othervm -Djava.awt.headless=true ViewportDamageTest
 */

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import javax.swing.JComponent;
import jdk.m3.swing.viewport.M3ViewportDamage;
import jdk.m3.swing.web.adapter.M3ViewportAdapter;
import jdk.m3.swing.web.adapter.M3ViewportMeasure;

public class ViewportDamageTest {
    private static final int MIN = Integer.MIN_VALUE;
    private static final int MAX = Integer.MAX_VALUE;

    /** A component that records what it is asked to repaint. */
    private static final class Host extends JComponent {
        private static final long serialVersionUID = 1L;
        private final transient List<int[]> repaints = new ArrayList<>();

        @Override
        public void repaint(int x, int y, int width, int height) {
            repaints.add(new int[] {x, y, width, height});
        }
    }

    /** One item whose bounds the test chooses. */
    private record Item(int[] bounds) implements M3ViewportMeasure {
        @Override
        public int count(Object widget, JComponent host) {
            return 1;
        }

        @Override
        public int extent(Object widget, JComponent host) {
            return 1;
        }

        @Override
        public int first(Object widget, JComponent host) {
            return 0;
        }

        @Override
        public int visible(Object widget, JComponent host) {
            return 1;
        }

        @Override
        public int viewport(Object widget, JComponent host) {
            return 1;
        }

        @Override
        public void rect(Object widget, JComponent host, int item, int[] out) {
            System.arraycopy(bounds, 0, out, 0, 4);
        }
    }

    public static void main(String[] args) {
        singleRectangles();
        unionWiderThanInt();
        randomUnions();
        outputFailuresKeepTheDamage();
        planeMovesAcrossTheIntRange();
        System.out.println("VIEWPORT_DAMAGE_PASS");
    }

    /** Every rectangle with a positive int size comes back as it went in. */
    private static void singleRectangles() {
        int[] origins = {MIN, -1, 0, 1, MAX - 1, MAX};
        int[] extents = {1, 10, MAX};
        for (int x : origins) {
            for (int y : origins) {
                for (int width : extents) {
                    for (int height : extents) {
                        M3ViewportDamage damage = new M3ViewportDamage();
                        damage.add(x, y, width, height);
                        check(!damage.isEmpty(), "accepted rectangle is damage");
                        check(damage.addedArea() == (long) width * height, "area");
                        int[] out = new int[4];
                        check(damage.take(out), "taken");
                        equal(new long[] {x, y, width, height}, wide(out));
                        check(damage.isEmpty() && damage.addedArea() == 0, "cleared");
                    }
                }
            }
        }
    }

    /** The int form refuses a union it cannot write and keeps it; the long form returns it. */
    private static void unionWiderThanInt() {
        M3ViewportDamage damage = new M3ViewportDamage();
        damage.add(MIN, 3, 5, 1);
        damage.add(MAX, 7, 2, 1);
        int[] out = {1, 2, 3, 4};
        try {
            damage.take(out);
            throw new AssertionError("a union wider than int was narrowed");
        } catch (ArithmeticException expected) {
            equal(new long[] {1, 2, 3, 4}, wide(out));
        }
        check(!damage.isEmpty() && damage.addedArea() == 7, "refused union is kept");
        long[] exact = new long[4];
        check(damage.takeWide(exact), "taken");
        equal(new long[] {MIN, 3, MAX + 2L - MIN, 5}, exact);
        check(damage.isEmpty() && !damage.takeWide(exact) && !damage.take(out), "cleared");
    }

    private static void randomUnions() {
        Random random = new Random(0x3A50L);
        for (int round = 0; round < 2_000; round++) {
            M3ViewportDamage damage = new M3ViewportDamage();
            long left = Long.MAX_VALUE, top = Long.MAX_VALUE;
            long right = Long.MIN_VALUE, bottom = Long.MIN_VALUE;
            for (int i = random.nextInt(1, 6); i > 0; i--) {
                int shift = random.nextInt(28);
                int x = random.nextInt() >> shift, y = random.nextInt() >> shift;
                int width = random.nextInt(1, MAX) >> shift, height = random.nextInt(1, MAX) >> shift;
                damage.add(x, y, width, height);
                if (width > 0 && height > 0) {
                    left = Math.min(left, x);
                    top = Math.min(top, y);
                    right = Math.max(right, (long) x + width);
                    bottom = Math.max(bottom, (long) y + height);
                }
            }
            long[] out = new long[4];
            check(damage.takeWide(out) == left < right, "empty only without damage");
            if (left < right) {
                equal(new long[] {left, top, right - left, bottom - top}, out);
            }
        }
    }

    private static void outputFailuresKeepTheDamage() {
        for (int length = 0; length < 4; length++) {
            M3ViewportDamage damage = new M3ViewportDamage();
            damage.add(2, 3, 5, 7);
            try {
                damage.takeWide(new long[length]);
                throw new AssertionError("a short output was accepted");
            } catch (ArrayIndexOutOfBoundsException expected) {
                check(!damage.isEmpty() && damage.addedArea() == 35, "damage kept");
            }
            int[] out = new int[4];
            check(damage.take(out), "taken later");
            equal(new long[] {2, 3, 5, 7}, wide(out));
        }
    }

    /** A plane that jumps across the whole range repaints what its host shows, and only that. */
    private static void planeMovesAcrossTheIntRange() {
        Host host = new Host();
        host.setBounds(0, 0, 300, 200);
        M3ViewportAdapter adapter = new M3ViewportAdapter(host, host,
                new Item(new int[] {4, 5, 6, 7}), M3ViewportAdapter.D | M3ViewportAdapter.P);
        check(adapter.attach(), "attached");
        host.repaints.clear();
        check(adapter.movePlane(MIN, 10, 20, 20), "first bounds");
        equal(new long[] {MIN, 10, 20, 20}, wide(host.repaints.get(0)));
        check(adapter.movePlane(MAX - 20, 30, 20, 20), "far move repaints the host");
        equal(new long[] {0, 10, 300, 40}, wide(host.repaints.get(1)));
        check(Arrays.equals(host.repaints.get(1), adapter.lastRedraw()), "evidence");
        check(adapter.movePlane(5, 5, 20, 20) && adapter.itemChanged(0), "later damage still works");
        equal(new long[] {4, 5, 6, 7}, wide(host.repaints.get(3)));
        check(adapter.movePlane(MIN, 500, 20, 20) && !adapter.movePlane(MAX - 20, 500, 20, 20),
                "nothing to repaint below the host");
        check(host.repaints.size() == 5 && adapter.redraws() == 5, "one repaint per redraw");
    }

    private static long[] wide(int[] values) {
        return Arrays.stream(values).asLongStream().toArray();
    }

    private static void equal(long[] expected, long[] actual) {
        check(Arrays.equals(expected, actual),
                "expected " + Arrays.toString(expected) + ", was " + Arrays.toString(actual));
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
