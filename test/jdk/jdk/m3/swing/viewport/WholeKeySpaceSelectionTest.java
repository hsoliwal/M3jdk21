/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A tree selection that holds Integer.MAX_VALUE keys refuses to be replaced by a path
 *          with an ArithmeticException, keeps its keys, lead and listeners' view, and replaces a
 *          smaller selection as before
 * @modules java.desktop/jdk.m3.swing.viewport
 * @run main/othervm -Xmx1g -Djava.awt.headless=true WholeKeySpaceSelectionTest
 */

import java.util.Objects;
import javax.swing.tree.TreeNode;
import javax.swing.tree.TreePath;

import jdk.m3.swing.viewport.M3PackedTreeModel;
import jdk.m3.swing.viewport.M3TreeSelectionModel;

public class WholeKeySpaceSelectionTest {
    private static int checks;
    private static int failed;

    public static void main(String[] args) {
        M3PackedTreeModel model = new M3PackedTreeModel("root");
        TreeNode top = (TreeNode) model.getRoot();
        TreePath root = new TreePath(top);
        TreePath a = root.pathByAddingChild(model.insertNodeInto("a", top, 0));
        TreePath b = root.pathByAddingChild(model.insertNodeInto("b", top, 1));

        M3TreeSelectionModel small = new M3TreeSelectionModel(model);
        small.setSelectionPaths(new TreePath[] {a, b});
        same(2, small.getSelectionCount(), "count of two children");
        small.setSelectionPath(root);
        same(1, small.getSelectionCount(), "count after setSelectionPath");
        same(true, small.isPathSelected(root), "root selected after setSelectionPath");
        same(false, small.isPathSelected(a), "child selected after setSelectionPath");
        same(model.rootKey(), model.keyOf(small.getLeadSelectionPath().getLastPathComponent()),
                "lead after setSelectionPath");

        M3TreeSelectionModel all = new M3TreeSelectionModel(model);
        all.selectKeyRange(0, Integer.MAX_VALUE);
        same(Integer.MAX_VALUE, all.getSelectionCount(), "count of keys [0, Integer.MAX_VALUE)");
        TreePath lead = all.getLeadSelectionPath();
        int[] events = new int[1];
        all.addTreeSelectionListener(e -> events[0]++);
        String outcome;
        try {
            all.setSelectionPath(root);
            outcome = "returned";
        } catch (ArithmeticException expected) {
            outcome = "ArithmeticException";
        } catch (RuntimeException other) {
            outcome = other.toString();
        }
        same("ArithmeticException", outcome, "setSelectionPath over Integer.MAX_VALUE keys");
        same(Integer.MAX_VALUE, all.getSelectionCount(), "count after the refusal");
        same(true, all.isPathSelected(root), "root selected after the refusal");
        same(lead, all.getLeadSelectionPath(), "lead after the refusal");
        same(0, events[0], "events of the refusal");
        all.addSelectionPath(root);
        same(Integer.MAX_VALUE, all.getSelectionCount(), "count after adding a selected path");
        all.clearSelection();
        same(0, all.getSelectionCount(), "count after clearSelection");
        same(1, events[0], "events of clearSelection");

        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("WholeKeySpaceSelectionTest PASS checks=" + checks);
    }

    private static void same(Object expected, Object actual, String what) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            failed++;
            System.out.println("failed: " + what + ": expected " + expected + " but was " + actual);
        }
    }
}
