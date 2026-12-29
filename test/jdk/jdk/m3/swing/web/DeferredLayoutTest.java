/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Filling a web widget model item by item needs one layout, at the next read, also when
 *          the list is scrolled; every read gives what it gives after a layout for each change, and
 *          a subclass outside the package still gets each layout at once
 * @modules java.desktop/jdk.m3.swing.web.model
 * @build java.desktop/jdk.m3.swing.web.model.LayoutCounter
 * @run main/othervm DeferredLayoutTest
 */

import static jdk.m3.swing.web.model.M3WebStates.HIDDEN;
import static jdk.m3.swing.web.model.M3WebStates.KEY_BACKSPACE;
import static jdk.m3.swing.web.model.M3WebStates.OPEN;
import static jdk.m3.swing.web.model.M3WebStates.P_DOWN;
import static jdk.m3.swing.web.model.M3WebStates.P_DRAG;
import static jdk.m3.swing.web.model.M3WebStates.P_MOVE;
import static jdk.m3.swing.web.model.M3WebStates.P_UP;
import static jdk.m3.swing.web.model.M3WebStates.P_WHEEL;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.function.Supplier;
import jdk.m3.swing.web.model.LayoutCounter;
import jdk.m3.swing.web.model.M3AccordionModel;
import jdk.m3.swing.web.model.M3AutocompleteModel;
import jdk.m3.swing.web.model.M3CascaderModel;
import jdk.m3.swing.web.model.M3CollectionModel;
import jdk.m3.swing.web.model.M3FileUploadModel;
import jdk.m3.swing.web.model.M3GanttModel;
import jdk.m3.swing.web.model.M3KanbanBoardModel;
import jdk.m3.swing.web.model.M3MasonryModel;
import jdk.m3.swing.web.model.M3NavigationModel;
import jdk.m3.swing.web.model.M3RibbonModel;
import jdk.m3.swing.web.model.M3SkeletonModel;
import jdk.m3.swing.web.model.M3TagInputModel;
import jdk.m3.swing.web.model.M3TourModel;
import jdk.m3.swing.web.model.M3WebModel;
import jdk.m3.swing.web.model.M3WebPaint;
import jdk.m3.swing.web.model.M3WebStates;

public class DeferredLayoutTest {
    private static final int COLUMNS = 320;
    private static final int LINES = 200;

    public static void main(String[] args) {
        for (int mode = 0; mode < M3CollectionModel.MODES; mode++) {
            oneLayoutForManyItems(mode);
            scrolledListIsMeasuredOnce(mode);
        }
        outsideSubclassIsNotDeferred();
        readsAfterRandomChanges();
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static void oneLayoutForManyItems(int mode) {
        LayoutCounter counter = new LayoutCounter();
        M3WebModel model = counter.list(mode);
        model.layout(COLUMNS, LINES);
        counter.take();
        int[] deltas = new int[1];
        model.setDelta((item, mask) -> deltas[0]++);
        for (int i = 0; i < 1000; i++) {
            model.add("item " + i);
            model.setValue(i, 30 + i % 60);
            model.setGroup(i, i % 3);
        }
        same(3000, deltas[0], "reported changes, mode " + mode);
        same(0, counter.take(), "layouts before the first read, mode " + mode);
        same(true, model.takeDamage(new int[4]), "damage without a layout, mode " + mode);
        same(true, model.itemRect(0, 2) > 0, "first item has a place, mode " + mode);
        model.paint(new M3WebPaint());
        same(1, counter.take(), "layouts for the first reads, mode " + mode);
        same(false, model.takeDamage(new int[4]), "damage by a read, mode " + mode);
    }

    private static void scrolledListIsMeasuredOnce(int mode) {
        LayoutCounter counter = new LayoutCounter();
        M3WebModel model = counter.list(mode);
        for (int i = 0; i < 300; i++) {
            model.setGroup(model.add("item " + i), i % 3);
        }
        model.layout(COLUMNS, LINES);
        model.scrollTo(500);
        long offset = model.scrollOffset();
        same(true, offset > 0, "scrolled, mode " + mode);
        counter.takeLengths();
        for (int i = 300; i < 1300; i++) {
            model.setGroup(model.add("item " + i), i % 3);
            model.setValue(i, 30 + i % 60);
        }
        same(0, counter.takeLengths(), "lengths before the first read, mode " + mode);
        same(offset, model.scrollOffset(), "offset after more items, mode " + mode);
        model.setLogicalCount(4);
        same(Math.max(0, model.logicalExtent() - model.viewLength()), model.scrollOffset(),
                "offset in a short list, mode " + mode);
    }

    private static void outsideSubclassIsNotDeferred() {
        int[] layouts = new int[1];
        M3WebModel model = new M3CollectionModel("own", 0, M3CollectionModel.INFINITE,
                M3WebStates.RECT, 0) {
            @Override
            protected void doLayout() {
                super.doLayout();
                layouts[0]++;
            }
        };
        model.layout(COLUMNS, LINES);
        layouts[0] = 0;
        for (int i = 0; i < 10; i++) {
            model.add("item " + i);
            same(i + 1, layouts[0], "layouts after " + (i + 1) + " items");
        }
    }

    private static Map<String, Supplier<M3WebModel>> models() {
        Map<String, Supplier<M3WebModel>> all = new LinkedHashMap<>();
        all.put("accordion", M3AccordionModel::sample);
        all.put("autocomplete", M3AutocompleteModel::sample);
        all.put("cascader", M3CascaderModel::sample);
        all.put("files", M3FileUploadModel::sample);
        all.put("gantt", M3GanttModel::sample);
        all.put("board", M3KanbanBoardModel::sample);
        all.put("masonry", M3MasonryModel::sample);
        all.put("navigation", M3NavigationModel::sample);
        all.put("ribbon", M3RibbonModel::sample);
        all.put("skeleton", M3SkeletonModel::sample);
        all.put("tags", M3TagInputModel::sample);
        all.put("tour", M3TourModel::sample);
        return all;
    }

    /** The second model is read after every change, so nothing is ever left for later there. */
    private static void readsAfterRandomChanges() {
        models().forEach((name, sample) -> {
            for (int seed = 0; seed < 20; seed++) {
                Random random = new Random(seed);
                M3WebModel model = sample.get();
                M3WebModel eager = sample.get();
                model.layout(COLUMNS, LINES);
                eager.layout(COLUMNS, LINES);
                StringBuilder log = new StringBuilder();
                for (int step = 0; step < 60; step++) {
                    int kind = random.nextInt(14);
                    int value = random.nextInt(200);
                    int at = random.nextInt(1000);
                    change(model, kind, value, at);
                    change(eager, kind, value, at);
                    eager.snapshot();
                    log.append(' ').append(kind).append('/').append(value).append('/').append(at);
                    String what = name + " after" + log;
                    same(eager.generation(), model.generation(), "number of changes, " + what);
                    if (random.nextInt(4) == 0) {
                        read(eager, model, random.nextInt(6), what);
                    }
                }
                read(eager, model, 0, name + " after" + log);
            }
        });
    }

    private static void change(M3WebModel model, int kind, int value, int at) {
        int item = model.count() == 0 ? -1 : at % model.count();
        if (kind < 4 || item < 0) {
            model.add("item " + value);
            return;
        }
        switch (kind) {
            case 4 -> model.setText(item, "text " + value);
            case 5 -> model.setValue(item, value);
            case 6 -> model.setGroup(item, value % 4);
            case 7 -> model.remove(item);
            case 8 -> model.setState(item, value % 2 == 0 ? OPEN : HIDDEN, value % 3 != 0);
            case 9 -> model.setState(-1, OPEN, value % 2 == 0);
            case 10 -> model.pointer(P_WHEEL, 10, value % 7 - 3, 0);
            case 11 -> model.key(1 + value % KEY_BACKSPACE, 0, 0);
            case 12 -> model.pointer(new int[] {P_MOVE, P_DOWN, P_DRAG, P_UP}[value % 4],
                    at % COLUMNS, value, 0);
            default -> {
                if (value < 10) {
                    model.clear();
                } else {
                    model.setFilter(value % 2 == 0 ? "" : "1");
                }
            }
        }
    }

    private static void read(M3WebModel eager, M3WebModel model, int way, String what) {
        int item = model.count() / 2;
        switch (way) {
            case 1 -> same(eager.hitTest(40, 50), model.hitTest(40, 50), "hit, " + what);
            case 2 -> same(eager.prefWidth() + "x" + eager.prefHeight(),
                    model.prefWidth() + "x" + model.prefHeight(), "preferred size, " + what);
            case 3 -> {
                if (item < model.count()) {
                    same(eager.itemRect(item, 1), model.itemRect(item, 1), "place, " + what);
                }
            }
            case 4 -> same(eager.window(1) + " " + eager.residentCount(),
                    model.window(1) + " " + model.residentCount(), "window, " + what);
            case 5 -> same(eager.scrollOffset() + " of " + eager.logicalExtent(),
                    model.scrollOffset() + " of " + model.logicalExtent(), "scroll, " + what);
            default -> { }
        }
        M3WebPaint expected = new M3WebPaint();
        eager.paint(expected);
        M3WebPaint actual = new M3WebPaint();
        model.paint(actual);
        same(expected.hash(), actual.hash(), "painted shapes, " + what);
        same(Arrays.toString(eager.snapshot()), Arrays.toString(model.snapshot()), what);
    }
}
