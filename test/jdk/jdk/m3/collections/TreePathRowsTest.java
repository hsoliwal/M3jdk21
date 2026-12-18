/*******************************************************************************
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Apache License, Version 2.0, or (at your option) the Eclipse
 * Public License 2.0, which are available at
 * https://www.apache.org/licenses/LICENSE-2.0 and
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 *
 * Contributors:
 *     Hitesh Soliwal (Synexia) - initial API and implementation
 *******************************************************************************/

/*
 * @test
 * @summary Tree rows and paths agree with a depth-first walk
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          TreePathRowsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.TreePathRowsTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Seeded differential of {@link TreePathRows} over {@link TreeTopology}
 * against a depth-first walk of the logical tree.
 */
final class TreePathRowsTest {
	private Map<List<Integer>, Integer> counts;
	private Map<List<Integer>, Integer> ids;
	private Set<List<Integer>> expanded;
	private TreeTopology topology;

	@Test
	void rowsAndPathsAgreeWithADepthFirstWalk () {
		for (int seed = 1; seed <= 40; seed++) {
			build (new Random (seed));
			List<List<Integer>> rows = new ArrayList<> ();
			walk (new ArrayList<> (), rows);
			TreePathRows.Topology view = TreePathRows.of (topology);
			TreePathTrie trie = new TreePathTrie ();
			assertEquals (rows.size (), view.visibleChildrenRowCount (TreePathRows.ROOT_PARENT), "seed " + seed);
			for (int row = 0; row < rows.size (); row++) {
				int [] segments = rows.get (row).stream ().mapToInt (Integer::intValue).toArray ();
				int path = TreePathRows.pathOfRow (view, trie, row);
				assertEquals (trie.intern (segments, 0, segments.length), path, "seed " + seed + " row " + row);
				assertEquals (row, TreePathRows.row (view, trie, path), "seed " + seed + " row " + row);
			}
			assertEquals (TreePathTrie.NOT_FOUND, TreePathRows.pathOfRow (view, trie, rows.size ()));
			assertEquals (TreePathTrie.NOT_FOUND, TreePathRows.pathOfRow (view, trie, -1));
			checkHiddenPaths (view, trie, rows, new Random (seed));
		}
	}

	@Test
	void rootAndOutOfRangeSegmentsHaveNoRow () {
		build (new Random (3));
		TreePathRows.Topology view = TreePathRows.of (topology);
		TreePathTrie trie = new TreePathTrie ();
		assertEquals (-1, TreePathRows.row (view, trie, TreePathTrie.ROOT));
		int rootCount = counts.get (List.of ());
		assertEquals (-1, TreePathRows.row (view, trie, trie.child (TreePathTrie.ROOT, rootCount)));
		assertEquals (-1, TreePathRows.row (view, trie, trie.child (TreePathTrie.ROOT, -1)));
		TreeTopology bare = new TreeTopology ();
		bare.setChildCount (TreePathRows.ROOT_PARENT, 1);
		bare.bind (0, TreePathRows.ROOT_PARENT, 0);
		assertEquals (-1, TreePathRows.of (bare).childCount (0));
		assertEquals (1, TreePathRows.of (bare).childCount (TreePathRows.ROOT_PARENT));
	}

	private void checkHiddenPaths (TreePathRows.Topology view, TreePathTrie trie, List<List<Integer>> rows, Random random) {
		Set<List<Integer>> visible = new HashSet<> (rows);
		for (int probe = 0; probe < 200; probe++) {
			List<Integer> path = new ArrayList<> ();
			for (int d = 1 + random.nextInt (4); d > 0; d--) path.add (random.nextInt (5));
			if (!counts.containsKey (path.subList (0, path.size () - 1)) && !path.isEmpty ()) continue;
			int [] segments = path.stream ().mapToInt (Integer::intValue).toArray ();
			long row = TreePathRows.row (view, trie, trie.intern (segments, 0, segments.length));
			assertEquals (visible.contains (path) ? rows.indexOf (path) : -1, row, path.toString ());
		}
	}

	private void build (Random random) {
		counts = new HashMap<> ();
		ids = new HashMap<> ();
		expanded = new HashSet<> ();
		topology = new TreeTopology ();
		List<List<Integer>> order = new ArrayList<> ();
		grow (new ArrayList<> (), 0, random, order);
		topology.setChildCount (TreePathRows.ROOT_PARENT, counts.get (List.of ()));
		for (List<Integer> path : order) materialize (path, random);
		List<List<Integer>> deepestFirst = new ArrayList<> (expanded);
		deepestFirst.sort ((a, b) -> b.size () - a.size ());
		for (List<Integer> path : deepestFirst) topology.flag (ids.get (path), ItemState.EXPANDED, true);
	}

	private void grow (List<Integer> path, int depth, Random random, List<List<Integer>> order) {
		int count = depth == 0 ? 1 + random.nextInt (6) : depth > 3 ? 0 : random.nextInt (5);
		counts.put (path, count);
		if (depth > 0) order.add (path);
		for (int i = 0; i < count; i++) {
			List<Integer> child = new ArrayList<> (path);
			child.add (i);
			grow (child, depth + 1, random, order);
		}
	}

	private void materialize (List<Integer> path, Random random) {
		boolean parentMaterialized = path.size () == 1 || ids.containsKey (path.subList (0, path.size () - 1));
		if (!parentMaterialized || random.nextInt (3) == 0) return;
		int id = ids.size ();
		int parent = path.size () == 1 ? TreePathRows.ROOT_PARENT : ids.get (path.subList (0, path.size () - 1));
		topology.bind (id, parent, path.get (path.size () - 1));
		ids.put (path, id);
		topology.setChildCount (id, counts.get (path));
		if (random.nextBoolean ()) expanded.add (path);
	}

	private void walk (List<Integer> path, List<List<Integer>> rows) {
		for (int i = 0; i < counts.get (path); i++) {
			List<Integer> child = new ArrayList<> (path);
			child.add (i);
			rows.add (child);
			if (expanded.contains (child)) walk (child, rows);
		}
	}
}
