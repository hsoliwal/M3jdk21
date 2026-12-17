/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A packed tree shows and selects the rows of the model it was given last, also of an
 *          ordinary one, also after the model expanded its nodes, paints inside its border and
 *          from right to left, keeps rows beyond the range of pixels below the others, and a
 *          model does not keep the trees that showed it
 * @modules java.desktop/jdk.m3.swing.viewport
 * @run main/othervm -Djava.awt.headless=true PackedTreeViewTest
 */

import java.awt.Color;
import java.awt.ComponentOrientation;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JTable;
import javax.swing.JTree;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableModel;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.DefaultTreeSelectionModel;
import javax.swing.tree.TreeSelectionModel;
import jdk.m3.swing.viewport.M3PackedCellRenderer;
import jdk.m3.swing.viewport.M3PackedTree;
import jdk.m3.swing.viewport.M3PackedTreeModel;
import jdk.m3.swing.viewport.M3TreeSelectionModel;
import jdk.m3.swing.viewport.M3VirtualTreeModel;

public class PackedTreeViewTest {
    private static int checks;

    private static void same(Object expected, Object actual, String what) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            modelIsReplaced();
            modelExpandsNodes();
            rowsBeyondPixels();
            ordinaryModelIsSelected();
            paintKeepsToBorder();
            paintFromRightToLeft();
            rendererAlignsToLeadingEdge();
            plainSelectionModelIsPainted();
        });
        modelReleasesSelections();
        System.out.println("checks " + checks);
    }

    private static M3VirtualTreeModel model(String name, int rows) {
        return new M3VirtualTreeModel(new int[] {rows, 2}, name, (row, column) -> name + row);
    }

    private static void modelIsReplaced() {
        M3PackedTree tree = new M3PackedTree(model("old", 3));
        tree.setSize(300, 400);
        tree.setSelectionRow(1);
        tree.setModel(model("new", 7));
        same(7, tree.getRowCount(), "rows of the new model");
        same("new0", tree.getPathForRow(0).getLastPathComponent().toString(), "first row");
        same(0, tree.getSelectionCount(), "selection after the change of model");
        tree.setSelectionRow(6);
        same("new6", tree.getSelectionPath().getLastPathComponent().toString(), "selected path");
        same(6, tree.getMinSelectionRow(), "selected row");
        tree.expandRow(6);
        same(9, tree.getRowCount(), "rows after an expansion");
        same(true, selected(tree, 6), "painted selection");
        same(false, selected(tree, 1), "painted selection of the old model");
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("root");
        root.add(new DefaultMutableTreeNode("leaf"));
        tree.setModel(new DefaultTreeModel(root));
        same(1, tree.getRowCount(), "rows of an ordinary model");
        tree.setModel(model("last", 5));
        same(5, tree.getRowCount(), "rows of the last model");
        tree.setModel(null);
        same(0, tree.getRowCount(), "rows without a model");
    }

    private static void modelExpandsNodes() {
        M3VirtualTreeModel model = model("node", 5);
        M3PackedTree tree = new M3PackedTree(model);
        int row = tree.getRowHeight();
        same(5 * row, tree.getPreferredSize().height, "height of closed nodes");
        model.expandToDepth(1);
        same(15, tree.getRowCount(), "rows of open nodes");
        same(15 * row, tree.getPreferredSize().height, "height of open nodes");
        model.expandToDepth(0);
        same(5 * row, tree.getPreferredSize().height, "height after the nodes were closed");
    }

    private static void rowsBeyondPixels() {
        M3PackedTree tree = new M3PackedTree(model("node", 500_000_000));
        tree.setSize(300, 400);
        int bottom = 0;
        for (int row : new int[] {100_000_000, 130_000_000, 300_000_000, 499_999_999}) {
            Rectangle r = tree.getRowBounds(row);
            same(true, r.y >= bottom, "row " + row + " at " + r.y);
            same(true, r.y + r.height > 0, "end of row " + row);
            bottom = r.y;
        }
    }

    private static void ordinaryModelIsSelected() {
        M3PackedTree tree = new M3PackedTree(model("node", 5));
        TreeSelectionModel keyed = tree.getSelectionModel();
        keyed.setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        List<String> events = new ArrayList<>();
        tree.addTreeSelectionListener(e ->
                events.add((e.isAddedPath() ? "+" : "-") + e.getPath().getLastPathComponent()));
        tree.setSelectionRow(2);
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("root");
        root.add(new DefaultMutableTreeNode("a"));
        root.add(new DefaultMutableTreeNode("b"));
        tree.setModel(new DefaultTreeModel(root));
        tree.setSelectionRow(1);
        same("b", String.valueOf(tree.getLastSelectedPathComponent()), "selected ordinary node");
        same(1, tree.getMinSelectionRow(), "selected ordinary row");
        same(TreeSelectionModel.SINGLE_TREE_SELECTION, tree.getSelectionModel().getSelectionMode(),
                "selection mode");
        tree.setModel(model("last", 4));
        same(keyed, tree.getSelectionModel(), "selection model of the packed rows");
        same(0, tree.getSelectionCount(), "selection of the packed rows");
        tree.setSelectionRow(3);
        same("last3", tree.getLastSelectedPathComponent().toString(), "selected packed row");
        same("[+node2, -node2, +b, -b, +last3]", events.toString(), "events");
        TreeSelectionModel own = new DefaultTreeSelectionModel();
        tree.setSelectionModel(own);
        tree.setModel(new DefaultTreeModel(root));
        tree.setModel(model("node", 5));
        same(own, tree.getSelectionModel(), "selection model of the application");
    }

    private static BufferedImage paint(JTree tree) {
        BufferedImage image = new BufferedImage(
                tree.getWidth(), tree.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        tree.paint(g);
        g.dispose();
        return image;
    }

    /** Whether the cell of the row is painted in the selection colour. */
    private static boolean selected(JTree tree, int row) {
        tree.setBackground(Color.WHITE);
        Rectangle r = tree.getRowBounds(row);
        int rgb = paint(tree).getRGB(r.x + r.width - 3, r.y + r.height / 2);
        return rgb == UIManager.getColor("Tree.selectionBackground").getRGB();
    }

    private static void paintKeepsToBorder() {
        M3PackedTree tree = new M3PackedTree(model("node", 4));
        tree.setBorder(BorderFactory.createEmptyBorder(30, 40, 5, 5));
        tree.setSize(400, 300);
        tree.setSelectionRow(0);
        same(new Rectangle(30, 18).height, tree.getRowBounds(0).height, "row height");
        same(30, tree.getRowBounds(0).y, "first row below the border");
        same(tree.getRowBounds(0), selectionBox(tree), "painted box of the first row");
        tree.setSelectionRow(3);
        same(tree.getRowBounds(3), selectionBox(tree), "painted box of the last row");
    }

    private static void paintFromRightToLeft() {
        M3PackedTree tree = new M3PackedTree(model("node", 4));
        tree.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
        tree.setBorder(BorderFactory.createEmptyBorder(3, 4, 5, 60));
        tree.setSize(400, 300);
        tree.setSelectionRow(2);
        same(tree.getRowBounds(2), selectionBox(tree), "painted box from right to left");
    }

    /** The area painted in the selection colour. */
    private static Rectangle selectionBox(JTree tree) {
        tree.setBackground(Color.WHITE);
        BufferedImage image = paint(tree);
        int wanted = UIManager.getColor("Tree.selectionBackground").getRGB();
        Rectangle box = null;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (image.getRGB(x, y) == wanted) {
                    Rectangle pixel = new Rectangle(x, y, 1, 1);
                    box = box == null ? pixel : box.union(pixel);
                }
            }
        }
        return box;
    }

    private static void rendererAlignsToLeadingEdge() {
        JTable table = new JTable(new DefaultTableModel(1, 1));
        M3PackedCellRenderer renderer = new M3PackedCellRenderer();
        same(SwingConstants.LEFT, textSide(table, renderer), "left to right");
        table.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
        same(SwingConstants.RIGHT, textSide(table, renderer), "right to left");
        table.setComponentOrientation(ComponentOrientation.LEFT_TO_RIGHT);
        same(SwingConstants.LEFT, textSide(table, renderer), "left to right again");
    }

    private static int textSide(JTable table, M3PackedCellRenderer renderer) {
        table.setForeground(Color.BLACK);
        table.setBackground(Color.WHITE);
        renderer.getTableCellRendererComponent(table, "ab", false, false, 0, 0);
        renderer.setSize(200, 20);
        BufferedImage image = new BufferedImage(200, 20, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        renderer.paint(g);
        g.dispose();
        int left = 0;
        int right = 0;
        for (int y = 0; y < 20; y++) {
            for (int x = 0; x < 200; x++) {
                if (image.getRGB(x, y) != Color.WHITE.getRGB()) {
                    if (x < 100) {
                        left++;
                    } else {
                        right++;
                    }
                }
            }
        }
        same(true, left == 0 != (right == 0), "text stays at one side");
        return left > 0 ? SwingConstants.LEFT : SwingConstants.RIGHT;
    }

    private static void plainSelectionModelIsPainted() {
        M3PackedTree tree = new M3PackedTree(model("node", 4));
        tree.setSize(400, 300);
        tree.setSelectionModel(new DefaultTreeSelectionModel());
        tree.setSelectionRow(2);
        same(true, selected(tree, 2), "row selected in a plain selection model");
        same(false, selected(tree, 1), "row not selected in a plain selection model");
    }

    private static void modelReleasesSelections() throws Exception {
        M3PackedTreeModel model = new M3PackedTreeModel("root");
        List<WeakReference<Object>> selections = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            selections.add(new WeakReference<>(new M3TreeSelectionModel(model)));
        }
        for (int i = 0; i < 50 && live(selections) > 0; i++) {
            System.gc();
            Thread.sleep(20);
        }
        same(0, live(selections), "selection models kept by the tree model");
        same("root", model.getRoot().toString(), "model still in use");
    }

    private static int live(List<WeakReference<Object>> references) {
        int live = 0;
        for (WeakReference<Object> r : references) {
            live += r.refersTo(null) ? 0 : 1;
        }
        return live;
    }
}
