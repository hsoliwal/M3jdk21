/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A web widget paints nothing while it is hidden or has no area, draws no focus ring on a
 *          hidden or missing item, and lays out again before it reports that an item was hidden
 * @modules java.desktop/jdk.m3.swing.web.model
 * @run main/othervm -Djava.awt.headless=true WebHiddenPaintTest
 */

import static jdk.m3.swing.web.model.M3WebStates.FOCUS;
import static jdk.m3.swing.web.model.M3WebStates.HIDDEN;
import static jdk.m3.swing.web.model.M3WebStates.OPEN;
import static jdk.m3.swing.web.model.M3WebStates.RECT;
import static jdk.m3.swing.web.model.M3WebStates.V_DEFAULT;

import jdk.m3.swing.web.model.M3CardModel;
import jdk.m3.swing.web.model.M3WebModel;
import jdk.m3.swing.web.model.M3WebPaint;

public class WebHiddenPaintTest {
    /** One rectangle per paint, plus the focus ring the base class adds. */
    private static final class Probe extends M3WebModel {
        private int emissions;
        private long visited;

        Probe() {
            super("hidden-paint", 0, 0, RECT, V_DEFAULT);
            clear();
            add("first");
            add("second");
            layout(160, 90);
        }

        @Override
        public int aspects() {
            return A_D;
        }

        @Override
        public void load(String sample) {
            clear();
            add(sample);
        }

        @Override
        protected void doLayout() {
            for (int i = 0; i < Math.min(count, 2); i++) {
                setRect(i, 10 + i * 30, 12, 16, 18);
            }
        }

        @Override
        protected void emit(M3WebPaint p) {
            emissions++;
            visited += count;
            p.rect(1, 2, 3, 4, 0x123456);
        }

        private void focusRaw(int item) {
            focus = item;
        }
    }

    public static void main(String[] args) {
        visibleWidget();
        hiddenWidget();
        emptyViewport();
        focusRing();
        geometryBeforeEvent(HIDDEN, true);
        geometryBeforeEvent(OPEN, false);
        System.out.println("PASSED");
    }

    private static void visibleWidget() {
        Probe model = new Probe();
        expect(1, paint(model), "a visible widget paints its content");
        model.setFocus(0);
        model.setState(-1, FOCUS, true);
        expect(2, paint(model), "a focused widget adds one focus ring");
    }

    private static void hiddenWidget() {
        Probe model = new Probe();
        M3WebPaint list = new M3WebPaint();
        model.paint(list);
        model.setLogicalCount(1_000_000);
        model.setFocus(0);
        model.setState(-1, FOCUS | HIDDEN, true);
        model.emissions = 0;
        model.visited = 0;
        model.paint(list);
        expect(0, list.count(), "hiding clears the earlier display list");
        expect(0, model.emissions, "a hidden widget does not emit");
        expect(0, (int) model.visited, "a hidden widget does not walk its items");
        model.setState(-1, HIDDEN, false);
        expect(2, paint(model), "showing the widget again restores content and ring");
    }

    private static void emptyViewport() {
        int[][] sizes = {{0, 90}, {160, 0}, {0, 0}, {-1, -17}};
        for (int[] size : sizes) {
            Probe model = new Probe();
            model.setFocus(0);
            model.setState(-1, FOCUS, true);
            model.layout(size[0], size[1]);
            expect(0, paint(model), "a viewport of " + size[0] + "x" + size[1] + " paints nothing");
            expect(0, model.emissions, "a viewport without area does not emit");
        }
    }

    private static void focusRing() {
        Probe model = new Probe();
        model.setFocus(0);
        model.setState(-1, FOCUS, true);
        model.setState(0, HIDDEN, true);
        expect(1, paint(model), "a hidden item has no focus ring");
        expect(0, model.focus(), "hiding the item keeps the focus index");
        model.setState(0, HIDDEN, false);
        expect(2, paint(model), "the ring returns with the item");
        for (int stale : new int[] {-1, 2, Integer.MAX_VALUE}) {
            model.focusRaw(stale);
            expect(1, paint(model), "focus index " + stale + " has no ring");
        }
    }

    /** The event that reports the new state must already see the second card at its new place. */
    private static void geometryBeforeEvent(int state, boolean on) {
        M3CardModel cards = new M3CardModel();
        cards.layout(360, 240);
        cards.load("A~body;B~body");
        cards.setState(0, state, !on);
        cards.layout(360, 240);
        int before = cards.itemRect(1, 1);
        int[] seen = {0, 0};
        cards.setDelta((item, mask) -> {
            seen[0]++;
            seen[1] = cards.itemRect(1, 1);
        });
        cards.setState(0, state, on);
        expect(1, seen[0], "one event for one state change");
        if (seen[1] >= before) {
            throw new AssertionError("state " + state + ": the second card was at " + before
                    + " and the event still saw it at " + seen[1]);
        }
        expect(seen[1], cards.itemRect(1, 1), "the place does not change after the event");
    }

    private static int paint(M3WebModel model) {
        M3WebPaint list = new M3WebPaint();
        model.paint(list);
        return list.count();
    }

    private static void expect(int expected, int actual, String what) {
        if (expected != actual) {
            throw new AssertionError(what + ": expected " + expected + ", got " + actual);
        }
    }
}
