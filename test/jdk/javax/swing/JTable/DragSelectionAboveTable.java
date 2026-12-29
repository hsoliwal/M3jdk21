/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

/*
 * @test
 * @key headful
 * @summary A selection drag that leaves a table at its top reaches the first row. Only with
 *          -Dm3.swing.viewport=true is a point above the table in no row.
 * @run main/othervm DragSelectionAboveTable
 * @run main/othervm -Dm3.swing.viewport=true DragSelectionAboveTable
 */

import java.awt.Dimension;
import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.util.Arrays;
import javax.swing.JTable;
import javax.swing.SwingUtilities;

public class DragSelectionAboveTable {
    private static final int HEIGHT = 16;

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            int[] toTop = {0, 1, 2, 3, 4};
            int[] toRow2 = {2, 3, 4};
            check(false, -1, toTop);
            check(false, 1 - HEIGHT, toTop);
            // the header of a table is seldom higher than a row: further away nothing is selected
            check(false, -HEIGHT, toRow2);
            check(false, -100, toRow2);
            // with row heights of their own the first row is selected from everywhere above
            check(true, -1, toTop);
            check(true, -100, toTop);
            checkEqualHeights();
            checkOwnRows();
            JTable empty = table(0);
            mouse(empty, MouseEvent.MOUSE_PRESSED, 5);
            mouse(empty, MouseEvent.MOUSE_DRAGGED, -5);
            if (empty.getSelectedRowCount() != 0) {
                throw new RuntimeException("a row of an empty table is selected");
            }
        });
        System.out.println("passed");
    }

    private static void check(boolean isVariable, int y, int[] expected) {
        JTable table = table(8);
        if (isVariable) {
            table.setRowHeight(7, HEIGHT + 10);
        }
        mouse(table, MouseEvent.MOUSE_PRESSED, 4 * HEIGHT + 3);
        mouse(table, MouseEvent.MOUSE_DRAGGED, 2 * HEIGHT + 3);
        mouse(table, MouseEvent.MOUSE_DRAGGED, y);
        int[] rows = table.getSelectedRows();
        mouse(table, MouseEvent.MOUSE_RELEASED, y);
        if (!Arrays.equals(rows, expected)) {
            throw new RuntimeException("drag to " + y + (isVariable ? ", variable heights" : "")
                    + ": rows " + Arrays.toString(rows) + " instead of "
                    + Arrays.toString(expected));
        }
    }

    /* the heights that were set for single rows may be those of the others */
    private static void checkEqualHeights() {
        JTable table = table(8);
        table.setRowHeight(7, HEIGHT);
        mouse(table, MouseEvent.MOUSE_PRESSED, 2 * HEIGHT + 3);
        mouse(table, MouseEvent.MOUSE_DRAGGED, -100);
        if (!Arrays.equals(table.getSelectedRows(), new int[] {0, 1, 2})) {
            throw new RuntimeException("equal heights: rows "
                    + Arrays.toString(table.getSelectedRows()));
        }
        // with -Dm3.swing.viewport=true a point above the table is in no row; JDK 21 finds
        // the first row there, as the rows have heights of their own
        int above = Boolean.getBoolean("m3.swing.viewport") ? -1 : 0;
        int row = table.rowAtPoint(new Point(20, -1));
        if (row != above) {
            throw new RuntimeException("row " + row + " above the table instead of " + above);
        }
    }

    /* a table that finds no row above itself keeps its selection */
    private static void checkOwnRows() {
        JTable table = new JTable(8, 2) {
            @Override
            public int rowAtPoint(Point p) {
                return p.y < 0 ? -1 : super.rowAtPoint(p);
            }
        };
        table.setSize(200, 8 * table.getRowHeight());
        table.doLayout();
        mouse(table, MouseEvent.MOUSE_PRESSED, 2 * table.getRowHeight() + 3);
        mouse(table, MouseEvent.MOUSE_DRAGGED, -3);
        if (!Arrays.equals(table.getSelectedRows(), new int[] {2})) {
            throw new RuntimeException("own rowAtPoint: rows "
                    + Arrays.toString(table.getSelectedRows()));
        }
    }

    private static JTable table(int rows) {
        JTable table = new JTable(rows, 2);
        table.setRowHeight(HEIGHT);
        table.setSize(new Dimension(200, 12 * HEIGHT));
        table.doLayout();
        return table;
    }

    private static void mouse(JTable table, int id, int y) {
        boolean isClick = id != MouseEvent.MOUSE_DRAGGED;
        table.dispatchEvent(new MouseEvent(table, id, 1, InputEvent.BUTTON1_DOWN_MASK, 20, y,
                isClick ? 1 : 0, false, isClick ? MouseEvent.BUTTON1 : MouseEvent.NOBUTTON));
    }
}
