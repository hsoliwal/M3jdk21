/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors.
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Preserve live and snapshot semantics across Java 21 checked,
 *          synchronized, unmodifiable and bounded navigable views
 * @run main M3FilteredSortedWrapperLayerContractTest
 */

import java.util.ArrayList;
import java.util.CollectionViews;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.Set;
import java.util.Spliterator;
import java.util.TreeMap;
import java.util.TreeSet;

/** Contract oracle for future filtered/sorted wrapper and array-mask convergence. */
public final class M3FilteredSortedWrapperLayerContractTest {
    private static int checks;

    private M3FilteredSortedWrapperLayerContractTest() { }

    public static void main(String[] args) {
        navigableSetLayers();
        navigableMapLayers();
        checkedTypeRejection();
        filteredLiveAndDetachedSnapshot();
        System.out.println("M3_FILTERED_SORTED_WRAPPER_LAYER_PASS checks=" + checks);
    }

    private static void navigableSetLayers() {
        Comparator<String> order = String.CASE_INSENSITIVE_ORDER;
        TreeSet<String> owner = new TreeSet<>(order);
        owner.addAll(List.of("ALPHA", "bravo", "CHARLIE", "delta"));
        NavigableSet<String> checked = Collections.checkedNavigableSet(owner, String.class);
        NavigableSet<String> synchronizedSet = Collections.synchronizedNavigableSet(checked);
        NavigableSet<String> readonly = Collections.unmodifiableNavigableSet(synchronizedSet);

        check(readonly.contains("alpha"), "comparator-equivalent lookup");
        check(readonly.first().equals("ALPHA"), "stored representative retained");
        check(readonly.floor("cHaRlIe").equals("CHARLIE"), "floor comparator order");
        check(readonly.higher("BRAVO").equals("CHARLIE"), "strict higher");
        check(readonly.comparator() == order, "comparator identity preserved");

        NavigableSet<String> bounded = readonly.subSet("bravo", true, "delta", false);
        check(new ArrayList<>(bounded).equals(List.of("bravo", "CHARLIE")),
                "bounded sorted encounter order");
        check(new ArrayList<>(bounded.descendingSet()).equals(List.of("CHARLIE", "bravo")),
                "nested descending order");
        expect(UnsupportedOperationException.class, () -> bounded.remove("BRAVO"));
        expect(UnsupportedOperationException.class, bounded::pollLast);
        expect(UnsupportedOperationException.class, () -> bounded.add("CYPRESS"));
        check(owner.contains("BRAVO"), "refused mutation preserves owner");

        owner.add("CYPRESS");
        check(bounded.contains("cypress"), "bounded view reflects owner insert");
        check(new ArrayList<>(bounded).equals(List.of("bravo", "CHARLIE", "CYPRESS")),
                "bounded view stays live");
        Spliterator<String> split = bounded.spliterator();
        check(split.hasCharacteristics(Spliterator.SORTED), "sorted spliterator bit");
        check(split.getComparator() == order, "spliterator comparator preserved");
        owner.remove("bravo");
        check(!bounded.contains("BRAVO"), "owner removal is observed");
    }

    private static void navigableMapLayers() {
        Comparator<String> order = String.CASE_INSENSITIVE_ORDER;
        TreeMap<String, Integer> owner = new TreeMap<>(order);
        owner.put("ALPHA", 1);
        owner.put("bravo", 2);
        owner.put("CHARLIE", 3);
        owner.put("delta", 4);
        NavigableMap<String, Integer> checked =
                Collections.checkedNavigableMap(owner, String.class, Integer.class);
        NavigableMap<String, Integer> synced = Collections.synchronizedNavigableMap(checked);
        NavigableMap<String, Integer> readonly = Collections.unmodifiableNavigableMap(synced);

        check(readonly.get("alpha") == 1, "comparator-equivalent map key");
        check(readonly.ceilingKey("bravo").equals("bravo"), "inclusive ceiling");
        check(readonly.higherKey("BRAVO").equals("CHARLIE"), "strict map higher");
        check(readonly.firstEntry().getKey().equals("ALPHA"), "retained map key representative");
        check(readonly.comparator() == order, "map comparator identity");
        expect(UnsupportedOperationException.class,
                () -> readonly.firstEntry().setValue(99));
        expect(UnsupportedOperationException.class, readonly::pollFirstEntry);
        expect(UnsupportedOperationException.class, () -> readonly.put("new", 9));
        check(owner.size() == 4 && owner.get("ALPHA") == 1,
                "refused map writes preserve owner");

        NavigableMap<String, Integer> bounded =
                readonly.subMap("bravo", true, "delta", false);
        check(new ArrayList<>(bounded.keySet()).equals(List.of("bravo", "CHARLIE")),
                "bounded map order");
        check(new ArrayList<>(bounded.descendingKeySet()).equals(List.of("CHARLIE", "bravo")),
                "reverse bounded map order");
        owner.put("CYPRESS", 6);
        check(bounded.containsKey("cypress"), "bounded map remains live");
        expect(UnsupportedOperationException.class, () -> bounded.remove("cypress"));
        owner.remove("bravo");
        check(!bounded.containsKey("BRAVO"), "map backing removal is visible");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void checkedTypeRejection() {
        TreeSet<String> ownerSet = new TreeSet<>();
        NavigableSet<String> checkedSet = Collections.checkedNavigableSet(ownerSet, String.class);
        NavigableSet rawSet = checkedSet;
        expect(ClassCastException.class, () -> rawSet.add(5));
        check(ownerSet.isEmpty(), "checked set rejects before mutation");

        TreeMap<String, Integer> ownerMap = new TreeMap<>();
        NavigableMap<String, Integer> checkedMap =
                Collections.checkedNavigableMap(ownerMap, String.class, Integer.class);
        NavigableMap rawMap = checkedMap;
        expect(ClassCastException.class, () -> rawMap.put("one", "invalid"));
        check(ownerMap.isEmpty(), "checked map rejects before mutation");
    }


    private record Ranked(String name, int rank, boolean visible) { }

    private static void filteredLiveAndDetachedSnapshot() {
        var alpha = new Ranked("ALPHA", 0, true);
        var bravo = new Ranked("bravo", 1, true);
        var hidden = new Ranked("CHARLIE", 0, false);
        var delta = new Ranked("delta", 1, true);
        var echo = new Ranked("ECHO", 2, true);
        var hotel = new Ranked("hotel", 0, true);
        var order = Comparator.comparing(Ranked::name, String.CASE_INSENSITIVE_ORDER);
        var rank = Comparator.comparingInt(Ranked::rank);
        var owner = new TreeSet<>(order);
        owner.addAll(List.of(alpha, bravo, hidden, delta, echo, hotel));
        var checked = Collections.checkedNavigableSet(owner, Ranked.class);
        var readonly = Collections.unmodifiableNavigableSet(Collections.synchronizedNavigableSet(checked));
        var descending = readonly.subSet(alpha, false, hotel, false).descendingSet();
        var live = CollectionViews.filtered(descending, Ranked::visible);

        var visits = new ArrayList<Ranked>();
        List<Ranked> snapshot = CollectionViews.filteredSortedSnapshot(descending, element -> {
            visits.add(element);
            return element.visible();
        }, rank);
        check(visits.equals(List.of(echo, delta, hidden, bravo)),
                "snapshot filters the bounded descending encounter order once");
        check(new ArrayList<>(live).equals(List.of(echo, delta, bravo)),
                "live filter keeps backing order rather than snapshot sort order");
        check(snapshot.equals(List.of(delta, bravo, echo)),
                "detached sort preserves descending encounter order for equal ranks");
        check(snapshot.get(0) == delta && snapshot.get(1) == bravo && snapshot.get(2) == echo,
                "snapshot retains the selected reference identities");
        expect(UnsupportedOperationException.class, () -> snapshot.add(alpha));
        expect(UnsupportedOperationException.class, live::pollFirst);
        check(owner.equals(Set.of(alpha, bravo, hidden, delta, echo, hotel)),
                "read-only boundaries preserve the backing owner");

        visits.clear();
        var failure = new IllegalStateException("predicate failure marker");
        try {
            CollectionViews.filteredSortedSnapshot(descending, element -> {
                visits.add(element);
                if (element == hidden) throw failure;
                return element.visible();
            }, rank);
            throw new AssertionError("snapshot must propagate the predicate failure");
        } catch (IllegalStateException caught) {
            check(caught == failure, "snapshot propagates the original predicate failure");
        }
        check(visits.equals(List.of(echo, delta, hidden)),
                "snapshot does not visit elements after the predicate failure");
        check(owner.equals(Set.of(alpha, bravo, hidden, delta, echo, hotel)),
                "failed snapshot leaves backing membership unchanged");

        var cypress = new Ranked("CYPRESS", 0, true);
        var zulu = new Ranked("zulu", -1, true);
        owner.remove(delta);
        owner.add(cypress);
        owner.add(zulu);
        check(new ArrayList<>(live).equals(List.of(echo, cypress, bravo)),
                "live filter observes owner changes within the original bounds");
        check(snapshot.equals(List.of(delta, bravo, echo)),
                "earlier snapshot ignores later backing changes");
        check(CollectionViews.filteredSortedSnapshot(descending, Ranked::visible, rank)
                .equals(List.of(cypress, bravo, echo)),
                "new snapshot sees the updated owner within the original bounds");
    }

    private static void expect(Class<? extends Throwable> failureType, Runnable action) {
        checks++;
        try {
            action.run();
        } catch (Throwable failure) {
            if (failureType.isInstance(failure)) return;
            throw new AssertionError("wrong failure type: " + failure, failure);
        }
        throw new AssertionError("expected " + failureType.getName());
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
