// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.internal.m3.collections;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.ListIterator;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;

/** Executable JDK21 differential oracle for ListIterator.set vs List.set. */
public final class FilteredListsOwnerSetContract {
    private FilteredListsOwnerSetContract() { }
    private record Item(int key, boolean visible) {
        @Override public boolean equals(Object other) {
            return other instanceof Item item && item.key == key;
        }
        @Override public int hashCode() { return key; }
    }
    private static long checks;
    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError("check=" + checks + " " + message);
    }
    /** Supports iterator replacement but rejects indexed replacement. */
    private static final class IteratorSetOnlyList<E> extends AbstractList<E> {
        private final ArrayList<E> values = new ArrayList<>();
        private int iteratorRequests;
        @Override public E get(int i) { return values.get(i); }
        @Override public int size() { return values.size(); }
        @Override public boolean add(E value) { return values.add(value); }
        @Override public E set(int i, E value) { throw new UnsupportedOperationException("index set unsupported"); }
        @Override public ListIterator<E> listIterator(int i) {
            iteratorRequests++;
            return values.listIterator(i);
        }
    }
    private static List<Item> make(int variant, List<Item> source) {
        return switch(variant) {
            case 0 -> new ArrayList<>(source);
            case 1 -> new LinkedList<>(source);
            case 2 -> new CopyOnWriteArrayList<>(source);
            default -> {
                IteratorSetOnlyList<Item> value = new IteratorSetOnlyList<>();
                value.addAll(source);
                yield value;
            }
        };
    }
    private static void exactCase() {
        Item hidden = new Item(11,false), selected = new Item(11,true), tail = new Item(9,true);
        for(int variant=0;variant<4;variant++) {
            List<Item> owner=make(variant,Arrays.asList(hidden,selected,tail));
            List<Item> view=FilteredLists.filtered(owner,Item::visible);
            Item updated=new Item(12,true);
            check(view.set(0,updated)==selected,"return selected reference");
            check(owner.get(0)==hidden && owner.get(1)==updated && owner.get(2)==tail,"physical slot");
            Item replacement=new Item(14,true);
            ListIterator<Item> cursor=view.listIterator(0);
            check(cursor.hasNext(),"has next");
            check(cursor.next()==updated,"cursor delivered");
            check(cursor.hasNext(),"lookahead");
            cursor.set(replacement);
            check(owner.get(1)==replacement && owner.get(0)==hidden,"cursor set after lookahead");
            Item again=new Item(16,true);
            cursor.set(again);
            check(owner.get(1)==again,"repeated set");
            try {cursor.set(new Item(17,false));throw new AssertionError("rejected visible predicate");}
            catch(IllegalArgumentException expected) {checks++;}
            check(owner.get(1)==again,"predicate refusal does not mutate");
        }
    }
    private static void differential() {
        Random random=new Random(0x51E72026L);
        for(int iteration=0;iteration<3000;iteration++) {
            ArrayList<Item> source=new ArrayList<>();
            int len=2+random.nextInt(24);
            for(int i=0;i<len;i++) source.add(new Item(random.nextInt(9),random.nextBoolean()));
            if(source.stream().noneMatch(Item::visible)) source.set(len/2,new Item(19,true));
            int visible=0;
            for(Item e:source) if(e.visible())visible++;
            int selected=random.nextInt(visible);
            int physical=-1;
            for(int i=0,n=0;i<len;i++) if(source.get(i).visible() && n++==selected){physical=i;break;}
            Item old=source.get(physical),replacement=new Item(100+iteration,true);
            for(int variant=0;variant<4;variant++) {
                List<Item> owner=make(variant,source),view=FilteredLists.filtered(owner,Item::visible);
                check(view.set(selected,replacement)==old,"differential prior reference");
                for(int i=0;i<len;i++)check(owner.get(i)==(i==physical?replacement:source.get(i)),"preserved slot identity");
                Item second=new Item(200+iteration,true);
                ListIterator<Item> cursor=view.listIterator(selected);
                check(cursor.next()==replacement,"iterator selected value");
                cursor.hasNext();
                cursor.set(second);
                for(int i=0;i<len;i++)check(owner.get(i)==(i==physical?second:source.get(i)),"iterator physical slot");
            }
        }
    }
    /** An indexed-write owner whose read cursor is explicitly a snapshot. */
    private static final class IndexedSetOnlyList<E> extends AbstractList<E> {
        private final ArrayList<E> values;
        private int iteratorRequests;
        private int indexQueries;
        private boolean refuseIndexQuery;
        private boolean refuseWrite;
        IndexedSetOnlyList(List<E> source) { values = new ArrayList<>(source); }
        @Override public E get(int index) { return values.get(index); }
        @Override public int size() { return values.size(); }
        @Override public E set(int index, E value) {
            if (refuseWrite) throw new UnsupportedOperationException("indexed write refused");
            return values.set(index, value);
        }
        @Override public ListIterator<E> listIterator(int index) {
            iteratorRequests++;
            ListIterator<E> snapshot = Collections.unmodifiableList(
                    new ArrayList<>(values)).listIterator(index);
            return new ListIterator<>() {
                @Override public boolean hasNext() { return snapshot.hasNext(); }
                @Override public boolean hasPrevious() { return snapshot.hasPrevious(); }
                @Override public E next() { return snapshot.next(); }
                @Override public E previous() { return snapshot.previous(); }
                @Override public int nextIndex() {
                    indexQueries++;
                    if (refuseIndexQuery) throw new AssertionError("unexpected owner index query");
                    return snapshot.nextIndex();
                }
                @Override public int previousIndex() { return snapshot.previousIndex(); }
                @Override public void remove() { snapshot.remove(); }
                @Override public void set(E value) { snapshot.set(value); }
                @Override public void add(E value) { snapshot.add(value); }
            };
        }
    }

    /** An own replacement must survive either direction and cached probes. */
    private static void cursorReplacementReadback() {
        for (int variant = 0; variant < 4; variant++) {
            for (int shape = 0; shape < 4; shape++) {
                for (boolean forward : List.of(false, true)) {
                    for (int probing = 0; probing < 4; probing++) {
                        Item hidden = new Item(7, false);
                        Item first = new Item(7, true);
                        Item middle = new Item(8, false);
                        Item last = new Item(9, true);
                        Item tail = new Item(10, false);
                        List<Item> owner = make(variant, List.of(hidden, first, middle, last, tail));
                        List<Item> scope = shape == 1 ? owner.subList(1, 4) : owner;
                        int[] predicates = {0};
                        List<Item> view = FilteredLists.filtered(scope, item -> {
                            predicates[0]++;
                            return item.visible();
                        });
                        if (shape == 2) view = view.reversed();
                        if (shape == 3) view = FilteredLists.filtered(view, item -> true);
                        Item expected = shape == 2 ? last : first;
                        int physical = shape == 2 ? 3 : 1;
                        ListIterator<Item> cursor = view.listIterator(forward ? 0 : 1);
                        check((forward ? cursor.next() : cursor.previous()) == expected,
                                "independent expected occurrence");
                        if ((probing & 1) != 0) cursor.hasNext();
                        if ((probing & 2) != 0) cursor.hasPrevious();
                        int boundary = cursor.nextIndex();
                        int calls = predicates[0];
                        Item replacement = new Item(20, true);
                        cursor.set(replacement);
                        check(predicates[0] == calls + 1, "one validation predicate on replacement");
                        check(cursor.nextIndex() == boundary, "replacement preserves logical boundary");
                        List<Item> expectedOwner = new ArrayList<>(List.of(hidden, first, middle, last, tail));
                        expectedOwner.set(physical, replacement);
                        for (int i = 0; i < expectedOwner.size(); i++) {
                            check(owner.get(i) == expectedOwner.get(i), "hidden and visible physical identity");
                        }
                        check((forward ? cursor.previous() : cursor.next()) == replacement,
                                "turnaround reads own replacement variant=" + variant + " shape=" + shape);
                        check((forward ? cursor.next() : cursor.previous()) == replacement,
                                "second turnaround reads replacement");
                        Item again = new Item(22, true);
                        calls = predicates[0];
                        cursor.set(again);
                        check(predicates[0] == calls + 1, "one predicate on repeated replacement");
                        check((forward ? cursor.previous() : cursor.next()) == again,
                                "repeated replacement refreshes same occurrence");
                        int unchangedBoundary = cursor.nextIndex();
                        calls = predicates[0];
                        try {
                            cursor.set(new Item(23, false));
                            throw new AssertionError("hidden replacement accepted");
                        } catch (IllegalArgumentException expectedFailure) {
                            checks++;
                        }
                        check(predicates[0] == calls + 1, "one predicate on rejected replacement");
                        check(owner.get(physical) == again, "rejected replacement leaves owner unchanged");
                        check(cursor.nextIndex() == unchangedBoundary,
                                "rejected replacement leaves cursor unchanged");
                    }
                }
            }
        }
    }

    /** A nullable selected occurrence remains a distinct physical position. */
    private static void nullableReplacementReadback() {
        List<Integer> owner = new CopyOnWriteArrayList<>(Arrays.asList(1, 2, 3, null));
        List<Integer> view = FilteredLists.filtered(owner, value -> value == null || (value & 1) == 0);
        ListIterator<Integer> cursor = view.listIterator();
        check(cursor.next() == 2, "nullable owner first selected");
        cursor.hasNext();
        cursor.set(null);
        check(cursor.previous() == null, "own null replacement readback");
        check(cursor.next() == null, "same null physical occurrence");
        cursor.set(6);
        check(cursor.previous() == 6, "null replaced by accepted value");
        check(owner.equals(Arrays.asList(1, 6, 3, null)), "separate nullable occurrence preserved");
    }

    /** Ordinary setters keep their prior trace; only a successful fallback rebinds. */
    private static void ownerIteratorAcquisitionTrace() {
        Item first = new Item(1, true), tail = new Item(2, true);
        IteratorSetOnlyList<Item> iteratorOwner = new IteratorSetOnlyList<>();
        iteratorOwner.addAll(List.of(first, tail));
        ListIterator<Item> ordinary = FilteredLists.filtered(iteratorOwner, Item::visible).listIterator();
        ordinary.next(); ordinary.hasNext();
        int before = iteratorOwner.iteratorRequests;
        Item replacement = new Item(3, true);
        ordinary.set(replacement);
        check(iteratorOwner.iteratorRequests == before + 1,
                "iterator-capable owner acquires only historical setter");
        check(ordinary.previous() == replacement, "iterator-supported write remains visible");

        IndexedSetOnlyList<Item> indexedOwner = new IndexedSetOnlyList<>(List.of(first, tail));
        ListIterator<Item> snapshot = FilteredLists.filtered(indexedOwner, Item::visible).listIterator();
        snapshot.next(); snapshot.hasNext();
        before = indexedOwner.iteratorRequests;
        int indexQueries = indexedOwner.indexQueries;
        snapshot.set(replacement);
        check(indexedOwner.indexQueries == indexQueries,
                "indexed replacement must not add an owner index query");
        check(indexedOwner.iteratorRequests == before + 2,
                "indexed fallback acquires setter and one refreshed cursor");
        check(snapshot.previous() == replacement, "custom snapshot fallback readback");
        snapshot.next();
        indexedOwner.refuseIndexQuery = true;
        indexQueries = indexedOwner.indexQueries;
        Item again = new Item(5, true);
        try {
            snapshot.set(again);
        } finally {
            indexedOwner.refuseIndexQuery = false;
        }
        check(indexedOwner.indexQueries == indexQueries,
                "own primitive boundary permits a provider that refuses an extra index query");
        check(snapshot.previous() == again, "refusing provider still reads its own replacement");
        snapshot.next();
        replacement = again;
        indexedOwner.refuseWrite = true;
        before = indexedOwner.iteratorRequests;
        indexQueries = indexedOwner.indexQueries;
        try {
            snapshot.set(new Item(4, true));
            throw new AssertionError("indexed refusal lost");
        } catch (UnsupportedOperationException expectedFailure) {
            checks++;
        }
        check(indexedOwner.indexQueries == indexQueries,
                "failed replacement preserves owner index-query trace");
        check(indexedOwner.iteratorRequests == before + 1,
                "failed indexed fallback does not refresh cursor");
        check(indexedOwner.get(0) == replacement, "failed fallback preserves original occurrence");
        check(snapshot.previous() == replacement, "failed fallback preserves read cursor");
    }

    public static void main(String[] ignored) {
        exactCase();differential();
        cursorReplacementReadback();nullableReplacementReadback();ownerIteratorAcquisitionTrace();
        System.out.println("M3FilteredListsOwnerSetContract PASS checks="+checks);
    }
}
