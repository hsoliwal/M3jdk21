/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary MIndexClassPool agrees with a spec-list model over seeded random class hierarchies large enough to grow
 *          every class, member, payload and lookup table: idempotent intern, find, accessor round trip (canonical
 *          member order), counts and primitive payload accounting, reference / spec validation, content-derived
 *          hashes (equal across pools whose handles and text atoms are shifted; sensitive to every definition
 *          field; structural / logic hashes blind to names), and MIndexClassSnapshot hierarchy queries
 *          (subtypes, depth, topological order, ancestors, descendants, assignability, BFS distance)
 *          (MOP lane 10 mutation-kill candidate).
 * @modules java.base/jdk.internal.m3.indexstring.type
 *          java.base/jdk.internal.m3.intern
 * @run main/othervm MIndexClassPoolModelTest
 */

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import jdk.internal.m3.indexstring.type.MIndexClass;
import jdk.internal.m3.indexstring.type.MIndexClassKind;
import jdk.internal.m3.indexstring.type.MIndexClassMember;
import jdk.internal.m3.indexstring.type.MIndexClassMemberSpec;
import jdk.internal.m3.indexstring.type.MIndexClassPool;
import jdk.internal.m3.indexstring.type.MIndexClassSnapshot;
import jdk.internal.m3.indexstring.type.MIndexClassSpec;
import jdk.internal.m3.indexstring.type.MIndexMemberKind;

public class MIndexClassPoolModelTest {
    private static final String[] NAMES = {"a", "b", "c", "get", "set", "run", "x", "y", "value", "next"};
    private static final String[] DESCS = {"I", "J", "()V", "(I)I", "Ljava/lang/String;", "(J)V", "Z", "[I"};
    private static final Comparator<MIndexClassMemberSpec> ORDER =
            Comparator.comparingInt((MIndexClassMemberSpec v) -> v.kind().ordinal())
                    .thenComparing(MIndexClassMemberSpec::name)
                    .thenComparing(MIndexClassMemberSpec::descriptor)
                    .thenComparingInt(MIndexClassMemberSpec::modifiers);
    private static long checks;

    record Spec(int ns, MIndexClassKind kind, String binary, String pkg, String module, int mods, int sup,
                int[] ifaces, List<MIndexClassMemberSpec> members) {
        MIndexClassSpec toSpec(int shift) {
            int[] shifted = Arrays.stream(ifaces).map(h -> h + shift).toArray();
            return new MIndexClassSpec(ns, kind, binary, pkg, module, mods, sup == 0 ? 0 : sup + shift, shifted,
                    members.toArray(new MIndexClassMemberSpec[0]));
        }
    }

    public static void main(String[] args) {
        for (long seed = 1; seed <= 25; seed++) {
            run(seed);
        }
        validation();
        System.out.println("MINDEX_CLASS_POOL_MODEL_PASS checks=" + checks);
    }

    private static void run(long seed) {
        Random r = new Random(seed);
        List<Spec> model = new ArrayList<>();
        model.add(null);
        MIndexClassPool pool = new MIndexClassPool((int) seed);
        int n = 30 + r.nextInt(50);
        for (int h = 1; h <= n; h++) {
            Spec s = randomSpec(r, model, h);
            MIndexClass c = pool.intern(s.toSpec(0));
            eq(h, c.handle(), "seed=" + seed + " handle order");
            model.add(s);
            if (r.nextInt(4) == 0) {
                int old = 1 + r.nextInt(h);
                eq(old, pool.intern(model.get(old).toSpec(0)).handle(), "seed=" + seed + " idempotent intern");
                eq(h, pool.size(), "seed=" + seed + " idempotent size");
            }
            if (h % 15 == 0 || h == n) {
                compare(pool, model, "seed=" + seed + " h=" + h);
            }
        }
        hashes(r, pool, model, seed);
        snapshot(pool, model, "seed=" + seed);
    }

    private static Spec randomSpec(Random r, List<Spec> model, int h) {
        MIndexClassKind kind = MIndexClassKind.values()[r.nextInt(5)];
        boolean iface = kind == MIndexClassKind.INTERFACE || kind == MIndexClassKind.ANNOTATION;
        List<Integer> classes = new ArrayList<>();
        List<Integer> ifaces = new ArrayList<>();
        for (int i = 1; i < model.size(); i++) {
            Spec s = model.get(i);
            boolean si = s.kind() == MIndexClassKind.INTERFACE || s.kind() == MIndexClassKind.ANNOTATION;
            (si ? ifaces : classes).add(i);
        }
        int sup = iface || classes.isEmpty() || r.nextInt(3) == 0 ? 0 : classes.get(r.nextInt(classes.size()));
        TreeSet<Integer> chosen = new TreeSet<>();
        int k = ifaces.isEmpty() ? 0 : r.nextInt(Math.min(4, ifaces.size() + 1));
        while (chosen.size() < k) {
            chosen.add(ifaces.get(r.nextInt(ifaces.size())));
        }
        List<Integer> order = new ArrayList<>(chosen);
        java.util.Collections.shuffle(order, r);
        Set<MIndexClassMemberSpec> members = new HashSet<>();
        int m = r.nextInt(7);
        for (int i = 0; i < m; i++) {
            MIndexMemberKind mk = MIndexMemberKind.values()[r.nextInt(4)];
            String name = mk == MIndexMemberKind.CONSTRUCTOR ? "<init>" : NAMES[r.nextInt(NAMES.length)];
            members.add(new MIndexClassMemberSpec(mk, name, DESCS[r.nextInt(DESCS.length)],
                    mk == MIndexMemberKind.RECORD_COMPONENT ? 0 : r.nextInt(4) * 8 + 1));
        }
        List<MIndexClassMemberSpec> ms = new ArrayList<>(members);
        java.util.Collections.shuffle(ms, r);
        int ns = r.nextInt(3);
        String pkg = r.nextInt(5) == 0 ? "" : "p" + r.nextInt(4);
        return new Spec(ns, kind, (pkg.isEmpty() ? "" : pkg + ".") + "T" + h, pkg, r.nextBoolean() ? "" : "m" + r.nextInt(2),
                r.nextInt(64), sup, order.stream().mapToInt(Integer::intValue).toArray(), ms);
    }

    private static void compare(MIndexClassPool pool, List<Spec> model, String at) {
        int n = model.size() - 1;
        eq(n, pool.size(), at + " size");
        long ifaceTotal = 0;
        long memberTotal = 0;
        Set<MIndexClassMemberSpec> payloads = new HashSet<>();
        Set<String> texts = new HashSet<>();
        for (int h = 1; h <= n; h++) {
            Spec s = model.get(h);
            MIndexClass c = pool.value(h);
            String ch = at + " class " + h;
            eq(h, c.handle(), ch + " handle");
            eq(pool, c.pool(), ch + " pool");
            eq(s.ns(), c.namespaceId(), ch + " ns");
            eq(s.kind(), c.kind(), ch + " kind");
            eq(s.mods(), c.modifiers(), ch + " modifiers");
            eq(s.binary(), c.binaryName(), ch + " binary");
            eq(s.pkg(), c.packageName(), ch + " package");
            eq(s.module(), c.moduleName(), ch + " module");
            eq(s.sup() != 0, c.hasSuperClass(), ch + " hasSuperClass");
            eq(s.sup() == 0 ? null : pool.value(s.sup()), c.superClass(), ch + " superClass");
            eq(Arrays.toString(s.ifaces()), Arrays.toString(c.interfaceHandles()), ch + " interfaces");
            eq(s.ifaces().length, c.interfaceCount(), ch + " interfaceCount");
            for (int i = 0; i < s.ifaces().length; i++) {
                eq(s.ifaces()[i], c.interfaceAt(i).handle(), ch + " interfaceAt " + i);
            }
            eq("IndexOutOfBoundsException", outcome(() -> c.interfaceAt(s.ifaces().length)), ch + " interfaceAt oob");
            List<MIndexClassMemberSpec> sorted = new ArrayList<>(s.members());
            sorted.sort(ORDER);
            eq(sorted.size(), c.memberCount(), ch + " memberCount");
            for (int i = 0; i < sorted.size(); i++) {
                MIndexClassMember mm = c.memberAt(i);
                MIndexClassMemberSpec e = sorted.get(i);
                eq(e.kind(), mm.kind(), ch + " member kind " + i);
                eq(e.name(), mm.name(), ch + " member name " + i);
                eq(e.descriptor(), mm.descriptor(), ch + " member desc " + i);
                eq(e.modifiers(), mm.modifiers(), ch + " member mods " + i);
                eq(c, mm.owner(), ch + " member owner " + i);
                texts.add(e.name());
                texts.add(e.descriptor());
            }
            eq("IndexOutOfBoundsException", outcome(() -> c.memberAt(sorted.size())), ch + " memberAt oob");
            eq(c, pool.find(s.ns(), s.module(), s.binary()), ch + " find");
            eq(null, pool.find(s.ns() + 3, s.module(), s.binary()), ch + " find other ns");
            eq(null, pool.find(s.ns(), s.module() + "?", s.binary()), ch + " find other module");
            eq(32, c.sha256().length, ch + " sha256 length");
            ifaceTotal += s.ifaces().length;
            memberTotal += s.members().size();
            payloads.addAll(s.members());
            texts.add(s.binary());
            texts.add(s.pkg());
            texts.add(s.module());
        }
        eq(null, pool.find(0, "", "Missing"), at + " find miss");
        eq((int) ifaceTotal, pool.retainedInterfaceHandleCount(), at + " retainedInterfaceHandleCount");
        eq((int) memberTotal, pool.retainedMemberCount(), at + " retainedMemberCount");
        eq(true, pool.retainedTextAtomCount() >= texts.size(), at + " retainedTextAtomCount");
        long expected = n * (4L * 10 + 1 + 8L * 5) + ifaceTotal * 4 + memberTotal * 8 + payloads.size() * (12L + 1 + 32);
        eq(expected, pool.primitivePayloadBytes(), at + " primitivePayloadBytes");
        eq("IndexOutOfBoundsException", outcome(() -> pool.value(0)), at + " value(0)");
        eq("IndexOutOfBoundsException", outcome(() -> pool.value(n + 1)), at + " value(n+1)");
    }

    private static void hashes(Random r, MIndexClassPool pool, List<Spec> model, long seed) {
        int n = model.size() - 1;
        MIndexClassPool shifted = new MIndexClassPool((int) seed);
        shifted.intern(new MIndexClassSpec(9, MIndexClassKind.INTERFACE, "zz.Filler", "zz", "filler", 1, 0, new int[0],
                new MIndexClassMemberSpec[] {MIndexClassMemberSpec.method("fill", "(Lzz;)V", 1)}));
        for (int h = 1; h <= n; h++) {
            eq(h + 1, shifted.intern(model.get(h).toSpec(1)).handle(), "seed=" + seed + " shifted handle");
        }
        for (int h = 1; h <= n; h++) {
            MIndexClass a = pool.value(h);
            MIndexClass b = shifted.value(h + 1);
            String at = "seed=" + seed + " cross-pool " + h;
            eq(a.identityHash64(), b.identityHash64(), at + " identity");
            eq(a.exactHash64(), b.exactHash64(), at + " exact");
            eq(a.structuralHash64(), b.structuralHash64(), at + " structural");
            eq(a.logicHash64(), b.logicHash64(), at + " logic");
            eq(a.simHash64(), b.simHash64(), at + " sim");
            eq(Arrays.toString(a.sha256()), Arrays.toString(b.sha256()), at + " sha256");
            for (int i = 0; i < a.memberCount(); i++) {
                eq(a.memberAt(i).exactHash64(), b.memberAt(i).exactHash64(), at + " member exact " + i);
                eq(a.memberAt(i).structuralHash64(), b.memberAt(i).structuralHash64(), at + " member structural " + i);
                eq(a.memberAt(i).logicHash64(), b.memberAt(i).logicHash64(), at + " member logic " + i);
                eq(a.memberAt(i).simHash64(), b.memberAt(i).simHash64(), at + " member sim " + i);
            }
        }
        // Sensitivity: append one variant of a random class to a copy of the prefix it depends on.
        for (int trial = 0; trial < 12; trial++) {
            int h = 1 + r.nextInt(n);
            Spec s = model.get(h);
            MIndexClass base = pool.value(h);
            int field = trial % 6;
            Spec v = switch (field) {
                case 0 -> new Spec(s.ns(), s.kind(), s.binary() + "Renamed" + trial, s.pkg(), s.module(), s.mods(), s.sup(),
                        s.ifaces(), s.members());
                case 1 -> new Spec(s.ns(), s.kind(), s.binary() + "Q" + trial, s.pkg() + "q", s.module(), s.mods(), s.sup(),
                        s.ifaces(), s.members());
                case 2 -> new Spec(s.ns(), s.kind(), s.binary() + "M" + trial, s.pkg(), s.module(), s.mods() ^ 0x400, s.sup(),
                        s.ifaces(), s.members());
                case 3 -> new Spec(s.ns(), s.kind(), s.binary() + "F" + trial, s.pkg(), s.module(), s.mods(), s.sup(),
                        s.ifaces(), plus(s.members(), MIndexClassMemberSpec.field("zzExtra", "J", 2)));
                case 4 -> new Spec(s.ns(), s.kind(), s.binary() + "D" + trial, s.pkg(), s.module(), s.mods(), s.sup(),
                        s.ifaces(), plus(s.members(), MIndexClassMemberSpec.method("zzExtra", "()J", 2)));
                default -> new Spec(s.ns() + 1 + trial, s.kind(), s.binary(), s.pkg(), s.module(), s.mods(), s.sup(),
                        s.ifaces(), s.members());
            };
            MIndexClass c = pool.intern(v.toSpec(0));
            model.add(v);
            String at = "seed=" + seed + " variant field=" + field + " of " + h;
            eq(false, Arrays.equals(base.sha256(), c.sha256()), at + " sha256 differs");
            eq(false, base.exactHash64() == c.exactHash64(), at + " exact differs");
            boolean nameOnly = field == 0 || field == 1 || field == 5;
            eq(nameOnly, base.structuralHash64() == c.structuralHash64(), at + " structural name-blind");
            eq(nameOnly, base.logicHash64() == c.logicHash64(), at + " logic name-blind");
            eq(false, base.identityHash64() == c.identityHash64(), at + " identity differs");
        }
        compare(pool, model, "seed=" + seed + " after variants");
    }

    private static List<MIndexClassMemberSpec> plus(List<MIndexClassMemberSpec> ms, MIndexClassMemberSpec extra) {
        List<MIndexClassMemberSpec> out = new ArrayList<>(ms);
        out.add(extra);
        return out;
    }

    private static void snapshot(MIndexClassPool pool, List<Spec> model, String at) {
        int n = model.size() - 1;
        MIndexClassSnapshot snap = pool.snapshot();
        eq(n, snap.classCount(), at + " classCount");
        List<List<Integer>> parents = new ArrayList<>();
        List<TreeSet<Integer>> children = new ArrayList<>();
        parents.add(List.of());
        children.add(new TreeSet<>());
        int edges = 0;
        for (int h = 1; h <= n; h++) {
            Spec s = model.get(h);
            List<Integer> p = new ArrayList<>();
            if (s.sup() != 0) {
                p.add(s.sup());
            }
            Arrays.stream(s.ifaces()).forEach(p::add);
            parents.add(p);
            children.add(new TreeSet<>());
            edges += p.size();
        }
        for (int h = 1; h <= n; h++) {
            for (int p : parents.get(h)) {
                children.get(p).add(h);
            }
        }
        eq(edges, snap.edgeCount(), at + " edgeCount");
        int[] depth = new int[n + 1];
        for (int h = 1; h <= n; h++) {
            int d = 0;
            for (int p : parents.get(h)) {
                d = Math.max(d, depth[p] + 1);
            }
            depth[h] = d;
        }
        int[] topo = snap.topologicalHandles();
        eq(n, topo.length, at + " topological length");
        int[] position = new int[n + 1];
        for (int i = 0; i < topo.length; i++) {
            position[topo[i]] = i + 1;
            eq(topo[i], snap.topologicalClassAt(i).handle(), at + " topologicalClassAt " + i);
        }
        for (int h = 1; h <= n; h++) {
            String ch = at + " snapshot " + h;
            eq(true, position[h] > 0, ch + " in topological order");
            for (int p : parents.get(h)) {
                eq(true, position[p] < position[h], ch + " parent " + p + " before child");
            }
            eq(children.get(h).toString(), toList(snap.directSubtypeHandles(h)), ch + " directSubtypes");
            eq(children.get(h).size(), snap.directSubtypeCount(h), ch + " directSubtypeCount");
            for (int i = 0; i < snap.directSubtypeCount(h); i++) {
                eq(true, children.get(h).contains(snap.directSubtypeAt(h, i).handle()), ch + " directSubtypeAt " + i);
            }
            eq(depth[h], snap.depth(h), ch + " depth");
            int[] dist = bfs(h, children, n);
            TreeSet<Integer> desc = new TreeSet<>();
            for (int x = 1; x <= n; x++) {
                if (x != h && dist[x] >= 0) {
                    desc.add(x);
                }
            }
            eq(desc.toString(), toList(snap.descendants(h)), ch + " descendants");
            TreeSet<Integer> anc = new TreeSet<>();
            for (int x = 1; x <= n; x++) {
                int[] dx = bfs(x, children, n);
                if (x != h && dx[h] >= 0) {
                    anc.add(x);
                }
                eq(dx[h], snap.inheritanceDistance(x, h), ch + " distance from " + x);
                eq(dx[h] >= 0, snap.isAssignableFrom(x, h), ch + " assignable from " + x);
            }
            eq(anc.toString(), toList(snap.ancestors(h)), ch + " ancestors");
        }
        eq("IndexOutOfBoundsException", outcome(() -> snap.depth(n + 1)), at + " depth oob");
        eq(64, snap.topologySha256().length(), at + " topologySha256 hex");
        eq(snap.topologySha256(), pool.snapshot().topologySha256(), at + " topologySha256 deterministic");
    }

    private static int[] bfs(int from, List<TreeSet<Integer>> children, int n) {
        int[] dist = new int[n + 1];
        Arrays.fill(dist, -1);
        dist[from] = 0;
        ArrayDeque<Integer> q = new ArrayDeque<>();
        q.add(from);
        while (!q.isEmpty()) {
            int c = q.poll();
            for (int ch : children.get(c)) {
                if (dist[ch] < 0) {
                    dist[ch] = dist[c] + 1;
                    q.add(ch);
                }
            }
        }
        return dist;
    }

    private static String toList(int[] a) {
        TreeSet<Integer> s = new TreeSet<>();
        Arrays.stream(a).forEach(s::add);
        eq(s.size(), a.length, "sorted distinct");
        return s.toString();
    }

    private static void validation() {
        MIndexClassPool pool = new MIndexClassPool(0);
        MIndexClassMemberSpec[] none = new MIndexClassMemberSpec[0];
        eq("IllegalArgumentException", outcome(() -> new MIndexClassPool(-1)), "negative language");
        eq("IllegalArgumentException", outcome(() -> new MIndexClassSpec(-1, MIndexClassKind.CLASS, "A", "", "", 0, 0,
                new int[0], none)), "negative namespace");
        eq("IllegalArgumentException", outcome(() -> new MIndexClassSpec(0, MIndexClassKind.CLASS, "", "", "", 0, 0,
                new int[0], none)), "empty binary name");
        eq("IllegalArgumentException", outcome(() -> new MIndexClassSpec(0, MIndexClassKind.CLASS, "A", "", "", 0, -1,
                new int[0], none)), "negative super");
        eq("IllegalArgumentException", outcome(() -> new MIndexClassSpec(0, MIndexClassKind.CLASS, "A", "", "", 0, 0,
                new int[] {1, 1}, none)), "duplicate interface");
        eq("IllegalArgumentException", outcome(() -> new MIndexClassSpec(0, MIndexClassKind.CLASS, "A", "", "", 0, 0,
                new int[] {0}, none)), "non-positive interface");
        eq("IllegalArgumentException", outcome(() -> new MIndexClassSpec(0, MIndexClassKind.CLASS, "A", "", "", 0, 0,
                new int[0], new MIndexClassMemberSpec[] {MIndexClassMemberSpec.field("f", "I", 0),
                        MIndexClassMemberSpec.field("f", "I", 0)})), "duplicate member");
        eq("IllegalArgumentException", outcome(() -> MIndexClassMemberSpec.field("", "I", 0)), "empty member name");
        eq("IllegalArgumentException", outcome(() -> MIndexClassMemberSpec.field("f", "", 0)), "empty descriptor");
        MIndexClass i1 = pool.intern(new MIndexClassSpec(0, MIndexClassKind.INTERFACE, "I1", "", "", 0, 0, new int[0], none));
        MIndexClass c1 = pool.intern(new MIndexClassSpec(0, MIndexClassKind.CLASS, "C1", "", "", 0, 0, new int[0], none));
        eq("IllegalArgumentException", outcome(() -> pool.intern(new MIndexClassSpec(0, MIndexClassKind.CLASS, "C2", "",
                "", 0, 3, new int[0], none))), "future super");
        eq("IllegalArgumentException", outcome(() -> pool.intern(new MIndexClassSpec(0, MIndexClassKind.CLASS, "C2", "",
                "", 0, 0, new int[] {3}, none))), "future interface");
        eq("IllegalArgumentException", outcome(() -> pool.intern(new MIndexClassSpec(0, MIndexClassKind.CLASS, "C2", "",
                "", 0, i1.handle(), new int[0], none))), "super names interface");
        eq("IllegalArgumentException", outcome(() -> pool.intern(new MIndexClassSpec(0, MIndexClassKind.CLASS, "C2", "",
                "", 0, 0, new int[] {c1.handle()}, none))), "interface names class");
        eq("IllegalArgumentException", outcome(() -> pool.intern(new MIndexClassSpec(0, MIndexClassKind.INTERFACE, "I2",
                "", "", 0, c1.handle(), new int[0], none))), "interface with superclass");
        eq(2, pool.size(), "rejected interns admit nothing");
        eq("IllegalStateException", outcome(() -> pool.intern(new MIndexClassSpec(0, MIndexClassKind.CLASS, "C1", "", "",
                1, 0, new int[0], none))), "conflicting modifiers");
        eq("IllegalStateException", outcome(() -> pool.intern(new MIndexClassSpec(0, MIndexClassKind.CLASS, "C1", "p",
                "", 0, 0, new int[0], none))), "conflicting package");
        eq("IllegalStateException", outcome(() -> pool.intern(new MIndexClassSpec(0, MIndexClassKind.CLASS, "C1", "", "",
                0, 0, new int[] {i1.handle()}, none))), "conflicting interfaces");
        eq("IllegalStateException", outcome(() -> pool.intern(new MIndexClassSpec(0, MIndexClassKind.ENUM, "C1", "", "",
                0, 0, new int[0], none))), "conflicting kind");
        eq("IllegalStateException", outcome(() -> pool.intern(new MIndexClassSpec(0, MIndexClassKind.CLASS, "C1", "", "",
                0, 0, new int[0], new MIndexClassMemberSpec[] {MIndexClassMemberSpec.field("f", "I", 0)}))),
                "conflicting members");
        eq(c1, pool.intern(new MIndexClassSpec(0, MIndexClassKind.CLASS, "C1", "", "", 0, 0, new int[0], none)),
                "same definition");
        eq("IllegalArgumentException", outcome(() -> pool.find(-1, "", "C1")), "find negative namespace");
        eq("NullPointerException", outcome(() -> pool.find(0, null, "C1")), "find null module");
        eq(MIndexClassKind.RECORD, MIndexClassKind.fromClass(RecordProbe.class), "fromClass record");
        eq(MIndexClassKind.ENUM, MIndexClassKind.fromClass(Thread.State.class), "fromClass enum");
        eq(MIndexClassKind.INTERFACE, MIndexClassKind.fromClass(Runnable.class), "fromClass interface");
        eq(MIndexClassKind.ANNOTATION, MIndexClassKind.fromClass(Deprecated.class), "fromClass annotation");
        eq(MIndexClassKind.CLASS, MIndexClassKind.fromClass(String.class), "fromClass class");
        eq("IllegalArgumentException", outcome(() -> MIndexClassKind.fromClass(int.class)), "fromClass primitive");
        eq("IllegalArgumentException", outcome(() -> MIndexClassKind.fromClass(int[].class)), "fromClass array");
    }

    record RecordProbe(int x) {
    }

    private static String outcome(Supplier<?> s) {
        try {
            return "R:" + s.get();
        } catch (RuntimeException e) {
            return e.getClass().getSimpleName();
        }
    }

    private static void eq(Object expected, Object actual, String what) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }
}
