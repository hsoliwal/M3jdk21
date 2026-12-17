/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The queues, deque, multiset, sorted set and sorted map of
 *          jdk.m3.collections.concurrent answer like their java.util.concurrent counterparts,
 *          and lose, repeat or reorder nothing under contention
 * @modules jdk.m3.collections
 * @run main/othervm ConcurrentOwnersTest
 */

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import jdk.m3.collections.concurrent.ArrayBlockingLongQueue;
import jdk.m3.collections.concurrent.ConcurrentLongLinkedDeque;
import jdk.m3.collections.concurrent.ConcurrentLongMultiset;
import jdk.m3.collections.concurrent.ConcurrentSkipLongLongMap;
import jdk.m3.collections.concurrent.ConcurrentSkipLongSet;
import jdk.m3.collections.concurrent.MpmcLongQueue;
import jdk.m3.collections.concurrent.MpmcQueue;
import jdk.m3.collections.concurrent.MpscQueue;
import jdk.m3.collections.concurrent.PriorityBlockingLongQueue;
import jdk.m3.collections.concurrent.SpscLongQueue;
import jdk.m3.collections.concurrent.SpscQueue;

public class ConcurrentOwnersTest {
    private static final long[] EDGES = {Long.MIN_VALUE, -1, 0, 1, Long.MAX_VALUE};
    private static final int STEPS = 200_000;
    private static final int PER_PRODUCER = 100_000;

    private interface Action {
        void run() throws Exception;
    }

    /** One bounded queue, seen through the operations all of them have. */
    private record Bounded(String name, Function<Long, Boolean> offer, Supplier<Long> poll,
                           Supplier<Long> peek, Function<Integer, List<Long>> drain,
                           int capacity, Supplier<Integer> size) {
    }

    public static void main(String[] args) throws Exception {
        for (int capacity : new int[] {1, 2, 3, 4, 7, 64}) {
            for (Bounded queue : bounded(capacity)) {
                boundedQueue(queue, capacity);
            }
        }
        boundedArguments();
        contention();
        peekNeverGoesBack();
        arrayBlocking();
        priorityBlocking();
        deque();
        multiset();
        sortedSet();
        sortedMap();
    }

    private static List<Bounded> bounded(int capacity) {
        SpscQueue<Long> spsc = new SpscQueue<>(capacity);
        SpscQueue<Long> spscRelaxed = new SpscQueue<>(capacity);
        MpscQueue<Long> mpsc = new MpscQueue<>(capacity);
        MpscQueue<Long> mpscRelaxed = new MpscQueue<>(capacity);
        MpmcQueue<Long> mpmc = new MpmcQueue<>(capacity);
        MpmcQueue<Long> mpmcRelaxed = new MpmcQueue<>(capacity);
        SpscLongQueue spscLong = new SpscLongQueue(capacity);
        MpmcLongQueue mpmcLong = new MpmcLongQueue(capacity);
        return List.of(
                new Bounded("SpscQueue", spsc::offer, spsc::poll, spsc::peek,
                        limit -> drained(limit, spsc::drain), spsc.capacity(), spsc::size),
                new Bounded("SpscQueue relaxed", spscRelaxed::relaxedOffer,
                        spscRelaxed::relaxedPoll, spscRelaxed::peek,
                        limit -> drained(limit, spscRelaxed::drain), spscRelaxed.capacity(),
                        spscRelaxed::size),
                new Bounded("MpscQueue", mpsc::offer, mpsc::poll, mpsc::peek,
                        limit -> drained(limit, mpsc::drain), mpsc.capacity(), mpsc::size),
                new Bounded("MpscQueue relaxed", mpscRelaxed::relaxedOffer,
                        mpscRelaxed::relaxedPoll, mpscRelaxed::peek,
                        limit -> drained(limit, mpscRelaxed::drain), mpscRelaxed.capacity(),
                        mpscRelaxed::size),
                new Bounded("MpmcQueue", mpmc::offer, mpmc::poll, mpmc::peek,
                        limit -> drained(limit, mpmc::drain), mpmc.capacity(), mpmc::size),
                new Bounded("MpmcQueue relaxed", mpmcRelaxed::relaxedOffer,
                        mpmcRelaxed::relaxedPoll, mpmcRelaxed::peek,
                        limit -> drained(limit, mpmcRelaxed::drain), mpmcRelaxed.capacity(),
                        mpmcRelaxed::size),
                new Bounded("SpscLongQueue", spscLong::offer,
                        () -> orNull(spscLong::pollOrDefault),
                        () -> orNull(spscLong::peekOrDefault),
                        limit -> drained(limit, (into, most) -> spscLong.drain(into::accept, most)),
                        spscLong.capacity(), spscLong::size),
                new Bounded("MpmcLongQueue", mpmcLong::offer,
                        () -> orNull(mpmcLong::pollOrDefault),
                        () -> orNull(mpmcLong::peekOrDefault),
                        limit -> drained(limit, (into, most) -> mpmcLong.drain(into::accept, most)),
                        mpmcLong.capacity(), mpmcLong::size));
    }

    private interface Drain {
        int drain(Consumer<Long> into, int limit);
    }

    private static List<Long> drained(int limit, Drain drain) {
        List<Long> into = new ArrayList<>();
        check(drain.drain(into::add, limit), into.size(), "drain count");
        return into;
    }

    /** No value in these tests equals this default, so it can only mean "empty". */
    private static final long MISSING = 0x5EED_5EED_5EED_5EEDL;

    private static Long orNull(Function<Long, Long> access) {
        long value = access.apply(MISSING);
        return value == MISSING ? null : value;
    }

    /** Random steps on one thread, compared with an ArrayDeque of the same capacity. */
    private static void boundedQueue(Bounded queue, int requested) {
        check(queue.capacity() >= requested && Integer.bitCount(queue.capacity()) == 1, true,
                queue.name() + " capacity " + queue.capacity() + " for " + requested);
        Random random = new Random(requested);
        Queue<Long> model = new ArrayDeque<>();
        for (int step = 0; step < STEPS / 10; step++) {
            String at = queue.name() + "(" + requested + ") step " + step;
            switch (random.nextInt(8)) {
                case 0, 1, 2 -> {
                    long value = value(random);
                    boolean room = model.size() < queue.capacity();
                    check(queue.offer().apply(value), room, at + " offer");
                    if (room) {
                        model.add(value);
                    }
                }
                case 3, 4 -> check(queue.poll().get(), model.poll(), at + " poll");
                case 5 -> check(queue.peek().get(), model.peek(), at + " peek");
                case 6 -> {
                    int limit = random.nextInt(4);
                    List<Long> expected = new ArrayList<>();
                    while (expected.size() < limit && !model.isEmpty()) {
                        expected.add(model.poll());
                    }
                    check(queue.drain().apply(limit), expected, at + " drain");
                }
                default -> check(queue.size().get(), model.size(), at + " size");
            }
        }
    }

    private static void boundedArguments() {
        List<Function<Integer, Object>> creators = List.of(SpscQueue::new, MpscQueue::new,
                MpmcQueue::new, SpscLongQueue::new, MpmcLongQueue::new,
                ArrayBlockingLongQueue::new);
        for (Function<Integer, Object> creator : creators) {
            for (int capacity : new int[] {0, -1, Integer.MIN_VALUE}) {
                refuses(IllegalArgumentException.class, () -> creator.apply(capacity));
            }
        }
        check(List.of(new SpscQueue<>().capacity(), new MpscQueue<>().capacity(),
                new MpmcQueue<>().capacity(), new SpscLongQueue().capacity(),
                new MpmcLongQueue().capacity(), new ArrayBlockingLongQueue().remainingCapacity()),
                List.of(1024, 1024, 1024, 1024, 1024, 1024), "default capacities");
        SpscQueue<String> spsc = new SpscQueue<>(4);
        MpscQueue<String> mpsc = new MpscQueue<>(4);
        MpmcQueue<String> mpmc = new MpmcQueue<>(4);
        refuses(NullPointerException.class, () -> spsc.offer(null));
        refuses(NullPointerException.class, () -> mpsc.offer(null));
        refuses(NullPointerException.class, () -> mpmc.offer(null));
        refuses(NullPointerException.class, () -> spsc.fill(() -> null, 1));
        refuses(NullPointerException.class, () -> mpmc.drain(null, 1));
        refuses(IllegalArgumentException.class, () -> spsc.fill(() -> "", -1));
        refuses(IllegalArgumentException.class, () -> mpsc.drain(text -> { }, -1));
        refuses(IllegalArgumentException.class, () -> mpmc.drain(text -> { }, -1));
        refuses(IllegalArgumentException.class, () -> new SpscLongQueue().drain(v -> { }, -1));
        check(spsc.size() + mpsc.size() + mpmc.size(), 0, "size after refusals");
        check(mpsc.isEmpty(), true, "isEmpty");
        Iterator<String> source = List.of("a", "b", "c", "d").iterator();
        check(spsc.fill(source::next, 3), 3, "fill below the limit");
        check(spsc.fill(source::next, 9), 1, "fill to the capacity calls the supplier once");
        check(drained4(spsc), List.of("a", "b", "c", "d"), "filled elements");
    }

    private static List<String> drained4(SpscQueue<String> queue) {
        List<String> into = new ArrayList<>();
        queue.drain(into::add, Integer.MAX_VALUE);
        return into;
    }

    /** Producers and consumers on small rings: nothing lost, nothing twice, order per producer. */
    private static void contention() throws Exception {
        for (int capacity : new int[] {2, 8, 256}) {
            for (Bounded queue : bounded(capacity)) {
                boolean oneProducer = queue.name().startsWith("Spsc");
                boolean oneConsumer = !queue.name().startsWith("Mpmc");
                transfer(queue.name(), oneProducer ? 1 : 3, oneConsumer ? 1 : 3,
                        queue.offer()::apply, queue.poll()::get);
            }
        }
        ArrayBlockingLongQueue blocking = new ArrayBlockingLongQueue(3);
        transfer("ArrayBlockingLongQueue", 3, 3, value -> {
            blocking.put(value);
            return true;
        }, blocking::take);
        ConcurrentLongLinkedDeque deque = new ConcurrentLongLinkedDeque();
        transfer("ConcurrentLongLinkedDeque", 3, 3, deque::offer,
                () -> orNull(deque::pollFirstOrDefault));
    }

    private interface Offer {
        boolean offer(long value) throws Exception;
    }

    private interface Poll {
        Long poll() throws Exception;
    }

    private static void transfer(String name, int producers, int consumers, Offer offer, Poll poll)
            throws Exception {
        int total = producers * PER_PRODUCER;
        AtomicInteger remaining = new AtomicInteger(total);
        AtomicLongArray seen = new AtomicLongArray(total);
        List<Action> actions = new ArrayList<>();
        for (int producer = 0; producer < producers; producer++) {
            long first = (long) producer * PER_PRODUCER;
            actions.add(() -> {
                for (long value = first; value < first + PER_PRODUCER; value++) {
                    while (!offer.offer(value)) {
                        Thread.yield();
                    }
                }
            });
        }
        for (int consumer = 0; consumer < consumers; consumer++) {
            actions.add(() -> {
                long[] last = new long[producers];
                Arrays.fill(last, -1);
                while (remaining.getAndDecrement() > 0) {
                    Long value = poll.poll();
                    while (value == null) {
                        Thread.yield();
                        value = poll.poll();
                    }
                    int producer = (int) (value / PER_PRODUCER);
                    check(value > last[producer], true, name + " order: " + value);
                    last[producer] = value;
                    check(seen.getAndIncrement(value.intValue()), 0L, name + " twice: " + value);
                }
            });
        }
        together(actions);
        for (int value = 0; value < total; value++) {
            check(seen.get(value), 1L, name + " lost: " + value);
        }
    }

    /** With one producer of rising values, the head seen by a bystander never falls. */
    private static void peekNeverGoesBack() throws Exception {
        for (Bounded queue : bounded(4)) {
            if (!queue.name().startsWith("Mpmc")) {
                continue;
            }
            AtomicInteger remaining = new AtomicInteger(PER_PRODUCER);
            Action consumer = () -> {
                while (remaining.get() > 0) {
                    if (queue.poll().get() != null) {
                        remaining.getAndDecrement();
                    }
                }
            };
            together(List.of(consumer, consumer, () -> {
                for (long value = 0; value < PER_PRODUCER; value++) {
                    while (!queue.offer().apply(value)) {
                        Thread.yield();
                    }
                }
            }, () -> {
                long highest = -1;
                while (remaining.get() > 0) {
                    Long head = queue.peek().get();
                    check(head == null || head >= highest, true, queue.name() + " peek fell");
                    highest = head == null ? highest : head;
                }
            }));
        }
    }

    private static void arrayBlocking() throws Exception {
        Random random = new Random(11);
        for (int capacity : new int[] {1, 3, 10}) {
            ArrayBlockingLongQueue queue = new ArrayBlockingLongQueue(capacity);
            Queue<Long> model = new ArrayDeque<>();
            for (int step = 0; step < STEPS / 10; step++) {
                long value = value(random);
                boolean room = model.size() < capacity;
                switch (random.nextInt(7)) {
                    case 0 -> check(queue.offer(value), room && model.add(value), "offer");
                    case 1 -> check(queue.offer(value, 0, TimeUnit.SECONDS),
                            room && model.add(value), "timed offer");
                    case 2 -> check(orNull(queue::pollOrDefault), model.poll(), "poll");
                    case 3 -> check(orNull(queue::peekOrDefault), model.peek(), "peek");
                    case 4 -> check(queue.remainingCapacity(), capacity - model.size(), "room");
                    case 5 -> {
                        if (!model.isEmpty()) {
                            check(queue.take(), model.poll(), "take");
                        } else {
                            queue.put(value);
                            model.add(value);
                        }
                    }
                    default -> {
                        check(queue.size(), model.size(), "size");
                        if (random.nextInt(20) == 0) {
                            queue.clear();
                            model.clear();
                        }
                    }
                }
            }
        }
        ArrayBlockingLongQueue full = new ArrayBlockingLongQueue(1);
        full.put(5);
        check(full.offer(6, 1, TimeUnit.MILLISECONDS), false, "timed offer to a full queue");
        interrupted(() -> full.put(7));
        interrupted(() -> full.offer(7, 1, TimeUnit.HOURS));
        check(full.take(), 5L, "the value before the interrupted waits");
        interrupted(full::take);
        check(full.size(), 0, "nothing was added by an interrupted wait");
    }

    private static void priorityBlocking() throws Exception {
        Random random = new Random(12);
        PriorityBlockingLongQueue queue = new PriorityBlockingLongQueue();
        Queue<Long> model = new PriorityQueue<>();
        for (int step = 0; step < STEPS; step++) {
            long value = value(random);
            switch (random.nextInt(8)) {
                case 0, 1 -> check(queue.offer(value), model.add(value), "offer");
                case 2 -> {
                    queue.put(value);
                    model.add(value);
                }
                case 3 -> check(orNull(queue::pollOrDefault), model.poll(), "poll");
                case 4 -> check(queue.poll(0, TimeUnit.SECONDS, MISSING),
                        Objects.requireNonNullElse(model.poll(), MISSING), "timed poll");
                case 5 -> check(orNull(queue::peekOrDefault), model.peek(), "peek");
                case 6 -> {
                    if (!model.isEmpty()) {
                        check(queue.take(), model.poll(), "take");
                    }
                }
                default -> {
                    check(queue.size(), model.size(), "size");
                    if (random.nextInt(1000) == 0) {
                        queue.clear();
                        model.clear();
                    }
                }
            }
        }
        queue.clear();
        check(queue.poll(1, TimeUnit.MILLISECONDS, 42), 42L, "timed poll of an empty queue");
        interrupted(queue::take);
        interrupted(() -> queue.poll(1, TimeUnit.HOURS, 0));
        AtomicLongArray seen = new AtomicLongArray(3 * PER_PRODUCER);
        Action taker = () -> {
            for (int count = 0; count < PER_PRODUCER; count++) {
                seen.getAndIncrement((int) queue.take());
            }
        };
        together(List.of(taker, taker, taker, adder(queue, 0), adder(queue, 1), adder(queue, 2)));
        for (int value = 0; value < seen.length(); value++) {
            check(seen.get(value), 1L, "PriorityBlockingLongQueue value " + value);
        }
    }

    private static Action adder(PriorityBlockingLongQueue queue, int producer) {
        return () -> {
            for (int value = 0; value < PER_PRODUCER; value++) {
                queue.put(producer * PER_PRODUCER + value);
            }
        };
    }

    private static void deque() {
        Random random = new Random(13);
        ConcurrentLongLinkedDeque deque = new ConcurrentLongLinkedDeque();
        Deque<Long> model = new ArrayDeque<>();
        for (int step = 0; step < STEPS; step++) {
            long value = value(random);
            switch (random.nextInt(9)) {
                case 0 -> {
                    deque.addFirst(value);
                    model.addFirst(value);
                }
                case 1 -> {
                    deque.addLast(value);
                    model.addLast(value);
                }
                case 2 -> check(deque.offer(value), model.offer(value), "offer");
                case 3 -> check(orNull(deque::pollFirstOrDefault), model.pollFirst(), "pollFirst");
                case 4 -> check(orNull(deque::pollLastOrDefault), model.pollLast(), "pollLast");
                case 5 -> check(orNull(deque::peekFirstOrDefault), model.peekFirst(), "peekFirst");
                case 6 -> check(deque.remove(value), model.removeFirstOccurrence(value), "remove");
                case 7 -> check(deque.isEmpty(), model.isEmpty(), "isEmpty");
                default -> {
                    check(deque.size(), model.size(), "size");
                    if (random.nextInt(1000) == 0) {
                        deque.clear();
                        model.clear();
                    }
                }
            }
        }
    }

    private static void multiset() throws Exception {
        Random random = new Random(14);
        ConcurrentLongMultiset multiset = new ConcurrentLongMultiset();
        Map<Long, Integer> model = new HashMap<>();
        for (int step = 0; step < STEPS; step++) {
            long element = value(random);
            int amount = random.nextInt(4);
            int old = model.getOrDefault(element, 0);
            int next = old;
            switch (random.nextInt(6)) {
                case 0 -> {
                    check(multiset.add(element, amount), old, "add");
                    next = old + amount;
                }
                case 1 -> {
                    check(multiset.remove(element, amount), old, "remove");
                    next = Math.max(0, old - amount);
                }
                case 2 -> {
                    check(multiset.setCount(element, amount), old, "set");
                    next = amount;
                }
                case 3 -> {
                    check(multiset.setCount(element, 1, amount), old == 1, "conditional set");
                    next = old == 1 ? amount : old;
                }
                case 4 -> check(multiset.count(element), old, "count");
                default -> check(multiset.size(),
                        model.values().stream().mapToInt(Integer::intValue).sum(), "size");
            }
            if (next == 0) {
                model.remove(element);
            } else {
                model.put(element, next);
            }
            if (step % 5000 == 4999) {
                multiset.clear();
                model.clear();
            }
        }
        multiset.clear();
        refuses(IllegalArgumentException.class, () -> multiset.add(1, -1));
        refuses(IllegalArgumentException.class, () -> multiset.remove(1, -1));
        refuses(IllegalArgumentException.class, () -> multiset.setCount(1, -1));
        refuses(IllegalArgumentException.class, () -> multiset.setCount(1, -1, 0));
        refuses(IllegalArgumentException.class, () -> multiset.setCount(1, 0, -1));
        multiset.add(1, Integer.MAX_VALUE);
        refuses(IllegalArgumentException.class, () -> multiset.add(1, 1));
        multiset.add(2, 5);
        check(multiset.size(), Integer.MAX_VALUE, "a size above the int range");
        multiset.clear();
        Action adder = () -> {
            for (int step = 0; step < PER_PRODUCER; step++) {
                multiset.add(step % 100, 1);
            }
        };
        together(List.of(adder, adder, adder, adder));
        for (int element = 0; element < 100; element++) {
            check(multiset.count(element), 4 * PER_PRODUCER / 100, "concurrent count");
        }
        check(multiset.size(), 4 * PER_PRODUCER, "concurrent size");
    }

    private static void sortedSet() throws Exception {
        Random random = new Random(15);
        ConcurrentSkipLongSet set = new ConcurrentSkipLongSet();
        ConcurrentSkipListSet<Long> model = new ConcurrentSkipListSet<>();
        for (int step = 0; step < STEPS; step++) {
            long value = value(random);
            switch (random.nextInt(11)) {
                case 0, 1 -> check(set.add(value), model.add(value), "add");
                case 2 -> check(set.remove(value), model.remove(value), "remove");
                case 3 -> check(set.contains(value), model.contains(value), "contains");
                case 4 -> check(orNone(set::first),
                        model.isEmpty() ? null : model.first(), "first");
                case 5 -> check(orNone(set::last),
                        model.isEmpty() ? null : model.last(), "last");
                case 6 -> check(orNone(() -> set.ceiling(value)), model.ceiling(value), "ceiling");
                case 7 -> check(orNone(() -> set.floor(value)), model.floor(value), "floor");
                case 8 -> check(orNone(set::pollFirst), model.pollFirst(), "pollFirst");
                case 9 -> check(set.size(), model.size(), "size");
                default -> {
                    if (random.nextInt(100) == 0) {
                        List<Long> walked = new ArrayList<>();
                        set.forEach(walked::add);
                        check(walked, List.copyOf(model), "forEach");
                        set.clear();
                        model.clear();
                    }
                }
            }
        }
        set.clear();
        together(List.of(range(set, 0), range(set, 1), range(set, 2), () -> {
            for (int step = 0; step < 1000; step++) {
                long[] last = {-1};
                set.forEach(value -> {
                    check(value > last[0], true, "ascending walk");
                    last[0] = value;
                });
            }
        }));
        check(set.size(), 3 * 1000, "concurrent adds");
        check(set.last(), 2999L, "concurrent last");
    }

    private static Action range(ConcurrentSkipLongSet set, int part) {
        return () -> {
            for (int round = 0; round < 10; round++) {
                for (int value = part; value < 3000; value += 3) {
                    set.add(value);
                    if (round < 9) {
                        check(set.remove(value), true, "own value");
                    }
                }
            }
        };
    }

    private static void sortedMap() throws Exception {
        Random random = new Random(16);
        ConcurrentSkipLongLongMap map = new ConcurrentSkipLongLongMap();
        ConcurrentSkipListMap<Long, Long> model = new ConcurrentSkipListMap<>();
        for (int step = 0; step < STEPS; step++) {
            long key = value(random);
            long value = value(random);
            switch (random.nextInt(12)) {
                case 0, 1 -> check(map.put(key, value), orZero(model.put(key, value)), "put");
                case 2 -> check(map.putIfAbsent(key, value),
                        orZero(model.putIfAbsent(key, value)), "putIfAbsent");
                case 3 -> check(map.remove(key), orZero(model.remove(key)), "remove");
                case 4 -> check(map.getOrDefault(key, MISSING),
                        model.getOrDefault(key, MISSING), "getOrDefault");
                case 5 -> check(map.containsKey(key), model.containsKey(key), "containsKey");
                case 6 -> check(orNone(map::firstKey),
                        model.isEmpty() ? null : model.firstKey(), "firstKey");
                case 7 -> check(orNone(map::lastKey),
                        model.isEmpty() ? null : model.lastKey(), "lastKey");
                case 8 -> check(orNone(() -> map.ceilingKey(key)),
                        model.ceilingKey(key), "ceilingKey");
                case 9 -> check(orNone(() -> map.floorKey(key)), model.floorKey(key), "floorKey");
                case 10 -> check(map.size(), model.size(), "size");
                default -> {
                    if (random.nextInt(100) == 0) {
                        List<Long> walked = new ArrayList<>();
                        map.forEach((k, v) -> walked.addAll(List.of(k, v)));
                        List<Long> expected = new ArrayList<>();
                        model.forEach((k, v) -> expected.addAll(List.of(k, v)));
                        check(walked, expected, "forEach");
                        map.clear();
                        model.clear();
                    }
                }
            }
        }
        map.clear();
        List<Action> writers = new ArrayList<>();
        for (int part = 0; part < 4; part++) {
            int first = part;
            writers.add(() -> {
                for (int key = first; key < 4000; key += 4) {
                    check(map.put(key, -key), 0L, "first put");
                    check(map.getOrDefault(key, MISSING), (long) -key, "own value");
                }
            });
        }
        together(writers);
        check(map.size(), 4000, "concurrent puts");
    }

    private static long orZero(Long value) {
        return value == null ? 0 : value;
    }

    private interface LongAccess {
        long get();
    }

    private static Long orNone(LongAccess access) {
        try {
            return access.get();
        } catch (NoSuchElementException expected) {
            return null;
        }
    }

    /** Mostly a few small values, so hits are common, and sometimes the ends of the range. */
    private static long value(Random random) {
        return random.nextInt(10) == 0 ? EDGES[random.nextInt(EDGES.length)]
                : random.nextInt(300) - 100;
    }

    /** Runs the actions on one thread each and fails with the first problem any of them had. */
    private static void together(Collection<Action> actions) throws Exception {
        AtomicReference<Throwable> problem = new AtomicReference<>();
        List<Thread> threads = new ArrayList<>();
        for (Action action : actions) {
            Thread thread = new Thread(() -> {
                try {
                    action.run();
                } catch (Throwable failure) {
                    problem.compareAndSet(null, failure);
                }
            });
            thread.setDaemon(true);
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            while (thread.isAlive() && problem.get() == null) {
                thread.join(100);
            }
        }
        if (problem.get() != null) {
            throw new AssertionError("a thread failed", problem.get());
        }
    }

    /** The action waits; an interrupt ends the wait with InterruptedException. */
    private static void interrupted(Action waiting) throws Exception {
        Thread.currentThread().interrupt();
        refuses(InterruptedException.class, waiting);
        AtomicReference<Throwable> outcome = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            try {
                waiting.run();
            } catch (Throwable failure) {
                outcome.set(failure);
            }
        });
        thread.start();
        while (thread.getState() != Thread.State.WAITING
                && thread.getState() != Thread.State.TIMED_WAITING) {
            check(thread.isAlive(), true, "the thread waits");
            Thread.sleep(1);
        }
        thread.interrupt();
        thread.join();
        check(outcome.get() instanceof InterruptedException, true, "outcome " + outcome.get());
    }

    private static void refuses(Class<? extends Exception> expected, Action action) {
        try {
            action.run();
        } catch (Exception refused) {
            check(refused.getClass(), expected, "refusal");
            return;
        }
        throw new AssertionError("not refused with " + expected);
    }

    private static void check(Object actual, Object expected, String what) {
        if (!Objects.equals(actual, expected)) {
            throw new AssertionError(what + ": " + actual + " instead of " + expected);
        }
    }
}
