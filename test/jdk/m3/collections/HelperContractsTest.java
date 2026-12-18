/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Contracts of the batch processor, the expiring map and the parsing and formatting
 *          helpers, the keyed parallel stream, and the SDK catalogue in the installed image
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @run main/othervm HelperContractsTest
 */

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import jdk.internal.m3.collections.BatchProcessor;
import jdk.internal.m3.collections.CollectionSdkNames;
import jdk.internal.m3.collections.ExpiringMapView;
import jdk.internal.m3.collections.FormatOps;
import jdk.internal.m3.collections.Ops;
import jdk.m3.collections.ObjectStream;

public class HelperContractsTest {
    /** Seconds to wait, longer by the timeout factor of jtreg on a slow machine. */
    private static long seconds(long seconds) {
        String factor = System.getProperty("test.timeout.factor", "1");
        return Math.round(seconds * Double.parseDouble(factor));
    }

    private static final Duration LONG = Duration.ofHours(1);

    public static void main(String[] args) throws Exception {
        parsesOff();
        formatsShortLimits();
        comparesWithOtherKeyTypes();
        readsTheCatalogue();
        closeLosesNoItem();
        closeWaitsForTheCallback();
        errorsAreRecorded();
        failingMapperEndsTheStream();
    }

    /** A checked exception that the compiler does not see must not leave the caller waiting. */
    private static void failingMapperEndsTheStream() throws Exception {
        ObjectStream<Integer> items = ObjectStream.snapshot(List.of(1, 2, 3, 4, 5, 6, 7, 8));
        for (Throwable thrown : List.of(new Exception("checked"),
                new InterruptedException("mapper"), new IllegalStateException("unchecked"),
                new AssertionError("error"))) {
            AtomicReference<Throwable> seen = new AtomicReference<>();
            Thread caller = new Thread(() -> {
                try {
                    items.parallelByKey(i -> i % 3).mapOrdered(i -> {
                        if (i == 5) {
                            HelperContractsTest.<RuntimeException>sneak(thrown);
                        }
                        return i;
                    }, 3, 4, 8);
                } catch (Throwable failure) {
                    seen.set(failure);
                }
            });
            caller.setDaemon(true);
            caller.start();
            caller.join(seconds(20) * 1_000L);
            Throwable failure = seen.get();
            check(caller.isAlive(), false, "still waiting after " + thrown);
            check(failure == thrown || failure != null && failure.getCause() == thrown, true,
                    "failure reported for " + thrown + ": " + failure);
        }
    }

    @SuppressWarnings("unchecked")
    private static <X extends Throwable> void sneak(Throwable thrown) throws X {
        throw (X) thrown;
    }

    private static void parsesOff() {
        check(Ops.parseBoolean(" Off ", true), false, "off");
        check(Ops.parseBoolean("on", false), true, "on");
        check(Ops.parseBoolean("of", true), true, "of, not a word for false");
    }

    private static void formatsShortLimits() {
        for (int max = 0; max < 8; max++) {
            check(FormatOps.truncate("abcdefgh", max).length(), max, "truncated length");
            check(FormatOps.truncateMiddle("abcdefgh", max).length() <= max, true,
                    "length without the middle");
        }
        check(FormatOps.truncate("abcdefgh", 2), "ab", "two characters");
        check(FormatOps.truncate("abcdefgh", 5), "ab...", "five characters");
        check(FormatOps.formatDecimal(5.4, 0), "5", "no decimals");
        check(FormatOps.formatDecimal(0.25, 1), "0.2", "one decimal");
    }

    private static void comparesWithOtherKeyTypes() {
        ExpiringMapView<Integer, String> numbers = new ExpiringMapView<>();
        numbers.put(1, "one");
        check(numbers.equals(new TreeMap<>(Map.of("1", "one"))), false, "a map of strings");
        check(numbers.equals(new TreeMap<>(Map.of(1, "one"))), true, "the same mapping");
    }

    private static void readsTheCatalogue() throws ClassNotFoundException {
        check(CollectionSdkNames.size() > 0, true, "families in the catalogue");
        for (CollectionSdkNames.Family family : CollectionSdkNames.all()) {
            if (family.hasExistingM3Backend()) {
                Class.forName(family.existingM3Owner(), false,
                        CollectionSdkNames.class.getClassLoader());
            }
        }
    }

    /** Five items, one of which waits for space in the queue while the processor closes. */
    private static void closeLosesNoItem() throws Exception {
        for (int round = 0; round < 300; round++) {
            Set<String> processed = new ConcurrentSkipListSet<>();
            CountDownLatch entered = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            BatchProcessor<String> batches = BatchProcessor.create(
                    new BatchProcessor.Config(2, LONG, 2), batch -> {
                        entered.countDown();
                        await(release);
                        processed.addAll(batch);
                    });
            List<Thread> threads = new ArrayList<>();
            threads.add(adding(batches, "a", "b"));
            await(entered);
            threads.add(adding(batches, "c", "d"));
            while (batches.pending() != 2) {
                Thread.onSpinWait();
            }
            Thread last = adding(batches, "e");
            threads.add(last);
            while (last.getState() != Thread.State.WAITING) {
                Thread.onSpinWait();
            }
            Thread closing = Thread.ofPlatform().start(batches::close);
            while (!batches.isClosed()) {
                Thread.onSpinWait();
            }
            release.countDown();
            closing.join();
            for (Thread thread : threads) {
                thread.join();
            }
            check(new TreeSet<>(processed).toString(), "[a, b, c, d, e]", "items, round " + round);
        }
    }

    private static Thread adding(BatchProcessor<String> batches, String... items) {
        return Thread.ofPlatform().start(() -> {
            for (String item : items) {
                batches.add(item);
            }
        });
    }

    private static void closeWaitsForTheCallback() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        AtomicBoolean finished = new AtomicBoolean();
        BatchProcessor<String> batches = BatchProcessor.create(
                new BatchProcessor.Config(1, LONG, 1), batch -> {
                    entered.countDown();
                    try {
                        Thread.sleep(200);
                    } catch (InterruptedException unexpected) {
                        throw new AssertionError(unexpected);
                    }
                    finished.set(true);
                });
        Thread adding = adding(batches, "a");
        await(entered);
        batches.close();
        check(finished.get(), true, "a finished callback after close");
        adding.join();
    }

    /** An error in the timed callback appears in a later call. */
    private static void errorsAreRecorded() throws Exception {
        Error planned = new AssertionError("planned");
        CountDownLatch entered = new CountDownLatch(1);
        BatchProcessor<String> batches = BatchProcessor.create(
                new BatchProcessor.Config(10, Duration.ofMillis(1), 10), batch -> {
                    entered.countDown();
                    throw planned;
                });
        batches.add("a");
        await(entered);
        Thread.sleep(50);
        try {
            batches.close();
        } catch (IllegalStateException expected) {
            check(expected.getCause(), planned, "the recorded error");
            return;
        }
        throw new AssertionError("the error was lost");
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException unexpected) {
            throw new AssertionError(unexpected);
        }
    }

    private static void check(Object actual, Object expected, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": " + actual + " instead of " + expected);
        }
    }
}
