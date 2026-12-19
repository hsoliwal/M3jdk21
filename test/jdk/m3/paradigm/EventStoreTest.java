/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary An event store replays and counts the events its subclass keeps, the store in memory
 *          can be written while it is replayed, and a collapse never reports more events than
 *          there were
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main EventStoreTest
 */

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import jdk.internal.m3.paradigm.context.AbstractContextCollapse;
import jdk.internal.m3.paradigm.context.AbstractEventStore;
import jdk.internal.m3.paradigm.context.IContextCollapse;
import jdk.internal.m3.paradigm.context.IContextKernel.ContextMeta;
import jdk.internal.m3.paradigm.context.IContextKernel.IContextNode;
import jdk.internal.m3.paradigm.context.IContextMemento.ContextId;
import jdk.internal.m3.paradigm.context.IContextMemento.ContextSummary;
import jdk.internal.m3.paradigm.context.IEventStore;
import jdk.internal.m3.paradigm.context.IEventStore.IStoredEvent;
import jdk.internal.m3.paradigm.context.IEventStore.LineIngested;

public class EventStoreTest {
    /** Keeps the events itself, as a store in a file would. */
    private static final class OwnStore extends AbstractEventStore {
        private final List<IStoredEvent> kept = new ArrayList<>();
        private int open;

        @Override
        protected boolean doAppend(IStoredEvent event) {
            return kept.add(event);
        }

        @Override
        protected Optional<Stream<IStoredEvent>> doReplay() {
            open++;
            return Optional.of(kept.stream().onClose(() -> open--));
        }
    }

    private static final class PlainStore extends AbstractEventStore { }

    private static final class PlainCollapse extends AbstractContextCollapse { }

    private record Node(List<String> history) implements IContextNode {
        @Override
        public ContextId id() {
            return null;
        }

        @Override
        public ContextMeta meta() {
            return null;
        }

        @Override
        public void accept(String eventType, String payload) { }

        @Override
        public List<String> history(int limit) {
            return history;
        }

        @Override
        public void snapshot(ContextSummary summary) { }

        @Override
        public Optional<ContextSummary> loadSnapshot() {
            return Optional.empty();
        }

        @Override
        public void flush() { }

        @Override
        public boolean isLoaded() {
            return true;
        }
    }

    public static void main(String[] args) {
        for (IEventStore store : List.of(new OwnStore(), new PlainStore(),
                IEventStore.inMemory())) {
            List<IStoredEvent> events = IntStream.range(0, 4)
                    .mapToObj(i -> (IStoredEvent) new LineIngested("line " + i)).toList();
            events.forEach(store::append);
            String name = store.getClass().getSimpleName();
            equal(events, store.replay().toList(), name);
            equal(4L, store.count(), name + " count");
            for (int i = 0; i < 4; i++) {
                equal(events.subList(i + 1, 4), store.replayFrom(events.get(i).id()).toList(),
                        name + " from " + i);
            }
            equal(List.of(), store.replayFrom(new LineIngested("other").id()).toList(),
                    name + " from an unknown event");

            // A replay shows the events there were when it started.
            store.replayFrom(events.get(0).id())
                    .forEach(event -> store.append(new LineIngested("answer")));
            equal(7L, store.count(), name + " count after the answers");
        }

        // A store in a file reads it through a stream that has to be closed.
        OwnStore own = new OwnStore();
        own.append(new LineIngested("line"));
        own.count();
        own.replayFrom(new LineIngested("other").id()).close();
        equal(0, own.open, "replays left open");

        for (IContextCollapse collapse : List.of(IContextCollapse.DEFAULT, new PlainCollapse())) {
            Node five = new Node(List.of("a", "b", "c", "d", "e"));
            equal(5, collapse.forceCollapse(five, 100).eventsAfter(), "keeps all five");
            equal(2, collapse.forceCollapse(five, 2).eventsAfter(), "keeps two");
            equal(5, collapse.collapseIfNeeded(five, 3, 9).eventsAfter(), "over the limit");
        }
    }

    private static void equal(Object wanted, Object got, String what) {
        if (!wanted.equals(got)) {
            throw new AssertionError(what + ": " + got + ", not " + wanted);
        }
    }
}
