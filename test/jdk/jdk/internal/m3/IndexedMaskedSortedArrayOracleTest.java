/*
 * Copyright (c) 2026.
 * SPDX-License-Identifier: GPL-2.0-only WITH Classpath-exception-2.0
 */

/*
 * @test
 * @summary Fused M3 indexed views retain exact element identities across slot reuse and failed refresh
 * @modules java.base/jdk.internal.m3
 * @compile --patch-module java.base=${test.src} IndexedMaskedSortedArrayOracleTest.java
 * @run main/othervm --patch-module java.base=${test.classes} jdk.internal.m3.IndexedMaskedSortedArrayOracleTest
 * @run main/othervm -Xint --patch-module java.base=${test.classes} jdk.internal.m3.IndexedMaskedSortedArrayOracleTest
 */
package jdk.internal.m3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.ConcurrentModificationException;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Spliterator;

public final class IndexedMaskedSortedArrayOracleTest {
    private record Value(int key, int serial) { }

    private static final class Member {
        final long handle;
        Value value;
        int leases;

        Member(long handle, Value value) {
            this.handle = handle;
            this.value = value;
        }
    }

    private static final Comparator<Value> ORDER = Comparator.comparingInt(Value::key);
    private static final int REQUIRED = IndexedArray.LIVE | IndexedArray.LEASED;
    private static final int FORBIDDEN = IndexedArray.SHARED;
    private static int checks;

    private static void check(boolean condition, String contract) {
        checks++;
        if (!condition) throw new AssertionError(contract + ": check " + checks);
    }

    private static void sameElements(List<Value> expected, List<Value> actual) {
        check(expected.size() == actual.size(), "view size");
        for (int i = 0; i < expected.size(); i++) {
            check(expected.get(i) == actual.get(i), "same payload identity and stable tie order");
        }
    }

    private static void stale(Runnable action) {
        try {
            action.run();
        } catch (ConcurrentModificationException expected) {
            checks++;
            return;
        }
        throw new AssertionError("old view cursor accepted a new owner epoch");
    }

    // The oracle sorts payloads in logical encounter order, not owner slots or masks.
    private static List<Value> oracle(List<Member> members) {
        var result = new ArrayList<Value>();
        for (Member member : members) {
            if (member.leases == 1 && (member.value.serial() & 3) != 0) {
                result.add(member.value);
            }
        }
        result.sort(ORDER);
        return result;
    }

    private static void modelRun(long seed) {
        var owner = new IndexedArray<Value>();
        List<Value> view = owner.filteredMaskedSortedStates(
                v -> (v.serial() & 3) != 0, REQUIRED, FORBIDDEN, ORDER);
        var members = new ArrayList<Member>();
        var random = new Random(seed);
        int serial = 0;
        int slotReuse = 0;
        var seenPhysicalSlots = new HashSet<Integer>();
        for (int step = 0; step < 1200; step++) {
            int action = members.isEmpty() ? 0 : random.nextInt(6);
            Member member = members.isEmpty() ? null : members.get(random.nextInt(members.size()));
            switch (action) {
                case 0, 1 -> {
                    Value value = new Value(random.nextInt(5), serial++);
                    long handle = owner.append(value);
                    if (!seenPhysicalSlots.add((int) handle)) slotReuse++;
                    members.add(new Member(handle, value));
                }
                case 2 -> {
                    owner.retain(member.handle);
                    member.leases++;
                }
                case 3 -> {
                    if (member.leases > 0) {
                        owner.release(member.handle);
                        member.leases--;
                    }
                }
                case 4 -> {
                    Value value = new Value(random.nextInt(5), serial++);
                    boolean accepted = owner.replace(member.handle, value);
                    check(accepted == (member.leases == 0), "leased value cannot be replaced");
                    if (accepted) member.value = value;
                }
                case 5 -> {
                    boolean accepted = owner.remove(member.handle);
                    check(accepted == (member.leases == 0), "leased slot cannot be removed");
                    if (accepted) members.remove(member);
                }
                default -> throw new AssertionError(action);
            }
            List<Value> expected = oracle(members);
            sameElements(expected, view);
            if ((step & 31) == 0) {
                int from = expected.size() / 3;
                List<Value> range = view.subList(from, expected.size()).subList(0, expected.size() - from);
                Spliterator<Value> tail = range.spliterator();
                Spliterator<Value> prefix = tail.trySplit();
                var values = new ArrayList<Value>();
                if (prefix != null) prefix.forEachRemaining(values::add);
                tail.forEachRemaining(values::add);
                sameElements(expected.subList(from, expected.size()), values);
            }
        }
        check(slotReuse > 0, "model exercises actual physical slot reuse");
    }

    private static void failedRefresh() {
        var owner = new IndexedArray<Value>();
        Value first = new Value(2, 1);
        Value second = new Value(1, 2);
        long h1 = owner.append(first);
        owner.retain(h1);
        boolean[] refuse = {false};
        RuntimeException failure = new IllegalStateException("predicate failure");
        List<Value> view = owner.filteredMaskedSortedStates(v -> {
            if (refuse[0] && v == second) throw failure;
            return true;
        }, REQUIRED, FORBIDDEN, ORDER);
        sameElements(List.of(first), view);
        var oldIterator = view.iterator();
        var oldRange = view.subList(0, 1);
        long h2 = owner.append(second);
        owner.retain(h2);
        refuse[0] = true;
        try {
            view.size();
            throw new AssertionError("predicate failure was swallowed");
        } catch (RuntimeException problem) {
            check(problem == failure, "callback failure identity");
        }
        stale(oldIterator::hasNext);
        stale(oldRange::size);
        refuse[0] = false;
        sameElements(List.of(second, first), view);
        stale(oldIterator::next);
        stale(oldRange::size);
    }

    public static void main(String[] args) {
        for (long seed : new long[] {17, 2309, 20261206}) modelRun(seed);
        failedRefresh();
        System.out.println("PASS IndexedMaskedSortedArrayOracleTest checks=" + checks);
    }
}
