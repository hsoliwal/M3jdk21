/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.internal.m3.paradigm.context;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Flow;

/**
 * One Flow subscriber of an event publisher. It gets the events in the order they were published,
 * one at a time, after onSubscribe has returned, and never more than it has requested. Beyond its
 * demand up to {@link Flow#defaultBufferSize()} events wait for it; later ones are dropped.
 */
final class DemandSubscription<T> implements Flow.Subscriber<T>, Flow.Subscription {
    private final Flow.Subscriber<? super T> subscriber;
    private final List<Flow.Subscriber<? super T>> subscribers;

    // Guarded by this. A busy subscription has one thread inside the subscriber.
    private final ArrayDeque<T> waiting = new ArrayDeque<>();
    private long demand;
    private boolean busy = true;
    private boolean done;

    // After an error the subscriber gets no event more, after completion only the waiting ones.
    private boolean ended;
    private Throwable error;

    /** Creates a subscription that leaves the given list when it ends. */
    DemandSubscription(Flow.Subscriber<? super T> subscriber,
                       List<Flow.Subscriber<? super T>> subscribers) {
        this.subscriber = Objects.requireNonNull(subscriber, "subscriber cannot be null");
        this.subscribers = subscribers;
    }

    /** Calls onSubscribe, then hands over the events published in the meantime. */
    void start() {
        try {
            subscriber.onSubscribe(this);
        } catch (Throwable failure) {
            cancel();
            throw failure;
        }
        drain();
    }

    @Override
    public void onNext(T event) {
        Objects.requireNonNull(event, "event");
        synchronized (this) {
            if (done || ended || waiting.size() - Flow.defaultBufferSize() >= demand) {
                return;
            }
            waiting.add(event);
            if (busy) {
                return;
            }
            busy = true;
        }
        drain();
    }

    @Override
    public void request(long n) {
        if (n <= 0) {
            end(new IllegalArgumentException("demand must be positive: " + n));
            return;
        }
        synchronized (this) {
            demand = demand + n < 0 ? Long.MAX_VALUE : demand + n;
            if (busy) {
                return;
            }
            busy = true;
        }
        drain();
    }

    @Override
    public void cancel() {
        synchronized (this) {
            done = true;
            waiting.clear();
        }
        subscribers.remove(this);
    }

    @Override
    public void onSubscribe(Flow.Subscription second) {
        second.cancel();
    }

    @Override
    public void onError(Throwable failure) {
        end(Objects.requireNonNull(failure, "failure"));
    }

    @Override
    public void onComplete() {
        end(null);
    }

    private void end(Throwable failure) {
        synchronized (this) {
            if (done || error != null) {
                return;
            }
            ended = true;
            error = failure;
            if (busy) {
                return;
            }
            busy = true;
        }
        drain();
    }

    /** Runs in the one thread that has set busy. */
    private void drain() {
        for (;;) {
            T event = null;
            synchronized (this) {
                boolean last = error != null || ended && waiting.isEmpty();
                if (done || !last && (demand == 0 || waiting.isEmpty())) {
                    busy = false;
                    return;
                }
                if (!last) {
                    event = waiting.remove();
                    if (demand != Long.MAX_VALUE) {
                        demand--;
                    }
                }
            }
            if (event == null) {
                cancel();
                if (error == null) {
                    subscriber.onComplete();
                } else {
                    subscriber.onError(error);
                }
                return;
            }
            boolean taken = false;
            try {
                subscriber.onNext(event);
                taken = true;
            } finally {
                if (!taken) {
                    synchronized (this) {
                        busy = false;
                    }
                }
            }
        }
    }
}
