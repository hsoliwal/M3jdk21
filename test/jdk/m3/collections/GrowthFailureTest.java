/*
 * Copyright (c) 2026, Hitesh Soliwal and Contributors to the Synexia Project.
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary an owner keeps its contents and stays usable when an allocation fails while it grows
 * @modules jdk.m3.collections/jdk.m3.algorithm
 *          jdk.m3.collections/jdk.m3.collections
 *          jdk.m3.collections/jdk.m3.collections.bits
 *          jdk.m3.collections/jdk.m3.collections.graph
 *          jdk.m3.collections/jdk.m3.collections.packed
 *          jdk.m3.collections/jdk.m3.collections.text
 *          jdk.m3.collections/jdk.internal.m3.collections
 *          jdk.m3.collections/jdk.internal.m3.collections.concurrent
 *          jdk.m3.collections/jdk.internal.m3.collections.graph
 *          jdk.m3.collections/jdk.internal.m3.collections.mat
 *          jdk.m3.collections/jdk.internal.m3.collections.packed
 *          jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main/othervm/timeout=480 -Xmx48m -XX:+UseSerialGC GrowthFailureTest
 */

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import jdk.internal.m3.collections.DefaultedMapView;
import jdk.internal.m3.collections.IndexedCollectionView;
import jdk.internal.m3.collections.IntDoubleSparseVector;
import jdk.internal.m3.collections.ListOrderedMapView;
import jdk.internal.m3.collections.LongByteSortedMap;
import jdk.internal.m3.collections.LongLfuCache;
import jdk.internal.m3.collections.MultiKeyMap;
import jdk.internal.m3.collections.TransformedCollectionView;
import jdk.internal.m3.collections.TransformedMapView;
import jdk.internal.m3.collections.TreeWindowPlan;
import jdk.internal.m3.collections.concurrent.ConcurrentMultiset;
import jdk.internal.m3.collections.graph.LongPushRelabelMaxFlow;
import jdk.internal.m3.collections.mat.AdaptiveLongToLongMap;
import jdk.internal.m3.collections.mat.RecordArena;
import jdk.internal.m3.collections.packed.PackedIntLongSparseArray;
import jdk.internal.m3.collections.packed.PackedLongByteHashMap;
import jdk.internal.m3.collections.packed.PackedLongHashSet;
import jdk.internal.m3.collections.packed.PackedLongLongCompactHashMap;
import jdk.internal.m3.collections.packed.PackedLongLongMap;
import jdk.internal.m3.collections.packed.PackedLongLongMultiMap;
import jdk.internal.m3.collections.packed.PackedLongLongPagedSortedMap;
import jdk.internal.m3.collections.packed.PackedLongLongQuadraticHashMap;
import jdk.internal.m3.collections.packed.PackedLongLongRobinHoodHashMap;
import jdk.internal.m3.collections.packed.PackedLongLongSortedMap;
import jdk.internal.m3.collections.packed.PackedLongLongSwissHashMap;
import jdk.internal.m3.collections.packed.PackedLongPagedSortedSet;
import jdk.internal.m3.collections.packed.PackedLongPairs;
import jdk.internal.m3.collections.packed.PackedLongQuadraticHashSet;
import jdk.internal.m3.collections.packed.PackedLongRobinHoodHashSet;
import jdk.internal.m3.collections.packed.PackedLongSwissHashSet;
import jdk.internal.m3.collections.packed.PackedMutableLongSet;
import jdk.internal.m3.paradigm.context.IndexArena;
import jdk.internal.m3.paradigm.context.UidIndex;
import jdk.internal.m3.paradigm.context.UidRefMap;
import jdk.internal.m3.paradigm.context.UidTable;
import jdk.m3.algorithm.PrimitiveTrie;
import jdk.m3.collections.LabelPool;
import jdk.m3.collections.LongLongLinkedHashMap;
import jdk.m3.collections.LongLongSortedMap;
import jdk.m3.collections.PrimitiveHashMultiMap;
import jdk.m3.collections.PrimitiveKind;
import jdk.m3.collections.TreePathTrie;
import jdk.m3.collections.TreeProjection;
import jdk.m3.collections.TreeTopology;
import jdk.m3.collections.bits.RoaringIntSet;
import jdk.m3.collections.bits.RoaringLongSet;
import jdk.m3.collections.graph.IntLongAdjacencyGraph;
import jdk.m3.collections.packed.RunLengthLongList;
import jdk.m3.collections.range.PersistentLongSumTree;
import jdk.m3.collections.text.CharTrieSet;

public final class GrowthFailureTest {
    private static final int CHUNK = 1 << 16;
    private static final int STEPS = 20;
    private static final int LIMIT = 1 << 20;
    private static final int MORE = 5_000;

    /** An owner under test: element {@code i} has a fixed key and value. */
    private interface Owner {
        void add(int i);

        boolean has(int i);
    }

    private record Case(String name, Supplier<Owner> make) { }

    private static long key(int i) {
        return (i + 1) * 0x9E3779B97F4A7C15L;
    }

    private static Owner owner(java.util.function.IntConsumer add,
            java.util.function.IntPredicate has) {
        return new Owner() {
            @Override public void add(int i) {
                add.accept(i);
            }

            @Override public boolean has(int i) {
                return has.test(i);
            }
        };
    }

    private static Owner set(PackedMutableLongSet s) {
        return owner(i -> s.add(key(i)), i -> s.contains(key(i)));
    }

    private static Owner map(PackedLongLongMap m) {
        return owner(i -> m.put(key(i), ~i), i -> m.getOrDefault(key(i), i) == ~i);
    }

    private static Owner sorted(LongLongSortedMap m) {
        return owner(i -> m.put(i, ~i), i -> m.getOrDefault(i, i) == ~i);
    }

    private static List<Case> cases() {
        List<Case> all = new ArrayList<>();
        all.add(new Case("PackedLongHashSet", () -> set(new PackedLongHashSet())));
        all.add(new Case("PackedLongQuadraticHashSet",
                () -> set(new PackedLongQuadraticHashSet())));
        all.add(new Case("PackedLongRobinHoodHashSet",
                () -> set(new PackedLongRobinHoodHashSet())));
        all.add(new Case("PackedLongSwissHashSet", () -> set(new PackedLongSwissHashSet())));
        all.add(new Case("PackedLongLongCompactHashMap",
                () -> map(new PackedLongLongCompactHashMap())));
        all.add(new Case("PackedLongLongQuadraticHashMap",
                () -> map(new PackedLongLongQuadraticHashMap())));
        all.add(new Case("PackedLongLongRobinHoodHashMap",
                () -> map(new PackedLongLongRobinHoodHashMap())));
        all.add(new Case("PackedLongLongSwissHashMap",
                () -> map(new PackedLongLongSwissHashMap())));
        all.add(new Case("PackedLongLongSortedMap", () -> sorted(new PackedLongLongSortedMap())));
        all.add(new Case("PackedLongLongPagedSortedMap",
                () -> sorted(new PackedLongLongPagedSortedMap())));
        all.add(new Case("PackedLongPagedSortedSet", () -> {
            var s = new PackedLongPagedSortedSet();
            return owner(s::add, s::contains);
        }));
        all.add(new Case("PackedLongByteHashMap", () -> {
            var m = new PackedLongByteHashMap();
            return owner(i -> m.putUnsigned(key(i), i & 255),
                    i -> m.containsKey(key(i))
                            && m.getUnsignedOrDefault(key(i), 0) == (i & 255));
        }));
        all.add(new Case("LongByteSortedMap", () -> {
            var m = new LongByteSortedMap();
            return owner(i -> m.put(i, (byte) i),
                    i -> m.containsKey(i) && m.get(i) == (byte) i);
        }));
        all.add(new Case("PackedIntLongSparseArray", () -> {
            var m = new PackedIntLongSparseArray();
            return owner(i -> m.put(i, ~i), i -> m.getOrDefault(i, i) == ~i);
        }));
        all.add(new Case("IntDoubleSparseVector", () -> {
            var v = new IntDoubleSparseVector();
            return owner(i -> v.set(i, i + 0.5), i -> v.get(i) == i + 0.5);
        }));
        all.add(new Case("PackedLongLongMultiMap", () -> {
            var m = new PackedLongLongMultiMap();
            return owner(i -> m.add(key(i >> 1), i), i -> m.containsEntry(key(i >> 1), i)
                    && (i != 0 || entries(m) == m.size()));
        }));
        all.add(new Case("PackedLongPairs", () -> {
            var p = new PackedLongPairs();
            return owner(i -> p.add(i, ~i), i -> p.first(i) == i && p.second(i) == ~i);
        }));
        all.add(new Case("LongLongLinkedHashMap", () -> {
            var m = new LongLongLinkedHashMap();
            return owner(i -> m.put(key(i), ~i),
                    i -> m.getOrDefault(key(i), i) == ~i && m.firstKey() == key(0));
        }));
        all.add(new Case("TransformedMapView", () -> {
            var m = new TransformedMapView<Integer, Integer>();
            return owner(i -> m.put(i, ~i), i -> Integer.valueOf(~i).equals(m.get(i)));
        }));
        all.add(new Case("ConcurrentMultiset", () -> {
            var m = new ConcurrentMultiset<Integer>();
            return owner(i -> m.add(i, 2), i -> m.count(i) == 2);
        }));
        all.add(new Case("RecordArena", () -> {
            var a = new RecordArena(2);
            long[] handles = new long[LIMIT + MORE];
            return owner(i -> {
                handles[i] = a.allocate();
                a.set(handles[i], 0, i);
                a.set(handles[i], 1, ~i);
            }, i -> a.get(handles[i], 0) == i && a.get(handles[i], 1) == ~i);
        }));
        all.add(new Case("PrimitiveHashMultiMap", () -> {
            var m = new PrimitiveHashMultiMap(PrimitiveKind.LONG, PrimitiveKind.LONG);
            return owner(i -> m.addBits(key(i >> 1), i),
                    i -> m.containsEntryBits(key(i >> 1), i));
        }));
        all.add(new Case("IntLongAdjacencyGraph", () -> {
            var g = new IntLongAdjacencyGraph(4);
            return owner(i -> g.addDirected(i & 3, i >> 2 & 3, i),
                    i -> g.edgeWeight(i) == i && g.edgeTarget(i) == (i >> 2 & 3));
        }));
        all.add(new Case("RoaringLongSet", () -> {
            var s = new RoaringLongSet();
            return owner(i -> s.add((long) i << 33), i -> s.contains((long) i << 33));
        }));
        all.add(new Case("RunLengthLongList", () -> {
            var l = new RunLengthLongList();
            return owner(l::add, i -> l.get(i) == i);
        }));
        all.add(new Case("CharTrieSet", () -> {
            var s = new CharTrieSet();
            return owner(i -> s.add(Integer.toString(i, 36)),
                    i -> s.contains(Integer.toString(i, 36)));
        }));
        all.add(new Case("IndexArena", () -> {
            var a = new IndexArena<Object>();
            long[] handles = new long[LIMIT + MORE];
            return owner(i -> handles[i] = a.allocate(i, ~i),
                    i -> a.uidHigh(handles[i]) == i && a.uidLow(handles[i]) == ~i);
        }));
        all.add(new Case("UidIndex", () -> {
            var m = new UidIndex();
            return owner(i -> m.put(key(i), i, i),
                    i -> m.contains(key(i), i) && m.get(key(i), i) == i);
        }));
        all.add(new Case("UidTable", () -> {
            var m = new UidTable<Integer>();
            return owner(i -> m.put(key(i), i, i),
                    i -> Integer.valueOf(i).equals(m.get(key(i), i)));
        }));
        all.add(new Case("UidRefMap", () -> {
            var m = new UidRefMap<Integer>();
            return owner(i -> m.put(key(i), i, i),
                    i -> Integer.valueOf(i).equals(m.get(key(i), i)));
        }));
        all.add(new Case("DefaultedMapView", () -> {
            var m = new DefaultedMapView<Integer, Integer>();
            return owner(i -> m.put(i, ~i), i -> Integer.valueOf(~i).equals(m.get(i)));
        }));
        all.add(new Case("IndexedCollectionView", () -> {
            var v = new IndexedCollectionView<Integer, Integer>();
            return owner(v::add, i -> Integer.valueOf(i).equals(v.get(i)));
        }));
        all.add(new Case("ListOrderedMapView", () -> {
            var m = new ListOrderedMapView<Integer, Integer>();
            return owner(i -> m.put(i, ~i), i -> m.get(i) == i && m.getValue(i) == ~i);
        }));
        all.add(new Case("TransformedCollectionView", () -> {
            var v = new TransformedCollectionView<Integer>();
            return owner(v::add, i -> {
                if (i != 0) return v.size() > i;
                int next = 0;
                for (var it = v.iterator(); it.hasNext(); next++) {
                    if (it.next() != next) return false;
                }
                return next == v.size();
            });
        }));
        all.add(new Case("AdaptiveLongToLongMap.Builder", () -> {
            var b = AdaptiveLongToLongMap.builder();
            // Only build() reads the entries, so element 0 stands for all of them.
            return owner(i -> b.put(i, ~i), i -> {
                if (i != 0) return true;
                var m = b.build();
                for (int k = 0; k < m.size(); k++) {
                    if (m.getOrDefault(k, k) != ~k) return false;
                }
                return true;
            });
        }));
        all.add(new Case("PrimitiveTrie", () -> {
            var t = new PrimitiveTrie();
            return owner(i -> t.add(Integer.toString(i, 36)),
                    i -> t.contains(Integer.toString(i, 36)));
        }));
        all.add(new Case("TreeTopology", () -> {
            var t = new TreeTopology();
            // Parent -1 is the root of the tree.
            return owner(i -> t.bind(i, -1, i), i -> t.childIndex(i) == i
                    && t.materializedChildId(-1, i) == i);
        }));
        all.add(new Case("TreeProjection.Residency", () -> {
            var t = new TreeTopology();
            t.setChildCount(-1, Integer.MAX_VALUE);
            var p = new TreeProjection(t);
            var r = new TreeProjection.Residency();
            return owner(i -> {
                if (i >= r.size()) p.residencyWindow(0, 2 * i + 2, r);
            }, i -> r.childIndex(i) == i && r.visibleRow(i) == i);
        }));
        all.add(new Case("RoaringLongSet front", () -> {
            var s = new RoaringLongSet();
            int[] added = new int[1];
            return owner(i -> {
                s.add(-(long) i << 33);
                added[0] = i + 1;
            }, i -> s.contains(-(long) i << 33)
                    && (i != 0 || s.containerCount() == added[0]));
        }));
        all.add(new Case("PersistentLongSumTree.set", () -> {
            var t = new PersistentLongSumTree(4);
            int first = t.nodeCount();
            // Each version of four elements adds the three nodes of one path.
            return owner(i -> t.set(i, i & 3, i + 1), i -> t.get(i + 1, i & 3) == i + 1
                    && (i != 0 || t.nodeCount() == first + 3 * (t.versionCount() - 1)));
        }));
        all.add(new Case("RoaringIntSet", () -> {
            var s = new RoaringIntSet();
            return owner(i -> s.add((i ^ 7) << 16), i -> s.contains((i ^ 7) << 16));
        }));
        all.add(new Case("LongLfuCache", () -> {
            int capacity = 1 << 16;
            var c = new LongLfuCache(capacity);
            int[] last = new int[1];
            // The cache keeps the last entries, and drops one before it sweeps its table.
            return owner(i -> {
                last[0] = i;
                c.put(key(i), ~i);
            }, i -> i <= last[0] - capacity || c.peekOrDefault(key(i), i) == ~i);
        }));
        all.add(new Case("MultiKeyMap", () -> {
            var m = new MultiKeyMap<Integer, Integer>();
            return owner(i -> m.put(i, i >> 1, ~i),
                    i -> Integer.valueOf(~i).equals(m.get(i, i >> 1)));
        }));
        all.add(new Case("LabelPool", () -> {
            var p = new LabelPool();
            return owner(i -> p.intern(Integer.toString(i, 36)), i -> {
                String text = Integer.toString(i, 36);
                int id = p.find(text);
                return id != LabelPool.NOT_FOUND && p.contentEquals(id, text);
            });
        }));
        all.add(new Case("TreePathTrie", () -> {
            var t = new TreePathTrie();
            return owner(i -> t.child(TreePathTrie.ROOT, i), i -> {
                int id = t.find(TreePathTrie.ROOT, i);
                return id != TreePathTrie.NOT_FOUND && t.segment(id) == i;
            });
        }));
        all.add(new Case("TreeWindowPlan", () -> {
            var t = new TreeTopology();
            t.setChildCount(-1, Integer.MAX_VALUE);
            var p = new TreeProjection(t);
            var r = new TreeProjection.Residency();
            var w = new TreeWindowPlan();
            return owner(i -> {
                if (i < w.size()) return;
                p.residencyWindow(0, 2 * i + 2, r);
                w.plan(r);
                long[] handles = new long[r.size()];
                for (int k = 0; k < handles.length; k++) {
                    handles[k] = k + 1;
                }
                w.commit(handles);
            }, i -> w.handleOf(-1, i) == i + 1);
        }));
        return all;
    }

    private static int entries(PackedLongLongMultiMap m) {
        int[] n = new int[1];
        m.forEach((k, v) -> n[0]++);
        return n[0];
    }

    /** Takes the whole heap, then gives {@code free} chunks back. */
    private static byte[][] fill(int free) {
        byte[][] chunks = new byte[1024][];
        int taken = 0;
        try {
            while (taken < chunks.length) {
                chunks[taken] = new byte[CHUNK];
                taken++;
            }
            throw new AssertionError("the heap is larger than this test expects");
        } catch (OutOfMemoryError full) {
            for (int i = 0; i < free && i < taken; i++) {
                chunks[i] = null;
            }
        }
        return chunks;
    }

    /** Returns the first fault, or null; {@code failures[0]} counts the failed insertions. */
    private static String probe(Case c, int free, int[] failures) {
        Owner owner = c.make().get();
        byte[][] ballast = fill(free);
        int n = 0;
        try {
            while (n < LIMIT) {
                owner.add(n);
                n++;
            }
        } catch (OutOfMemoryError expected) {
            failures[0]++;
        } catch (RuntimeException | AssertionError fault) {
            ballast = null;
            return "insertion " + n + ": " + fault;
        }
        if (ballast.length == 0) {
            throw new AssertionError();
        }
        ballast = null;
        int i = 0;
        try {
            for (; i < n; i++) {
                if (!owner.has(i)) {
                    return "element " + i + " of " + n + " is lost";
                }
            }
            for (i = n; i < n + MORE; i++) {
                owner.add(i);
                if (!owner.has(i)) {
                    return "element " + i + " was not added after the failure at " + n;
                }
            }
            for (i = 0; i < n + MORE; i++) {
                if (!owner.has(i)) {
                    return "element " + i + " is lost after the failure at " + n;
                }
            }
            return null;
        } catch (RuntimeException | AssertionError fault) {
            return "element " + i + " after the failure at " + n + ": " + fault;
        }
    }

    /** Deleted slots count as used: a probe ends only at an empty slot. */
    private static void deletedSlotsAreReclaimed() {
        UidRefMap<Integer> map = new UidRefMap<>();
        for (int i = 0; i < 10_000; i++) {
            map.put(key(i), i, i);
            if (map.remove(key(i), i) != i || map.get(key(i), i) != null || map.size() != 0) {
                throw new AssertionError("UidRefMap round " + i);
            }
        }
        for (int i = 0; i < 1_000; i++) {
            map.put(key(i), i, i);
        }
        for (int i = 0; i < 1_000; i++) {
            if (map.get(key(i), i) != i) {
                throw new AssertionError("UidRefMap element " + i);
            }
        }
    }

    /** The element whose removal turns a bitmap into an array leaves after the array exists. */
    private static void arrayAfterFailedSwitch() {
        var set = new RoaringIntSet();
        for (int i = 0; i <= 4096; i++) {
            set.add(i);
        }
        for (int i = 4096; i > 2048; i--) {
            set.remove(i);
        }
        byte[][] rest = new byte[4096][];
        byte[][] ballast = fill(0);
        try {
            for (int i = 0; i < rest.length; i++) {
                rest[i] = new byte[1000];
            }
            throw new AssertionError("the heap is not full");
        } catch (OutOfMemoryError full) {
            // Less than one array of 2048 elements is left.
        }
        try {
            set.remove(5);
            throw new AssertionError("no array allocation failed");
        } catch (OutOfMemoryError expected) {
            // The set must be as it was.
        }
        if (ballast.length == 0 || rest.length == 0) {
            throw new AssertionError();
        }
        ballast = null;
        rest = null;
        int[] seen = new int[1];
        set.forEach(value -> seen[0]++);
        if (!set.contains(5) || set.cardinality() != 2049 || seen[0] != 2049
                || !set.remove(5) || set.contains(5) || set.cardinality() != 2048) {
            throw new AssertionError("RoaringIntSet after a failed switch to an array");
        }
    }

    /** The element whose removal turns a bitmap into an array leaves after the array exists. */
    private static void longArrayAfterFailedSwitch() {
        var set = new RoaringLongSet();
        for (int i = 0; i <= 4096; i++) {
            set.add(i);
        }
        for (int i = 4096; i > 2048; i--) {
            set.remove(i);
        }
        byte[][] rest = new byte[4096][];
        byte[][] ballast = fill(0);
        try {
            for (int i = 0; i < rest.length; i++) {
                rest[i] = new byte[1000];
            }
            throw new AssertionError("the heap is not full");
        } catch (OutOfMemoryError full) {
            // Less than one array of 2048 elements is left.
        }
        try {
            set.remove(5);
            throw new AssertionError("no array allocation failed");
        } catch (OutOfMemoryError expected) {
            // The set must be as it was.
        }
        if (ballast.length == 0 || rest.length == 0) {
            throw new AssertionError();
        }
        ballast = null;
        rest = null;
        int[] seen = new int[1];
        set.forEach(value -> seen[0]++);
        if (!set.contains(5) || set.cardinality() != 2049 || seen[0] != 2049
                || !set.remove(5) || set.contains(5) || set.cardinality() != 2048) {
            throw new AssertionError("RoaringLongSet after a failed switch to an array");
        }
    }

    /** The element that turns an array into a bitmap is added after the bitmap exists. */
    private static void bitmapAfterFailedSwitch() {
        var set = new RoaringIntSet();
        for (int i = 0; i < 4096; i++) {
            set.add(2 * i);
        }
        byte[][] rest = new byte[4096][];
        byte[][] ballast = fill(0);
        try {
            for (int i = 0; i < rest.length; i++) {
                rest[i] = new byte[1000];
            }
            throw new AssertionError("the heap is not full");
        } catch (OutOfMemoryError full) {
            // Less than one bitmap is left.
        }
        try {
            set.add(1);
            throw new AssertionError("no bitmap allocation failed");
        } catch (OutOfMemoryError expected) {
            // The set must be as it was.
        }
        if (ballast.length == 0 || rest.length == 0) {
            throw new AssertionError();
        }
        ballast = null;
        rest = null;
        if (set.contains(1) || set.cardinality() != 4096 || !set.add(1)
                || set.cardinality() != 4097 || !set.contains(1) || !set.contains(8190)) {
            throw new AssertionError("RoaringIntSet after a failed switch to a bitmap");
        }
    }

    /** A flow allocates all its work arrays before it changes a capacity. */
    private static void flowRunsAfterFailedStart() {
        int failures = 0;
        for (int free = 1; free <= 48; free++) {
            var flow = new LongPushRelabelMaxFlow(1 << 16);
            flow.addEdge(0, 1, 7);
            byte[][] ballast = fill(free);
            try {
                flow.maxFlow(0, 1);
                continue;
            } catch (OutOfMemoryError expected) {
                failures++;
            }
            if (ballast.length == 0) throw new AssertionError();
            ballast = null;
            if (flow.maxFlow(0, 1) != 7) throw new AssertionError("flow after a failed start");
        }
        if (failures == 0) throw new AssertionError("no flow allocation failed");
        System.out.println("LongPushRelabelMaxFlow start: " + failures + " failed allocations");
    }

    /** The calls after a failure need less room than the failed one, or none. */
    private static void treeWorksAfterFailedGrowth() {
        int large = 100_000;
        int failures = 0;
        for (int free = 1; free <= 128; free++) {
            for (boolean insert : new boolean[] {false, true}) {
                TreeTopology tree = new TreeTopology();
                tree.setChildCount(-1, 3);
                tree.bind(0, -1, 0);
                tree.bind(1, -1, 2);
                byte[][] ballast = fill(free);
                try {
                    if (insert) {
                        tree.insertCoordinate(-1, 0, large);
                    } else {
                        tree.bind(large, -1, 1);
                    }
                    ballast = null;
                    continue;
                } catch (OutOfMemoryError expected) {
                    failures++;
                }
                if (ballast.length == 0) throw new AssertionError();
                ballast = null;
                tree.insertCoordinate(-1, 1, 2);
                tree.bind(5, -1, 2);
                tree.bind(large, -1, 4);
                int[] ids = {0, 2, 5, 1, large};
                for (int i = 0; i < ids.length; i++) {
                    if (tree.childIndex(ids[i]) != i || tree.materializedChildId(-1, i) != ids[i]) {
                        throw new AssertionError("child " + i + " after a failure with " + free
                                + " free chunks, insert=" + insert);
                    }
                }
            }
        }
        if (failures == 0) throw new AssertionError("no tree allocation failed");
        System.out.println("TreeTopology growth: " + failures + " failed allocations");
    }

    public static void main(String[] args) {
        List<String> faults = new ArrayList<>();
        for (Case c : cases()) {
            long start = System.nanoTime();
            int[] failures = new int[1];
            String first = null;
            int bad = 0;
            for (int step = 0; step < STEPS; step++) {
                // From 1 MiB to 8 MiB, so that each allocation of a growth step gets to fail.
                String fault = probe(c, (int) (16 * Math.pow(2, 3.0 * step / STEPS)), failures);
                if (fault != null) {
                    bad++;
                    first = first == null ? fault : first;
                }
            }
            System.out.println(c.name() + ": " + failures[0] + " failed allocations, "
                    + bad + " faults, " + (System.nanoTime() - start) / 1_000_000 + " ms"
                    + (first == null ? "" : ", first: " + first));
            if (failures[0] == 0) {
                faults.add(c.name() + ": no allocation failed");
            }
            if (bad != 0) {
                faults.add(c.name() + ": " + first);
            }
        }
        deletedSlotsAreReclaimed();
        treeWorksAfterFailedGrowth();
        flowRunsAfterFailedStart();
        bitmapAfterFailedSwitch();
        arrayAfterFailedSwitch();
        longArrayAfterFailedSwitch();
        if (!faults.isEmpty()) {
            throw new AssertionError(faults.size() + " owners: " + String.join("; ", faults));
        }
        System.out.println("PASS");
    }
}
