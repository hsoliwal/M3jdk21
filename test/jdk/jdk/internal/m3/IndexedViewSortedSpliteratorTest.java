/*
 * @test
 * @summary Indexed array sorted views retain ordering, comparator and binding through forward and reverse splits
 * @modules java.base/jdk.internal.m3
 * @compile --patch-module java.base=${test.src} IndexedViewSortedSpliteratorTest.java
 * @run main/othervm --patch-module java.base=${test.classes} jdk.internal.m3.IndexedViewSortedSpliteratorTest
 * @run main/othervm -Xint --patch-module java.base=${test.classes} jdk.internal.m3.IndexedViewSortedSpliteratorTest
 * @run main/othervm -XX:TieredStopAtLevel=1 --patch-module java.base=${test.classes} jdk.internal.m3.IndexedViewSortedSpliteratorTest
 * @run main/othervm -XX:-TieredCompilation -Xbatch --patch-module java.base=${test.classes} jdk.internal.m3.IndexedViewSortedSpliteratorTest
 */
/*
 * Copyright (c) 2026 Hitesh Soliwal and contributors.
 * SPDX-License-Identifier: GPL-2.0-only WITH Classpath-exception-2.0
 */
package jdk.internal.m3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.RandomAccess;
import java.util.Spliterator;

public final class IndexedViewSortedSpliteratorTest {
    private record Item(int key, int serial) { }
    private static int checks;

    private static void check(boolean good, String label) {
        checks++;
        if (!good) throw new AssertionError(label + " check=" + checks);
    }
    private static void expect(Class<? extends Throwable> type, Runnable callback, String label) {
        checks++;
        try { callback.run(); }
        catch (Throwable problem) {
            if (type.isInstance(problem)) return;
            throw new AssertionError(label + ": wrong failure", problem);
        }
        throw new AssertionError(label + ": missing failure");
    }
    private static <E> List<E> drain(Spliterator<E> cursor) {
        ArrayList<E> out = new ArrayList<>();
        cursor.forEachRemaining(out::add);
        return out;
    }
    private static <E> void sorted(Spliterator<E> cursor, Comparator<? super E> comparator) {
        check(cursor.hasCharacteristics(Spliterator.SORTED | Spliterator.ORDERED
                | Spliterator.SIZED | Spliterator.SUBSIZED), "sorted metadata");
        check(!cursor.hasCharacteristics(Spliterator.DISTINCT), "not distinct");
        check(cursor.getComparator() == comparator, "original comparator identity");
    }

    private static void reversedViews() {
        IndexedArray<Item> owner = new IndexedArray<>();
        Item a = new Item(2, 0), b = new Item(1, 1);
        Item c = new Item(2, 2), d = new Item(3, 3), late = new Item(4, 4);
        long ha = owner.append(a);
        owner.append(b);
        owner.append(c);
        owner.append(d);
        int[] predicates = {0};
        List<Item> root = owner.filteredSorted(x -> {
            predicates[0]++;
            return x.key() >= 2;
        }, Comparator.comparingInt(Item::key));
        List<Item> reversed = root.reversed();
        check(reversed.reversed() == root && reversed instanceof RandomAccess,
                "root reversal identity and access marker");
        Spliterator<Item> suffix = reversed.spliterator();
        check(suffix.characteristics() == (Spliterator.ORDERED | Spliterator.SIZED
                | Spliterator.SUBSIZED), "reverse wrapper retains its original metadata");
        try {
            suffix.getComparator();
            throw new AssertionError("reverse cursor unexpectedly exposes a comparator");
        } catch (IllegalStateException problem) {
            check(problem.getMessage() == null, "original reverse comparator refusal");
        }
        check(predicates[0] == 0, "creating and inspecting reverse cursor does not bind");
        owner.append(late);
        Spliterator<Item> prefix = suffix.trySplit();
        check(prefix != null, "reverse split exists");
        check(prefix.estimateSize() + suffix.estimateSize() == 4, "late-bound reverse size");
        check(predicates[0] == 5, "split reuses exactly one filtered directory");

        List<Item> result = drain(prefix);
        result.addAll(drain(suffix));
        check(result.equals(List.of(late, d, c, a)), "reverse prefix and suffix preserve ties");
        List<Item> range = root.subList(1, 4);
        check(range.reversed().reversed() == range, "reverse range identity");
        List<Item> nested = reversed.subList(1, 4).subList(1, 3);
        check(drain(nested.spliterator()).equals(List.of(c, a)), "nested reverse range");
        check(drain(range.reversed().spliterator()).equals(List.of(late, d, c)),
                "bounded forward range reversed");
        check(!reversed.addAll(List.of()) && !reversed.removeIf(x -> false),
                "read-only reverse no-op mutators");
        expect(UnsupportedOperationException.class, () -> reversed.set(0, a),
                "reverse write refused");
        expect(IndexOutOfBoundsException.class, () -> reversed.subList(2, 1),
                "reverse subList exception unchanged");
        Spliterator<Item> empty = reversed.subList(2, 2).spliterator();
        check(empty.estimateSize() == 0 && empty.trySplit() == null, "empty reverse split");
        check(!empty.tryAdvance(v -> { throw new AssertionError("empty callback"); }),
                "empty reverse traversal");

        Spliterator<Item> staleSuffix = reversed.spliterator();
        Spliterator<Item> stalePrefix = staleSuffix.trySplit();
        Spliterator<Item> staleNested = nested.spliterator();
        owner.append(new Item(5, 5));
        expect(ConcurrentModificationException.class,
                () -> stalePrefix.tryAdvance(x -> { throw new AssertionError("stale prefix delivered " + x); }),
                "reverse split prefix fails before callback");
        expect(ConcurrentModificationException.class, staleSuffix::estimateSize,
                "reverse suffix checks its epoch");
        expect(ConcurrentModificationException.class, staleNested::trySplit,
                "nested reverse range checks its epoch");

        owner.retain(ha);
        long hb = owner.append(new Item(2, 6));
        owner.retain(hb);
        List<Item> mask = owner.maskedSortedStates(IndexedArray.LIVE | IndexedArray.LEASED,
                0, Comparator.comparingInt(Item::key)).reversed();
        Spliterator<Item> maskedPrefix = mask.spliterator().trySplit();
        owner.release(ha);
        expect(ConcurrentModificationException.class, maskedPrefix::estimateSize,
                "reverse masked split checks state epoch");
    }

    public static void main(String[] ignored) {
        IndexedArray<Item> owner = new IndexedArray<>();
        Item a = new Item(2, 0), b = new Item(1, 1), c = new Item(2, 2), d = new Item(3, 3);
        long ha = owner.append(a);
        owner.append(b);
        long hc = owner.append(c);
        owner.append(d);
        Comparator<Item> comparator = Comparator.comparingInt(Item::key);
        List<Item> view = owner.sorted(comparator);
        Spliterator<Item> suffix = view.spliterator();
        sorted(suffix, comparator);
        Spliterator<Item> prefix = suffix.trySplit();
        check(prefix != null, "split exists");
        sorted(prefix, comparator);
        List<Item> values = drain(prefix);
        values.addAll(drain(suffix));
        check(values.equals(List.of(b, a, c, d)), "stable order after split");
        Spliterator<Item> nested = view.subList(1, 4).subList(0, 2).spliterator();
        sorted(nested, comparator);
        check(drain(nested).equals(List.of(a, c)), "stable range");
        Spliterator<Item> predicate = owner.filteredSorted(x -> x.key() >= 2,
                comparator).spliterator();
        sorted(predicate, comparator);
        check(drain(predicate).equals(List.of(a, c, d)), "filtered sorted");

        Spliterator<Item> unsorted = owner.filtered(x -> true).spliterator();
        check(!unsorted.hasCharacteristics(Spliterator.SORTED), "unsorted not sorted");
        expect(IllegalStateException.class, unsorted::getComparator, "unsorted comparator");
        owner.retain(ha);
        owner.retain(hc);
        int required = IndexedArray.LIVE | IndexedArray.LEASED;
        Spliterator<Item> masked = owner.maskedSortedStates(required,
                IndexedArray.SHARED, comparator).spliterator();
        sorted(masked, comparator);
        check(drain(masked).equals(List.of(a, c)), "masked sorted");
        Spliterator<Item> plainMask = owner.maskedStates(required, 0).spliterator();
        check(!plainMask.hasCharacteristics(Spliterator.SORTED), "mask not sorted");
        expect(IllegalStateException.class, plainMask::getComparator, "mask comparator");
        Spliterator<Item> boundState = owner.maskedSortedStates(required, 0,
                comparator).spliterator();
        check(boundState.estimateSize() == 2, "state bind");
        owner.release(ha);
        expect(ConcurrentModificationException.class,
                () -> boundState.tryAdvance(v -> { }), "state fail-fast");
        Spliterator<Item> boundValues = owner.sorted(comparator).spliterator();
        check(boundValues.estimateSize() == 4, "value bind");
        owner.append(new Item(0, 4));
        expect(ConcurrentModificationException.class, boundValues::trySplit,
                "structural fail-fast");
        reversedViews();
        System.out.println("IndexedViewSortedSpliteratorTest PASS checks=" + checks);
    }

    private IndexedViewSortedSpliteratorTest() { }
}
