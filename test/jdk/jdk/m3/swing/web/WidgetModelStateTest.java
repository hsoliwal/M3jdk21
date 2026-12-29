/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Keys and the pointer act only on items that the web widgets show: a swipe reveals its
 *          action instead of removing the row, a space in a text field is typed, and the current
 *          segment, moved texts and the closed menu follow the items; the columns of a cascade
 *          scroll on their own, and a filter, a board and a spark line show every item they have;
 *          disabled items stay, the keys pick no disabled time, and chips, alerts, a drop zone, a
 *          map and a film take clicks where
 *          they show something to click
 * @modules java.desktop/jdk.m3.swing.web.model
 * @run main/othervm WidgetModelStateTest
 */

import static jdk.m3.swing.web.model.M3WebStates.CHECKED;
import static jdk.m3.swing.web.model.M3WebStates.DISABLED;
import static jdk.m3.swing.web.model.M3WebStates.HIDDEN;
import static jdk.m3.swing.web.model.M3WebStates.KEY_BACKSPACE;
import static jdk.m3.swing.web.model.M3WebStates.KEY_CHAR;
import static jdk.m3.swing.web.model.M3WebStates.KEY_DELETE;
import static jdk.m3.swing.web.model.M3WebStates.KEY_DOWN;
import static jdk.m3.swing.web.model.M3WebStates.KEY_END;
import static jdk.m3.swing.web.model.M3WebStates.KEY_ENTER;
import static jdk.m3.swing.web.model.M3WebStates.KEY_ESCAPE;
import static jdk.m3.swing.web.model.M3WebStates.KEY_HOME;
import static jdk.m3.swing.web.model.M3WebStates.KEY_PAGE_DOWN;
import static jdk.m3.swing.web.model.M3WebStates.KEY_RIGHT;
import static jdk.m3.swing.web.model.M3WebStates.KEY_SPACE;
import static jdk.m3.swing.web.model.M3WebStates.OPEN;
import static jdk.m3.swing.web.model.M3WebStates.PRESSED;
import static jdk.m3.swing.web.model.M3WebStates.P_DOWN;
import static jdk.m3.swing.web.model.M3WebStates.P_DRAG;
import static jdk.m3.swing.web.model.M3WebStates.P_UP;
import static jdk.m3.swing.web.model.M3WebStates.P_WHEEL;

import java.util.Objects;
import java.util.function.UnaryOperator;
import jdk.m3.swing.web.model.M3AlertBannerModel;
import jdk.m3.swing.web.model.M3AutocompleteModel;
import jdk.m3.swing.web.model.M3CardModel;
import jdk.m3.swing.web.model.M3CascaderModel;
import jdk.m3.swing.web.model.M3ChipModel;
import jdk.m3.swing.web.model.M3CommandPaletteModel;
import jdk.m3.swing.web.model.M3DatePickerModel;
import jdk.m3.swing.web.model.M3FileUploadModel;
import jdk.m3.swing.web.model.M3GanttModel;
import jdk.m3.swing.web.model.M3KanbanBoardModel;
import jdk.m3.swing.web.model.M3MapModel;
import jdk.m3.swing.web.model.M3MarkdownRenderModel;
import jdk.m3.swing.web.model.M3PullToRefreshModel;
import jdk.m3.swing.web.model.M3ReorderDragModel;
import jdk.m3.swing.web.model.M3SearchModel;
import jdk.m3.swing.web.model.M3SheetDialogModel;
import jdk.m3.swing.web.model.M3SparklineModel;
import jdk.m3.swing.web.model.M3SpinnerLoadingModel;
import jdk.m3.swing.web.model.M3SplitButtonModel;
import jdk.m3.swing.web.model.M3StepperModel;
import jdk.m3.swing.web.model.M3SwipeActionsModel;
import jdk.m3.swing.web.model.M3TagInputModel;
import jdk.m3.swing.web.model.M3TimePickerModel;
import jdk.m3.swing.web.model.M3TokenModel;
import jdk.m3.swing.web.model.M3TourModel;
import jdk.m3.swing.web.model.M3VideoPlayerModel;
import jdk.m3.swing.web.model.M3WebModel;
import jdk.m3.swing.web.model.M3WebPaint;

public class WidgetModelStateTest {
    private static final int COLUMNS = 400;
    private static final int LINES = 240;

    public static void main(String[] args) {
        for (boolean rtl : new boolean[] {false, true}) {
            swipeRevealsAction(rtl);
            droppedCard(rtl);
            crossOfChip(rtl);
        }
        shortPullGoesBack();
        keysPassHiddenItems();
        candidatesOfNewText();
        typedSpace();
        emojiIsOneCharacter();
        currentSegment();
        movedTextsOfLanguages();
        closedSplitMenu();
        pickerOpensByPointer();
        largeNumbers();
        for (boolean rtl : new boolean[] {false, true}) {
            cascadeScrollsByColumn(rtl);
        }
        cascadeWithoutRemovedNodes();
        deepCascade();
        negativeDepth();
        filterTestsNewItems();
        filterFollowsTexts();
        disabledItemsStay();
        disabledDialogStays();
        closedPanelTakesNothing();
        hiddenItemIsNotActivated();
        dropZone();
        nextAlertTakesKeys();
        draggedMap();
        playedFilm();
        markdownLineEnds();
        initialsOfNames();
        wrappedDetail();
        focusedCardIsShown();
        longSparkLine();
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static <M extends M3WebModel> M filled(M model, String... items) {
        for (String item : items) {
            model.add(item);
        }
        model.layout(COLUMNS, LINES);
        return model;
    }

    private static void type(M3WebModel model, String text) {
        for (char c : text.toCharArray()) {
            if (c == ' ') {
                model.key(KEY_SPACE, c, 0); // the pressed key, before the typed character
            }
            model.key(KEY_CHAR, c, 0);
        }
    }

    private static void click(M3WebModel model, int x, int y) {
        model.pointer(P_DOWN, x, y, 0);
        model.pointer(P_UP, x, y, 0);
    }

    private static void drag(M3WebModel model, int fromX, int fromY, int toX, int toY) {
        model.pointer(P_DOWN, fromX, fromY, 0);
        model.pointer(P_DRAG, (fromX + toX) / 2, (fromY + toY) / 2, 0);
        model.pointer(P_DRAG, toX, toY, 0);
        model.pointer(P_UP, toX, toY, 0);
    }

    private static String texts(M3WebModel model) {
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < model.count(); i++) {
            all.append(i == 0 ? "" : " ").append(model.text(i));
        }
        return all.toString();
    }

    private static void swipeRevealsAction(boolean rtl) {
        M3SwipeActionsModel model = filled(new M3SwipeActionsModel(), "a", "b", "c");
        model.setRtl(rtl);
        int away = rtl ? 150 : -150;
        int y = model.itemRect(1, 1) + 5;
        drag(model, 200, y, 200 + away, y);
        same("a b c", texts(model), "rows after a swipe, rtl " + rtl);
        int open = -model.aux(1);
        same(true, open > 0, "swiped row is open");

        M3WebPaint paint = new M3WebPaint();
        model.paint(paint);
        int action = -1;
        for (int i = 0; i < paint.count(); i++) {
            if (paint.get(i, M3WebPaint.F_OP) == M3WebPaint.TEXT
                    && "Delete".equals(paint.text(paint.get(i, M3WebPaint.F_REF)))) {
                action = i;
            }
        }
        same(true, action >= 0, "action painted");
        int left = paint.get(action, M3WebPaint.F_X);
        int right = left + paint.get(action, M3WebPaint.F_W);
        same(rtl ? 0 : COLUMNS - open, left, "left of the action, rtl " + rtl);
        for (int i = action + 1; i < paint.count(); i++) {
            boolean fill = paint.get(i, M3WebPaint.F_OP) == M3WebPaint.RECT;
            boolean sameRow = paint.get(i, M3WebPaint.F_Y) == paint.get(action, M3WebPaint.F_Y);
            same(false, fill && sameRow && paint.get(i, M3WebPaint.F_X) < right
                    && paint.get(i, M3WebPaint.F_X) + paint.get(i, M3WebPaint.F_W) > left,
                    "action covered, rtl " + rtl);
        }

        click(model, 200, y);
        same("a b c", texts(model), "rows after a click beside the action");
        same(0, model.aux(1), "closed by a click beside the action");
        drag(model, 200, y, 200 + away, y);
        click(model, (left + right) / 2, y);
        same("a c", texts(model), "rows after a click on the action, rtl " + rtl);
    }

    private static void droppedCard(boolean rtl) {
        M3KanbanBoardModel model = filled(new M3KanbanBoardModel(), "a", "b", "c");
        model.setGroup(1, 1);
        model.setGroup(2, 2);
        model.setRtl(rtl);
        int card = model.itemRect(2, 0) + 10;
        int y = model.itemRect(0, 1) + 5;
        drag(model, model.itemRect(0, 0) + 10, y, card, y + 60);
        same(2, model.group(0), "column of a dropped card, rtl " + rtl);
        drag(model, model.itemRect(1, 0) + 10, y, rtl ? -900 : 900, y);
        same(2, model.group(1), "column of a card dropped outside, rtl " + rtl);

        M3WebPaint paint = new M3WebPaint();
        model.paint(paint);
        for (int i = 0; i < paint.count(); i++) {
            if (paint.get(i, M3WebPaint.F_OP) == M3WebPaint.TEXT
                    && "#3".equals(paint.text(paint.get(i, M3WebPaint.F_REF)))) {
                same(model.itemRect(2, 0), paint.get(i, M3WebPaint.F_X),
                        "title above its cards, rtl " + rtl);
            }
        }
    }

    private static void shortPullGoesBack() {
        M3PullToRefreshModel model = filled(new M3PullToRefreshModel(), "a", "b", "c");
        drag(model, 20, 10, 20, 50);
        same(0, model.pull(), "pull after an early release");
        same(0, model.itemRect(0, 1), "first row after an early release");
        model.pointer(P_WHEEL, 20, -1, 0);
        same(true, model.pull() > 0, "pulled by the wheel");
        model.pointer(P_WHEEL, 20, 1, 0);
        same(0, model.pull(), "pull after the wheel turned back");
    }

    private static void keysPassHiddenItems() {
        M3CommandPaletteModel model = filled(new M3CommandPaletteModel());
        for (int i = 0; i < 60; i++) {
            model.add((i % 3 == 0 ? "open " : "close ") + i);
        }
        model.layout(COLUMNS, LINES);
        model.setFilter("open");
        for (int key : new int[] {KEY_HOME, KEY_DOWN, KEY_DOWN, KEY_PAGE_DOWN, KEY_PAGE_DOWN}) {
            int before = model.focus();
            model.key(key, 0, 0);
            same(true, model.focus() > before, "focus moved");
            same(0, model.focus() % 3, "focus " + model.focus() + " is a match");
            same(true, model.itemRect(model.focus(), 3) > 0, "the focused match is in view");
        }
    }

    private static void candidatesOfNewText() {
        M3AutocompleteModel model = filled(new M3AutocompleteModel(), "Apple", "Banana", "Bean");
        model.setValueText("a");
        model.key(KEY_DOWN, 0, 0);
        same(0, model.focus(), "first candidate");
        model.setValueText("b");
        model.key(KEY_ENTER, 0, 0);
        same("b", model.valueText(), "Enter takes no hidden candidate");
        model.setValueText("be");
        model.key(KEY_DOWN, 0, 0);
        same(2, model.focus(), "first candidate of the new text");
        model.setValueText("b");
        model.setFocus(0);
        model.key(KEY_DOWN, 0, 0);
        same(1, model.focus(), "first candidate after a hidden one");
        model.key(KEY_ENTER, 0, 0);
        same("Banana", model.valueText(), "candidate taken");
    }

    private static void typedSpace() {
        M3TagInputModel tags = filled(new M3TagInputModel(), "a", "b", "c");
        click(tags, tags.itemRect(0, 0) + 2, tags.itemRect(0, 1) + 2);
        same("b c", texts(tags), "tags after a click");
        type(tags, "new york");
        same("b c", texts(tags), "tags while a name is typed");
        same("new york", tags.valueText(), "typed name");
        tags.key(KEY_ENTER, 0, 0);
        same("b c new york", texts(tags), "tags after Enter");

        M3AutocompleteModel towns = filled(new M3AutocompleteModel(), "New Delhi", "New York");
        type(towns, "new");
        towns.key(KEY_DOWN, 0, 0);
        type(towns, " y");
        same("new y", towns.valueText(), "typed beside a highlighted candidate");
    }

    private static void emojiIsOneCharacter() {
        String smile = Character.toString(0x1F600);
        M3SearchModel model = filled(new M3SearchModel());
        model.setValueText("a" + smile);
        model.key(KEY_BACKSPACE, 0, 0);
        same("a", model.valueText(), "after backspace");
        model.setValueText(smile + "b");
        model.key(KEY_HOME, 0, 0);
        model.key(KEY_RIGHT, 0, 0);
        same(2, model.caret(), "caret behind the pair");
        model.key(KEY_HOME, 0, 0);
        model.key(KEY_DELETE, 0, 0);
        same("b", model.valueText(), "after delete");
        same(0, model.caret(), "caret after delete");
    }

    private static void currentSegment() {
        M3StepperModel model = filled(new M3StepperModel(), "a", "b", "c", "d");
        model.select(2);
        model.remove(0);
        same(1, model.current(), "current after an earlier step was removed");
        same("c", model.labelOf(model.current()), "label of the current step");
        model.remove(2);
        same(1, model.current(), "current after a later step was removed");
        model.remove(1);
        same(-1, model.current(), "current after it was removed");
        model.select(0);
        model.clear();
        same(-1, model.current(), "current of an empty model");
        model.setLogicalCount(5);
        model.select(4);
        model.setLogicalCount(3);
        same(-1, model.current(), "current after the model shrank");
    }

    private static void movedTextsOfLanguages() {
        UnaryOperator<String> upper = s -> s.toUpperCase(java.util.Locale.ROOT);
        M3ReorderDragModel model = filled(new M3ReorderDragModel(), "a", "b", "c", "d");
        model.localize(upper);
        model.move(3, 1);
        model.move(0, 2);
        same("D B A C", texts(model), "moved texts");
        model.localize(s -> s + s);
        same("dd bb aa cc", texts(model), "moved texts in another language");
    }

    private static void closedSplitMenu() {
        M3SplitButtonModel model = M3SplitButtonModel.sample();
        model.layout(COLUMNS, LINES);
        int[] chosen = {0};
        model.setDelta((item, mask) -> chosen[0] = item > 0 && mask == M3WebModel.D_ACTION
                ? item : chosen[0]);
        model.setFocus(0);
        model.key(KEY_DOWN, 0, 0);
        same(1, model.focus(), "first command of the open menu");
        model.key(KEY_ESCAPE, 0, 0);
        same(0, model.focus(), "focus of the closed menu");
        model.key(KEY_RIGHT, 0, 0);
        model.key(KEY_ENTER, 0, 0);
        same(0, chosen[0], "command of a closed menu");
    }

    private static void pickerOpensByPointer() {
        for (boolean time : new boolean[] {false, true}) {
            M3WebModel model = time ? M3TimePickerModel.sample() : M3DatePickerModel.sample();
            model.setState(-1, OPEN, false);
            model.layout(COLUMNS, LINES);
            click(model, COLUMNS - 10, 10);
            same(true, model.is(-1, OPEN), "opened by a click");
            click(model, 20, 10);
            same(false, model.is(-1, OPEN), "closed again");
        }
    }

    private static void largeNumbers() {
        M3SpinnerLoadingModel model = filled(new M3SpinnerLoadingModel(), "copying");
        model.setMax(2_000_000_000);
        model.setProgress(1_500_000_000);
        M3WebPaint paint = new M3WebPaint();
        model.paint(paint);
        for (int i = 0; i < paint.count(); i++) {
            if (paint.get(i, M3WebPaint.F_OP) == M3WebPaint.ARC) {
                same(-270, paint.get(i, M3WebPaint.F_REF), "three quarters of a turn");
            }
        }
        model.setMax(1_000_000_000);
        paint.reset();
        model.paint(paint);
        for (int i = 0; i < paint.count(); i++) {
            if (paint.get(i, M3WebPaint.F_OP) == M3WebPaint.ARC) {
                same(-360, paint.get(i, M3WebPaint.F_REF), "a full turn above the maximum");
            }
        }

        M3GanttModel plan = new M3GanttModel();
        plan.add("first");
        plan.add("last");
        plan.setAux(0, 1000);
        plan.setValue(1, 3000);
        plan.setAux(1, 1000);
        plan.layout(COLUMNS, LINES);
        same(COLUMNS / 4, plan.itemRect(0, 2), "a quarter of the plan");
        same(COLUMNS, plan.itemRect(1, 0) + plan.itemRect(1, 2), "end of the last task");
        plan.setValue(1, Integer.MAX_VALUE);
        same(Integer.MAX_VALUE, plan.maxValue(), "end of a plan beyond the int range");
    }

    /** Roots r0 to r39; r1 has the children c0 to c39. */
    private static M3CascaderModel cascade() {
        StringBuilder paths = new StringBuilder("r0");
        for (int i = 0; i < 40; i++) {
            paths.append(";r1/c").append(i);
        }
        for (int i = 2; i < 40; i++) {
            paths.append(";r").append(i);
        }
        M3CascaderModel model = new M3CascaderModel();
        model.load(paths.toString());
        model.layout(COLUMNS, LINES);
        model.setOpen(true);
        return model;
    }

    private static int item(M3WebModel model, String text) {
        for (int i = 0; i < model.count(); i++) {
            if (text.equals(model.text(i))) {
                return i;
            }
        }
        throw new AssertionError("no item " + text);
    }

    private static boolean inView(M3WebModel model, String text) {
        int item = item(model, text);
        int top = model.itemRect(item, 1);
        return model.itemRect(item, 2) > 0 && top >= model.viewOrigin()
                && top + model.itemRect(item, 3) <= LINES;
    }

    private static void cascadeScrollsByColumn(boolean rtl) {
        M3CascaderModel model = cascade();
        model.setRtl(rtl);
        model.choose(item(model, "r1"));
        same(true, inView(model, "r0") && inView(model, "c0"), "first rows");
        int top = model.itemRect(item(model, "c0"), 1);
        int right = rtl ? 50 : COLUMNS - 50;
        model.pointer(P_WHEEL, right, 3, 0);
        same(top, model.itemRect(item(model, "c3"), 1), "children scrolled, rtl " + rtl);
        same(true, inView(model, "r0"), "roots not scrolled, rtl " + rtl);
        model.pointer(P_WHEEL, right, 1000, 0);
        int last = item(model, "c39");
        same(LINES, model.itemRect(last, 1) + model.itemRect(last, 3), "end of the last child");
        model.pointer(P_WHEEL, COLUMNS - right, 2, 0);
        same(top, model.itemRect(item(model, "r2"), 1), "roots scrolled, rtl " + rtl);
        same(true, inView(model, "c39"), "children not scrolled, rtl " + rtl);
        int generation = model.generation();
        model.pointer(P_WHEEL, right, 1, 0);
        same(generation, model.generation(), "changes of a wheel turn at the end");

        model.key(KEY_HOME, 0, 0);
        same("c0", model.text(model.focus()), "first child");
        same(true, inView(model, "c0"), "first child in view");
        model.key(KEY_END, 0, 0);
        same("c39", model.text(model.focus()), "last child");
        same(true, inView(model, "c39"), "last child in view");
        model.key(KEY_DOWN, 0, 0);
        same("c39", model.text(model.focus()), "below the last child");
        model.key(KEY_ENTER, 0, 0);
        same("r1/c39", model.valueText(), "value");
        model.setOpen(true);
        same(true, inView(model, "c39"), "chosen child in view when opened again");
    }

    private static void cascadeWithoutRemovedNodes() {
        M3CascaderModel model = cascade();
        model.choose(item(model, "r1"));
        model.choose(item(model, "c4"));
        model.setOpen(true);
        model.remove(item(model, "r0"));
        same("r1/c4", model.valueText(), "value after an earlier root went");
        same(true, inView(model, "c4"), "children after an earlier root went");
        model.remove(item(model, "c4"));
        same("r1", model.valueText(), "value after its last node went");
        same("c5", model.text(model.focus()), "focus after its node went");
        model.remove(item(model, "r1"));
        same("", model.valueText(), "value after its first node went");
        model.setFocus(item(model, "r2"));
        for (int i = 2; i < 40; i++) {
            same("r" + i, model.text(model.focus()), "root " + i);
            same(true, inView(model, "r" + i), "root " + i + " in view");
            model.key(KEY_DOWN, 0, 0);
        }
        same(0, model.itemRect(item(model, "c0"), 2), "child of a removed root");
        model.choose(item(model, "r5"));
        same("r5", model.valueText(), "value after the removals");
        model.setLogicalCount(3);
        same("", model.valueText(), "value of a shorter list");
    }

    private static void deepCascade() {
        M3CascaderModel model = new M3CascaderModel();
        model.load("a/b/c/d/e/f;g");
        model.layout(COLUMNS, LINES);
        model.setOpen(true);
        for (String node : new String[] {"a", "b", "c", "d", "e"}) {
            model.choose(item(model, node));
        }
        int last = item(model, "f");
        same(true, inView(model, "f"), "sixth column laid out");
        same(true, model.itemRect(last, 0) + model.itemRect(last, 2) <= COLUMNS,
                "sixth column in view");
    }

    private static void filterTestsNewItems() {
        M3CommandPaletteModel model = filled(new M3CommandPaletteModel(), "open", "close");
        model.setFilter("o");
        same(2, model.logicalCount(), "matches");
        for (int i = 0; i < 20; i++) {
            model.add("Outline " + i);
            model.add("fit");
            model.add(null);
        }
        same(22, model.logicalCount(), "matches with new items");
        same("Outline 19", model.text(model.itemAt(21)), "last match");
        same(2, model.itemAt(2), "first new match");
        model.setFilter("");
        same(62, model.logicalCount(), "items without a filter");
    }

    private static String matches(M3WebModel model) {
        StringBuilder all = new StringBuilder();
        for (int k = 0; k < model.logicalCount(); k++) {
            all.append(k == 0 ? "" : " ").append(model.text(model.itemAt(k)));
        }
        return all.toString();
    }

    private static void filterFollowsTexts() {
        M3CommandPaletteModel model = filled(new M3CommandPaletteModel(), "open", "close", "quit",
                "print", "copy");
        model.setFilter("o");
        model.setText(2, "reopen");
        same("open close reopen copy", matches(model), "a new text that matches");
        model.setText(0, "edit");
        same("close reopen copy", matches(model), "a new text that does not match");
        model.setText(0, null);
        model.setText(1, "Close");
        same("Close reopen copy", matches(model), "a missing text and one that still matches");
        model.setText(0, "edit");
        model.localize(s -> s.equals("copy") ? "duplizieren" : s.equals("edit") ? "\u00f6" : s);
        same("Close reopen", matches(model), "texts in another language");
        model.localize(s -> s.equals("print") ? "Foto" : s);
        same("Close reopen Foto copy", matches(model), "and in a third one");
        model.remove(1);
        same("reopen Foto copy", matches(model), "after a match was removed");
        model.remove(0);
        same("reopen Foto copy", matches(model), "after another item was removed");
        model.add("zoom");
        model.setFilter("");
        same("reopen Foto copy zoom", matches(model), "without a filter");

        M3ReorderDragModel list = filled(new M3ReorderDragModel(), "a1", "b", "a2", "c", "a3");
        list.setFilter("a");
        list.move(4, 0);
        same("a3 a1 a2", matches(list), "after a match was moved");
        list.move(2, 4);
        same("a3 a1 a2", matches(list), "after another item was moved");
    }

    private static void crossOfChip(boolean rtl) {
        M3ChipModel model = filled(new M3ChipModel(), "first", "second", "third");
        model.setRemovable(true);
        model.setRtl(rtl);
        int w = model.itemRect(1, 2);
        int h = model.itemRect(1, 3);
        int y = model.itemRect(1, 1) + h / 2;
        int[] acted = {-1};
        model.setDelta((item, mask) -> acted[0] = mask == M3WebModel.D_ACTION ? item : acted[0]);
        click(model, model.itemRect(1, 0) + w / 2, y);
        same("first second third", texts(model), "chips after a click, rtl " + rtl);
        same(1, acted[0], "chip clicked, rtl " + rtl);
        click(model, model.itemRect(1, 0) + (rtl ? h / 2 : w - h / 2), y);
        same("first third", texts(model), "chips after a click on the cross, rtl " + rtl);
        model.setState(0, DISABLED, true);
        click(model, model.itemRect(0, 0) + (rtl ? h / 2 : model.itemRect(0, 2) - h / 2), y);
        model.setFocus(0);
        model.key(KEY_DELETE, 0, 0);
        model.key(KEY_BACKSPACE, 0, 0);
        same("first third", texts(model), "a disabled chip stays, rtl " + rtl);
    }

    private static void disabledItemsStay() {
        M3TagInputModel tags = filled(new M3TagInputModel(), "a", "b");
        tags.setState(1, DISABLED, true);
        tags.key(KEY_BACKSPACE, 0, 0);
        same("a b", texts(tags), "tags after Backspace on a disabled one");
        tags.setState(1, DISABLED, false);
        tags.key(KEY_BACKSPACE, 0, 0);
        same("a", texts(tags), "tags after Backspace");

        M3AutocompleteModel towns = filled(new M3AutocompleteModel(), "Delhi", "Dublin");
        towns.setState(1, DISABLED, true);
        type(towns, "d");
        towns.setFocus(1);
        towns.key(KEY_ENTER, 0, 0);
        same("d", towns.valueText(), "Enter takes no disabled candidate");

        M3ReorderDragModel list = filled(new M3ReorderDragModel(), "a", "b", "c");
        list.setState(0, DISABLED, true);
        int y = list.itemRect(0, 1) + 5;
        drag(list, 50, y, 50, list.itemRect(2, 1) + 5);
        same("a b c", texts(list), "rows after a disabled one was dragged");
        same(false, list.is(0, PRESSED), "disabled and pressed");
        list.setState(0, DISABLED, false);
        list.setState(-1, DISABLED, true);
        drag(list, 50, y, 50, list.itemRect(2, 1) + 5);
        same("a b c", texts(list), "rows after a drag in a disabled list");
        list.setState(-1, DISABLED, false);
        drag(list, 50, y, 50, list.itemRect(2, 1) + 5);
        same("b c a", texts(list), "rows after a drag");

        M3TimePickerModel time = M3TimePickerModel.sample(); // 09:30
        time.layout(COLUMNS, LINES);
        time.setState(-1, OPEN, true);
        int[] picked = {0};
        time.setDelta((item, mask) -> picked[0] += mask == M3WebModel.D_ACTION ? 1 : 0);
        time.key(KEY_DOWN, 0, 0);
        time.setState(time.rowOf(time.cursor()), DISABLED, true);
        time.key(KEY_ENTER, 0, 0);
        time.key(KEY_SPACE, 0, 0);
        same("09:30", time.valueText(), "Enter takes no disabled time");
        same(0, picked[0], "picks of a disabled time");
        same(true, time.isOpen(), "list after Enter on a disabled time");
        time.key(KEY_DOWN, 0, 0);
        time.key(KEY_ENTER, 0, 0);
        same("10:00", time.valueText(), "Enter takes a time");
        same(1, picked[0], "picks of a time");
    }

    private static void disabledDialogStays() {
        M3SheetDialogModel model = M3SheetDialogModel.sample();
        model.layout(COLUMNS, LINES);
        model.setExtent(100); // from the top
        model.open();
        model.setState(-1, DISABLED, true);
        click(model, 1, LINES - 1);
        same(true, model.isOpen(), "disabled dialog after a click beside it");
        model.setState(-1, DISABLED, false);
        click(model, 1, LINES - 1);
        same(false, model.isOpen(), "dialog after a click beside it");
    }

    private static void closedPanelTakesNothing() {
        M3TourModel tour = M3TourModel.sample();
        tour.layout(COLUMNS, LINES);
        int[] acted = {0};
        tour.setDelta((item, mask) -> acted[0] += mask == M3WebModel.D_ACTION ? 1 : 0);
        int x = tour.itemRect(0, 0) + 20;
        int y = tour.itemRect(0, 1) + 20;
        click(tour, x, y);
        tour.setFocus(0);
        tour.key(KEY_ENTER, 0, 0);
        same(0, tour.step(), "step of a closed tour");
        same(0, acted[0], "actions of a closed tour");
        tour.open();
        click(tour, x, y);
        same(1, tour.step(), "step of an open tour");
        same(1, acted[0], "actions of an open tour");
    }

    private static void hiddenItemIsNotActivated() {
        M3CommandPaletteModel model = filled(new M3CommandPaletteModel(), "a", "b");
        int[] acted = {-1};
        model.setDelta((item, mask) -> acted[0] = (mask & M3WebModel.D_ACTION) != 0 ? item
                : acted[0]);
        model.setFocus(0);
        model.setState(0, HIDDEN, true);
        model.key(KEY_ENTER, 0, 0);
        model.key(KEY_SPACE, 0, 0);
        same(-1, acted[0], "a hidden command");
        model.setState(0, HIDDEN, false);
        model.key(KEY_ENTER, 0, 0);
        same(0, acted[0], "a command");
    }

    private static void dropZone() {
        M3FileUploadModel model = M3FileUploadModel.sample();
        model.layout(COLUMNS, LINES);
        int[] asked = {0};
        model.setDelta((item, mask) -> asked[0] += item < 0 && mask == M3WebModel.D_ACTION ? 1 : 0);
        int file = model.itemRect(0, 1) + 5;
        drag(model, 20, file, 20, 10);
        drag(model, 20, 10, 20, file);
        same(0, asked[0], "files asked for by a press or release elsewhere");
        click(model, 20, 10);
        same(1, asked[0], "files asked for by a click");
        model.setFocus(-1); // a listed file takes the keys for itself
        model.key(KEY_ENTER, 0, 0);
        model.key(KEY_SPACE, 0, 0);
        same(3, asked[0], "files asked for by the keys");
        model.setState(-1, DISABLED, true);
        click(model, 20, 10);
        model.key(KEY_ENTER, 0, 0);
        same(3, asked[0], "files asked for while disabled");
    }

    private static void nextAlertTakesKeys() {
        M3AlertBannerModel model = filled(new M3AlertBannerModel(), "a", "b", "c", "d");
        model.setFocus(1);
        model.key(KEY_ESCAPE, 0, 0);
        same(2, model.focus(), "focus after an alert went");
        model.setState(2, DISABLED, true);
        model.key(KEY_ESCAPE, 0, 0);
        same(false, model.is(2, HIDDEN), "a disabled alert went");
        model.setFocus(3);
        model.key(KEY_ESCAPE, 0, 0);
        same(0, model.focus(), "focus after the last alert went");
        model.key(KEY_ESCAPE, 0, 0);
        same(true, model.is(0, HIDDEN), "first alert went");
        model.setFocus(1);
        model.setState(1, HIDDEN, true);
        same(1, model.focus(), "focus on a hidden alert");
        int[] fired = {0};
        model.setDelta((item, mask) -> fired[0]++);
        same(true, model.key(KEY_ESCAPE, 0, 0), "Escape on an alert that has gone");
        same(0, fired[0], "changes after Escape on an alert that has gone");
    }

    private static void draggedMap() {
        M3MapModel model = M3MapModel.sample();
        M3MapModel moved = M3MapModel.sample();
        model.layout(COLUMNS, LINES);
        moved.layout(COLUMNS, LINES);
        drag(model, 100, 100, 130, 88);
        moved.pan(30, -12);
        M3WebPaint paint = new M3WebPaint();
        M3WebPaint expected = new M3WebPaint();
        model.paint(paint);
        moved.paint(expected);
        same(expected.count(), paint.count(), "lines of a dragged map");
        for (int i = 0; i < paint.count(); i++) {
            same(expected.get(i, M3WebPaint.F_X), paint.get(i, M3WebPaint.F_X), "dragged line");
            same(expected.get(i, M3WebPaint.F_Y), paint.get(i, M3WebPaint.F_Y), "dragged line");
        }
    }

    private static void playedFilm() {
        M3VideoPlayerModel model = M3VideoPlayerModel.sample(); // 90 seconds
        model.layout(COLUMNS, LINES);
        M3WebPaint paint = new M3WebPaint();
        model.paint(paint);
        int track = -1;
        for (int i = 0; i < paint.count(); i++) {
            if (track < 0 && paint.get(i, M3WebPaint.F_OP) == M3WebPaint.RECT
                    && paint.get(i, M3WebPaint.F_H) == 4) {
                track = i;
            }
        }
        int x = paint.get(track, M3WebPaint.F_X);
        int y = paint.get(track, M3WebPaint.F_Y) + 1;
        click(model, x + paint.get(track, M3WebPaint.F_W) / 2, y);
        same(45, model.aux(0), "time after a click on the track");
        same(false, model.isPlaying(), "playing after a click on the track");
        click(model, 5, y);
        same(true, model.isPlaying(), "playing after a click on the button");
        click(model, 5, y);
        same(false, model.isPlaying(), "playing after a second click");
        model.setRtl(true); // a film runs from left to right everywhere
        model.key(KEY_RIGHT, 0, 0);
        same(50, model.aux(0), "time after a key");
        same(false, model.is(0, CHECKED), "marked film");
    }

    private static void markdownLineEnds() {
        M3MarkdownRenderModel model = new M3MarkdownRenderModel();
        model.markdown("# Title\r\n- one\r\n\r\ntext\rend\n```\r\ncode\r\n```");
        same("Title one text end code", texts(model), "blocks");
    }

    private static void initialsOfNames() {
        String smile = Character.toString(0x1F600);
        same("AL", M3TokenModel.initials(" ada  lovelace byron"), "initials");
        same(smile + "B", M3TokenModel.initials(smile + " bob smith"), "initials with a picture");
        same("", M3TokenModel.initials(null), "initials of nobody");
    }

    private static void wrappedDetail() {
        M3CardModel model = filled(new M3CardModel(), "title");
        String detail = "word ".repeat(60) + "x".repeat(150);
        model.setDetail(0, detail);
        model.setOpen(0, true);
        M3WebPaint paint = new M3WebPaint();
        model.paint(paint);
        StringBuilder lines = new StringBuilder();
        int shown = 0;
        int bottom = 0;
        for (int i = 0; i < paint.count(); i++) {
            String line = paint.get(i, M3WebPaint.F_OP) == M3WebPaint.TEXT
                    ? paint.text(paint.get(i, M3WebPaint.F_REF)) : "title";
            if (!line.equals("title")) {
                lines.append(line);
                shown++;
                same(true, paint.get(i, M3WebPaint.F_Y) >= bottom, "lines below each other");
                bottom = paint.get(i, M3WebPaint.F_Y) + 1;
            }
        }
        same(detail, lines.toString(), "painted detail");
        same(true, shown > 5, "lines: " + shown);
        same(true, bottom <= model.itemRect(0, 1) + model.itemRect(0, 3), "lines in the card");
    }

    private static void negativeDepth() {
        M3CascaderModel model = cascade();
        model.setAux(0, -3); // only a place below another node makes a depth
        model.choose(0);
        same("r0", model.valueText(), "value after a negative depth");
    }

    private static void focusedCardIsShown() {
        M3KanbanBoardModel model = new M3KanbanBoardModel();
        for (int i = 0; i < 60; i++) {
            model.add("card " + i);
            model.setGroup(i, i % 3);
        }
        model.layout(COLUMNS, LINES);
        for (int card : new int[] {59, 0, 31, 7}) {
            model.setFocus(card);
            same(true, inView(model, "card " + card), "card " + card + " in view");
        }
        model.setFocus(0);
        for (int i = 1; i < 60; i++) {
            model.key(KEY_DOWN, 0, 0);
            same(true, inView(model, "card " + i), "card " + i + " in view by keys");
        }
    }

    private static void longSparkLine() {
        M3SparklineModel model = new M3SparklineModel();
        for (int i = 0; i < 500; i++) {
            model.setValue(model.add(null), i % 50);
        }
        model.setItemExtent(1);
        model.layout(COLUMNS, LINES);
        M3WebPaint paint = new M3WebPaint();
        model.paint(paint);
        int points = 0;
        for (int i = 0; i < paint.count(); i++) {
            if (paint.get(i, M3WebPaint.F_OP) == M3WebPaint.POLY) {
                points += paint.get(i, M3WebPaint.F_ARG);
            }
        }
        same(model.residentCount(), points, "points of the line");
        same(true, points >= COLUMNS, "line over the whole width");
    }
}
