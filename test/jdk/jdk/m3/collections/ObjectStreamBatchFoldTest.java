/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 *
 * @test
 * @summary One-array batchFold differential against existing ObjectStream.batch
 * @modules jdk.m3.collections
 * @run main/othervm ObjectStreamBatchFoldTest
 */
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import jdk.m3.collections.ObjectStream;

public final class ObjectStreamBatchFoldTest {
    private static long checks;
    private ObjectStreamBatchFoldTest() { }
    private static void eq(Object expected, Object actual) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("expected=" + expected + ", actual=" + actual);
        }
    }
    private static void fails(Class<? extends Throwable> kind, Runnable work) {
        checks++;
        try { work.run(); }
        catch (Throwable ex) {
            if (kind.isInstance(ex)) return;
            throw new AssertionError("wrong failure type", ex);
        }
        throw new AssertionError("missing expected failure");
    }
    private static ObjectStream<String> fold(ObjectStream<Integer> src,
            int width, ObjectStream.TailPolicy policy) {
        return src.batchFold(width, policy, () -> new int[2],
                (a, v) -> { a[0]++; a[1] += v == null ? 0 : v; },
                a -> a[0] + ":" + a[1]);
    }
    private static void boundaries() {
        var src = ObjectStream.snapshot(Arrays.asList(1, null, 3, 4, 5));
        eq(List.of("2:1", "2:7", "1:5"), fold(src, 2,
                ObjectStream.TailPolicy.INCLUDE).toBoundedList(3));
        eq(List.of("2:1", "2:7"), fold(src, 2,
                ObjectStream.TailPolicy.DROP).toBoundedList(2));
        AtomicInteger factories = new AtomicInteger();
        AtomicInteger callbacks = new AtomicInteger();
        var plan = src.batchFold(2, ObjectStream.TailPolicy.DROP,
                () -> { factories.incrementAndGet(); return new int[1]; },
                (a, v) -> { callbacks.incrementAndGet(); a[0]++; }, a -> a[0]);
        eq(0, factories.get());
        eq(List.of(2, 2), plan.toBoundedList(2));
        eq(2, factories.get());
        eq(4, callbacks.get());
        eq(List.of(2, 2), plan.toBoundedList(2));
        eq(4, factories.get());
        eq(8, callbacks.get());
        eq(List.of(), fold(ObjectStream.snapshot(List.<Integer>of()), 2,
                ObjectStream.TailPolicy.INCLUDE).toBoundedList(0));
        fails(IllegalArgumentException.class,
                () -> fold(src, 0, ObjectStream.TailPolicy.INCLUDE));
        fails(IllegalArgumentException.class,
                () -> fold(src, 65537, ObjectStream.TailPolicy.INCLUDE));
        fails(NullPointerException.class,
                () -> src.batchFold(2, null, () -> new int[1], (a, v) -> {}, a -> a[0]));
    }
    private static void lifecycle() {
        AtomicInteger closes = new AtomicInteger();
        var once = ObjectStream.once(Stream.of(1, 2, 3).onClose(closes::incrementAndGet));
        var result = fold(once, 2, ObjectStream.TailPolicy.INCLUDE);
        eq(false, result.replayable());
        eq(List.of("2:3"), result.limit(1).toBoundedList(1));
        eq(1, closes.get());
        fails(IllegalStateException.class, result::count);
        AtomicInteger failuresClosed = new AtomicInteger();
        RuntimeException sentinel = new IllegalStateException("sentinel");
        var bad = ObjectStream.once(Stream.of(1, 2)
                .onClose(failuresClosed::incrementAndGet));
        checks++;
        try {
            bad.batchFold(2, ObjectStream.TailPolicy.INCLUDE,
                    () -> new int[1], (a, v) -> { throw sentinel; },
                    a -> a[0]).count();
            throw new AssertionError("missing sentinel");
        } catch (IllegalStateException actual) {
            if (actual != sentinel) throw new AssertionError("exception identity", actual);
        }
        eq(1, failuresClosed.get());
    }
    private static void randomized() {
        Random random = new Random(0x5a71c003deL);
        for (int trial = 0; trial < 1500; trial++) {
            int length = random.nextInt(130), width = random.nextInt(27) + 1;
            ArrayList<Integer> values = new ArrayList<>();
            for (int i = 0; i < length; i++) {
                values.add(random.nextInt(11) == 0 ? null : random.nextInt(51) - 25);
            }
            for (ObjectStream.TailPolicy policy : ObjectStream.TailPolicy.values()) {
                var src = ObjectStream.snapshot(values);
                var legacy = src.batch(width, policy).map(part -> {
                    int sum = 0;
                    for (Integer v : part) sum += v == null ? 0 : v;
                    return part.size() + ":" + sum;
                }).toBoundedList(length);
                eq(legacy, fold(src, width, policy).toBoundedList(length));
            }
        }
    }
    public static void main(String[] args) {
        boundaries(); lifecycle(); randomized();
        System.out.println("ObjectStreamBatchFoldTest PASS checks=" + checks);
    }
}
