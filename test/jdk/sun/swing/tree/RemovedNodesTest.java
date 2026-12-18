/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The layout caches let go of removed tree nodes, also after many changes, and a renderer
 *          may ask the tree for another path while rows are measured. Nodes that are equal by
 *          their names may change these. The paths handed out for a large node leave the cache
 *          once nobody holds them
 * @modules java.desktop/sun.swing.tree:+open
 * @run main/othervm -Djava.awt.headless=true RemovedNodesTest
 * @run main/othervm -Djava.awt.headless=true -Dm3.swing.viewport=true RemovedNodesTest
 */

import java.awt.Component;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicTreeUI;
import javax.swing.tree.AbstractLayoutCache;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;

public class RemovedNodesTest {
    private static JTree tree;
    private static DefaultTreeModel model;
    private static DefaultMutableTreeNode root;

    public static void main(String[] args) throws Exception {
        for (boolean fixed : new boolean[] {false, true}) {
            removedNodesAreFree(fixed);
            oldModelIsFree(fixed);
            changesKeepRows(fixed);
            renamedNodesLeaveTheirRows(fixed);
        }
        if (Boolean.getBoolean("m3.swing.viewport")) {
            droppedPathsAreFree();
            scrolledPathsLeave();
        }
        SwingUtilities.invokeAndWait(RemovedNodesTest::rendererMayAskBack);
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static void create(boolean fixed, int children) {
        root = new DefaultMutableTreeNode("root");
        for (int i = 0; i < children; i++) {
            root.add(branch("b" + i));
        }
        model = new DefaultTreeModel(root);
        tree = new JTree(model);
        tree.setRowHeight(fixed ? 18 : 0);
        tree.setLargeModel(fixed);
        tree.setSize(300, 400);
    }

    private static DefaultMutableTreeNode branch(String name) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(name);
        for (int i = 0; i < 3; i++) {
            node.add(new DefaultMutableTreeNode(name + "." + i));
        }
        return node;
    }

    private static void expand(DefaultMutableTreeNode node) {
        tree.expandPath(new TreePath(node.getPath()));
    }

    private static void removedNodesAreFree(boolean fixed) throws Exception {
        List<WeakReference<Object>> removed = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            create(fixed, 20);
            for (int i = 0; i < 20; i++) {
                expand((DefaultMutableTreeNode) root.getChildAt(i));
            }
            readAllRows();
            while (root.getChildCount() > 0) {
                removed.add(new WeakReference<>(root.getChildAt(0)));
                model.removeNodeFromParent((DefaultMutableTreeNode) root.getChildAt(0));
            }
            same(1, tree.getRowCount(), "rows without children");
        });
        // FixedHeightLayoutCache remembers the node of its last search
        int kept = live(removed);
        same(true, kept <= 1, kept + " removed nodes kept, fixed row height " + fixed);
    }

    private static void oldModelIsFree(boolean fixed) throws Exception {
        List<WeakReference<Object>> old = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            create(fixed, 5);
            expand((DefaultMutableTreeNode) root.getChildAt(4));
            readAllRows();
            old.add(new WeakReference<>(root));
            root = new DefaultMutableTreeNode("next");
            model = new DefaultTreeModel(root);
            tree.setModel(model);
        });
        if (!fixed || Boolean.getBoolean("m3.swing.viewport")) {
            same(0, live(old), "root of the old model kept, fixed row height " + fixed);
        }
    }

    /** A path is found again while a caller holds it, but that must not keep all paths alive. */
    private static void droppedPathsAreFree() throws Exception {
        List<WeakReference<Object>> paths = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            create(false, 5000);
            for (int row = 0; row < tree.getRowCount(); row++) {
                paths.add(new WeakReference<>(tree.getPathForRow(row)));
            }
        });
        int kept = live(paths);
        same(true, kept < paths.size() / 2, kept + " of " + paths.size() + " paths kept");
    }

    /** A scroll over a large node must not leave one reference per child in the layout cache. */
    private static void scrolledPathsLeave() throws Exception {
        CacheUI ui = new CacheUI();
        SwingUtilities.invokeAndWait(() -> scrollLargeNode(ui));
        int kept = Integer.MAX_VALUE;
        for (int i = 1; i <= 50 && kept >= 5000; i++) {
            System.gc();
            Thread.sleep(20);
            int row = i;
            // the next path handed out takes the ones nobody holds out of the cache
            SwingUtilities.invokeAndWait(() -> tree.getPathForRow(row));
            kept = handedPaths(ui.cache());
        }
        same(true, kept < 5000, kept + " references to paths of 100000 children kept");
    }

    private static void scrollLargeNode(CacheUI ui) {
        root = new DefaultMutableTreeNode("root");
        for (int i = 0; i < 100_000; i++) {
            root.add(new DefaultMutableTreeNode("c" + i));
        }
        model = new DefaultTreeModel(root);
        tree = new JTree(model);
        tree.setUI(ui);
        tree.setRowHeight(0);
        tree.setSize(300, 400);
        for (int row = 0; row < tree.getRowCount(); row++) {
            tree.getPathForRow(row);
        }
    }

    /** Counts the references the layout cache keeps to the paths it handed out. */
    private static int handedPaths(Object cache) throws ReflectiveOperationException {
        Field field = cache.getClass().getDeclaredField("held");
        field.setAccessible(true);
        int kept = 0;
        for (Object[] lane : (Object[][]) field.get(cache)) {
            for (int i = 0; lane != null && i < lane.length; i++) {
                kept += lane[i] == null ? 0 : 1;
            }
        }
        return kept;
    }

    /** Lets the test see the layout cache of its tree. */
    private static final class CacheUI extends BasicTreeUI {
        AbstractLayoutCache cache() {
            return treeState;
        }
    }

    private static void readAllRows() {
        for (int row = 0; row < tree.getRowCount(); row++) {
            TreePath path = tree.getPathForRow(row);
            same(row, tree.getRowForPath(path), "row of its own path");
            tree.getRowBounds(row);
        }
    }

    private static int live(List<WeakReference<Object>> references) throws Exception {
        // the event queue may still hold the last events
        SwingUtilities.invokeAndWait(() -> { });
        int live = references.size();
        for (int i = 0; i < 50 && live > 0; i++) {
            System.gc();
            Thread.sleep(20);
            live = 0;
            for (WeakReference<Object> r : references) {
                live += r.refersTo(null) ? 0 : 1;
            }
        }
        return live;
    }

    /** Compares the rows with a walk over the nodes after every change. */
    private static void changesKeepRows(boolean fixed) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            create(fixed, 4);
            Random random = new Random(11);
            for (int step = 0; step < 600; step++) {
                DefaultMutableTreeNode node = root;
                while (node.getChildCount() > 0 && random.nextInt(3) != 0) {
                    node = (DefaultMutableTreeNode)
                            node.getChildAt(random.nextInt(node.getChildCount()));
                }
                switch (random.nextInt(5)) {
                    case 0, 1 -> model.insertNodeInto(branch("n" + step), node,
                            random.nextInt(node.getChildCount() + 1));
                    case 2 -> {
                        if (node != root) {
                            model.removeNodeFromParent(node);
                        }
                    }
                    case 3 -> expand(node);
                    default -> {
                        if (random.nextInt(6) == 0) {
                            model.nodeStructureChanged(node);
                        } else {
                            tree.collapsePath(new TreePath(node.getPath()));
                        }
                    }
                }
                List<Object> rows = new ArrayList<>();
                visible(root, rows);
                same(rows.size(), tree.getRowCount(), "row count at step " + step);
                for (int row = 0; row < rows.size(); row++) {
                    same(rows.get(row), tree.getPathForRow(row).getLastPathComponent(),
                            "row " + row + " at step " + step);
                }
            }
        });
    }

    private static void visible(DefaultMutableTreeNode node, List<Object> rows) {
        rows.add(node);
        if (tree.isExpanded(new TreePath(node.getPath()))) {
            for (int i = 0; i < node.getChildCount(); i++) {
                visible((DefaultMutableTreeNode) node.getChildAt(i), rows);
            }
        }
    }

    /** A node with the equality of its name, which is the user object. */
    private static final class Named extends DefaultMutableTreeNode {
        private static final long serialVersionUID = 1L;

        Named(String name) {
            super(name);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Named named && named.getUserObject().equals(getUserObject());
        }

        @Override
        public int hashCode() {
            return getUserObject().hashCode();
        }
    }

    /** No row is found for a node that was renamed and then removed. */
    private static void renamedNodesLeaveTheirRows(boolean fixed) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (int seed = 0; seed < 10; seed++) {
                create(fixed, 0);
                Random random = new Random(seed);
                List<TreePath> removed = new ArrayList<>();
                for (int step = 0; step < 60; step++) {
                    int index = random.nextInt(root.getChildCount() + 1);
                    if (index == root.getChildCount()) {
                        Named node = new Named("n" + step);
                        node.add(new Named("leaf " + step));
                        model.insertNodeInto(node, root, index);
                        expand(node);
                    } else {
                        Named node = (Named) root.getChildAt(index);
                        node.setUserObject("r" + step);
                        model.nodeChanged(node);
                        if (random.nextBoolean()) {
                            removed.add(new TreePath(node.getPath()));
                            model.removeNodeFromParent(node);
                        }
                    }
                    readAllRows();
                    for (TreePath path : removed) {
                        // FixedHeightLayoutCache answers with the row of the parent
                        int row = tree.getRowForPath(path);
                        same(true, row <= 0, "step " + step + ", no row of the removed " + path
                                + ", found " + row);
                    }
                }
            }
        });
    }

    /** Measuring rows calls the renderer, which here looks up a path that has no row yet. */
    private static void rendererMayAskBack() {
        create(false, 1);
        DefaultMutableTreeNode one = (DefaultMutableTreeNode) root.getChildAt(0);
        DefaultMutableTreeNode two = branch("x");
        one.add(two);
        TreePath wanted = new TreePath(two.getPath());
        TreePath other = new TreePath(((DefaultMutableTreeNode) one.getChildAt(0)).getPath());
        tree.expandPath(wanted);
        tree.setCellRenderer(new DefaultTreeCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getTreeCellRendererComponent(JTree t, Object value, boolean selected,
                    boolean expanded, boolean leaf, int row, boolean focus) {
                t.getRowForPath(other);
                return super.getTreeCellRendererComponent(
                        t, value, selected, expanded, leaf, row, focus);
            }
        });
        tree.updateUI();
        List<Object> rows = new ArrayList<>();
        visible(root, rows);
        same(9, rows.size(), "nodes of the expanded tree");
        same(9, tree.getRowCount(), "rows of the new layout");
        readAllRows();
    }
}
