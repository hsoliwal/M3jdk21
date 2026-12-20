/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary M3TreeRows.pathOfKey returns the path of a node 100000 levels deep without a
 *          StackOverflowError, and creates and reuses paths as the recursion it replaced
 * @modules java.desktop/jdk.m3.swing.viewport
 * @run main/othervm -Djava.awt.headless=true DeepTreeRowsTest
 */

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Random;
import java.util.Set;
import javax.swing.tree.TreePath;
import jdk.m3.swing.viewport.M3TreeRows;
import jdk.m3.swing.viewport.M3VirtualTreeModel;

public class DeepTreeRowsTest {
    private static final int DEEP = 100_000;

    public static void main(String[] args) {
        deep();
        long seed = new Random().nextLong();
        System.out.println("seed " + seed);
        Random random = new Random(seed);
        for (int round = 0; round < 200; round++) {
            smallTree(random);
        }
        System.out.println("PASS");
    }

    /** A chain: one root and one child at every level. */
    private static void deep() {
        int[] fanout = new int[DEEP];
        Arrays.fill(fanout, 1);
        try (M3VirtualTreeModel model = new M3VirtualTreeModel(fanout, "root", (row, col) -> "x")) {
            M3TreeRows rows = new M3TreeRows(model);
            TreePath path;
            try {
                path = rows.pathOfKey(model.keyCount() - 1);
            } catch (StackOverflowError e) {
                throw new AssertionError("the path of a node " + DEEP + " levels deep", e);
            }
            check(path.getPathCount() == DEEP + 1, "path count " + path.getPathCount());
            check(rows.pathsCreated() == DEEP + 1, "paths created " + rows.pathsCreated());
            check(rows.pathOfKey(model.keyCount() - 1) == path, "the deep path is cached");
            check(rows.pathOfKey(model.keyCount() - 2) == path.getParentPath(), "its parent too");
            check(rows.pathsCreated() == DEEP + 1, "no path created again");
        }
    }

    /**
     * A tree with fewer keys than the cache has slots: each path is created once, from the
     * cached path of the parent, and the same object is returned again.
     */
    private static void smallTree(Random random) {
        int[] fanout = new int[1 + random.nextInt(5)];
        int keys = 0;
        for (int d = 0, level = 1; d < fanout.length; d++) {
            fanout[d] = 1 + random.nextInt(4);
            level *= fanout[d];
            keys += level;
        }
        try (M3VirtualTreeModel model = new M3VirtualTreeModel(fanout, "root", (row, col) -> "x")) {
            M3TreeRows rows = new M3TreeRows(model);
            TreePath[] seen = new TreePath[keys];
            Set<TreePath> created = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int call = 0; call < 3 * keys; call++) {
                int key = random.nextInt(keys);
                TreePath path = rows.pathOfKey(key);
                if (seen[key] != null) {
                    check(path == seen[key], "key " + key + " returns its cached path");
                }
                seen[key] = path;
                for (TreePath p = path; p != null; p = p.getParentPath()) {
                    created.add(p);
                }
                check(rows.pathsCreated() == created.size(),
                        "paths created " + rows.pathsCreated() + " != " + created.size()
                        + " for " + Arrays.toString(fanout));
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
