/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The variable height layout cache refuses rows or invalid sizes whose int count below a
 *          node would pass Integer.MAX_VALUE with an OutOfMemoryError before it changes the
 *          count, as the stock cache's Vector of visible rows refuses; the child state lanes of
 *          both layout caches grow as a Vector grows instead of wrapping the doubled length
 * @modules java.desktop/sun.swing.tree:+open
 * @run main/othervm -Djava.awt.headless=true LayoutCacheCountLimitsTest
 */

import java.awt.Rectangle;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import javax.swing.event.TreeModelEvent;
import javax.swing.tree.AbstractLayoutCache;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;

import sun.swing.tree.M3VariableHeightLayoutCache;

public class LayoutCacheCountLimitsTest {
    private static final String REFUSAL = "Required array length too large";
    private static final int SOFT_MAX = Integer.MAX_VALUE - 8;

    private static int checks;
    private static int failed;

    public static void main(String[] args) {
        run("rows of an inserted child", LayoutCacheCountLimitsTest::insertedRow);
        run("invalid size of an inserted child", LayoutCacheCountLimitsTest::insertedInvalid);
        run("rows of an expanded child", LayoutCacheCountLimitsTest::expandedAgain);
        run("rows of a first loaded child", LayoutCacheCountLimitsTest::loadedFirst);
        run("invalidated size", LayoutCacheCountLimitsTest::invalidatedSize);
        run("small tree", LayoutCacheCountLimitsTest::smallTree);
        run("fixed height state lanes", () -> grown("sun.swing.tree.M3FixedHeightLayoutCache"));
        run("variable height state lanes",
                () -> grown("sun.swing.tree.M3VariableHeightLayoutCache"));
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("LayoutCacheCountLimitsTest PASS checks=" + checks);
    }

    /** A visible root with Integer.MAX_VALUE rows below it: one more child is refused. */
    private static void insertedRow() throws Exception {
        Tree t = new Tree(false);
        int root = t.root();
        t.lane("below")[root] = Integer.MAX_VALUE;
        refused("insert a child below Integer.MAX_VALUE rows", () -> t.insert(3));
        same("rows below the root after the refusal", t.lane("below")[root], Integer.MAX_VALUE);
        same("children of the root after the refusal", t.lane("count")[root], 3);
        same("getRowCount() after the refusal", t.cache.getRowCount(), Integer.MAX_VALUE);
    }

    /** Integer.MAX_VALUE invalid sizes below the root: one more invalid child is refused. */
    private static void insertedInvalid() throws Exception {
        Tree t = new Tree(false);
        int root = t.root();
        t.lane("inval")[root] = Integer.MAX_VALUE;
        refused("insert a child below Integer.MAX_VALUE invalid sizes", () -> t.insert(1));
        same("invalid sizes below the root after the refusal", t.lane("inval")[root],
                Integer.MAX_VALUE);
        same("children of the root after the refusal", t.lane("count")[root], 3);
        same("getRowCount() after the refusal", t.cache.getRowCount(), 4);
    }

    /** Expanding a loaded child again would bubble its two rows past Integer.MAX_VALUE. */
    private static void expandedAgain() throws Exception {
        Tree t = new Tree(false);
        int root = t.root();
        TreePath c0 = t.child(0);
        t.cache.setExpandedState(c0, true);
        same("getRowCount() with c0 expanded", t.cache.getRowCount(), 6);
        t.cache.setExpandedState(c0, false);
        same("getRowCount() with c0 collapsed", t.cache.getRowCount(), 4);
        t.lane("below")[root] = Integer.MAX_VALUE - 1;
        refused("expand c0 again", () -> t.cache.setExpandedState(c0, true));
        same("c0 expanded after the refusal", t.cache.isExpanded(c0), false);
        same("rows below the root after the refusal", t.lane("below")[root],
                Integer.MAX_VALUE - 1);
        same("getRowCount() after the refusal", t.cache.getRowCount(), Integer.MAX_VALUE);
    }

    /** Loading a child's two rows for its first expansion would pass Integer.MAX_VALUE. */
    private static void loadedFirst() throws Exception {
        Tree t = new Tree(false);
        int root = t.root();
        t.lane("below")[root] = Integer.MAX_VALUE - 1;
        refused("expand c1 for the first time", () -> t.cache.setExpandedState(t.child(1), true));
        same("rows below the root after the refusal", t.lane("below")[root],
                Integer.MAX_VALUE - 1);
        same("getRowCount() after the refusal", t.cache.getRowCount(), Integer.MAX_VALUE);
    }

    /** Integer.MAX_VALUE invalid sizes below the root: invalidating one more size is refused. */
    private static void invalidatedSize() throws Exception {
        Tree t = new Tree(true);
        int root = t.root();
        same("invalid sizes below the root with measured rows", t.lane("inval")[root], 0);
        t.lane("inval")[root] = Integer.MAX_VALUE;
        refused("invalidatePathBounds(c2)", () -> t.cache.invalidatePathBounds(t.child(2)));
        same("invalid sizes below the root after the refusal", t.lane("inval")[root],
                Integer.MAX_VALUE);
        Field ch = M3VariableHeightLayoutCache.class.getDeclaredField("ch");
        ch.setAccessible(true);
        same("height of c2 after the refusal", ((int[][]) ch.get(t.cache))[root][2], 16);
    }

    /** Without huge counts the rows, sizes and loaded lanes are as before. */
    private static void smallTree() throws Exception {
        Tree t = new Tree(false);
        t.cache.setNodeDimensions(new Sizes());
        t.cache.setExpandedState(t.child(0), true);
        t.cache.setExpandedState(t.child(1), true);
        same("getRowCount() with c0 and c1 expanded", t.cache.getRowCount(), 8);
        t.insert(3);
        same("getRowCount() after an insert", t.cache.getRowCount(), 9);
        t.cache.invalidateSizes();
        same("getRowCount() after invalidateSizes()", t.cache.getRowCount(), 9);
        Method lanes = M3VariableHeightLayoutCache.class.getDeclaredMethod("loadedLanes",
                int.class);
        lanes.setAccessible(true);
        // the top node's lane of the root, the root's 4 children and 2 each of c0 and c1
        same("loadedLanes(TOP)", lanes.invoke(t.cache, 1), 9L);
    }

    private static void grown(String owner) throws Exception {
        Method grown = Class.forName(owner).getDeclaredMethod("grown", int.class);
        grown.setAccessible(true);
        int[][] lengths = {
            {4, 8}, {6, 12}, {1 << 29, 1 << 30}, {1 << 30, SOFT_MAX}, {SOFT_MAX, SOFT_MAX + 1},
        };
        for (int[] pair : lengths) {
            same(owner + ".grown(" + pair[0] + ")", call(grown, pair[0]), pair[1]);
        }
        same(owner + ".grown(Integer.MAX_VALUE)", call(grown, Integer.MAX_VALUE),
                "OutOfMemoryError: Required array length 2147483647 + 1 is too large");
    }

    /**
     * A visible root with c0, c1 and c2, each with two children, in a variable height cache;
     * measured caches give every row 16 pixels, the others leave every size invalid.
     */
    private static final class Tree {
        final DefaultMutableTreeNode top = new DefaultMutableTreeNode("root");
        final DefaultTreeModel model = new DefaultTreeModel(top);
        final M3VariableHeightLayoutCache cache = new M3VariableHeightLayoutCache();

        Tree(boolean measured) {
            for (int c = 0; c < 3; c++) {
                DefaultMutableTreeNode child = new DefaultMutableTreeNode("c" + c);
                child.add(new DefaultMutableTreeNode("c" + c + "a"));
                child.add(new DefaultMutableTreeNode("c" + c + "b"));
                top.add(child);
            }
            cache.setRootVisible(true);
            if (measured) {
                cache.setRowHeight(16);
                cache.setNodeDimensions(new Sizes());
            }
            cache.setModel(model);
        }

        TreePath child(int i) {
            return new TreePath(new Object[] {top, top.getChildAt(i)});
        }

        /** Inserts a leaf at {@code i} below the root and tells the cache, as a JTree would. */
        void insert(int i) {
            DefaultMutableTreeNode leaf = new DefaultMutableTreeNode("new" + i);
            top.insert(leaf, i);
            cache.treeNodesInserted(new TreeModelEvent(model, new TreePath(top), new int[] {i},
                    new Object[] {leaf}));
        }

        int root() throws ReflectiveOperationException {
            Field f = M3VariableHeightLayoutCache.class.getDeclaredField("root");
            f.setAccessible(true);
            return f.getInt(cache);
        }

        int[] lane(String name) throws ReflectiveOperationException {
            Field f = M3VariableHeightLayoutCache.class.getDeclaredField(name);
            f.setAccessible(true);
            return (int[]) f.get(cache);
        }
    }

    private static final class Sizes extends AbstractLayoutCache.NodeDimensions {
        @Override
        public Rectangle getNodeDimensions(Object value, int row, int depth, boolean expanded,
                Rectangle bounds) {
            return new Rectangle(depth * 10, 0, 40, 16);
        }
    }

    /** The result, or the simple name and message of what the helper threw. */
    private static Object call(Method m, int length) throws IllegalAccessException {
        try {
            return m.invoke(null, length);
        } catch (InvocationTargetException e) {
            Throwable t = e.getCause();
            return t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }

    private interface Action {
        void run() throws Exception;
    }

    private static void run(String group, Action action) {
        try {
            action.run();
        } catch (Throwable t) {
            checks++;
            failed++;
            System.out.println("failed: " + group + ": " + t);
        }
    }

    private static void refused(String what, Action action) {
        checks++;
        try {
            action.run();
            failed++;
            System.out.println("failed: " + what + ": expected OutOfMemoryError(\"" + REFUSAL
                    + "\") but it returned");
        } catch (Throwable t) {
            if (!(t instanceof OutOfMemoryError) || !REFUSAL.equals(t.getMessage())) {
                failed++;
                System.out.println("failed: " + what + ": expected OutOfMemoryError(\"" + REFUSAL
                        + "\") but was " + t);
            }
        }
    }

    private static void same(String what, Object actual, Object expected) {
        checks++;
        if (!expected.equals(actual)) {
            failed++;
            System.out.println("failed: " + what + ": expected " + expected + " but was " + actual);
        }
    }
}
