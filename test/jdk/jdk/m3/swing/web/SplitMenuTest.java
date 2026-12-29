/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The open menu of a split button closes on a click beside it, and Enter or Space on a
 *          drop-down command opens or closes its menu, as a click does, instead of running it
 * @modules java.desktop/jdk.m3.swing.web.model
 * @run main/othervm SplitMenuTest
 */

import static jdk.m3.swing.web.model.M3WebStates.DISABLED;
import static jdk.m3.swing.web.model.M3WebStates.KEY_ENTER;
import static jdk.m3.swing.web.model.M3WebStates.KEY_SPACE;
import static jdk.m3.swing.web.model.M3WebStates.P_DOWN;
import static jdk.m3.swing.web.model.M3WebStates.P_UP;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import jdk.m3.swing.web.model.M3CommandsModel;
import jdk.m3.swing.web.model.M3RibbonModel;
import jdk.m3.swing.web.model.M3SplitButtonModel;
import jdk.m3.swing.web.model.M3WebModel;

public class SplitMenuTest {
    private static final int COLUMNS = 400;
    private static final int LINES = 240;

    public static void main(String[] args) {
        for (boolean rtl : new boolean[] {false, true}) {
            clickBesideMenu(rtl);
        }
        dropDownByKeys();
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static void click(M3WebModel model, int x, int y) {
        model.pointer(P_DOWN, x, y, 0);
        model.pointer(P_UP, x, y, 0);
    }

    /** The items that were run. */
    private static List<Integer> actions(M3WebModel model) {
        List<Integer> actions = new ArrayList<>();
        model.setDelta((item, mask) -> {
            if (mask == M3WebModel.D_ACTION) {
                actions.add(item);
            }
        });
        return actions;
    }

    private static void clickBesideMenu(boolean rtl) {
        M3SplitButtonModel model = M3SplitButtonModel.sample();
        model.layout(COLUMNS, LINES);
        model.setRtl(rtl);
        List<Integer> actions = actions(model);
        int beside = rtl ? 10 : COLUMNS - 10;
        model.setMenuOpen(true);
        same(-1, model.hitTest(beside, LINES - 10), "item beside the menu, rtl " + rtl);
        model.setState(-1, DISABLED, true);
        click(model, beside, LINES - 10);
        same(true, model.isMenuOpen(), "menu of a disabled button, rtl " + rtl);
        model.setState(-1, DISABLED, false);
        click(model, beside, LINES - 10);
        same(false, model.isMenuOpen(), "menu after a click beside it, rtl " + rtl);

        model.setMenuOpen(true);
        int x = model.itemRect(2, 0) + 5;
        int y = model.itemRect(2, 1) + 5;
        model.pointer(P_DOWN, x, y, 0);
        model.pointer(P_UP, beside, LINES - 10, 0);
        same(true, model.isMenuOpen(), "menu after a press on a command, rtl " + rtl);
        click(model, x, y);
        same(false, model.isMenuOpen(), "menu after a command, rtl " + rtl);
        same(List.of(2), actions, "commands run, rtl " + rtl);
    }

    private static void dropDownByKeys() {
        M3SplitButtonModel split = M3SplitButtonModel.sample();
        split.layout(COLUMNS, LINES);
        split.setKind(0, M3CommandsModel.DROPDOWN);
        List<Integer> actions = actions(split);
        split.setFocus(0);
        split.key(KEY_ENTER, 0, 0);
        same(true, split.isMenuOpen(), "menu after Enter on a drop-down");
        split.setFocus(0);
        split.key(KEY_SPACE, 0, 0);
        same(false, split.isMenuOpen(), "menu after Space on the drop-down");
        same(List.of(), actions, "commands run by the keys");

        M3RibbonModel ribbon = M3RibbonModel.sample();
        ribbon.layout(COLUMNS, LINES);
        ribbon.setKind(1, M3CommandsModel.DROPDOWN);
        actions = actions(ribbon);
        ribbon.setFocus(1);
        ribbon.key(KEY_ENTER, 0, 0);
        same(true, ribbon.isMenuOpen(), "menu after Enter on a drop-down of a ribbon");
        ribbon.setFocus(2);
        ribbon.key(KEY_ENTER, 0, 0);
        same(List.of(2), actions, "commands run by the keys in a ribbon");
    }
}
