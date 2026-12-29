/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The units, first unit, visible units and unit places of a scroll pane are right, and
 *          its resident window is measured, for scroll bar ranges wider than Integer.MAX_VALUE;
 *          small ranges give the same answers as before
 * @modules java.desktop/jdk.m3.swing.web.adapter
 * @run main/othervm -Djava.awt.headless=true ScrollRangeTest
 */

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import jdk.m3.swing.web.adapter.M3ViewportAdapter;
import jdk.m3.swing.web.adapter.M3ViewportKind;

/** Every check runs; the failures are reported together at the end. */
public class ScrollRangeTest {
    private static final int MAX = Integer.MAX_VALUE;
    private static final int MIN = Integer.MIN_VALUE;
    private static final int WIDTH = 100;
    private static final int HEIGHT = 400;
    private static final List<String> FAILURES = new ArrayList<>();
    private static int checks;

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(ScrollRangeTest::ranges);
        System.out.println(checks + " checks, " + FAILURES.size() + " failed");
        if (!FAILURES.isEmpty()) {
            throw new AssertionError(FAILURES.size() + " of " + checks + " checks failed:\n"
                    + String.join("\n", FAILURES));
        }
    }

    /**
     * A pane of height 400 whose bar shows 10 units (5 for the second case): a unit is 40 px
     * high, so 10 units fill the viewport. The last four ranges are wider than
     * Integer.MAX_VALUE: maximum - minimum and value - minimum wrapped there.
     */
    private static void ranges() {
        scroll(0, 10, 0, 100, 100, 0, 10, new int[] {0, 10, 0, 12});
        scroll(95, 5, 0, 100, 100, 95, 5, new int[] {95, 100, 93, 100});
        scroll(0, 10, -50, 50, 100, 50, 10, new int[] {50, 60, 48, 62});
        scroll(MIN, 10, MIN, MAX, MAX, 0, 10, new int[] {0, 10, 0, 12}); // count was -1
        scroll(0, 10, MIN, MAX, MAX, MAX, 10, new int[] {MAX, MAX, MAX, MAX}); // first was MIN
        scroll(-10, 10, -10, MAX, MAX, 0, 10, new int[] {0, 10, 0, 12}); // count was < 0
        // value - minimum fits, but first + visible passes Integer.MAX_VALUE
        scroll(MAX - 15, 10, -10, MAX, MAX, MAX - 5, 10,
                new int[] {MAX - 5, MAX, MAX - 7, MAX});
    }

    private static void scroll(int value, int extent, int min, int max, int count, int first,
            int visible, int[] window) {
        JScrollPane pane = new JScrollPane();
        pane.setSize(WIDTH, HEIGHT);
        JScrollBar bar = pane.getVerticalScrollBar();
        bar.setValues(value, extent, min, max);
        String at = "SCROLL of " + min + ".." + max + " at " + value + " showing " + extent;
        same(List.of(value, extent, min, max),
                List.of(bar.getValue(), bar.getVisibleAmount(), bar.getMinimum(), bar.getMaximum()),
                at + ": the bar keeps its range");
        M3ViewportKind kind = M3ViewportKind.SCROLL;
        int unit = HEIGHT / extent;
        gives(unit, () -> kind.extent(pane, pane), at + ": extent");
        gives(count, () -> kind.count(pane, pane), at + ": count");
        gives(first, () -> kind.first(pane, pane), at + ": first");
        gives(visible, () -> kind.visible(pane, pane), at + ": visible");
        // the visible units an int can name: past Integer.MAX_VALUE there is no item number
        for (int i = 0; i < visible && first + (long) i <= MAX; i++) {
            int item = first + i;
            gives(List.of(0, i * unit, WIDTH, unit), () -> rect(kind, pane, item),
                    at + ": rect of unit " + item);
        }
        if (first + (long) visible <= MAX) {
            int below = first + visible;
            gives(List.of(0, 0, 0, 0), () -> rect(kind, pane, below),
                    at + ": rect of unit " + below + ", below the viewport");
        }
        M3ViewportAdapter adapter = new M3ViewportAdapter(pane, pane, kind, M3ViewportAdapter.R);
        gives((long) count, adapter::count, at + ": adapter count");
        gives(Arrays.toString(window), () -> {
            int[] out = new int[4];
            adapter.resident(out);
            return Arrays.toString(out);
        }, at + ": resident window");
    }

    private static List<Integer> rect(M3ViewportKind kind, JScrollPane pane, int item) {
        int[] out = new int[4];
        kind.rect(pane, pane, item, out);
        return List.of(out[0], out[1], out[2], out[3]);
    }

    /** Checks the answer of a call; a call that throws is a failed check, and the run goes on. */
    private static void gives(Object expected, Supplier<?> actual, String what) {
        Object value;
        try {
            value = actual.get();
        } catch (RuntimeException e) {
            checks++;
            FAILURES.add(what + ": expected " + expected + " but threw " + e);
            return;
        }
        same(expected, value, what);
    }

    private static void same(Object expected, Object actual, String what) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            FAILURES.add(what + ": expected " + expected + " but was " + actual);
        }
    }
}
