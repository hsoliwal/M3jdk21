/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Hitesh Soliwal and Contributors to the Synexia Project
 */

/*
 * @test
 * @summary A web widget follows what its component is told: disabled it neither acts nor keeps a
 *          pressed item, its orientation mirrors the items, only the left button works it, and its
 *          preferred size does not grow with the size it gets
 * @modules java.desktop/jdk.m3.swing.web
 *          java.desktop/jdk.m3.swing.web.model
 * @run main/othervm -Djava.awt.headless=true ComponentStateTest
 */

import static jdk.m3.swing.web.model.M3WebStates.CHECKED;
import static jdk.m3.swing.web.model.M3WebStates.DISABLED;
import static jdk.m3.swing.web.model.M3WebStates.HOVER;
import static jdk.m3.swing.web.model.M3WebStates.KEY_SPACE;
import static jdk.m3.swing.web.model.M3WebStates.PRESSED;

import java.awt.ComponentOrientation;
import java.awt.Dimension;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.util.Objects;
import java.util.function.Supplier;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import jdk.m3.swing.web.M3WebComponent;
import jdk.m3.swing.web.model.M3AccordionModel;
import jdk.m3.swing.web.model.M3CardModel;
import jdk.m3.swing.web.model.M3ChipModel;
import jdk.m3.swing.web.model.M3KanbanBoardModel;
import jdk.m3.swing.web.model.M3MessageListModel;
import jdk.m3.swing.web.model.M3NavigationModel;
import jdk.m3.swing.web.model.M3ReorderDragModel;
import jdk.m3.swing.web.model.M3SwitchModel;
import jdk.m3.swing.web.model.M3ToggleGroupModel;
import jdk.m3.swing.web.model.M3WebModel;

public class ComponentStateTest {
    private static final int COLUMNS = 300;
    private static final int LINES = 160;

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            disabledComponent();
            disabledWhilePressed();
            disabledWhileDragged();
            followsOrientation();
            otherButtons();
            for (boolean rtl : new boolean[] {false, true}) {
                steadySize(M3ReorderDragModel::sample, rtl);
                steadySize(M3NavigationModel::sample, rtl);
                steadySize(M3MessageListModel::sample, rtl);
                steadySize(M3CardModel::sample, rtl);
                steadySize(M3AccordionModel::sample, rtl);
                steadySize(M3ChipModel::sample, rtl);
                steadySize(M3ToggleGroupModel::sample, rtl);
            }
        });
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static <M extends M3WebModel> M3WebComponent<M> shown(M model) {
        M3WebComponent<M> component = new M3WebComponent<>(model);
        component.setSize(COLUMNS, LINES);
        component.doLayout();
        model.layout(COLUMNS, LINES);
        return component;
    }

    private static void mouse(M3WebComponent<?> target, int id, int button, int x, int y) {
        int held = id == MouseEvent.MOUSE_PRESSED || id == MouseEvent.MOUSE_DRAGGED
                ? InputEvent.getMaskForButton(button) : 0;
        target.dispatchEvent(new MouseEvent(target, id, 0, held, x, y, 1, false,
                id == MouseEvent.MOUSE_DRAGGED ? MouseEvent.NOBUTTON : button));
    }

    private static void click(M3WebComponent<?> target, int button, int x, int y) {
        mouse(target, MouseEvent.MOUSE_PRESSED, button, x, y);
        mouse(target, MouseEvent.MOUSE_RELEASED, button, x, y);
    }

    private static void disabledComponent() {
        M3SwitchModel model = M3SwitchModel.sample();
        M3WebComponent<M3SwitchModel> component = shown(model);
        click(component, MouseEvent.BUTTON1, 5, 5);
        same(true, model.is(0, CHECKED), "switched by a click");
        component.setEnabled(false);
        same(true, model.is(-1, DISABLED), "the model is disabled");
        click(component, MouseEvent.BUTTON1, 5, 5);
        model.key(KEY_SPACE, 0, 0);
        same(true, model.is(0, CHECKED), "a disabled switch stays");
        component.setEnabled(true);
        same(false, model.is(-1, DISABLED), "the model is enabled");
        click(component, MouseEvent.BUTTON1, 5, 5);
        same(false, model.is(0, CHECKED), "switched by a click when enabled again");
    }

    private static void disabledWhilePressed() {
        M3NavigationModel model = M3NavigationModel.sample();
        M3WebComponent<M3NavigationModel> component = shown(model);
        mouse(component, MouseEvent.MOUSE_MOVED, 0, 20, 5);
        mouse(component, MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1, 20, 5);
        same(true, model.is(0, PRESSED) && model.is(0, HOVER), "pressed");
        component.setEnabled(false); // as a listener of the press may do
        mouse(component, MouseEvent.MOUSE_RELEASED, MouseEvent.BUTTON1, 20, 5);
        mouse(component, MouseEvent.MOUSE_EXITED, 0, -1, -1);
        component.setEnabled(true);
        same(false, model.is(0, PRESSED), "still pressed after the release");
        same(false, model.is(0, HOVER), "still marked after the mouse left");
    }

    private static void disabledWhileDragged() {
        M3KanbanBoardModel model = M3KanbanBoardModel.sample();
        M3WebComponent<M3KanbanBoardModel> component = shown(model);
        int x = model.itemRect(0, 0) + 10;
        int y = model.itemRect(0, 1) + 5;
        mouse(component, MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1, x, y);
        mouse(component, MouseEvent.MOUSE_DRAGGED, MouseEvent.BUTTON1, x + 60, y + 20);
        component.setEnabled(false);
        mouse(component, MouseEvent.MOUSE_DRAGGED, MouseEvent.BUTTON1, COLUMNS - 10, y + 20);
        mouse(component, MouseEvent.MOUSE_RELEASED, MouseEvent.BUTTON1, COLUMNS - 10, y + 20);
        same(0, model.group(0), "column of a card dropped on a disabled board");
        component.setEnabled(true);
        mouse(component, MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1, x, y);
        mouse(component, MouseEvent.MOUSE_DRAGGED, MouseEvent.BUTTON1, COLUMNS - 10, y + 20);
        mouse(component, MouseEvent.MOUSE_RELEASED, MouseEvent.BUTTON1, COLUMNS - 10, y + 20);
        same(2, model.group(0), "column of a card dropped on an enabled board");
    }

    private static void followsOrientation() {
        M3ChipModel model = M3ChipModel.sample();
        M3WebComponent<M3ChipModel> component = shown(model);
        JPanel parent = new JPanel();
        parent.add(component);
        int left = model.itemRect(0, 0);
        int width = model.itemRect(0, 2);
        parent.applyComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
        same(true, model.isRtl(), "from right to left");
        same(COLUMNS - left - width, model.itemRect(0, 0), "place of the first chip");
        parent.applyComponentOrientation(ComponentOrientation.LEFT_TO_RIGHT);
        same(left, model.itemRect(0, 0), "place of the first chip, from left to right");
    }

    private static void otherButtons() {
        M3SwitchModel model = M3SwitchModel.sample();
        M3WebComponent<M3SwitchModel> component = shown(model);
        for (int button : new int[] {MouseEvent.BUTTON2, MouseEvent.BUTTON3}) {
            click(component, button, 5, 5);
            same(false, model.is(0, CHECKED), "switched by button " + button);
        }
        mouse(component, MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1, 5, 5);
        click(component, MouseEvent.BUTTON3, 5, 5); // in between
        same(false, model.is(0, CHECKED), "switched before the left button was released");
        mouse(component, MouseEvent.MOUSE_RELEASED, MouseEvent.BUTTON1, 5, 5);
        same(true, model.is(0, CHECKED), "switched by the left button");

        M3KanbanBoardModel board = M3KanbanBoardModel.sample();
        M3WebComponent<M3KanbanBoardModel> cards = shown(board);
        int x = board.itemRect(0, 0) + 10;
        int y = board.itemRect(0, 1) + 5;
        mouse(cards, MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON3, x, y);
        mouse(cards, MouseEvent.MOUSE_DRAGGED, MouseEvent.BUTTON3, COLUMNS - 10, y + 20);
        mouse(cards, MouseEvent.MOUSE_RELEASED, MouseEvent.BUTTON3, COLUMNS - 10, y + 20);
        same(0, board.group(0), "column of a card dragged by the right button");
    }

    /** A layout manager gives the preferred size and asks for it again. */
    private static void steadySize(Supplier<M3WebModel> sample, boolean rtl) {
        M3WebModel model = sample.get();
        model.setRtl(rtl);
        M3WebComponent<M3WebModel> component = shown(model);
        component.setSize(component.getPreferredSize());
        component.setSize(component.getPreferredSize());
        Dimension first = component.getPreferredSize();
        for (int i = 0; i < 5; i++) {
            component.setSize(component.getPreferredSize());
        }
        same(first, component.getPreferredSize(),
                model.concept() + " after more layouts, rtl " + rtl);
    }
}
