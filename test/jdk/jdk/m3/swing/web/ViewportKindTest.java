/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The viewport of a table, tree or list names the rows and places that the component
 *          itself answers, and the range of a slider or spinner is counted without overflow; a
 *          scroll bar that was replaced keeps no listener
 * @modules java.desktop/jdk.m3.swing.web.adapter
 * @run main/othervm -Djava.awt.headless=true ViewportKindTest
 */

import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.IntFunction;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTree;
import javax.swing.SpinnerDateModel;
import javax.swing.SpinnerListModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import jdk.m3.swing.web.adapter.M3ViewportAdapter;
import jdk.m3.swing.web.adapter.M3ViewportKind;

public class ViewportKindTest {
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            tableRows();
            treeRows();
            listRows();
            ranges();
            listenersGo();
        });
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static void tableRows() {
        JTable table = new JTable(1000, 2);
        rows(M3ViewportKind.TABLE, table, row -> table.getCellRect(row, 0, true));
        table.setRowHeight(11, 60);
        table.setRowHeight(14, 5);
        table.setRowHeight(997, 90);
        rows(M3ViewportKind.TABLE, table, row -> table.getCellRect(row, 0, true));
    }

    private static void treeRows() {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("root");
        for (int i = 0; i < 200; i++) {
            root.add(new DefaultMutableTreeNode(i % 7 == 3 ? "<html>two<br>lines" : "node " + i));
        }
        JTree tree = new JTree(root);
        tree.setRowHeight(0);
        rows(M3ViewportKind.TREE, tree, tree::getRowBounds);
    }

    private static void listRows() {
        String[] values = new String[200];
        for (int i = 0; i < values.length; i++) {
            values[i] = i % 5 == 2 ? "<html>two<br>lines" : "value " + i;
        }
        JList<String> list = new JList<>(values);
        rows(M3ViewportKind.LIST, list, row -> list.getCellBounds(row, row));
    }

    /** Scrolls to places between rows and compares every row with its bounds in the component. */
    private static void rows(M3ViewportKind kind, JComponent view, IntFunction<Rectangle> bounds) {
        JScrollPane pane = new JScrollPane(view);
        pane.setSize(300, 200);
        layout(pane);
        int end = view.getHeight() - pane.getViewport().getHeight();
        for (int y : new int[] {0, 1, 167, 180, 199, end - 7, end}) {
            pane.getViewport().setViewPosition(new Point(0, y));
            Rectangle shown = view.getVisibleRect();
            int count = kind.count(view, view);
            int first = -1;
            int visible = 0;
            for (int row = 0; row < count; row++) {
                Rectangle r = bounds.apply(row);
                if (r.y < shown.y + shown.height && r.y + r.height > shown.y) {
                    first = first < 0 ? row : first;
                    visible++;
                }
            }
            String at = kind + " at " + y;
            same(first, kind.first(view, view), "first row, " + at);
            same(visible, kind.visible(view, view), "visible rows, " + at);
            int[] out = new int[4];
            for (int row = first; row < first + visible; row++) {
                Rectangle r = bounds.apply(row);
                kind.rect(view, view, row, out);
                same(r.y, out[1], "top of row " + row + ", " + at);
                same(r.height, out[3], "height of row " + row + ", " + at);
                same(view.getWidth(), out[2], "width of row " + row + ", " + at);
            }
            kind.rect(view, view, first + visible, out);
            same(0, out[3], "height of the row below the viewport, " + at);
        }
    }

    private static void listenersGo() {
        JScrollPane pane = new JScrollPane(new JList<>(new String[] {"a", "b"}));
        JScrollBar first = pane.getVerticalScrollBar();
        int own = first.getAdjustmentListeners().length;
        int components = pane.getComponentListeners().length;
        M3ViewportAdapter adapter =
                new M3ViewportAdapter(pane, pane, M3ViewportKind.SCROLL, M3ViewportAdapter.R);
        adapter.attach();
        same(own + 1, first.getAdjustmentListeners().length, "listeners of the bar");
        pane.setVerticalScrollBar(new JScrollBar());
        adapter.detach();
        same(false, Arrays.asList(first.getAdjustmentListeners()).contains(adapter),
                "a listener stays at the first bar");
        same(components, pane.getComponentListeners().length, "listeners that stay at the pane");
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) {
                layout(container);
            }
        }
    }

    private static void ranges() {
        range(101, 50, new JSlider());
        range(Integer.MAX_VALUE, Integer.MAX_VALUE,
                new JSlider(Integer.MIN_VALUE, Integer.MAX_VALUE, 0));
        range(11, 4, new JSpinner(new SpinnerNumberModel(5, 1, 11, 1)));
        range(1, 0, new JSpinner()); // neither end is set
        range(6, 0, new JSpinner(new SpinnerNumberModel(
                (Number) 5, null, (Comparable<Integer>) 10, 1)));
        range(6, 5, new JSpinner(new SpinnerNumberModel(
                (Number) 5, (Comparable<Integer>) 0, null, 1)));
        range(1, 0, new JSpinner(new SpinnerListModel(new String[] {"a", "b"})));
        range(1, 0, new JSpinner(new SpinnerDateModel()));
    }

    private static void range(int count, int first, JComponent component) {
        same(count, M3ViewportKind.RANGE.count(component, component), "positions");
        same(first, M3ViewportKind.RANGE.first(component, component), "position of the value");
    }
}
