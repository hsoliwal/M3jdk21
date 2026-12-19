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
 * @summary In CONTIGUOUS_TREE_SELECTION mode, DefaultTreeSelectionModel.resetRowSelection
 *          keeps the first run of rows when a selected path has no row and the visible
 *          rows have a gap; JDK 21 throws ArrayIndexOutOfBoundsException (M3 register D2)
 * @run main/othervm -Djava.awt.headless=true HiddenPathContinuity
 * @run main/othervm -Djava.awt.headless=true -Dm3.swing.viewport=true HiddenPathContinuity
 */

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.DefaultTreeSelectionModel;
import javax.swing.tree.RowMapper;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;

public final class HiddenPathContinuity {

    private HiddenPathContinuity() { }

    /** Rows from a table; a path that is not in it has no row, as in AbstractLayoutCache. */
    private static final class TableRowMapper implements RowMapper {
        private final Map<TreePath, Integer> rows = new HashMap<>();

        @Override
        public int[] getRowsForPaths(TreePath[] paths) {
            if (paths == null) {
                return null;
            }
            int[] result = new int[paths.length];
            for (int i = 0; i < paths.length; i++) {
                result[i] = rows.getOrDefault(paths[i], -1);
            }
            return result;
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new RuntimeException("precondition: " + message);
        }
    }

    private static void expect(TreePath[] actual, TreePath[] expected, String where) {
        if (!Arrays.equals(actual, expected)) {
            throw new RuntimeException(where + ": selection " + Arrays.toString(actual)
                    + ", expected " + Arrays.toString(expected));
        }
    }

    /** A model alone: a, b and c at first .. first + 2, then b loses its row. */
    private static void rowMapper(int first) {
        String where = "row mapper, first row " + first;
        TreePath a = new TreePath("a");
        TreePath b = new TreePath("b");
        TreePath c = new TreePath("c");
        TableRowMapper mapper = new TableRowMapper();
        mapper.rows.put(a, first);
        mapper.rows.put(b, first + 1);
        mapper.rows.put(c, first + 2);
        DefaultTreeSelectionModel model = new DefaultTreeSelectionModel();
        model.setSelectionMode(TreeSelectionModel.CONTIGUOUS_TREE_SELECTION);
        model.setRowMapper(mapper);
        model.setSelectionPaths(new TreePath[] {a, b, c});
        require(model.getSelectionCount() == 3, where + ": a, b and c are selected");

        mapper.rows.remove(b);
        try {
            model.resetRowSelection();
        } catch (ArrayIndexOutOfBoundsException failure) {
            throw new RuntimeException(where + ": resetRowSelection failed", failure);
        }
        expect(model.getSelectionPaths(), new TreePath[] {a}, where);
        int[] rows = model.getSelectionRows();
        if (!Arrays.equals(rows, new int[] {first})) {
            throw new RuntimeException(where + ": rows " + Arrays.toString(rows));
        }
    }

    /**
     * A JTree: the model selects a, b, c and c/c1 before the tree maps its rows, so c1 is
     * selected while c is collapsed. Expanding a then leaves a gap between a and b.
     */
    private static void tree() {
        String where = "JTree";
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("root");
        DefaultMutableTreeNode a = new DefaultMutableTreeNode("a");
        DefaultMutableTreeNode c = new DefaultMutableTreeNode("c");
        a.add(new DefaultMutableTreeNode("a1"));
        c.add(new DefaultMutableTreeNode("c1"));
        root.add(a);
        root.add(new DefaultMutableTreeNode("b"));
        root.add(c);
        JTree tree = new JTree(new DefaultTreeModel(root));
        TreePath pa = tree.getPathForRow(1);
        TreePath pb = tree.getPathForRow(2);
        TreePath pc = tree.getPathForRow(3);
        require(tree.getRowCount() == 4 && "c".equals(String.valueOf(pc.getLastPathComponent())),
                where + ": rows root, a, b, c");
        TreePath pc1 = pc.pathByAddingChild(c.getChildAt(0));

        DefaultTreeSelectionModel model = new DefaultTreeSelectionModel();
        model.setSelectionMode(TreeSelectionModel.CONTIGUOUS_TREE_SELECTION);
        model.setSelectionPaths(new TreePath[] {pa, pb, pc, pc1});
        tree.setSelectionModel(model);
        require(model.getRowMapper() != null, where + ": the tree maps the rows");
        require(model.getSelectionCount() == 4 && tree.getRowForPath(pc1) == -1,
                where + ": c1 is selected and has no row");

        try {
            tree.expandPath(pa);
        } catch (ArrayIndexOutOfBoundsException failure) {
            throw new RuntimeException(where + ": expanding a failed", failure);
        }
        expect(model.getSelectionPaths(), new TreePath[] {pa}, where);
    }

    private static void check(List<RuntimeException> failures, String name, Runnable test) {
        try {
            test.run();
            System.out.println("passed: " + name);
        } catch (RuntimeException failure) {
            System.out.println("FAILED: " + failure.getMessage());
            failure.printStackTrace(System.out);
            failures.add(failure);
        }
    }

    public static void main(String[] arguments) throws Exception {
        List<RuntimeException> failures = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            check(failures, "row mapper, first row 0", () -> rowMapper(0));
            check(failures, "row mapper, first row 3", () -> rowMapper(3));
            check(failures, "JTree", HiddenPathContinuity::tree);
        });
        if (!failures.isEmpty()) {
            RuntimeException failure = new RuntimeException(failures.size() + " of 3 cases failed");
            failures.forEach(failure::addSuppressed);
            throw failure;
        }
    }
}
