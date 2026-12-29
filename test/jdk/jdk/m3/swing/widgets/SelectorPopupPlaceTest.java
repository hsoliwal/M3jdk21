/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @key headful
 * @summary The popup of a selector and of a date field ends at the side where the field ends, shows
 *          the current look and feel, and a second click on the button or the same key closes it
 * @modules java.desktop/jdk.m3.swing.widgets
 * @run main/othervm SelectorPopupPlaceTest
 */

import java.awt.Component;
import java.awt.ComponentOrientation;
import java.awt.FlowLayout;
import java.awt.Point;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import jdk.m3.swing.widgets.M3DateTime;
import jdk.m3.swing.widgets.M3TableCombo;

public class SelectorPopupPlaceTest {
    private static Robot robot;

    private static <T> T edt(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    /** The popup has room at the side where the text goes on. */
    private static JFrame frame(JComponent content, boolean rtl) throws Exception {
        JFrame frame = edt(() -> {
            JFrame f = new JFrame("selector");
            f.setLayout(new FlowLayout());
            f.add(content);
            f.setSize(600, 200);
            int end = Toolkit.getDefaultToolkit().getScreenSize().width - 650;
            f.setLocation(rtl ? Math.max(50, end) : 50, 100);
            f.setVisible(true);
            return f;
        });
        robot.waitForIdle();
        return frame;
    }

    private static void click(Component target) throws Exception {
        Point at = edt(() -> {
            Point p = target.getLocationOnScreen();
            p.translate(target.getWidth() / 2, target.getHeight() / 2);
            return p;
        });
        robot.mouseMove(at.x, at.y);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        robot.waitForIdle();
    }

    private static JPopupMenu popupOf(Component part) {
        return (JPopupMenu) SwingUtilities.getAncestorOfClass(JPopupMenu.class, part);
    }

    /** The side of the popup where the text begins is above that side of its owner. */
    private static void besideStart(Component popup, Component owner, boolean rtl) {
        int left = popup.getLocationOnScreen().x;
        int start = owner.getLocationOnScreen().x;
        same(rtl ? start + owner.getWidth() : start, rtl ? left + popup.getWidth() : left,
                "place of the popup, rtl " + rtl);
    }

    private static void table(boolean rtl) throws Exception {
        JTable table = edt(() -> new JTable(30, 6));
        M3TableCombo combo = edt(() -> new M3TableCombo(table));
        edt(() -> {
            combo.applyComponentOrientation(rtl ? ComponentOrientation.RIGHT_TO_LEFT
                    : ComponentOrientation.LEFT_TO_RIGHT);
            return null;
        });
        JFrame frame = frame(combo, rtl);
        edt(() -> {
            combo.setPopupVisible(true);
            besideStart(popupOf(table), combo, rtl);
            combo.setPopupVisible(false);
            return null;
        });
        edt(() -> {
            UIManager.setLookAndFeel("com.sun.java.swing.plaf.motif.MotifLookAndFeel");
            SwingUtilities.updateComponentTreeUI(frame);
            combo.setPopupVisible(true);
            same(UIManager.getUI(table).getClass(), table.getUI().getClass(), "look of the table");
            same(UIManager.getUI(new JPopupMenu()).getClass(), popupOf(table).getUI().getClass(),
                    "look of the popup");
            combo.setPopupVisible(false);
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
            frame.dispose();
            return null;
        });
    }

    private static void date(boolean rtl) throws Exception {
        M3DateTime date = edt(M3DateTime::new);
        JButton button = edt(() -> {
            date.setCalendarPopupEnabled(true);
            date.applyComponentOrientation(rtl ? ComponentOrientation.RIGHT_TO_LEFT
                    : ComponentOrientation.LEFT_TO_RIGHT);
            return date.getCalendarButton();
        });
        JFrame frame = frame(date, rtl);
        click(button);
        same(true, edt(date::isCalendarPopupVisible), "opened by a click");
        edt(() -> {
            besideStart(popupOf(date.getMonthView()), button, rtl);
            return null;
        });
        click(button);
        same(false, edt(date::isCalendarPopupVisible), "open after a second click");
        edt(() -> {
            Object name = date.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                    .get(KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0));
            for (boolean open : new boolean[] {true, false}) {
                date.getActionMap().get(name).actionPerformed(null);
                same(open, date.isCalendarPopupVisible(), "open after the key");
            }
            frame.dispose();
            return null;
        });
    }

    public static void main(String[] args) throws Exception {
        robot = new Robot();
        robot.setAutoDelay(60);
        for (boolean rtl : new boolean[] {false, true}) {
            table(rtl);
            date(rtl);
        }
    }
}
