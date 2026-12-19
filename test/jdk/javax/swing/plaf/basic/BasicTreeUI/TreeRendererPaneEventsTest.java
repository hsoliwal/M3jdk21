/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @bug 6507038
 * @summary Measuring tree rows leaves only the last renderer component in the renderer pane
 *          (JDK-6507038), and the one component a DefaultTreeCellRenderer returns for every
 *          row is parented once, as in JDK 21, not removed and added again for every row.
 * @run main/othervm -Djava.awt.headless=true TreeRendererPaneEventsTest
 * @run main/othervm -Djava.awt.headless=true -Dm3.swing.viewport=true TreeRendererPaneEventsTest
 */

import java.awt.Component;
import java.awt.event.HierarchyEvent;
import javax.swing.CellRendererPane;
import javax.swing.JLabel;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;

public class TreeRendererPaneEventsTest {
    private static final int LEAVES = 500;

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            sharedComponent();
            newComponents();
        });
        System.out.println("PASS");
    }

    /** A tree whose root holds one collapsed folder of {@code LEAVES} leaves. */
    private static JTree tree(DefaultMutableTreeNode folder) {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("root");
        for (int i = 0; i < LEAVES; i++) {
            folder.add(new DefaultMutableTreeNode("leaf " + i));
        }
        root.add(folder);
        return new JTree(new DefaultTreeModel(root));
    }

    private static CellRendererPane pane(JTree tree) {
        for (Component c : tree.getComponents()) {
            if (c instanceof CellRendererPane pane) {
                return pane;
            }
        }
        throw new RuntimeException("no renderer pane in the tree");
    }

    /** Expanding the folder measures every leaf without moving the shared component. */
    private static void sharedComponent() {
        DefaultMutableTreeNode folder = new DefaultMutableTreeNode("folder");
        JTree tree = tree(folder);
        DefaultTreeCellRenderer renderer = new DefaultTreeCellRenderer();
        tree.setCellRenderer(renderer);
        tree.getPreferredSize();
        int[] parentChanges = {0};
        renderer.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.PARENT_CHANGED) != 0) {
                parentChanges[0]++;
            }
        });
        tree.expandPath(new TreePath(folder.getPath()));
        int rows = tree.getRowCount();
        int height = tree.getPreferredSize().height;
        if (rows != LEAVES + 2 || height < rows * renderer.getPreferredSize().height / 2) {
            throw new RuntimeException("rows " + rows + ", preferred height " + height);
        }
        if (parentChanges[0] != 0) {
            throw new RuntimeException("shared renderer component changed its parent "
                    + parentChanges[0] + " times while " + LEAVES + " rows were measured");
        }
        if (renderer.getParent() != pane(tree) || pane(tree).getComponentCount() != 1) {
            throw new RuntimeException("shared renderer component not kept alone in the pane");
        }
    }

    /** A renderer that returns a new component for every row leaves one in the pane. */
    private static void newComponents() {
        DefaultMutableTreeNode folder = new DefaultMutableTreeNode("folder");
        JTree tree = tree(folder);
        tree.setCellRenderer((t, value, selected, expanded, leaf, row, focus) ->
                new JLabel(String.valueOf(value)));
        tree.expandPath(new TreePath(folder.getPath()));
        tree.getPreferredSize();
        int held = pane(tree).getComponentCount();
        if (held != 1) {
            throw new RuntimeException("renderer pane holds " + held + " components");
        }
    }
}
