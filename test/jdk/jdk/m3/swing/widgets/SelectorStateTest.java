/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A password field gets its own echo character back, a tree selector shows the text its
 *          tree paints and bears a tree without a model, and the buttons of a month view, a date
 *          field and a password field stand at the sides that the orientation asks for; a month
 *          view made by a disabled date field is disabled
 * @modules java.desktop/jdk.m3.swing.widgets
 * @run main/othervm -Djava.awt.headless=true SelectorStateTest
 */

import java.awt.Component;
import java.awt.ComponentOrientation;
import java.awt.Container;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.swing.JButton;
import javax.swing.JPasswordField;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import jdk.m3.swing.widgets.M3DateTime;
import jdk.m3.swing.widgets.M3MonthView;
import jdk.m3.swing.widgets.M3PasswordRevealer;
import jdk.m3.swing.widgets.M3TreeCombo;

public class SelectorStateTest {
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            echoOfApplication();
            textOfTree();
            treeWithoutModel();
            monthButtons();
            trailingButtons();
            disabledDateField();
        });
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static void layout(Container parent) {
        parent.setSize(300, 200);
        place(parent);
    }

    private static void place(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) {
                place(container);
            }
        }
    }

    private static void echoOfApplication() {
        M3PasswordRevealer revealer = new M3PasswordRevealer(M3PasswordRevealer.Mode.TOGGLE);
        JPasswordField field = revealer.getPasswordField();
        field.setEchoChar('#');
        revealer.setRevealed(true);
        same('\0', field.getEchoChar(), "echo while the password is shown");
        revealer.setRevealed(false);
        same('#', field.getEchoChar(), "echo of the application");
    }

    private static void textOfTree() {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode(7);
        DefaultMutableTreeNode leaf = new DefaultMutableTreeNode(42);
        root.add(leaf);
        JTree tree = new JTree(root) {
            private static final long serialVersionUID = 1L;

            @Override
            public String convertValueToText(Object value, boolean selected, boolean expanded,
                    boolean isLeaf, int row, boolean hasFocus) {
                return (isLeaf ? "leaf " : "node ") + value;
            }
        };
        M3TreeCombo combo = new M3TreeCombo(tree);
        combo.setSelectedPath(new TreePath(leaf.getPath()));
        combo.refreshText();
        same("leaf 42", combo.getText(), "text of a leaf");
        combo.setSelectedPath(new TreePath(root));
        combo.refreshText();
        same("node 7", combo.getText(), "text of a node");
        combo.setSelectedPath(null);
        combo.refreshText();
        same("", combo.getText(), "text without a selection");
    }

    private static void treeWithoutModel() {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("a");
        JTree tree = new JTree(root);
        M3TreeCombo combo = new M3TreeCombo(tree);
        combo.setSelectedPath(new TreePath(root));
        combo.refreshText();
        same("a", combo.getText(), "text of the first model");
        tree.setModel(null);
        combo.refreshText();
        same("", combo.getText(), "text without a model");
        DefaultMutableTreeNode next = new DefaultMutableTreeNode("b");
        tree.setModel(new DefaultTreeModel(next));
        combo.setSelectedPath(new TreePath(next));
        combo.refreshText();
        same("b", combo.getText(), "text of the next model");
    }

    private static List<JButton> buttons(Container parent) {
        List<JButton> all = new ArrayList<>();
        for (Component child : parent.getComponents()) {
            if (child instanceof JButton button) {
                all.add(button);
            } else if (child instanceof Container container) {
                all.addAll(buttons(container));
            }
        }
        return all;
    }

    /** The place of a component in the view, from its left side. */
    private static int left(Component part, Component view) {
        return SwingUtilities.convertPoint(part, 0, 0, view).x;
    }

    private static void monthButtons() {
        M3MonthView view = new M3MonthView();
        view.setMonth(YearMonth.of(2026, 5));
        JButton previous = null;
        JButton next = null;
        for (JButton button : buttons(view)) {
            String name = button.getAccessibleContext().getAccessibleName();
            previous = "Previous month".equals(name) ? button : previous;
            next = "Next month".equals(name) ? button : next;
        }
        String before = previous.getText();
        String after = next.getText();
        for (boolean rtl : new boolean[] {false, true, false}) {
            view.applyComponentOrientation(rtl ? ComponentOrientation.RIGHT_TO_LEFT
                    : ComponentOrientation.LEFT_TO_RIGHT);
            layout(view);
            same(rtl, left(previous, view) > left(next, view), "previous month at the right");
            same(rtl ? after : before, previous.getText(), "sign of the previous month");
            same(rtl ? before : after, next.getText(), "sign of the next month");
        }
        previous.doClick(0);
        same(YearMonth.of(2026, 4), view.getMonth(), "previous month");
    }

    private static void trailingButtons() {
        M3DateTime date = new M3DateTime();
        date.setCalendarPopupEnabled(true);
        M3PasswordRevealer revealer = new M3PasswordRevealer();
        for (boolean rtl : new boolean[] {false, true}) {
            ComponentOrientation side = rtl ? ComponentOrientation.RIGHT_TO_LEFT
                    : ComponentOrientation.LEFT_TO_RIGHT;
            date.applyComponentOrientation(side);
            revealer.applyComponentOrientation(side);
            layout(date);
            layout(revealer);
            same(rtl, date.getCalendarButton().getX() < date.getSpinner().getX(),
                    "calendar button at the left");
            same(rtl, revealer.getRevealButton().getX() < revealer.getPasswordField().getX(),
                    "reveal button at the left");
        }
    }

    private static void disabledDateField() {
        M3DateTime date = new M3DateTime();
        date.setEnabled(false);
        date.setCalendarPopupEnabled(true);
        same(false, date.getMonthView().isEnabled(), "month view of a disabled field");
        date.setEnabled(true);
        same(true, date.getMonthView().isEnabled(), "month view of an enabled field");
    }
}
