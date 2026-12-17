/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The event publishers follow the rules of java.util.concurrent.Flow: no event before
 *          onSubscribe has returned, never more events than requested, one event at a time
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main EventDemandTest
 */

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.function.Function;
import java.util.function.LongConsumer;

import jdk.internal.m3.paradigm.context.AbstractCacheEventPublisher;
import jdk.internal.m3.paradigm.context.AbstractFactoryEventPublisher;
import jdk.internal.m3.paradigm.context.AbstractObservableContext;
import jdk.internal.m3.paradigm.context.AbstractRegistryEventPublisher;
import jdk.internal.m3.paradigm.context.ICacheEventPublisher;
import jdk.internal.m3.paradigm.context.ICacheEventPublisher.CacheEvent;
import jdk.internal.m3.paradigm.context.IFactoryEventPublisher;
import jdk.internal.m3.paradigm.context.IFactoryEventPublisher.FactoryEvent;
import jdk.internal.m3.paradigm.context.IObservableContext.ChangeType;
import jdk.internal.m3.paradigm.context.IObservableContext.ContextChange;
import jdk.internal.m3.paradigm.context.IRegistryEventPublisher;
import jdk.internal.m3.paradigm.context.IRegistryEventPublisher.RegistryEvent;

public class EventDemandTest {
    static final class Cache extends AbstractCacheEventPublisher { }
    static final class Factory extends AbstractFactoryEventPublisher { }
    static final class Registry extends AbstractRegistryEventPublisher { }
    static final class Changes extends AbstractObservableContext {
        void send(ContextChange change) { emit(change); }
    }

    /** A publisher, with a way to publish and to read the number of an event. */
    record Source<T>(String name, Flow.Publisher<T> publisher, LongConsumer send,
                     Function<T, Long> number) { }

    public static void main(String[] args) throws Exception {
        for (IRegistryEventPublisher p
                : List.of(IRegistryEventPublisher.create(), new Registry())) {
            check(new Source<>(p.getClass().getName(), p,
                    n -> p.publish(RegistryEvent.lookupHit("id", n)), RegistryEvent::lookupTime));
        }
        for (IFactoryEventPublisher p : List.of(IFactoryEventPublisher.create(), new Factory())) {
            check(new Source<>(p.getClass().getName(), p,
                    n -> p.publish(new FactoryEvent(null, null, null, null, n)),
                    FactoryEvent::timestamp));
        }
        for (ICacheEventPublisher p : List.of(ICacheEventPublisher.create(), new Cache())) {
            check(new Source<>(p.getClass().getName(), p,
                    n -> p.publish(new CacheEvent(null, null, 0, 0, n)), CacheEvent::timestamp));
        }
        Changes changes = new Changes();
        check(new Source<>("Changes", changes,
                n -> changes.send(new ContextChange(null, ChangeType.LINKED, null, null, n)),
                ContextChange::timestamp));
    }

    private static <T> void check(Source<T> source) throws Exception {
        // No demand, no event; what waits is handed over when it is asked for.
        Probe<T> slow = new Probe<>(source, 0);
        source.publisher().subscribe(slow);
        source.send().accept(1);
        source.send().accept(2);
        source.send().accept(3);
        equal(source, List.of(), slow.seen);
        slow.subscription.request(2);
        equal(source, List.of(1L, 2L), slow.seen);
        slow.subscription.request(Long.MAX_VALUE);
        slow.subscription.request(Long.MAX_VALUE);
        source.send().accept(4);
        equal(source, List.of(1L, 2L, 3L, 4L), slow.seen);
        slow.subscription.cancel();
        source.send().accept(5);
        equal(source, 4, slow.seen.size());

        // A subscriber that never asks does not collect events without end.
        Probe<T> idle = new Probe<>(source, 0);
        source.publisher().subscribe(idle);
        for (int n = 0; n < 10_000; n++) source.send().accept(n);
        idle.subscription.request(Long.MAX_VALUE);
        equal(source, Flow.defaultBufferSize(), idle.seen.size());
        idle.subscription.cancel();

        // A demand that is not positive ends the subscription with an error.
        Probe<T> wrong = new Probe<>(source, 0);
        source.publisher().subscribe(wrong);
        wrong.subscription.request(0);
        source.send().accept(6);
        equal(source, IllegalArgumentException.class, wrong.error.getClass());
        equal(source, List.of(), wrong.seen);

        // An event published while onSubscribe runs comes after onSubscribe.
        Probe<T> early = new Probe<>(source, 1) {
            @Override public void onSubscribe(Flow.Subscription s) {
                super.onSubscribe(s);
                source.send().accept(7);
                equal(source, List.of(), seen);
            }
        };
        source.publisher().subscribe(early);
        equal(source, List.of(7L), early.seen);
        early.subscription.cancel();

        // A subscriber that cancels in onSubscribe is gone, one that fails there as well.
        Probe<T> gone = new Probe<>(source, 1) {
            @Override public void onSubscribe(Flow.Subscription s) { s.cancel(); }
        };
        source.publisher().subscribe(gone);
        source.send().accept(8);
        equal(source, List.of(), gone.seen);
        try {
            source.publisher().subscribe(null);
            throw new AssertionError(source.name() + ": null subscriber");
        } catch (NullPointerException expected) {
            source.send().accept(9);
        }

        // Two threads publish; the subscriber sees every event, one at a time.
        Probe<T> busy = new Probe<>(source, Long.MAX_VALUE) {
            private boolean inside;
            @Override public void onNext(T event) {
                if (inside) throw new AssertionError(source.name() + ": two events at a time");
                inside = true;
                if (seen.size() % 64 == 0) Thread.yield();
                super.onNext(event);
                inside = false;
            }
        };
        source.publisher().subscribe(busy);
        CountDownLatch start = new CountDownLatch(1);
        Thread[] threads = new Thread[2];
        for (int t = 0; t < threads.length; t++) {
            int base = t * 10_000;
            threads[t] = new Thread(() -> {
                try {
                    start.await();
                } catch (InterruptedException stop) {
                    return;
                }
                for (int n = 0; n < 2_000; n++) source.send().accept(base + n);
            });
            threads[t].start();
        }
        start.countDown();
        for (Thread thread : threads) thread.join();
        busy.subscription.cancel();
        equal(source, 4_000, busy.seen.size());
        equal(source, 4_000L, busy.seen.stream().distinct().count());
    }

    private static class Probe<T> implements Flow.Subscriber<T> {
        final Source<T> source;
        final long first;
        final List<Long> seen = Collections.synchronizedList(new ArrayList<>());
        volatile Flow.Subscription subscription;
        volatile Throwable error;

        Probe(Source<T> source, long first) {
            this.source = source;
            this.first = first;
        }
        @Override public void onSubscribe(Flow.Subscription s) {
            subscription = s;
            if (first > 0) s.request(first);
        }
        @Override public void onNext(T event) { seen.add(source.number().apply(event)); }
        @Override public void onError(Throwable failure) { error = failure; }
        @Override public void onComplete() { }
    }

    private static void equal(Source<?> source, Object wanted, Object got) {
        if (!wanted.equals(got)) {
            throw new AssertionError(source.name() + ": wanted " + wanted + ", got " + got);
        }
    }
}
