/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Filtered entry membership agrees with a linear oracle and keeps its comparator demand
 * @modules jdk.m3.collections
 * @compile --patch-module jdk.m3.collections=${test.src} FilteredEntryMembershipOracleTest.java
 * @run main/othervm --patch-module jdk.m3.collections=${test.classes}
 *          jdk.m3.collections.FilteredEntryMembershipOracleTest
 * @run main/othervm -Xint --patch-module jdk.m3.collections=${test.classes}
 *          jdk.m3.collections.FilteredEntryMembershipOracleTest
 */

package jdk.m3.collections;

import java.util.AbstractMap.SimpleImmutableEntry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

/**
 * Entry-membership oracles of the filtered sorted-edges contract of #2115 (blob de7a1b1e87a,
 * lines 173-242 and 288-345) that the current contract does not hold: a linear oracle that finds
 * the owner's stored representative without a second TreeMap, and the exact owner comparator
 * demand of one membership query. The current contract keeps its own TreeMap oracle and its
 * comparison bound.
 */
public final class FilteredEntryMembershipOracleTest {
    private static long checks;

    private FilteredEntryMembershipOracleTest() { }

    private static void equal(Object expected, Object actual, String message) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(message + ": expected=" + expected + ", actual=" + actual);
        }
    }

    private static void require(boolean accepted, String message) {
        equal(true, accepted, message);
    }

    private static Object outcome(Supplier<?> operation) {
        try {
            return operation.get();
        } catch (RuntimeException failure) {
            return failure.getClass();
        }
    }

    /** Linear independent oracle: owner admission, then the comparator-matched stored entry. */
    private static boolean expectedEntryMembership(SortedMap<String, String> source,
            BiPredicate<String, String> visible, Object candidate) {
        if (!(candidate instanceof Map.Entry<?, ?> probe)) return false;
        Object query = probe.getKey();
        // Preserve the source's null/type/comparator exception contract even when every
        // stored mapping is filtered out; an empty copied map has a different admission path.
        if (!source.containsKey(query)) return false;
        String key = (String) query;
        Comparator<? super String> order = source.comparator();
        for (Map.Entry<String, String> stored : source.entrySet()) {
            boolean sameKey = order == null ? Objects.equals(key, stored.getKey())
                    : order.compare(key, stored.getKey()) == 0;
            if (sameKey) {
                return visible.test(stored.getKey(), stored.getValue())
                        && Objects.equals(stored.getValue(), probe.getValue());
            }
        }
        throw new AssertionError("owner admitted a key without a stored representative");
    }

    private static void checkEntries(SortedMap<String, String> source,
            BiPredicate<String, String> visible) {
        SortedMap<String, String> expected = new TreeMap<>(source.comparator());
        source.forEach((key, value) -> { if (visible.test(key, value)) expected.put(key, value); });
        SortedMap<String, String> actual = source instanceof NavigableMap<String, String> navigable
                ? FilteredViews.filterEntries(navigable, visible)
                : FilteredViews.filterEntries(source, visible);
        List<String> keys = Arrays.asList(null, "a", "A", "z", "bb", "BB", "zz", "aaa",
                "AAA", "zzz", "bbbb", "BBBB", "zzzz", "aaaaa", "AAAAA", "zzzzz", "missing");
        for (String key : keys) {
            for (String value : Arrays.asList(null, "v1", "v2", "v4", "v5", "absent")) {
                Map.Entry<String, String> probe = new SimpleImmutableEntry<>(key, value);
                equal(outcome(() -> expectedEntryMembership(source, visible, probe)),
                        outcome(() -> actual.entrySet().contains(probe)),
                        "entry membership " + probe);
            }
        }
        equal(false, actual.entrySet().contains(null), "null is not an entry");
        equal(false, actual.entrySet().contains("a"), "non-entry membership");
        Map.Entry<Integer, String> incompatible = new SimpleImmutableEntry<>(42, "v1");
        equal(outcome(() -> expectedEntryMembership(source, visible, incompatible)),
                outcome(() -> actual.entrySet().contains(incompatible)),
                "incompatible entry key preserves owner admission");
        equal(new ArrayList<>(expected.entrySet()), new ArrayList<>(actual.entrySet()),
                "entry projection");
    }

    /** Comparator membership, owner admission and stored representatives over five orders. */
    static void entryMembershipMatchesLinearOracle() {
        Comparator<String> length = Comparator.comparingInt(String::length);
        Comparator<String> interior =
                Comparator.comparingInt(key -> key == null ? 5 : key.length() * 2);
        List<Comparator<String>> comparators = List.of(length, String.CASE_INSENSITIVE_ORDER,
                Comparator.nullsFirst(length), Comparator.nullsLast(length), interior);
        List<BiPredicate<String, String>> filters = List.of((key, value) -> true,
                (key, value) -> false, (key, value) -> key == null || key.startsWith("a"),
                (key, value) -> key != null && value == null);
        for (int index = 0; index < comparators.size(); index++) {
            NavigableMap<String, String> source = new TreeMap<>(comparators.get(index));
            source.put("a", "v1"); source.put("bb", "v2"); source.put("aaa", null);
            source.put("bbbb", "v4"); source.put("aaaaa", "v5");
            if (index >= 2) source.put(null, null);
            List<String> ordered = new ArrayList<>(source.keySet());
            NavigableMap<String, String> range = source.subMap(ordered.get(1), true,
                    ordered.get(ordered.size() - 2), true);
            for (SortedMap<String, String> view : List.of(source, source.descendingMap(), range,
                    range.descendingMap(), Collections.unmodifiableSortedMap(source))) {
                for (BiPredicate<String, String> filter : filters) checkEntries(view, filter);
            }
        }
    }

    /** The exact predicate, query-entry and owner comparator trace of one membership query. */
    static void entryCallbackTrace() {
        List<String> trace = new ArrayList<>();
        int[] comparisons = {0};
        Comparator<String> comparator = (left, right) -> {
            comparisons[0]++;
            return Integer.compare(left.length(), right.length());
        };
        NavigableMap<String, String> source = new TreeMap<>(comparator);
        source.put("a", "v1"); source.put("bb", "v2"); source.put("aaa", "v3");
        NavigableMap<String, String> view = FilteredViews.filterEntries(source, (key, value) -> {
            trace.add("predicate:" + key);
            return !key.equals("bb");
        });
        for (String query : Arrays.asList("aaa", "zzz", "zz", "xxxx", null)) {
            trace.clear();
            comparisons[0] = 0;
            Map.Entry<String, String> probe = new SimpleImmutableEntry<>(query, "v3") {
                private static final long serialVersionUID = 1L;
                @Override public String getKey() { trace.add("query-key"); return super.getKey(); }
                @Override public String getValue() {
                    trace.add("query-value");
                    return super.getValue();
                }
                @Override public boolean equals(Object other) {
                    trace.add("equals:" + ((Map.Entry<?, ?>) other).getKey());
                    return super.equals(other);
                }
            };
            boolean admitted = Objects.equals(query, "aaa") || Objects.equals(query, "zzz");
            equal(query == null ? NullPointerException.class : admitted,
                    outcome(() -> view.entrySet().contains(probe)),
                    "entry callback result " + query);
            List<String> expectedTrace = new ArrayList<>(List.of("query-key"));
            if (admitted) expectedTrace.addAll(List.of("predicate:aaa", "query-value"));
            else if (Objects.equals(query, "zz")) expectedTrace.add("predicate:bb");
            equal(expectedTrace, trace,
                    "stored representative and query accessor sequence " + query);
            int expectedComparisons = query == null ? 1 : admitted ? 6 : query.equals("zz") ? 3 : 2;
            equal(expectedComparisons, comparisons[0], "bounded owner comparator demand " + query);
        }
        AssertionError valueFailure = new AssertionError("stored value equality sentinel");
        Object effectfulValue = new Object() {
            @Override public boolean equals(Object other) {
                throw valueFailure;
            }
            @Override public int hashCode() { return 0; }
        };
        NavigableMap<String, Object> values =
                new TreeMap<>(Comparator.comparingInt(String::length));
        values.put("aa", effectfulValue);
        NavigableMap<String, Object> selected =
                FilteredViews.filterEntries(values, (key, value) -> true);
        boolean observedFailure = false;
        try {
            selected.entrySet().contains(new SimpleImmutableEntry<>("zz", new Object()));
        } catch (AssertionError observed) {
            require(observed == valueFailure, "stored value equality exception identity");
            observedFailure = true;
        }
        require(observedFailure, "visible comparator alias evaluates stored value equality");
        NavigableMap<String, Object> hidden =
                FilteredViews.filterEntries(values, (key, value) -> false);
        equal(false, hidden.entrySet().contains(new SimpleImmutableEntry<>("zz", new Object())),
                "rejected representative does not evaluate value equality");
    }

    public static void main(String[] arguments) {
        entryMembershipMatchesLinearOracle();
        entryCallbackTrace();
        System.out.println("PASS filtered entry membership oracle checks=" + checks);
    }
}
