/* *****************************************************************************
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
// Modified 2026 by Hitesh Soliwal and contributors: preserve enclosing selection callback state.
/*
 * Modified 2026: M3 receiver namespace, runtime-capability dispatch,
 * direct owner membership/removal and single-pass sorted snapshot acquisition.
 * Identity-set refinement: owner-gated membership and exact-reference removal.
 */
package jdk.m3.collections;

import java.util.AbstractCollection;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.Spliterator;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Composable backed filter views and explicit sorted snapshots of JDK collections.
 *
 * <p>These are reference collection adapters, not replacements for the existing
 * primitive admission filters or primitive indexed views. A filtered view
 * retains only its backing collection and predicate, never one object per entry.
 * Filter predicates should be pure and stable with respect to the equality and
 * ordering semantics of the backing collection.
 *
 * <p>Backed views are not automatically synchronized, serializable or snapshots.
 * Filtered iterator removal is deliberately unsupported; bulk mutations and
 * explicit {@code remove} write through when the owner supports the required
 * physical deletion. Equal external probes never bypass stored visibility.
 *
 * <p>All live wrappers keep the supplied owner authoritative, including nested
 * filters and sorted ranges. They neither sort the owner nor build a second
 * element store. An arbitrary value predicate still requires values to compute
 * exact size; no predicate results are cached without validity evidence. Stream
 * traversal uses an unsized selection cursor rather than an eager counting pass.
 * The separate sortedSnapshot method intentionally creates independent storage.
 *
 * <p>Views over {@link IdentityHashMap} views compare members by reference, also when the
 * owner is inside a checked, synchronized or unmodifiable wrapper of the JDK. Other owners
 * with their own equivalence rules are not inferred.
 *
 * <p>The view classes are those of {@code java.util.CollectionViews}. This module also builds
 * on a stock JDK, which lacks that class, so it keeps them here. Change both together.
 */
public final class CollectionViews {
    private CollectionViews() {
    }

    /** Returns a live view, preserving runtime set/sorted/navigable capabilities. */
    @SuppressWarnings("unchecked")
    public static <E> Collection<E> filtered(
            Collection<E> backing, Predicate<? super E> predicate) {
        if (backing instanceof NavigableSet<?>) return filtered((NavigableSet<E>) backing, predicate);
        if (backing instanceof SortedSet<?>) return filtered((SortedSet<E>) backing, predicate);
        if (backing instanceof Set<?>) return filtered((Set<E>) backing, predicate);
        return new FilteredCollection<>(backing, predicate);
    }

    /** Retains runtime sorted capability and set equality in the live view. */
    @SuppressWarnings("unchecked")
    public static <E> Set<E> filtered(Set<E> backing, Predicate<? super E> predicate) {
        if (backing instanceof NavigableSet<?>) return filtered((NavigableSet<E>) backing, predicate);
        if (backing instanceof SortedSet<?>) return filtered((SortedSet<E>) backing, predicate);
        return new FilteredSet<>(backing, predicate);
    }

    /** Retains the comparator, range views and runtime navigable capability. */
    @SuppressWarnings("unchecked")
    public static <E> SortedSet<E> filtered(
            SortedSet<E> backing, Predicate<? super E> predicate) {
        if (backing instanceof NavigableSet<?>) return filtered((NavigableSet<E>) backing, predicate);
        return new FilteredSortedSet<>(backing, predicate);
    }

    /** Retains navigable operations, descending order and range-view contracts. */
    public static <E> NavigableSet<E> filtered(
            NavigableSet<E> backing, Predicate<? super E> predicate) {
        return new FilteredNavigableSet<>(backing, predicate);
    }

    /**
     * Returns an independent, stable, read-only list sorted by the comparator.
     * Equal-comparator elements are not deduplicated. Unlike a backed filter,
     * this operation copies references and does not reflect later source changes.
     */
    public static <E> List<E> sortedSnapshot(
            Collection<? extends E> source, Comparator<? super E> comparator) {
        Objects.requireNonNull(source, "source");
        ArrayList<E> sorted = new ArrayList<>();
        for (E element : source) sorted.add(element);
        sorted.sort(comparator);
        return Collections.unmodifiableList(sorted);
    }

    /**
     * M3 additive API: detached encounter-order snapshot with one predicate
     * evaluation per source occurrence. Unlike a backed filter, no later source
     * additions/removals are reflected. Nulls and duplicate references survive.
     * This never calls source.size(), performs no filter size prepass, and does
     * not change Collection.toArray or any existing JDK/Synexia contract.
     */
    public static <E> List<E> filteredSnapshot(
            Collection<? extends E> source, Predicate<? super E> predicate) {
        return Collections.unmodifiableList(selectedCopy(source, predicate));
    }

    /**
     * M3 additive API: fused filter and stable sort over one detached array
     * owner. Comparator-equivalent elements remain distinct and preserve their
     * original encounter order. A null comparator means natural ordering, as
     * specified by List.sort; mutable element objects are not deep-copied.
     */
    public static <E> List<E> filteredSortedSnapshot(
            Collection<? extends E> source, Predicate<? super E> predicate,
            Comparator<? super E> comparator) {
        ArrayList<E> selected = selectedCopy(source, predicate);
        selected.sort(comparator);
        return Collections.unmodifiableList(selected);
    }

    /** A cohesive one-pass behavioral atom shared by the two new M3 APIs. */
    private static <E> ArrayList<E> selectedCopy(
            Collection<? extends E> source, Predicate<? super E> predicate) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(predicate, "predicate");
        ArrayList<E> selected = new ArrayList<>();
        for (E element : source) {
            if (predicate.test(element)) selected.add(element);
        }
        return selected;
    }

    /** Shared count atom: callers maintain a nonnegative JDK Collection/Map cardinality. */
    static int incrementSize(int count) {
        return count == Integer.MAX_VALUE ? count : count + 1;
    }

    /**
     * Persistent binary-carry predicate composition shared by Set and Map views.
     * Only M3-created conjunctions are opened; caller predicates remain opaque.
     * Order, duplicate occurrences, short circuiting and thrown objects survive.
     * A perfect subtree becomes an immutable prefix on append; only the smaller
     * suffix is rebuilt. For d leaves, height is ceil(log2(d)), retained storage
     * is O(d), append is O(log d), and testing allocates no traversal buffer.
     * This bounds M3 composition frames, not recursion inside a caller predicate.
     */
    @SuppressWarnings("unchecked")
    static <E> Predicate<E> orderedAnd(
            Predicate<? super E> first, Predicate<? super E> next) {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(next, "next");
        FilterNode<Predicate<? super E>> prefix = first instanceof OrderedPredicate<?> old
                ? ((OrderedPredicate<E>) old).root : new FilterNode<>(first);
        return new OrderedPredicate<>(appendFilter(prefix, new FilterNode<>(next)));
    }

    @SuppressWarnings("unchecked")
    static <K, V> BiPredicate<K, V> orderedAnd(
            BiPredicate<? super K, ? super V> first,
            BiPredicate<? super K, ? super V> next) {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(next, "next");
        FilterNode<BiPredicate<? super K, ? super V>> prefix = first instanceof OrderedBiPredicate<?, ?> old
                ? ((OrderedBiPredicate<K, V>) old).root : new FilterNode<>(first);
        return new OrderedBiPredicate<>(appendFilter(prefix, new FilterNode<>(next)));
    }

    private static final class FilterNode<P> {
        private final P leaf;
        private final FilterNode<P> left;
        private final FilterNode<P> right;
        private final int height;
        private final boolean perfect;

        private FilterNode(P leaf) {
            this.leaf = leaf;
            this.left = null;
            this.right = null;
            this.height = 0;
            this.perfect = true;
        }

        private FilterNode(FilterNode<P> left, FilterNode<P> right) {
            this.leaf = null;
            this.left = left;
            this.right = right;
            this.height = Math.max(left.height, right.height) + 1;
            this.perfect = left.perfect && right.perfect && left.height == right.height;
        }
    }

    private static <P> FilterNode<P> appendFilter(FilterNode<P> prefix, FilterNode<P> leaf) {
        if (prefix.perfect) return new FilterNode<>(prefix, leaf);
        return new FilterNode<>(prefix.left, appendFilter(prefix.right, leaf));
    }

    private static final class OrderedPredicate<E> implements Predicate<E> {
        private final FilterNode<Predicate<? super E>> root;

        private OrderedPredicate(FilterNode<Predicate<? super E>> root) {
            this.root = root;
        }

        @Override
        public boolean test(E element) {
            return evaluate(root, element);
        }

        private static <E> boolean evaluate(FilterNode<Predicate<? super E>> node, E element) {
            if (node.leaf != null) return node.leaf.test(element);
            return evaluate(node.left, element) && evaluate(node.right, element);
        }
    }

    private static final class OrderedBiPredicate<K, V> implements BiPredicate<K, V> {
        private final FilterNode<BiPredicate<? super K, ? super V>> root;

        private OrderedBiPredicate(FilterNode<BiPredicate<? super K, ? super V>> root) {
            this.root = root;
        }

        @Override
        public boolean test(K key, V value) {
            return evaluate(root, key, value);
        }

        private static <K, V> boolean evaluate(
                FilterNode<BiPredicate<? super K, ? super V>> node, K key, V value) {
            if (node.leaf != null) return node.leaf.test(key, value);
            return evaluate(node.left, key, value) && evaluate(node.right, key, value);
        }
    }

    /* How an owner compares a probe with its members. */
    private static final int BY_EQUALITY = 1;
    private static final int BY_REFERENCE = 2;
    private static final int BY_ENTRY_REFERENCES = 3;

    /** The private cursor classes of the JDK owners that need care, found by example. */
    private static final class OwnerCursors {
        private static final Class<?> IDENTITY_KEYS;
        private static final Class<?> IDENTITY_VALUES;
        private static final Class<?> IDENTITY_ENTRIES;
        private static final Class<?> COPY_ON_WRITE;
        private static final Class<?> SNAPSHOTS;
        static {
            IdentityHashMap<Object, Object> map = new IdentityHashMap<>(1);
            IDENTITY_KEYS = map.keySet().spliterator().getClass();
            IDENTITY_VALUES = map.values().spliterator().getClass();
            IDENTITY_ENTRIES = map.entrySet().spliterator().getClass();
            COPY_ON_WRITE = new CopyOnWriteArrayList<>().spliterator().getClass();
            SNAPSHOTS = new CopyOnWriteArrayList<>().iterator().getClass();
        }
    }

    /**
     * Returns the cursor of the owner behind {@code source}. The checked, synchronized and
     * unmodifiable wrappers of the JDK pass it on, which shows the owner they hide. Owners
     * outside the JDK are not asked; the result is then {@code null}.
     */
    private static Spliterator<?> ownerCursor(Collection<?> source) {
        if (source.getClass().getModule() != Object.class.getModule()) return null;
        Spliterator<?> cursor = source.spliterator();
        while (cursor instanceof SelectionSpliterator<?> view) cursor = view.source;
        return cursor;
    }

    /** Finds how the owner behind {@code source} compares members. */
    private static int membershipKind(Collection<?> source) {
        Spliterator<?> cursor = ownerCursor(source);
        Class<?> owner = cursor == null ? null : cursor.getClass();
        if (owner == OwnerCursors.IDENTITY_KEYS || owner == OwnerCursors.IDENTITY_VALUES) {
            return BY_REFERENCE;
        }
        return owner == OwnerCursors.IDENTITY_ENTRIES ? BY_ENTRY_REFERENCES : BY_EQUALITY;
    }

    /** Compares a probe with a stored member the way an owner of that kind does. */
    static boolean sameMember(int kind, Object candidate, Object stored) {
        if (kind == BY_REFERENCE) return candidate == stored;
        if (kind == BY_ENTRY_REFERENCES) {
            return candidate instanceof Map.Entry<?, ?> probe
                    && stored instanceof Map.Entry<?, ?> entry
                    && probe.getKey() == entry.getKey()
                    && probe.getValue() == entry.getValue();
        }
        return Objects.equals(candidate, stored);
    }

    /** Hashes a member consistently with {@link #sameMember}. */
    private static int memberHash(int kind, Object member) {
        if (kind == BY_REFERENCE) return System.identityHashCode(member);
        if (kind == BY_ENTRY_REFERENCES) {
            Map.Entry<?, ?> entry = (Map.Entry<?, ?>) member;
            return System.identityHashCode(entry.getKey())
                    ^ System.identityHashCode(entry.getValue());
        }
        return Objects.hashCode(member);
    }

    /** Tells equal entries of an identity map apart, also behind wrappers that hide the map. */
    private static boolean sameMapping(Object candidate, Object stored) {
        return sameMember(BY_ENTRY_REFERENCES, candidate, stored);
    }

    /** Snapshot cursors refuse removal, so their owner has to perform a bulk change itself. */
    private static boolean usesCopyOnWriteStorage(Collection<?> owner) {
        if (owner instanceof CopyOnWriteArrayList<?> || owner instanceof CopyOnWriteArraySet<?>) {
            // A subclass with a writable iterator of its own is changed through that iterator.
            return owner.iterator().getClass() == OwnerCursors.SNAPSHOTS;
        }
        Spliterator<?> cursor = ownerCursor(owner);
        if (cursor == null || cursor.getClass() != OwnerCursors.COPY_ON_WRITE
                || !cursor.hasCharacteristics(Spliterator.IMMUTABLE)) {
            return false;
        }
        try {
            return !owner.addAll(List.of());
        } catch (UnsupportedOperationException refused) {
            return false; // an unmodifiable wrapper refuses even an empty addition
        }
    }

    /** A live filter without per-element retained adapters. */
    private static class FilteredCollection<E> extends AbstractCollection<E> {
        protected final Collection<E> backing;
        protected final Predicate<? super E> predicate;
        private int membership;

        @SuppressWarnings("unchecked")
        private FilteredCollection(Collection<E> source, Predicate<? super E> filter) {
            Objects.requireNonNull(source, "backing");
            Objects.requireNonNull(filter, "predicate");
            if (source instanceof FilteredCollection<?> nested) {
                FilteredCollection<E> previous = (FilteredCollection<E>) nested;
                this.backing = previous.backing;
                this.predicate = orderedAnd(previous.predicate, filter);
            } else {
                this.backing = source;
                this.predicate = filter;
            }
        }

        /** Found on first use; the class of the owner never changes. */
        private int membership() {
            int kind = membership;
            if (kind == 0) membership = kind = membershipKind(backing);
            return kind;
        }

        private boolean sameElement(Object candidate, E stored) {
            return sameMember(membership(), candidate, stored);
        }

        protected final int elementHash(E element) {
            return memberHash(membership(), element);
        }

        private boolean visible(E element) {
            return predicate.test(element);
        }

        @Override
        public Iterator<E> iterator() {
            return selected(backing.iterator(), predicate);
        }

        /**
         * Lazy selection over the existing owner's traversal. Metadata requests do
         * not call this view's size() or evaluate its predicate. The upstream
         * estimate is an upper estimate, never an exact filtered cardinality.
         * Binding, splitting and interference behavior follow the source; a source
         * may itself buffer or traverse during splitting. No such buffer is added
         * here. Predicates must be stable and safe for the selected traversal mode.
         */
        @Override
        public Spliterator<E> spliterator() {
            return new SelectionSpliterator<>(backing.spliterator(), predicate);
        }

        @Override
        public int size() {
            int count = 0;
            for (E element : backing) {
                // Saturation must not suppress later predicate calls or exceptions.
                if (visible(element)) {
                    count = incrementSize(count);
                }
            }
            return count;
        }

        @Override
        public boolean isEmpty() {
            for (E element : backing) {
                if (visible(element)) return false;
            }
            return true;
        }

        @Override
        public boolean contains(Object candidate) {
            // Probe equality alone does not establish visibility: predicates
            // belong to stored occurrences, not caller-supplied equal aliases.
            if (!backing.contains(candidate)) return false;
            if (backing instanceof Set<?>) {
                E equivalent = null;
                boolean found = false;
                for (E stored : backing) {
                    // Identity-keyed sets require the same stored object. Entries are
                    // made on demand, so there the key and the value identify it.
                    if (stored == candidate || sameMapping(candidate, stored)) {
                        return visible(stored);
                    }
                    if (!found && sameElement(candidate, stored)) {
                        equivalent = stored;
                        found = true;
                    }
                }
                return found && visible(equivalent);
            }
            for (E stored : backing) {
                if (sameElement(candidate, stored) && visible(stored)) return true;
            }
            return false;
        }

        @Override
        public boolean add(E element) {
            if (!visible(element)) {
                throw new IllegalArgumentException("element rejected by view predicate");
            }
            return backing.add(element);
        }

        @Override
        public boolean addAll(Collection<? extends E> elements) {
            Objects.requireNonNull(elements, "elements");
            // Validate and retain each supplied occurrence exactly once before writing.
            // An arbitrary Collection need not be repeatable (or side-effect-free).
            return backing.addAll(selectedCopy(elements, element -> {
                if (!visible(element)) {
                    throw new IllegalArgumentException("element rejected by view predicate");
                }
                return true;
            }));
        }

        @Override
        @SuppressWarnings("unchecked")
        public boolean remove(Object candidate) {
            if (!backing.contains(candidate)) return false;
            if (backing instanceof List<?>) {
                // Prefer the owner's iterator mutation for the visible physical
                // occurrence. Snapshot iterators (e.g. CopyOnWriteArrayList)
                // require indexed removal instead.
                List<E> list = (List<E>) backing;
                Iterator<E> iterator = list.iterator();
                int physical = 0;
                while (iterator.hasNext()) {
                    E stored = iterator.next();
                    if (sameElement(candidate, stored) && visible(stored)) {
                        try {
                            iterator.remove();
                        } catch (UnsupportedOperationException unsupported) {
                            list.remove(physical);
                        }
                        return true;
                    }
                    physical++;
                }
                return false;
            }
            if (backing instanceof Set<?>) {
                E equivalent = null;
                boolean found = false;
                for (E stored : backing) {
                    if (stored == candidate || sameMapping(candidate, stored)) {
                        return visible(stored) && backing.remove(stored);
                    }
                    if (!found && sameElement(candidate, stored)) {
                        equivalent = stored;
                        found = true;
                    }
                }
                return found && visible(equivalent) && backing.remove(equivalent);
            }
            Iterator<E> iterator = backing.iterator();
            boolean skippedHiddenEqual = false;
            while (iterator.hasNext()) {
                E stored = iterator.next();
                if (sameElement(candidate, stored)) {
                    if (visible(stored)) {
                        try {
                            iterator.remove();
                            return true;
                        } catch (UnsupportedOperationException unsupported) {
                            if (skippedHiddenEqual) throw unsupported;
                            return backing.remove(stored);
                        }
                    }
                    skippedHiddenEqual = true;
                }
            }
            return false;
        }

        @Override
        public void clear() {
            removeMatching(element -> true);
        }

        @Override
        public boolean removeIf(Predicate<? super E> filter) {
            Objects.requireNonNull(filter, "filter");
            return removeMatching(filter);
        }

        @Override
        public boolean removeAll(Collection<?> elements) {
            Objects.requireNonNull(elements, "elements");
            return removeMatching(elements::contains);
        }

        @Override
        public boolean retainAll(Collection<?> elements) {
            Objects.requireNonNull(elements, "elements");
            return removeMatching(element -> !elements.contains(element));
        }

        private boolean removeMatching(Predicate<? super E> condition) {
            // Snapshot iterators refuse removal. Ask the existing owner to perform its
            // atomic bulk mutation.
            if (usesCopyOnWriteStorage(backing)) {
                return backing.removeIf(element -> visible(element) && condition.test(element));
            }
            boolean changed = false;
            Iterator<E> iterator = backing.iterator();
            int physical = 0;
            while (iterator.hasNext()) {
                E element = iterator.next();
                if (visible(element) && condition.test(element)) {
                    try {
                        iterator.remove();
                    } catch (UnsupportedOperationException unsupported) {
                        // Some Lists permit indexed removal but not iterator removal.
                        // Rebind the cursor after physical mutation; do not skip
                        // equal or hidden occurrences that moved into this slot.
                        if (!(backing instanceof List<?>)) throw unsupported;
                        @SuppressWarnings("unchecked")
                        List<E> list = (List<E>) backing;
                        list.remove(physical);
                        iterator = list.listIterator(physical);
                    }
                    changed = true;
                } else {
                    physical++;
                }
            }
            return changed;
        }
    }

    /** Reuses all collection mutations while implementing the Set value contract. */
    private static class FilteredSet<E> extends FilteredCollection<E> implements Set<E> {
        private FilteredSet(Set<E> source, Predicate<? super E> predicate) {
            super(source, predicate);
        }

        /**
         * Preserve owner membership before resolving stored visibility. Identity
         * sets may retain equals-equal references, so an exact reference wins.
         */
        @Override
        public boolean contains(Object candidate) {
            if (!backing.contains(candidate)) return false;
            for (E stored : backing) {
                if (stored == candidate) return predicate.test(stored);
            }
            return super.contains(candidate);
        }

        @Override
        public boolean remove(Object candidate) {
            if (!backing.contains(candidate)) return false;
            Iterator<E> cursor = backing.iterator();
            while (cursor.hasNext()) {
                E stored = cursor.next();
                if (stored == candidate) {
                    if (!predicate.test(stored)) return false;
                    try {
                        cursor.remove();
                        return true;
                    } catch (UnsupportedOperationException unsupported) {
                        // Preserve the existing Set owner fallback, including
                        // CopyOnWriteArraySet's read-only traversal cursors.
                        return backing.remove(stored);
                    }
                }
            }
            return super.remove(candidate);
        }

        @Override
        public Spliterator<E> spliterator() {
            // Set identity guarantees DISTINCT even when an owner's cursor omits it.
            return new SelectionSpliterator<>(backing.spliterator(), predicate,
                    Spliterator.DISTINCT, null);
        }

        @Override
        public boolean equals(Object other) {
            if (other == this) {
                return true;
            }
            if (!(other instanceof Set<?> otherSet)) {
                return false;
            }
            try {
                return size() == otherSet.size() && containsAll(otherSet);
            } catch (ClassCastException | NullPointerException ex) {
                return false;
            }
        }

        @Override
        public int hashCode() {
            int hash = 0;
            for (E element : this) {
                hash += elementHash(element);
            }
            return hash;
        }
    }

    /** Filtered sorted range views remain backed and inherit source comparators. */
    private static class FilteredSortedSet<E> extends FilteredSet<E> implements SortedSet<E> {
        private final SortedSet<E> sorted;

        private FilteredSortedSet(SortedSet<E> source, Predicate<? super E> predicate) {
            super(source, predicate);
            this.sorted = (SortedSet<E>) super.backing;
        }

        // M3_SORTED_COMPARATOR_EQUIVALENCE_V1
        /**
         * A SortedSet locates elements by comparator equivalence, not Object.equals.
         * Test visibility on the stored representative rather than the probe.
         */
        @Override
        public boolean contains(Object probe) {
            if (!sorted.contains(probe)) {
                return false;
            }
            return super.predicate.test(storedRepresentative(probe));
        }

        @Override
        public boolean remove(Object probe) {
            if (!sorted.contains(probe)) {
                return false;
            }
            E stored = storedRepresentative(probe);
            return super.predicate.test(stored) && sorted.remove(stored);
        }

        @SuppressWarnings("unchecked")
        private E storedRepresentative(Object probe) {
            // contains() has already validated this exact comparator class.
            return sorted.tailSet((E) probe).first();
        }

        @Override
        public Comparator<? super E> comparator() {
            return sorted.comparator();
        }

        /** Owner order is authoritative, including bounded and descending views. */
        @Override
        public Spliterator<E> spliterator() {
            // A SortedSet's own contract guarantees ordering regardless of how
            // its storage Spliterator chooses to advertise metadata.
            return new SelectionSpliterator<>(sorted.spliterator(), super.predicate,
                    Spliterator.DISTINCT | Spliterator.ORDERED | Spliterator.SORTED,
                    sorted.comparator());
        }

        @Override
        public SortedSet<E> subSet(E fromInclusive, E toExclusive) {
            return filtered(sorted.subSet(fromInclusive, toExclusive), super.predicate);
        }

        @Override
        public SortedSet<E> headSet(E toExclusive) {
            return filtered(sorted.headSet(toExclusive), super.predicate);
        }

        @Override
        public SortedSet<E> tailSet(E fromInclusive) {
            return filtered(sorted.tailSet(fromInclusive), super.predicate);
        }

        @Override
        public E first() {
            Iterator<E> iterator = iterator();
            if (!iterator.hasNext()) {
                throw new NoSuchElementException();
            }
            return iterator.next();
        }

        @Override
        public E last() {
            Iterator<E> iterator = iterator();
            if (!iterator.hasNext()) {
                throw new NoSuchElementException();
            }
            E current;
            do {
                current = iterator.next();
            } while (iterator.hasNext());
            return current;
        }
    }

    /** Filtered navigation seeks through ordered source ranges without an index copy. */
    private static final class FilteredNavigableSet<E> extends FilteredSortedSet<E>
            implements NavigableSet<E> {
        private final NavigableSet<E> navigable;

        private FilteredNavigableSet(NavigableSet<E> source, Predicate<? super E> predicate) {
            super(source, predicate);
            this.navigable = (NavigableSet<E>) super.backing;
        }

        @Override
        public E lower(E element) {
            return seek(element, false, true);
        }

        @Override
        public E floor(E element) {
            return seek(element, true, true);
        }

        @Override
        public E ceiling(E element) {
            return seek(element, true, false);
        }

        @Override
        public E higher(E element) {
            return seek(element, false, false);
        }

        /**
         * A navigation key need not lie inside a backing range. Only construct a
         * new range when the key lies between its current first/last members;
         * otherwise use the whole ordered cursor or an empty result. This keeps
         * O(1) scratch and the backing seek plus rejected-member scan, without
         * treating a legitimate null member as an exhaustion sentinel.
         */
        private E seek(E element, boolean inclusive, boolean descending) {
            NavigableSet<E> ordered = descending ? navigable.descendingSet() : navigable;
            Comparator<? super E> order = ordered.comparator();
            compareKey(element, element, order); // Keep key-domain admission on empty sets.
            Iterator<E> iterator = ordered.iterator();
            if (!iterator.hasNext()) {
                return null;
            }
            int fromFirst = compareKey(element, iterator.next(), order);
            if (fromFirst < 0 || fromFirst == 0 && inclusive) {
                return firstOrNull(selected(ordered.iterator(), super.predicate));
            }
            int fromLast = compareKey(element, ordered.last(), order);
            if (fromLast > 0 || fromLast == 0 && !inclusive) {
                return null;
            }
            return firstOrNull(selected(ordered.tailSet(element, inclusive).iterator(), super.predicate));
        }

        @SuppressWarnings("unchecked")
        private int compareKey(E left, E right, Comparator<? super E> order) {
            return order == null ? ((Comparable<? super E>) left).compareTo(right) : order.compare(left, right);
        }

        @Override
        public E last() {
            Iterator<E> iterator = descendingIterator();
            if (!iterator.hasNext()) {
                throw new NoSuchElementException();
            }
            return iterator.next();
        }

        @Override
        public E pollFirst() {
            return removeFirst(iterator());
        }

        @Override
        public E pollLast() {
            return removeFirst(descendingIterator());
        }

        private E removeFirst(Iterator<E> iterator) {
            if (!iterator.hasNext()) {
                return null;
            }
            E selected = iterator.next();
            navigable.remove(selected);
            return selected;
        }

        @Override
        public NavigableSet<E> descendingSet() {
            return filtered(navigable.descendingSet(), super.predicate);
        }

        @Override
        public Iterator<E> descendingIterator() {
            return selected(navigable.descendingIterator(), super.predicate);
        }

        @Override
        public NavigableSet<E> subSet(
                E fromElement, boolean fromInclusive, E toElement, boolean toInclusive) {
            return filtered(navigable.subSet(
                    fromElement, fromInclusive, toElement, toInclusive), super.predicate);
        }

        @Override
        public NavigableSet<E> headSet(E toElement, boolean inclusive) {
            return filtered(navigable.headSet(toElement, inclusive), super.predicate);
        }

        @Override
        public NavigableSet<E> tailSet(E fromElement, boolean inclusive) {
            return filtered(navigable.tailSet(fromElement, inclusive), super.predicate);
        }
    }

    /** Per-traversal state only; no cached element, copied index or result array. */
    private static final class SelectionSpliterator<E> implements Spliterator<E>, Consumer<E> {
        private final Spliterator<E> source;
        private final Predicate<? super E> predicate;
        private final int guaranteed;
        private final Comparator<? super E> ownerComparator;
        private Consumer<? super E> action;
        private boolean delivered;

        private SelectionSpliterator(Spliterator<E> source, Predicate<? super E> predicate) {
            this(source, predicate, 0, null);
        }

        private SelectionSpliterator(Spliterator<E> source, Predicate<? super E> predicate,
                int guaranteed, Comparator<? super E> ownerComparator) {
            this.source = source;
            this.predicate = predicate;
            this.guaranteed = guaranteed;
            this.ownerComparator = ownerComparator;
        }

        @Override
        public boolean tryAdvance(Consumer<? super E> consumer) {
            Objects.requireNonNull(consumer, "action");
            Consumer<? super E> enclosingAction = action;
            boolean enclosingDelivered = delivered;
            action = consumer;
            delivered = false;
            try {
                while (!delivered && source.tryAdvance(this)) {
                    // Advance past rejected values without a second scan or buffer.
                }
                return delivered;
            } finally {
                action = enclosingAction;
                delivered = enclosingDelivered;
            }
        }

        @Override
        public void accept(E element) {
            if (predicate.test(element)) {
                delivered = true;
                action.accept(element);
            }
        }

        @Override
        public void forEachRemaining(Consumer<? super E> consumer) {
            Objects.requireNonNull(consumer, "action");
            // The callback is operation-local, never one allocation per element.
            source.forEachRemaining(element -> {
                if (predicate.test(element)) consumer.accept(element);
            });
        }

        @Override
        public Spliterator<E> trySplit() {
            Spliterator<E> prefix = source.trySplit();
            return prefix == null ? null : new SelectionSpliterator<>(prefix, predicate, guaranteed, ownerComparator);
        }

        @Override
        public long estimateSize() {
            return source.estimateSize();
        }

        @Override
        public int characteristics() {
            return (source.characteristics() & (ORDERED | DISTINCT | SORTED | NONNULL | IMMUTABLE)) | guaranteed;
        }

        @Override
        public Comparator<? super E> getComparator() {
            return (guaranteed & SORTED) != 0 ? ownerComparator : source.getComparator();
        }
    }

    private static <E> E firstOrNull(Iterator<E> iterator) {
        return iterator.hasNext() ? iterator.next() : null;
    }

    private static <E> Iterator<E> selected(
            Iterator<E> source, Predicate<? super E> predicate) {
        return new Iterator<>() {
            private boolean prepared;
            private boolean found;
            private E next;

            @Override
            public boolean hasNext() {
                if (!prepared) {
                    prepared = true;
                    while (source.hasNext()) {
                        E candidate = source.next();
                        if (predicate.test(candidate)) {
                            next = candidate;
                            found = true;
                            break;
                        }
                    }
                }
                return found;
            }

            @Override
            public E next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                E result = next;
                next = null;
                prepared = false;
                found = false;
                return result;
            }

            @Override
            public void remove() {
                throw new UnsupportedOperationException("filtered iterator removal");
            }
        };
    }

    /*
     * Copyright (c) 2026, Hitesh Soliwal and Contributors to the Synexia Project.
     * Additive static M3JDK operations; inherited java.util APIs remain unchanged.
     */

    /**
     * Traverses a half-open list window using its existing virtual list iterator.
     * No element array or view is materialized. The owning list controls iterator
     * fail-fast, ordering, and concurrent-mutation behavior.
     *
     * @param source the authoritative list
     * @param fromIndex inclusive first index
     * @param toIndex exclusive end index
     * @param action callback for selected values
     * @param <E> selected element type
     */
    public static <E> void forEachRange(List<? extends E> source,
            int fromIndex, int toIndex, Consumer<? super E> action) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(action, "action");
        Objects.checkFromToIndex(fromIndex, toIndex, source.size());
        if (fromIndex == toIndex) return;
        java.util.ListIterator<? extends E> each = source.listIterator(fromIndex);
        for (int remaining = toIndex - fromIndex; remaining > 0; remaining--) {
            action.accept(each.next());
        }
    }

    /**
     * Traverses a half-open list window with borrowed M3 progress reporting.
     * Each successfully completed callback credits one work unit. Cancellation
     * is checked before each element and once after the range, without clearing
     * thread interruption. This method never begins or completes the monitor.
     *
     * @param source the authoritative list
     * @param fromIndex inclusive first index
     * @param toIndex exclusive end index
     * @param action callback for selected values
     * @param monitor caller-owned monitor, which must remain valid during the call
     * @param <E> selected element type
     */
    public static <E> void forEachRangeMonitored(List<? extends E> source,
            int fromIndex, int toIndex, Consumer<? super E> action,
            ProgressMonitor monitor) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(monitor, "monitor");
        Objects.checkFromToIndex(fromIndex, toIndex, source.size());
        checkRangeCancellation(monitor);
        if (fromIndex == toIndex) return;
        java.util.ListIterator<? extends E> each = source.listIterator(fromIndex);
        for (int remaining = toIndex - fromIndex; remaining > 0; remaining--) {
            checkRangeCancellation(monitor);
            action.accept(each.next());
            monitor.worked(1L);
        }
        checkRangeCancellation(monitor);
    }

    private static void checkRangeCancellation(ProgressMonitor monitor) {
        monitor.checkCanceled();
        if (Thread.currentThread().isInterrupted()) {
            throw new java.util.concurrent.CancellationException("Range traversal interrupted");
        }
    }
}
