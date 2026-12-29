/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A web widget that repaints in parts shows what a first paint of the same state shows,
 *          also after several scrolls, from right to left, while it was hidden, with a new font and
 *          on a scaled display, where it uses every device pixel, and if the application scrolls a
 *          widget that has nothing to scroll; a board shows its last card, and an unused wheel turn
 *          reaches the scroll pane
 * @modules java.desktop/jdk.m3.swing.web
 *          java.desktop/jdk.m3.swing.web.model
 * @run main/othervm -Djava.awt.headless=true PartialRepaintTest
 */

import static jdk.m3.swing.web.model.M3WebStates.FOCUS;
import static jdk.m3.swing.web.model.M3WebStates.KEY_CHAR;
import static jdk.m3.swing.web.model.M3WebStates.KEY_SPACE;
import static jdk.m3.swing.web.model.M3WebStates.P_DOWN;
import static jdk.m3.swing.web.model.M3WebStates.P_DRAG;
import static jdk.m3.swing.web.model.M3WebStates.P_EXIT;
import static jdk.m3.swing.web.model.M3WebStates.P_MOVE;
import static jdk.m3.swing.web.model.M3WebStates.P_UP;
import static jdk.m3.swing.web.model.M3WebStates.P_WHEEL;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import jdk.m3.swing.web.M3WebComponent;
import jdk.m3.swing.web.model.M3AutocompleteModel;
import jdk.m3.swing.web.model.M3BadgeModel;
import jdk.m3.swing.web.model.M3CalendarModel;
import jdk.m3.swing.web.model.M3CarouselModel;
import jdk.m3.swing.web.model.M3CascaderModel;
import jdk.m3.swing.web.model.M3ChartModel;
import jdk.m3.swing.web.model.M3DatePickerModel;
import jdk.m3.swing.web.model.M3GanttModel;
import jdk.m3.swing.web.model.M3KanbanBoardModel;
import jdk.m3.swing.web.model.M3MasonryModel;
import jdk.m3.swing.web.model.M3NavigationModel;
import jdk.m3.swing.web.model.M3OtpInputModel;
import jdk.m3.swing.web.model.M3PaginationModel;
import jdk.m3.swing.web.model.M3PullToRefreshModel;
import jdk.m3.swing.web.model.M3QrCodeModel;
import jdk.m3.swing.web.model.M3RatingModel;
import jdk.m3.swing.web.model.M3SegmentedBarModel;
import jdk.m3.swing.web.model.M3SparklineModel;
import jdk.m3.swing.web.model.M3SwipeActionsModel;
import jdk.m3.swing.web.model.M3TagInputModel;
import jdk.m3.swing.web.model.M3TimePickerModel;
import jdk.m3.swing.web.model.M3ToggleGroupModel;
import jdk.m3.swing.web.model.M3TreemapModel;
import jdk.m3.swing.web.model.M3WebModel;

public class PartialRepaintTest {
    private static final int COLUMNS = 331;
    private static final int LINES = 187;
    private static double scale = 1;
    private static double origin; // of the component in the picture, in device pixels

    /** A component that behaves as on the screen. */
    private static final class Shown extends M3WebComponent<M3WebModel> {
        private static final long serialVersionUID = 1L;

        Shown(M3WebModel model) {
            super(model);
            setSize(COLUMNS, LINES);
        }

        void showing(boolean on) {
            setPartVisible(on);
        }
    }

    private static Shown shown(M3WebModel model) {
        Shown component = new Shown(model);
        component.showing(true);
        return component;
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (boolean rtl : new boolean[] {false, true}) {
                randomInput(rtl);
                scrolledPages(rtl);
                scrolledInPlace(rtl);
                hoveredStars(rtl);
            }
            linesAfterAnArc();
            for (double at : new double[] {1.25, 1.5, 2}) {
                scale = at;
                origin = at == 2 ? 0 : 3 * at;
                randomInput(at == 1.5);
                scrolledPages(false);
                linesAfterAnArc();
                usesDevicePixels();
            }
            scale = 1;
            origin = 0;
            rowsStayBelowField();
            closedListTakesNoClicks();
            changedWhileHidden();
            changedFont();
            lastCardOfBoard();
            unusedWheelMovesPane();
        });
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static Map<String, Supplier<M3WebModel>> models() {
        Map<String, Supplier<M3WebModel>> all = new LinkedHashMap<>();
        all.put("autocomplete", M3AutocompleteModel::sample);
        all.put("badge", M3BadgeModel::sample);
        all.put("calendar", M3CalendarModel::sample);
        all.put("carousel", M3CarouselModel::sample);
        all.put("cascader", M3CascaderModel::sample);
        all.put("chart", M3ChartModel::sample);
        all.put("date picker", M3DatePickerModel::sample);
        all.put("gantt", M3GanttModel::sample);
        all.put("board", M3KanbanBoardModel::sample);
        all.put("masonry", M3MasonryModel::sample);
        all.put("navigation", M3NavigationModel::sample);
        all.put("one-time code", M3OtpInputModel::sample);
        all.put("pagination", M3PaginationModel::sample);
        all.put("pull to refresh", M3PullToRefreshModel::sample);
        all.put("qr code", M3QrCodeModel::sample);
        all.put("rating", M3RatingModel::sample);
        all.put("segmented bar", M3SegmentedBarModel::sample);
        all.put("spark line", M3SparklineModel::sample);
        all.put("swipe actions", M3SwipeActionsModel::sample);
        all.put("tag input", M3TagInputModel::sample);
        all.put("time picker", M3TimePickerModel::sample);
        all.put("toggle group", M3ToggleGroupModel::sample);
        all.put("treemap", M3TreemapModel::sample);
        return all;
    }

    private static BufferedImage paint(M3WebComponent<?> component) {
        return paint(component, false);
    }

    private static BufferedImage paint(M3WebComponent<?> component, boolean print) {
        BufferedImage image = new BufferedImage((int) Math.ceil(origin + COLUMNS * scale),
                (int) Math.ceil(origin + LINES * scale), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.translate(origin, origin);
        g.scale(scale, scale);
        if (print) {
            component.print(g); // straight from the list of shapes
        } else {
            component.paint(g);
        }
        g.dispose();
        return image;
    }

    /** Antialiased edges may differ a little where a part ends; anything else may not. */
    private static void sameImage(BufferedImage expected, BufferedImage actual, String what) {
        if (expected.getRaster().getDataBuffer() instanceof DataBufferInt p
                && actual.getRaster().getDataBuffer() instanceof DataBufferInt q
                && Arrays.equals(p.getData(), q.getData())) {
            return; // the usual case
        }
        Rectangle wrong = null;
        for (int y = 0; y < expected.getHeight(); y++) {
            for (int x = 0; x < expected.getWidth(); x++) {
                int p = expected.getRGB(x, y);
                int q = actual.getRGB(x, y);
                int far = 0;
                for (int shift = 0; shift < 24 && p != q; shift += 8) {
                    far = Math.max(far, Math.abs((p >> shift & 255) - (q >> shift & 255)));
                }
                if (far > 24) {
                    Rectangle pixel = new Rectangle(x, y, 1, 1);
                    wrong = wrong == null ? pixel : wrong.union(pixel);
                }
            }
        }
        same(null, wrong, "old pixels, " + what);
    }

    /** Sends the same input to two equal models and paints one in parts, the other at once. */
    private static void randomInput(boolean rtl) {
        models().forEach((name, sample) -> {
            Random random = new Random(name.hashCode());
            M3WebModel model = sample.get();
            M3WebModel twin = sample.get();
            Shown component = shown(model);
            twin.layout(COLUMNS, LINES);
            both(model, twin, m -> {
                for (int i = 0; i < 12; i++) {
                    m.add("added " + i);
                }
                m.setRtl(rtl);
                m.setState(-1, FOCUS, true);
            });
            paint(component);
            for (int step = 0; step < (scale == 1 ? 40 : 8); step++) {
                StringBuilder input = new StringBuilder();
                for (int i = random.nextInt(3); i >= 0; i--) {
                    input.append(input(model, twin, random)).append(' ');
                }
                BufferedImage parts = paint(component);
                sameImage(paint(new Shown(twin)), parts,
                        name + (rtl ? " from right to left" : "") + " at scale " + scale
                        + ", step " + step
                        + " after " + input);
            }
            component.showing(false); // stops an animation
        });
    }

    private static void both(M3WebModel model, M3WebModel twin, Consumer<M3WebModel> change) {
        change.accept(model);
        change.accept(twin);
    }

    private static String input(M3WebModel model, M3WebModel twin, Random random) {
        int x = random.nextInt(COLUMNS);
        int y = random.nextInt(LINES);
        switch (random.nextInt(7)) {
            case 0, 1 -> {
                int turn = random.nextInt(5) - 2;
                both(model, twin, m -> m.pointer(P_WHEEL, x, turn, 0));
                return "wheel " + turn;
            }
            case 2 -> {
                int key = 1 + random.nextInt(KEY_SPACE);
                both(model, twin, m -> m.key(key, 0, 0));
                return "key " + key;
            }
            case 3 -> {
                int item = random.nextInt(Math.max(1, model.count()));
                both(model, twin, m -> m.setFocus(m.count() == 0 ? -1 : item));
                return "focus " + item;
            }
            case 4 -> {
                both(model, twin, m -> m.key(KEY_CHAR, 'a', 0));
                return "a";
            }
            case 5 -> {
                int to = random.nextInt(150);
                both(model, twin, m -> m.scrollTo(to));
                return "scroll to " + to;
            }
            default -> {
                int kind = new int[] {P_MOVE, P_DOWN, P_UP, P_DRAG, P_EXIT}[random.nextInt(5)];
                both(model, twin, m -> m.pointer(kind, x, y, 0));
                return "pointer " + kind + " at " + x + "," + y;
            }
        }
    }

    private static void scrolledPages(boolean rtl) {
        M3PaginationModel model = M3PaginationModel.sample();
        model.setRtl(rtl);
        Shown component = shown(model);
        paint(component);
        model.scrollTo(50);
        model.setState(2, jdk.m3.swing.web.model.M3WebStates.HOVER, true);
        model.scrollTo(30); // both scrolls and the change in between meet in one paint
        BufferedImage parts = paint(component);
        sameImage(paint(new Shown(model)), parts, "pages scrolled twice, right to left " + rtl);
        same(rtl ? COLUMNS - 34 + 30 : -30, model.itemRect(0, 0), "place of the first page");
    }

    /** The items of these stay in place whatever the application asks for. */
    private static void scrolledInPlace(boolean rtl) {
        models().forEach((name, sample) -> {
            M3WebModel model = sample.get();
            M3WebModel twin = sample.get();
            both(model, twin, m -> {
                for (int i = 0; i < 40; i++) {
                    m.setValue(m.add("added " + i), 1 + i % 5);
                }
                m.setRtl(rtl);
            });
            Shown component = shown(model);
            twin.layout(COLUMNS, LINES);
            paint(component);
            for (int to : new int[] {3, 20, 4, 60, 0}) {
                both(model, twin, m -> m.scrollTo(to));
                BufferedImage parts = paint(component);
                sameImage(paint(new Shown(twin)), parts, name + " scrolled to " + to);
            }
            component.showing(false);
        });
    }

    private static void hoveredStars(boolean rtl) {
        M3RatingModel model = M3RatingModel.sample();
        model.setRtl(rtl);
        Shown component = shown(model);
        paint(component);
        for (int star : new int[] {4, 1, 3, -1}) {
            int x = star < 0 ? COLUMNS / 2 : model.itemRect(star, 0) + 3;
            model.pointer(star < 0 ? P_EXIT : P_MOVE, x, 5, 0);
            BufferedImage parts = paint(component);
            M3RatingModel twin = M3RatingModel.sample();
            twin.setRtl(rtl);
            twin.layout(COLUMNS, LINES);
            if (star >= 0) {
                twin.pointer(P_MOVE, x, 5, 0);
            }
            sameImage(paint(new Shown(twin)), parts, "stars up to " + star);
        }
    }

    /** The picture has the detail of the display and is the one that a printer gets. */
    private static void usesDevicePixels() {
        Shown component = shown(M3NavigationModel.sample());
        BufferedImage image = paint(component);
        sameImage(paint(component, true), image, "shapes painted straight at scale " + scale);
        int detail = 0;
        for (int y = 0; scale == 2 && y < 2 * LINES; y += 2) {
            for (int x = 0; x < 2 * COLUMNS; x += 2) {
                int rgb = image.getRGB(x, y);
                detail += rgb != image.getRGB(x + 1, y) || rgb != image.getRGB(x, y + 1) ? 1 : 0;
            }
        }
        same(scale == 2, detail > 100, "places with more detail than one pixel per unit");
    }

    /** The refresh arc has a wide line; the focus ring painted after it has not. */
    private static void linesAfterAnArc() {
        M3WebModel model = M3PullToRefreshModel.sample();
        M3WebModel twin = M3PullToRefreshModel.sample();
        Shown component = shown(model);
        twin.layout(COLUMNS, LINES);
        both(model, twin, m -> {
            m.setState(-1, FOCUS, true);
            m.pointer(P_WHEEL, 5, -1, 0);
            m.setFocus(0);
        });
        paint(component);
        both(model, twin, m -> m.setFocus(1));
        sameImage(paint(new Shown(twin)), paint(component), "focus ring of a pulled list");
    }

    private static void rowsStayBelowField() {
        M3TimePickerModel times = M3TimePickerModel.sample();
        times.setOpen(true);
        M3AutocompleteModel words = new M3AutocompleteModel();
        for (int i = 0; i < 50; i++) {
            words.add("word " + i);
        }
        words.setValueText("w");
        for (M3WebModel model : new M3WebModel[] {times, words}) {
            Shown component = shown(model);
            model.scrollTo(0);
            BufferedImage before = paint(component);
            model.scrollTo(141);
            BufferedImage after = paint(component);
            int field = model.viewOrigin();
            same(true, field > 0, "height of the field of " + model.concept());
            for (int y = 0; y < field; y++) {
                for (int x = 0; x < COLUMNS; x++) {
                    same(before.getRGB(x, y), after.getRGB(x, y),
                            model.concept() + " field at " + x + "," + y);
                }
            }
            same(-1, model.hitTest(50, field - 1), "item under the field");
            same(true, model.hitTest(50, field) >= 0, "item below the field");
        }
    }

    private static void closedListTakesNoClicks() {
        M3AutocompleteModel words = new M3AutocompleteModel();
        words.add("one");
        words.add("two");
        words.layout(COLUMNS, LINES);
        words.setValueText("o");
        words.setFocus(1);
        words.commit();
        same("two", words.valueText(), "chosen word");
        same(-1, words.hitTest(50, words.viewOrigin() + 5), "item of the closed list");
    }

    private static void changedWhileHidden() {
        M3NavigationModel model = M3NavigationModel.sample();
        Shown component = shown(model);
        paint(component);
        component.showing(false);
        model.setText(0, "another text");
        Dimension size = component.getPreferredSize(); // a layout manager asks at any time
        component.showing(true);
        same(true, size.width > 0, "preferred size");
        BufferedImage parts = paint(component);
        sameImage(paint(new Shown(model)), parts, "text changed while hidden");
    }

    private static void changedFont() {
        M3NavigationModel model = M3NavigationModel.sample();
        Shown component = shown(model);
        component.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        BufferedImage before = paint(component);
        Font other = new Font(Font.MONOSPACED, Font.PLAIN, 12);
        component.setFont(other);
        BufferedImage after = paint(component);
        Shown fresh = new Shown(model);
        fresh.setFont(other);
        sameImage(paint(fresh), after, "new font");
        boolean changed = false;
        for (int x = 0; x < COLUMNS; x++) {
            for (int y = 0; y < 40; y++) {
                changed |= before.getRGB(x, y) != after.getRGB(x, y);
            }
        }
        same(true, changed, "text painted with the new font");
    }

    private static void lastCardOfBoard() {
        M3KanbanBoardModel model = new M3KanbanBoardModel();
        for (int i = 0; i < 20; i++) {
            model.add("card " + i);
        }
        model.layout(COLUMNS, LINES);
        model.scrollTo(Long.MAX_VALUE);
        int bottom = model.itemRect(19, 1) + model.itemRect(19, 3);
        same(true, bottom <= LINES && bottom > LINES - model.itemExtent(),
                "last card ends at " + bottom + " of " + LINES);
        model.scrollTo(0);
        same(true, model.itemRect(0, 1) >= model.viewOrigin(), "first card below the titles");
    }

    private static void unusedWheelMovesPane() {
        JPanel content = new JPanel(null);
        content.setPreferredSize(new Dimension(300, 2000));
        Shown badge = shown(M3BadgeModel.sample());
        Shown list = shown(M3NavigationModel.sample());
        list.setBounds(0, 0, 200, 60);
        badge.setBounds(0, 80, 200, 60);
        content.add(badge);
        content.add(list);
        JScrollPane pane = new JScrollPane(content);
        pane.setSize(300, 200);
        pane.addNotify(); // a component without a peer passes no wheel turn on
        layout(pane);
        int unit = pane.getVerticalScrollBar().getValue();
        wheel(badge);
        int moved = pane.getVerticalScrollBar().getValue();
        same(true, moved > unit, "pane moved by a wheel turn over a badge");
        wheel(list);
        same(moved, pane.getVerticalScrollBar().getValue(), "the list scrolls itself");
        same(true, list.getModel().scrollOffset() > 0, "list scrolled");
        for (int i = 0; i < 50; i++) {
            wheel(list);
        }
        same(true, pane.getVerticalScrollBar().getValue() > moved, "pane moved at the list end");
    }

    private static void wheel(Component target) {
        target.dispatchEvent(new MouseWheelEvent(target, MouseEvent.MOUSE_WHEEL, 0, 0, 5, 5, 0,
                false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 1));
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) {
                layout(container);
            }
        }
    }
}
