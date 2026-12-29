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
 * @summary JTree hands out the same path object for a row as with the layout
 *          caches of javax.swing.tree, with both tree layouts
 * @run main/othervm RowPathIdentityTest
 * @run main/othervm -Dm3.swing.viewport=true RowPathIdentityTest
 */

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.TreeSet;
import java.util.function.Consumer;

import javax.accessibility.Accessible;
import javax.accessibility.AccessibleComponent;
import javax.accessibility.AccessibleState;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicTreeUI;
import javax.swing.tree.AbstractLayoutCache;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.FixedHeightLayoutCache;
import javax.swing.tree.TreePath;
import javax.swing.tree.VariableHeightLayoutCache;

public class RowPathIdentityTest {
    private static final int STEPS = 400;
    /** Enough rows to push a path out of every cache of recent paths. */
    private static final int MANY = 3000;

    private final boolean large;
    private final Random random;
    private final DefaultTreeModel model;
    private final Tree expected;
    private final Tree actual;
    private int nodes;

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (boolean large : new boolean[] {false, true}) {
                for (int height : new int[] {18, 0}) {
                    for (int seed = 0; seed < 4; seed++) {
                        new RowPathIdentityTest(large, height, seed).run();
                    }
                }
                leadRowIsActive(large);
                pathSurvivesManyOthers(large);
                childrenOfOneObject(large);
            }
        });
    }

    private RowPathIdentityTest(boolean large, int rowHeight, int seed) {
        this.large = large;
        random = new Random(seed);
        DefaultMutableTreeNode root = node(0);
        model = new DefaultTreeModel(root);
        for (int i = 0; i < 4; i++) {
            root.add(node(2));
        }
        expected = new Tree(model, new StockTreeUI(), large, rowHeight);
        actual = new Tree(model, new BasicTreeUI(), large, rowHeight);
    }

    private DefaultMutableTreeNode node(int children) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode("n" + nodes++);
        for (int i = 0; i < children; i++) {
            node.add(node(random.nextInt(children + 1)));
        }
        return node;
    }

    private static final class StockTreeUI extends BasicTreeUI {
        @Override
        protected AbstractLayoutCache createLayoutCache() {
            return isLargeModel() && getRowHeight() > 0
                    ? new FixedHeightLayoutCache() : new VariableHeightLayoutCache();
        }
    }

    /** A tree and the path objects that it has handed out. */
    private static final class Tree {
        final JTree tree;
        final List<TreePath> held = new ArrayList<>();

        Tree(DefaultTreeModel model, BasicTreeUI ui, boolean large, int rowHeight) {
            tree = new JTree(model);
            tree.setLargeModel(large);
            tree.setRowHeight(rowHeight);
            tree.setUI(ui);
            tree.setSize(400, 4000);
        }

        /** The number of the path object, in the order in which the tree handed them out. */
        int number(TreePath path) {
            for (int i = held.size() - 1; i >= 0; i--) {
                if (held.get(i) == path) {
                    return i;
                }
            }
            held.add(path);
            return held.size() - 1;
        }

        String describe(int row) {
            TreePath path = tree.getPathForRow(row);
            StringBuilder result = new StringBuilder("row " + row + ' ' + path + " objects");
            for (TreePath p = path; p != null; p = p.getParentPath()) {
                result.append(' ').append(number(p));
            }
            Rectangle bounds = tree.getRowBounds(row);
            return result + " again " + number(tree.getPathForRow(row))
                    + " row of path " + tree.getRowForPath(path)
                    + " nearest " + number(tree.getClosestPathForLocation(bounds.x, bounds.y))
                    + " lead " + (path == tree.getLeadSelectionPath())
                    + " expanded " + expandedBelow(path) + ' ' + statesAt(bounds);
        }

        TreeSet<String> expandedBelow(TreePath path) {
            TreeSet<String> result = new TreeSet<>();
            Enumeration<TreePath> expanded = tree.getExpandedDescendants(path);
            if (expanded != null) {
                for (TreePath p : Collections.list(expanded)) {
                    result.add(p.toString());
                }
            }
            return result;
        }

        String statesAt(Rectangle bounds) {
            AccessibleComponent component = tree.getAccessibleContext().getAccessibleComponent();
            Point middle = new Point(bounds.x + 2, bounds.y + bounds.height / 2);
            Accessible row = component.getAccessibleAt(middle);
            if (row == null) {
                return "nothing";
            }
            // English names, as the check of the lead row looks for "active"
            TreeSet<String> states = new TreeSet<>();
            for (AccessibleState state
                    : row.getAccessibleContext().getAccessibleStateSet().toArray()) {
                states.add(state.toDisplayString(Locale.ENGLISH));
            }
            return states.toString();
        }
    }

    private void run() {
        for (int step = 0; step < STEPS; step++) {
            int rows = expected.tree.getRowCount();
            int row = random.nextInt(rows + 1);
            int action = random.nextInt(10);
            change(action, row);
            check("large model " + large + ", step " + step + ", action " + action);
        }
    }

    private void change(int action, int row) {
        DefaultMutableTreeNode node = anyNode();
        switch (action) {
            case 0 -> both(t -> t.expandRow(row));
            case 1 -> both(t -> t.collapseRow(row));
            case 2 -> both(t -> t.setSelectionRow(row));
            case 3, 4 -> model.insertNodeInto(node(random.nextInt(3)), node,
                    random.nextInt(node.getChildCount() + 1));
            case 5 -> {
                if (!node.isRoot()) {
                    model.removeNodeFromParent(node);
                }
            }
            case 6 -> model.nodeChanged(node);
            case 7 -> {
                DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
                if (parent != null) {
                    model.removeNodeFromParent(node);
                    model.insertNodeInto(node, parent, 0);
                }
            }
            case 8 -> {
                if (random.nextInt(4) == 0) {
                    model.nodeStructureChanged(node);
                }
            }
            default -> {
                TreePath path = new TreePath(node.getPath());
                both(t -> t.expandPath(path));
            }
        }
    }

    private DefaultMutableTreeNode anyNode() {
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) model.getRoot();
        while (node.getChildCount() > 0 && random.nextInt(4) != 0) {
            node = (DefaultMutableTreeNode) node.getChildAt(random.nextInt(node.getChildCount()));
        }
        return node;
    }

    private void both(Consumer<JTree> action) {
        action.accept(expected.tree);
        action.accept(actual.tree);
    }

    private void check(String what) {
        int rows = expected.tree.getRowCount();
        same(rows, actual.tree.getRowCount(), what + ", rows");
        for (int i = 0; i < Math.min(rows, 6); i++) {
            int row = random.nextInt(rows);
            same(expected.describe(row), actual.describe(row), what);
        }
    }

    private static void same(Object expected, Object actual, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static Tree wideTree(boolean large) {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("root");
        for (int i = 0; i < MANY; i++) {
            DefaultMutableTreeNode child = new DefaultMutableTreeNode("c" + i);
            child.add(new DefaultMutableTreeNode("leaf"));
            root.add(child);
        }
        return new Tree(new DefaultTreeModel(root), new BasicTreeUI(), large, 18);
    }

    private static void leadRowIsActive(boolean large) {
        Tree wide = wideTree(large);
        wide.tree.expandRow(1);
        wide.tree.setSelectionRow(1);
        same(true, wide.tree.getPathForRow(1) == wide.tree.getLeadSelectionPath(),
                "lead path is the path of its row, large model " + large);
        if (!large) {
            same("[]", wide.expandedBelow(wide.tree.getPathForRow(1)).toString(),
                    "expanded below an expanded row without expanded children");
        }
        String states = wide.statesAt(wide.tree.getRowBounds(1));
        same(true, states.contains("active"), "lead row has state active: " + states);
    }

    /** The default layout keeps the path object of a row, the one for large models does not. */
    private static void pathSurvivesManyOthers(boolean large) {
        Tree wide = wideTree(large);
        TreePath first = wide.tree.getPathForRow(1);
        for (int row = 0; row < wide.tree.getRowCount(); row++) {
            wide.tree.getPathForRow(row);
        }
        same(!large, first == wide.tree.getPathForRow(1),
                "same path after " + MANY + " others, large model " + large);
    }

    /** Rows whose child objects are one and the same object still have a path object each. */
    private static void childrenOfOneObject(boolean large) {
        DefaultTreeModel model = new DefaultTreeModel(new DefaultMutableTreeNode("root")) {
            @Override
            public Object getChild(Object parent, int index) {
                return "child";
            }

            @Override
            public int getChildCount(Object parent) {
                return parent == getRoot() ? 3 : 0;
            }

            @Override
            public int getIndexOfChild(Object parent, Object child) {
                return parent == getRoot() && "child".equals(child) ? 0 : -1;
            }

            @Override
            public boolean isLeaf(Object node) {
                return node != getRoot();
            }
        };
        Tree expected = new Tree(model, new StockTreeUI(), large, 18);
        Tree actual = new Tree(model, new BasicTreeUI(), large, 18);
        for (int select = 0; select < 2; select++) {
            for (int row = 0; row < 4; row++) {
                same(expected.describe(row), actual.describe(row),
                        "children of one object, large model " + large);
            }
            same(Arrays.toString(expected.tree.getSelectionRows()),
                    Arrays.toString(actual.tree.getSelectionRows()), "selected rows");
            expected.tree.setSelectionRow(2);
            actual.tree.setSelectionRow(2);
        }
    }
}
