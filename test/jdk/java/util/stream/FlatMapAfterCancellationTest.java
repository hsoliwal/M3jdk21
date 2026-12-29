// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary Once a short-circuiting operation has its answer, flatMap takes no
 *          element of a later mapped stream, as in JDK 21, also when mapMulti
 *          pushes further elements after that (a mapped stream that never
 *          yields must not hang findFirst)
 * @run main/othervm FlatMapAfterCancellationTest
 */

import java.util.List;
import java.util.function.Supplier;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;

public class FlatMapAfterCancellationTest {
    private static int checks;
    private static int failed;

    /** A mapped stream whose first element must never be taken. */
    private static <T> Stream<T> refused() {
        return Stream.generate(() -> {
            throw new IllegalStateException("element taken after cancellation");
        });
    }

    private static IntStream refusedInt() {
        return IntStream.generate(() -> {
            throw new IllegalStateException("element taken after cancellation");
        });
    }

    private static LongStream refusedLong() {
        return LongStream.generate(() -> {
            throw new IllegalStateException("element taken after cancellation");
        });
    }

    private static DoubleStream refusedDouble() {
        return DoubleStream.generate(() -> {
            throw new IllegalStateException("element taken after cancellation");
        });
    }

    /** 1, then -1 in the same push, so -1 arrives after the downstream has cancelled. */
    private static Stream<Integer> burst() {
        return Stream.of(1).mapMulti((x, sink) -> {
            sink.accept(x);
            sink.accept(-x);
        });
    }

    private static Stream<Integer> ref() {
        return burst().flatMap(x -> x > 0 ? Stream.of(x) : refused());
    }

    private static IntStream refToInt() {
        return burst().flatMapToInt(x -> x > 0 ? IntStream.of(x) : refusedInt());
    }

    private static LongStream refToLong() {
        return burst().flatMapToLong(x -> x > 0 ? LongStream.of(x) : refusedLong());
    }

    private static DoubleStream refToDouble() {
        return burst().flatMapToDouble(x -> x > 0 ? DoubleStream.of(x) : refusedDouble());
    }

    private static IntStream ints() {
        return IntStream.of(1).mapMulti((x, sink) -> {
            sink.accept(x);
            sink.accept(-x);
        }).flatMap(x -> x > 0 ? IntStream.of(x) : refusedInt());
    }

    private static LongStream longs() {
        return LongStream.of(1).mapMulti((x, sink) -> {
            sink.accept(x);
            sink.accept(-x);
        }).flatMap(x -> x > 0 ? LongStream.of(x) : refusedLong());
    }

    private static DoubleStream doubles() {
        return DoubleStream.of(1).mapMulti((x, sink) -> {
            sink.accept(x);
            sink.accept(-x);
        }).flatMap(x -> x > 0 ? DoubleStream.of(x) : refusedDouble());
    }

    private static void check(String name, Supplier<Object> run, Object expected) {
        checks++;
        Object actual;
        try {
            actual = run.get();
        } catch (RuntimeException e) {
            actual = e.toString();
        }
        if (!expected.equals(actual)) {
            failed++;
            System.out.println("FAIL " + name + ": expected " + expected + ", got " + actual);
        }
    }

    public static void main(String[] args) {
        check("Stream.flatMap findFirst", () -> ref().findFirst().orElseThrow(), 1);
        check("Stream.flatMap anyMatch", () -> ref().anyMatch(x -> x > 0), true);
        check("Stream.flatMap allMatch", () -> ref().allMatch(x -> x < 0), false);
        check("Stream.flatMap noneMatch", () -> ref().noneMatch(x -> x > 0), false);
        check("Stream.flatMap limit", () -> ref().limit(1).toList(), List.of(1));
        check("Stream.flatMap takeWhile", () -> ref().takeWhile(x -> x < 0).count(), 0L);

        check("Stream.flatMapToInt findFirst", () -> refToInt().findFirst().orElseThrow(), 1);
        check("Stream.flatMapToInt anyMatch", () -> refToInt().anyMatch(x -> x > 0), true);
        check("Stream.flatMapToInt limit", () -> refToInt().limit(1).sum(), 1);
        check("Stream.flatMapToLong findFirst", () -> refToLong().findFirst().orElseThrow(), 1L);
        check("Stream.flatMapToLong noneMatch", () -> refToLong().noneMatch(x -> x > 0), false);
        check("Stream.flatMapToLong limit", () -> refToLong().limit(1).sum(), 1L);
        check("Stream.flatMapToDouble findFirst", () -> refToDouble().findFirst().orElseThrow(), 1.0);
        check("Stream.flatMapToDouble allMatch", () -> refToDouble().allMatch(x -> x < 0), false);
        check("Stream.flatMapToDouble limit", () -> refToDouble().limit(1).sum(), 1.0);

        check("IntStream.flatMap findFirst", () -> ints().findFirst().orElseThrow(), 1);
        check("IntStream.flatMap anyMatch", () -> ints().anyMatch(x -> x > 0), true);
        check("IntStream.flatMap limit", () -> ints().limit(1).sum(), 1);
        check("LongStream.flatMap findFirst", () -> longs().findFirst().orElseThrow(), 1L);
        check("LongStream.flatMap noneMatch", () -> longs().noneMatch(x -> x > 0), false);
        check("LongStream.flatMap limit", () -> longs().limit(1).sum(), 1L);
        check("DoubleStream.flatMap findFirst", () -> doubles().findFirst().orElseThrow(), 1.0);
        check("DoubleStream.flatMap allMatch", () -> doubles().allMatch(x -> x < 0), false);
        check("DoubleStream.flatMap limit", () -> doubles().limit(1).sum(), 1.0);

        // Unchanged: without a short-circuiting operation every element is taken, a later
        // mapped stream is read while the downstream still wants elements, the rest of the
        // current mapped stream is not, and infinite mapped streams still short-circuit.
        check("all elements without short-circuit", () -> burst().flatMap(x -> Stream.of(x, x)).toList(),
                List.of(1, 1, -1, -1));
        check("later mapped streams are read", () -> Stream.of(1, 2, 3).flatMap(x -> Stream.of(x, 10 * x))
                .filter(x -> x == 30).findFirst().orElseThrow(), 30);
        check("rest of a mapped stream is not taken", () -> Stream.of(1)
                .flatMap(x -> Stream.concat(Stream.of(x), refused())).findFirst().orElseThrow(), 1);
        check("infinite mapped stream", () -> Stream.of(1).flatMap(x -> Stream.iterate(x, y -> y + 1))
                .limit(3).toList(), List.of(1, 2, 3));
        check("nested infinite mapped streams", () -> Stream.iterate(1, x -> x + 1)
                .flatMap(x -> Stream.iterate(x, y -> y + 1).flatMap(y -> Stream.of(y, -y)))
                .skip(3).findFirst().orElseThrow(), -2);
        check("mapMulti burst into map", () -> burst().map(x -> 2 * x).findFirst().orElseThrow(), 2);

        System.out.println("FLATMAP_AFTER_CANCELLATION checks=" + checks + " failed=" + failed);
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
    }
}
