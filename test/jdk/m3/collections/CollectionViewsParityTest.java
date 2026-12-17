/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 *
 * @test
 * @summary Filtered views of jdk.m3.collections.CollectionViews act as java.util.CollectionViews
 * @modules jdk.m3.collections
 * @run main CollectionViewsParityTest
 */

import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Set;
import java.util.SortedSet;
import java.util.Spliterator;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Runs the same operations on both view classes, over every kind of owner and wrapper, and
 * compares the result or exception, the owner afterwards and the view afterwards.
 */
public class CollectionViewsParityTest {

    /** Members, two of them equal but not the same; a trace names each by its place here. */
    static final String[] POOL = {"a", new String("x"), new String("x"), "m", "z", null};
    static final List<Object> PROBES = new ArrayList<>(Arrays.asList(POOL));
    static {
        PROBES.add(new String("z"));
        PROBES.add(42);
        for (int key : new int[] {0, 1, 2}) {
            for (int value : new int[] {1, 2, 5}) {
                PROBES.add(new SimpleEntry<>(POOL[key], POOL[value]));
            }
        }
    }

    interface Filter {
        Collection<Object> of(Collection<Object> owner, Predicate<Object> shown);
    }

    interface Action extends BiFunction<Filter, Collection<Object>, Object> { }

    static final Map<String, Action> ACTIONS = new LinkedHashMap<>();

    public static void main(String[] args) {
        simpleActions();
        for (Object probe : PROBES) probeActions(name(probe), probe);
        int cases = 0;
        List<String> differences = new ArrayList<>();
        for (var owner : owners().entrySet()) {
            for (var wrapper : wrappers().entrySet()) {
                for (int hidden : new int[] {1, 2, 3, -1}) {
                    for (var action : ACTIONS.entrySet()) {
                        if (mayDiffer(owner.getKey(), action.getKey())) continue;
                        Supplier<Collection<Object>> fresh =
                                () -> wrapper.getValue().apply(owner.getValue().get());
                        String expected = trace(java.util.CollectionViews::filtered,
                                fresh, hidden, action.getValue());
                        String actual = trace(jdk.m3.collections.CollectionViews::filtered,
                                fresh, hidden, action.getValue());
                        cases++;
                        if (!expected.equals(actual)) {
                            differences.add(owner.getKey() + ", " + wrapper.getKey() + ", hides "
                                    + hidden + ", " + action.getKey() + ": expected " + expected
                                    + " but was " + actual);
                        }
                    }
                }
            }
        }
        differences.stream().limit(40).forEach(System.out::println);
        System.out.println(cases + " cases, " + differences.size() + " differences");
        if (!differences.isEmpty()) throw new AssertionError("the two classes have drifted");
    }

    /**
     * When the condition throws, java.util has already removed some members of a copy-on-write
     * sublist one by one; the other class removes all or none. Both are allowed.
     */
    static boolean mayDiffer(String owner, String action) {
        return owner.endsWith(".subList") && action.equals("removeIf failing");
    }

    static String trace(Filter filter, Supplier<Collection<Object>> fresh, int hidden,
            Action action) {
        Collection<Object> owner = fresh.get();
        String hiddenMember = hidden < 0 ? null : POOL[hidden];
        Collection<Object> view = filter.of(owner, member -> hidden < 0
                || (member instanceof Map.Entry<?, ?> e ? e.getValue() : member) != hiddenMember);
        String result;
        try {
            result = name(action.apply(filter, view));
        } catch (RuntimeException e) {
            result = e.getClass().getName();
        }
        return result + ", owner " + name(owner) + ", view " + name(view);
    }

    static String name(Object value) {
        for (int i = 0; i < POOL.length; i++) if (POOL[i] == value) return value + "#" + i;
        if (value instanceof Map.Entry<?, ?> e) return name(e.getKey()) + "=" + name(e.getValue());
        if (value instanceof Object[] array) return "array" + name(Arrays.asList(array));
        if (!(value instanceof Collection<?> members)) return String.valueOf(value);
        StringJoiner names = new StringJoiner(" ", "[", "]");
        for (Object member : members) names.add(name(member));
        return names.toString();
    }

    static Map<String, Supplier<Collection<Object>>> owners() {
        Map<String, Supplier<Collection<Object>>> owners = new LinkedHashMap<>();
        owners.put("ArrayList", () -> filled(new ArrayList<>()));
        owners.put("LinkedList", () -> filled(new LinkedList<>()));
        owners.put("Arrays.asList", () -> Arrays.asList((Object[]) POOL.clone()));
        owners.put("List.of", () -> List.of(POOL[0], POOL[1], POOL[2], POOL[4]));
        owners.put("Set.of", () -> Set.of(POOL[1]));
        owners.put("CopyOnWriteArrayList", () -> filled(new CopyOnWriteArrayList<>()));
        owners.put("CopyOnWriteArraySet", () -> filled(new CopyOnWriteArraySet<>()));
        owners.put("CopyOnWriteArrayList subclass",
                () -> filled(new CopyOnWriteArrayList<>() { }));
        owners.put("CopyOnWriteArrayList.subList",
                () -> filled(new CopyOnWriteArrayList<>()).subList(0, 5));
        owners.put("CopyOnWriteArrayList.reversed",
                () -> filled(new CopyOnWriteArrayList<>()).reversed());
        owners.put("ArrayDeque", () -> filled(new ArrayDeque<>()));
        owners.put("ConcurrentLinkedQueue", () -> filled(new ConcurrentLinkedQueue<>()));
        owners.put("HashSet", () -> filled(new HashSet<>()));
        owners.put("LinkedHashSet", () -> filled(new LinkedHashSet<>()));
        owners.put("TreeSet", () -> filled(new TreeSet<>()));
        owners.put("TreeSet, reversed",
                () -> filled(new TreeSet<Object>(Collections.reverseOrder())));
        owners.put("ConcurrentSkipListSet", () -> filled(new ConcurrentSkipListSet<>()));
        owners.put("identity set",
                () -> filled(Collections.newSetFromMap(new IdentityHashMap<>())));
        mapOwners(owners, "IdentityHashMap", IdentityHashMap::new);
        mapOwners(owners, "HashMap", HashMap::new);
        mapOwners(owners, "TreeMap", TreeMap::new);
        mapOwners(owners, "ConcurrentHashMap", ConcurrentHashMap::new);
        return owners;
    }

    @SuppressWarnings("unchecked")
    static void mapOwners(Map<String, Supplier<Collection<Object>>> owners, String name,
            Supplier<Map<Object, Object>> maps) {
        owners.put(name + ".keySet", () -> filledMap(maps.get()).keySet());
        owners.put(name + ".values", () -> filledMap(maps.get()).values());
        owners.put(name + ".entrySet",
                () -> (Collection<Object>) (Collection<?>) filledMap(maps.get()).entrySet());
    }

    static <C extends Collection<Object>> C filled(C owner) {
        for (String member : POOL) {
            if (member != null || takesNull(owner)) owner.add(member);
        }
        return owner;
    }

    static Map<Object, Object> filledMap(Map<Object, Object> map) {
        for (String member : POOL) {
            if (member != null || map instanceof HashMap || map instanceof IdentityHashMap) {
                map.put(member, member);
            }
        }
        return map;
    }

    static boolean takesNull(Collection<?> owner) {
        return !(owner instanceof SortedSet || owner instanceof ArrayDeque
                || owner instanceof ConcurrentLinkedQueue);
    }

    static Map<String, Function<Collection<Object>, Collection<Object>>> wrappers() {
        Map<String, Function<Collection<Object>, Collection<Object>>> wrappers =
                new LinkedHashMap<>();
        wrappers.put("plain", owner -> owner);
        wrappers.put("unmodifiable", owner -> switch (owner) {
            case NavigableSet<Object> set -> Collections.unmodifiableNavigableSet(set);
            case Set<Object> set -> Collections.unmodifiableSet(set);
            case List<Object> list -> Collections.unmodifiableList(list);
            default -> Collections.unmodifiableCollection(owner);
        });
        wrappers.put("synchronized", owner -> switch (owner) {
            case NavigableSet<Object> set -> Collections.synchronizedNavigableSet(set);
            case Set<Object> set -> Collections.synchronizedSet(set);
            case List<Object> list -> Collections.synchronizedList(list);
            default -> Collections.synchronizedCollection(owner);
        });
        wrappers.put("checked", owner -> switch (owner) {
            case NavigableSet<Object> set -> Collections.checkedNavigableSet(set, Object.class);
            case Set<Object> set -> Collections.checkedSet(set, Object.class);
            case List<Object> list -> Collections.checkedList(list, Object.class);
            default -> Collections.checkedCollection(owner, Object.class);
        });
        return wrappers;
    }

    static void act(String name, Function<Collection<Object>, Object> action) {
        ACTIONS.put(name, (filter, view) -> action.apply(view));
    }

    static void simpleActions() {
        act("size", Collection::size);
        act("isEmpty", Collection::isEmpty);
        act("toString", Object::toString);
        act("hashCode", view -> view instanceof Set ? view.hashCode() : "by reference");
        act("equals copy", view -> view.equals(new HashSet<>(view)));
        act("equals list", view -> view.equals(new ArrayList<>(view)));
        act("copy equals", view -> new HashSet<>(view).equals(view));
        act("toArray", Collection::toArray);
        act("toArray short", view -> view.toArray(new Object[0]));
        act("toArray long", view -> view.toArray(new Object[9]));
        act("toArray function", view -> view.toArray(Object[]::new));
        act("toArray strings", view -> view.toArray(new Integer[0]));
        act("stream", view -> view.stream().toList().toArray());
        act("parallel stream", view -> view.parallelStream().count());
        act("forEach", view -> {
            List<Object> seen = new ArrayList<>();
            view.forEach(seen::add);
            return seen;
        });
        act("iterator past the end", view -> {
            Iterator<Object> members = view.iterator();
            while (members.hasNext() && members.hasNext()) members.next();
            return members.next();
        });
        act("iterator remove", view -> {
            Iterator<Object> members = view.iterator();
            members.next();
            members.remove();
            return "removed";
        });
        act("spliterator", view -> {
            Spliterator<Object> members = view.spliterator();
            List<Object> seen = new ArrayList<>();
            seen.add(members.characteristics());
            seen.add(members.getExactSizeIfKnown());
            members.tryAdvance(seen::add);
            members.forEachRemaining(seen::add);
            seen.add(members.tryAdvance(seen::add));
            return seen;
        });
        act("clear", view -> {
            view.clear();
            return "cleared";
        });
        act("removeIf all", view -> view.removeIf(member -> true));
        act("removeIf none", view -> view.removeIf(member -> false));
        act("removeIf failing", view -> view.removeIf(member -> {
            if ("z".equals(member)) throw new IllegalStateException();
            return true;
        }));
        act("removeAll of a list", view -> view.removeAll(Arrays.asList(POOL[1], "a")));
        act("removeAll of a set", view -> view.removeAll(Set.of(POOL[2], "m")));
        act("removeAll of itself", view -> view.removeAll(view));
        act("removeAll of null", view -> view.removeAll(null));
        act("retainAll of a list", view -> view.retainAll(Arrays.asList(POOL[2], "z")));
        act("retainAll of nothing", view -> view.retainAll(List.of()));
        act("retainAll of itself", view -> view.retainAll(view));
        act("containsAll of itself", view -> view.containsAll(view));
        act("addAll", view -> view.addAll(List.of("a", "b", "c")));
        act("addAll of hidden", view -> view.addAll(Arrays.asList("b", POOL[1], POOL[2])));
        act("first", view -> ((SortedSet<Object>) view).first());
        act("last", view -> ((SortedSet<Object>) view).last());
        act("comparator", view -> ((SortedSet<Object>) view).comparator() == null);
        act("pollFirst", view -> ((NavigableSet<Object>) view).pollFirst());
        act("pollLast", view -> ((NavigableSet<Object>) view).pollLast());
        act("descendingSet", view -> ((NavigableSet<Object>) view).descendingSet());
        act("subSet", view -> ((SortedSet<Object>) view).subSet("b", "y"));
        act("subSet backwards", view -> ((SortedSet<Object>) view).subSet("y", "b"));
        act("closed subSet",
                view -> ((NavigableSet<Object>) view).subSet("a", true, "x", true));
        act("add outside subSet",
                view -> ((SortedSet<Object>) view).subSet("b", "y").add("zz"));
        ACTIONS.put("nested size", (filter, view) -> filter.of(view, "m"::equals).size());
        ACTIONS.put("nested clear", (filter, view) -> {
            filter.of(view, "x"::equals).clear();
            return "cleared";
        });
    }

    static void probeActions(String name, Object probe) {
        act("contains " + name, view -> view.contains(probe));
        act("remove " + name, view -> view.remove(probe));
        act("add " + name, view -> view.add(probe));
        act("containsAll " + name, view -> view.containsAll(Arrays.asList(probe, probe)));
        act("removeAll " + name, view -> view.removeAll(Arrays.asList(probe, null)));
        act("retainAll " + name, view -> view.retainAll(Collections.singleton(probe)));
        act("floor " + name, view -> ((NavigableSet<Object>) view).floor(probe));
        act("higher " + name, view -> ((NavigableSet<Object>) view).higher(probe));
        act("headSet " + name, view -> ((SortedSet<Object>) view).headSet(probe));
        act("tailSet " + name, view -> ((SortedSet<Object>) view).tailSet(probe));
        ACTIONS.put("nested contains " + name,
                (filter, view) -> filter.of(view, member -> member != null).contains(probe));
        ACTIONS.put("nested remove " + name,
                (filter, view) -> filter.of(view, member -> member != null).remove(probe));
    }
}
