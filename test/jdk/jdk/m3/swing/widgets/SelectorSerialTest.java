/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A table selector and a tree selector can be written to a stream and read back, and the
 *          copy follows the selection, the data and the model of its view as the original does
 * @modules java.desktop/jdk.m3.swing.widgets
 * @run main/othervm -Djava.awt.headless=true SelectorSerialTest
 */

import java.awt.Component;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.Arrays;
import java.util.EventListener;
import java.util.Objects;
import javax.swing.DefaultListSelectionModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import jdk.m3.swing.widgets.M3TableCombo;
import jdk.m3.swing.widgets.M3TreeCombo;

public class SelectorSerialTest {
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                table();
                tree();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        System.out.println("passed");
    }

    private static void table() throws Exception {
        M3TableCombo original = new M3TableCombo(new DefaultTableModel(
                new Object[][] {{"a", 1}, {"b", 2}}, new Object[] {"name", "number"}));
        original.selectModelRow(1);
        M3TableCombo copy = copy(original);
        check(copy.getText(), "b", "table text after reading");
        tableListeners(original, "original table selector");
        tableListeners(copy, "table selector read back");
        tableListeners(copy(copy), "table selector read back twice");

        JTable table = copy.getTable();
        table.getSelectionModel().setSelectionInterval(0, 0);
        check(copy.getText(), "a", "table text after a selection");
        table.getModel().setValueAt("c", 0, 0);
        check(copy.getText(), "c", "table text after a data change");
        DefaultTableModel old = (DefaultTableModel) table.getModel();
        table.setModel(new DefaultTableModel(new Object[][] {{"d", 3}}, new Object[] {"x", "y"}));
        check(ours(old.getTableModelListeners()), 0, "listeners left on the old table model");
        table.getSelectionModel().setSelectionInterval(0, 0);
        check(copy.getText(), "d", "table text after a new model");
        table.setSelectionModel(new DefaultListSelectionModel());
        table.getSelectionModel().setSelectionInterval(0, 0);
        check(copy.getText(), "d", "table text after a new selection model");
        table.clearSelection();
        check(copy.getText(), "", "table text after the selection is cleared");
    }

    private static void tableListeners(M3TableCombo combo, String what) {
        JTable table = combo.getTable();
        check(ours(((DefaultListSelectionModel) table.getSelectionModel())
                .getListSelectionListeners()), 1, what + ": selection listeners");
        check(ours(((DefaultTableModel) table.getModel()).getTableModelListeners()), 1,
                what + ": data listeners");
        check(ours(table.getPropertyChangeListeners("model")), 1, what + ": model listeners");
        check(ours(table.getPropertyChangeListeners("selectionModel")), 1,
                what + ": selection model listeners");
        check(ours(table.getMouseListeners()), 1, what + ": mouse listeners");
        check(ours(arrow(combo).getActionListeners()), 1, what + ": arrow listeners");
    }

    private static void tree() throws Exception {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("root");
        DefaultMutableTreeNode leaf = new DefaultMutableTreeNode("leaf");
        root.add(leaf);
        M3TreeCombo original = new M3TreeCombo(new DefaultTreeModel(root));
        original.setSelectedPath(new TreePath(new Object[] {root, leaf}));
        M3TreeCombo copy = copy(original);
        check(copy.getText(), "leaf", "tree text after reading");
        treeListeners(original, "original tree selector");
        treeListeners(copy, "tree selector read back");
        treeListeners(copy(copy), "tree selector read back twice");

        JTree tree = copy.getTree();
        tree.setSelectionRow(0);
        check(copy.getText(), "root", "tree text after a selection");
        DefaultTreeModel model = (DefaultTreeModel) tree.getModel();
        DefaultMutableTreeNode copiedRoot = (DefaultMutableTreeNode) model.getRoot();
        copiedRoot.setUserObject("top");
        model.nodeChanged(copiedRoot);
        check(copy.getText(), "top", "tree text after a data change");
        tree.setModel(new DefaultTreeModel(new DefaultMutableTreeNode("other")));
        check(ours(model.getTreeModelListeners()), 0, "listeners left on the old tree model");
        tree.setSelectionRow(0);
        check(copy.getText(), "other", "tree text after a new model");
    }

    private static void treeListeners(M3TreeCombo combo, String what) {
        JTree tree = combo.getTree();
        check(ours(tree.getTreeSelectionListeners()), 1, what + ": selection listeners");
        check(ours(((DefaultTreeModel) tree.getModel()).getTreeModelListeners()), 1,
                what + ": data listeners");
        check(ours(tree.getPropertyChangeListeners("model")), 1, what + ": model listeners");
        check(ours(tree.getMouseListeners()), 1, what + ": mouse listeners");
        check(ours(arrow(combo).getActionListeners()), 1, what + ": arrow listeners");
    }

    /** Counts the listeners that the selector added, whose classes are in its package. */
    private static int ours(EventListener[] listeners) {
        return (int) Arrays.stream(listeners)
                .filter(l -> l.getClass().getName().startsWith("jdk.m3.swing.widgets."))
                .count();
    }

    private static JButton arrow(JComponent combo) {
        for (Component child : combo.getComponents()) {
            if (child instanceof JButton button) return button;
        }
        throw new AssertionError("no arrow button in " + combo);
    }

    @SuppressWarnings("unchecked")
    private static <T> T copy(T value) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(value);
        }
        try (ObjectInputStream in = new ObjectInputStream(
                new ByteArrayInputStream(bytes.toByteArray()))) {
            return (T) in.readObject();
        }
    }

    private static void check(Object actual, Object expected, String what) {
        if (!Objects.equals(actual, expected)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }
}
