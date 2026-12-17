/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Keys and the pointer act only on items that the web widgets show: a swipe reveals its
 *          action instead of removing the row, a space in a text field is typed, and the current
 *          segment, moved texts and the closed menu follow the items
 * @modules java.desktop/jdk.m3.swing.web.model
 * @run main/othervm WidgetModelStateTest
 */

import static jdk.m3.swing.web.model.M3WebStates.KEY_BACKSPACE;
import static jdk.m3.swing.web.model.M3WebStates.KEY_CHAR;
import static jdk.m3.swing.web.model.M3WebStates.KEY_DELETE;
import static jdk.m3.swing.web.model.M3WebStates.KEY_DOWN;
import static jdk.m3.swing.web.model.M3WebStates.KEY_ENTER;
import static jdk.m3.swing.web.model.M3WebStates.KEY_ESCAPE;
import static jdk.m3.swing.web.model.M3WebStates.KEY_HOME;
import static jdk.m3.swing.web.model.M3WebStates.KEY_PAGE_DOWN;
import static jdk.m3.swing.web.model.M3WebStates.KEY_RIGHT;
import static jdk.m3.swing.web.model.M3WebStates.KEY_SPACE;
import static jdk.m3.swing.web.model.M3WebStates.OPEN;
import static jdk.m3.swing.web.model.M3WebStates.P_DOWN;
import static jdk.m3.swing.web.model.M3WebStates.P_DRAG;
import static jdk.m3.swing.web.model.M3WebStates.P_UP;
import static jdk.m3.swing.web.model.M3WebStates.P_WHEEL;

import java.util.Objects;
import java.util.function.UnaryOperator;
import jdk.m3.swing.web.model.M3AutocompleteModel;
import jdk.m3.swing.web.model.M3CommandPaletteModel;
import jdk.m3.swing.web.model.M3DatePickerModel;
import jdk.m3.swing.web.model.M3GanttModel;
import jdk.m3.swing.web.model.M3KanbanBoardModel;
import jdk.m3.swing.web.model.M3PullToRefreshModel;
import jdk.m3.swing.web.model.M3ReorderDragModel;
import jdk.m3.swing.web.model.M3SearchModel;
import jdk.m3.swing.web.model.M3SpinnerLoadingModel;
import jdk.m3.swing.web.model.M3SplitButtonModel;
import jdk.m3.swing.web.model.M3StepperModel;
import jdk.m3.swing.web.model.M3SwipeActionsModel;
import jdk.m3.swing.web.model.M3TagInputModel;
import jdk.m3.swing.web.model.M3TimePickerModel;
import jdk.m3.swing.web.model.M3WebModel;
import jdk.m3.swing.web.model.M3WebPaint;

public class WidgetModelStateTest {
    private static final int COLUMNS = 400;
    private static final int LINES = 240;

    public static void main(String[] args) {
        for (boolean rtl : new boolean[] {false, true}) {
            swipeRevealsAction(rtl);
            droppedCard(rtl);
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
}
