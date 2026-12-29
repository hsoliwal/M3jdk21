/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Row groups of a grid keep the selected model rows, end with the rows they cover, show
 *          their titles in a viewport that is larger than the grid, and pinned and frozen cells
 *          are painted from the visible rows only; a table that keeps its own columns gets the
 *          hidden ones back when the structure of its model changes
 * @modules java.desktop/jdk.m3.swing.widgets
 * @run main/othervm -Djava.awt.headless=true GridRowGroupsTest
 */

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.TreeSet;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JViewport;
import javax.swing.RowFilter;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableColumn;
import javax.swing.table.TableModel;
import javax.swing.table.TableRowSorter;
import jdk.m3.swing.widgets.M3Grid;

public class GridRowGroupsTest {
    /** Rows that can shrink behind the grid's back, as a model with a data list does. */
    private static final class Rows extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private int rows;
        private final TreeSet<Integer> read = new TreeSet<>();

        Rows(int rows) {
            this.rows = rows;
        }

        @Override
        public int getRowCount() {
            return rows;
        }

        @Override
        public int getColumnCount() {
            return 4;
        }

        @Override
        public Object getValueAt(int row, int column) {
            read.add(row);
            return "r" + row;
        }
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            selectionFollowsModelRows();
            selectionFollowsRandomGroups();
            groupsEndWithTheirRows();
            titlesInLargeViewport();
            paintReadsVisibleRows();
            scrollModeIsRestored();
            hiddenColumnsComeBack();
        });
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static void selectionFollowsModelRows() {
        M3Grid grid = new M3Grid(new Rows(20));
        grid.addRowGroup(0, 5, "A");
        grid.addRowGroup(10, 15, "B");
        grid.setRowGroupCollapsed(0, true);
        grid.setRowSelectionInterval(1, 1); // the first row after group A
        same("[5]", selected(grid).toString(), "selected model row");
        grid.setRowGroupCollapsed(10, true);
        same("[5]", selected(grid).toString(), "after another group was collapsed");
        grid.setRowGroupCollapsed(0, false);
        same("[5]", selected(grid).toString(), "after the first group was expanded");
        same(5, grid.getSelectedRow(), "selected view row");
    }

    private static List<Integer> selected(JTable table) {
        List<Integer> rows = new ArrayList<>();
        for (int row : table.getSelectedRows()) {
            rows.add(table.convertRowIndexToModel(row));
        }
        return rows;
    }

    /** Compares with a table whose row filter hides the same rows. */
    private static void selectionFollowsRandomGroups() {
        Random random = new Random(7);
        M3Grid grid = new M3Grid(new Rows(100));
        int[] end = new int[100];
        for (int start = 0; start < 100; start += 10) {
            end[start] = start + 2 + random.nextInt(8);
            grid.addRowGroup(start, end[start], "group " + start);
        }
        boolean[] hidden = new boolean[100];
        JTable table = new JTable(new Rows(100));
        TableRowSorter<TableModel> sorter = new TableRowSorter<>(table.getModel());
        sorter.setRowFilter(new RowFilter<TableModel, Integer>() {
            @Override
            public boolean include(Entry<? extends TableModel, ? extends Integer> entry) {
                return !hidden[entry.getIdentifier()];
            }
        });
        table.setRowSorter(sorter);
        for (int step = 0; step < 300; step++) {
            if (grid.getSelectedRowCount() < 3) {
                for (int i = 0; i < 8; i++) {
                    int row = random.nextInt(grid.getRowCount());
                    grid.addRowSelectionInterval(row, row);
                    table.addRowSelectionInterval(row, row);
                }
            }
            int start = random.nextInt(10) * 10;
            boolean collapse = !grid.isRowGroupCollapsed(start);
            grid.setRowGroupCollapsed(start, collapse);
            Arrays.fill(hidden, start + 1, end[start], collapse);
            sorter.sort();
            same(table.getRowCount(), grid.getRowCount(), "rows at step " + step);
            same(selected(table), selected(grid), "selected model rows at step " + step);
        }
    }

    private static void groupsEndWithTheirRows() {
        Rows model = new Rows(20);
        M3Grid grid = new M3Grid(model);
        grid.addRowGroup(2, 4, "A");
        grid.addRowGroup(10, 20, "B");
        grid.setRowGroupCollapsed(10, true);
        same(11, grid.getRowCount(), "rows with a collapsed group");
        model.rows = 5;
        model.fireTableDataChanged();
        same(5, grid.getRowCount(), "rows of the shorter model");
        for (int row = 0; row < 5; row++) {
            same("r" + row, grid.getValueAt(row, 0), "value of row " + row);
        }
        same(0, grid.getRowGroupCount(), "groups of the shorter model");

        grid.addRowGroup(1, 3, "C");
        grid.setRowGroupCollapsed(1, true);
        model.fireTableDataChanged();
        same(4, grid.getRowCount(), "a group that still fits stays");
        same(1, grid.getRowGroupCount(), "groups of an unchanged model");
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) {
                layout(container);
            }
        }
    }

    private static JScrollPane scrollPane(M3Grid grid) {
        JScrollPane pane = new JScrollPane(grid);
        pane.setSize(300, 300);
        layout(pane);
        return pane;
    }

    private static BufferedImage paint(JScrollPane pane) {
        BufferedImage image = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        pane.paint(g);
        g.dispose();
        return image;
    }

    private static void titlesInLargeViewport() {
        for (boolean fills : new boolean[] {false, true}) {
            M3Grid grid = new M3Grid(new Rows(6));
            grid.setFillsViewportHeight(fills);
            grid.addRowGroup(1, 4, "A");
            JScrollPane pane = scrollPane(grid);
            long before = grid.getGroupHeaderPainted();
            paint(pane);
            same(1L, grid.getGroupHeaderPainted() - before, "painted titles, fills " + fills);
        }
    }

    private static void paintReadsVisibleRows() {
        Rows model = new Rows(200_000);
        M3Grid grid = new M3Grid(model);
        grid.setFrozenColumnCount(1);
        grid.setPinnedRowCounts(1, 1);
        JScrollPane pane = scrollPane(grid);
        pane.getViewport().setViewPosition(new Point(0, grid.getRowHeight() * 190_000));
        layout(pane);
        model.read.clear();
        paint(pane);
        int shown = pane.getViewport().getHeight() / grid.getRowHeight() + 2;
        same(true, model.read.size() <= shown + 2, model.read.size() + " rows read for " + shown);
        same(true, model.read.contains(0) && model.read.contains(199_999), "pinned rows read");
        same(true, model.read.contains(190_005), "scrolled rows read");
    }

    /** Copied pixels would carry frozen cells, pinned rows and titles along with a scroll. */
    private static void scrollModeIsRestored() {
        M3Grid grid = new M3Grid(new Rows(50));
        JViewport viewport = scrollPane(grid).getViewport();
        int mode = viewport.getScrollMode();
        grid.setFrozenColumnCount(1);
        same(JViewport.SIMPLE_SCROLL_MODE, viewport.getScrollMode(), "with a frozen column");
        grid.setPinnedRowCounts(1, 0);
        grid.setFrozenColumnCount(0);
        same(JViewport.SIMPLE_SCROLL_MODE, viewport.getScrollMode(), "with a pinned row");
        grid.setPinnedRowCounts(0, 0);
        same(mode, viewport.getScrollMode(), "without either");
        grid.addRowGroup(1, 4, "A");
        same(JViewport.SIMPLE_SCROLL_MODE, viewport.getScrollMode(), "with a row group");
        grid.clearRowGroups();
        same(mode, viewport.getScrollMode(), "without row groups");
    }

    private static void hiddenColumnsComeBack() {
        for (int summary = 0; summary < 3; summary++) {
            for (boolean collapsed : new boolean[] {false, true}) {
                for (boolean renew : new boolean[] {false, true}) {
                    hiddenColumnsComeBack(summary, collapsed, renew);
                }
            }
        }
    }

    private static void hiddenColumnsComeBack(int summary, boolean collapsed, boolean renew) {
        String what = "summary " + summary + ", collapsed " + collapsed + ", renewed " + renew;
        Rows rows = new Rows(5);
        M3Grid grid = new M3Grid(rows);
        grid.setAutoCreateColumnsFromModel(renew);
        grid.setFrozenColumnCount(3);
        List<TableColumn> before = Collections.list(grid.getColumnModel().getColumns());
        grid.setColumnGroup(0, 3, "group");
        grid.setColumnGroupSummaryColumn(0, summary);
        grid.setColumnGroupCollapsed(0, collapsed);
        same(collapsed ? 2 : 3, grid.getColumnCount(), "columns shown, " + what);
        rows.fireTableStructureChanged();
        List<TableColumn> after = Collections.list(grid.getColumnModel().getColumns());
        same(4, after.size(), "columns after the change, " + what);
        same(!renew, before.equals(after), "the same columns, " + what);
        if (!renew) {
            same(3, grid.getFrozenColumnCount(), "frozen columns, " + what);
        }
    }
}
