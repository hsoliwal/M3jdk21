/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import org.apache.lucene.index.DocValues;
import org.apache.lucene.index.LeafReader;
import org.apache.lucene.index.LeafReaderContext;
import org.apache.lucene.index.NumericDocValues;
import org.apache.lucene.index.SortedDocValues;
import org.apache.lucene.search.Collector;
import org.apache.lucene.search.CollectorManager;
import org.apache.lucene.search.LeafCollector;
import org.apache.lucene.search.Scorable;
import org.apache.lucene.search.ScoreMode;
import org.apache.lucene.util.BytesRef;

/**
 * Doc-values group-by collector (Splunk {@code stats/top/rare/timechart/transaction}). Each segment
 * accumulates by ordinal and resolves ordinals to strings once, in {@link LeafCollector#finish()};
 * slices run concurrently on the searcher's executor and are merged in {@link Manager#reduce}.
 */
final class GroupCollector implements Collector {
    /** Accumulated values of one group. */
    static final class Acc {
        long count;
        long minTime = Long.MAX_VALUE;
        long maxTime = Long.MIN_VALUE;
        long errors;
        final Set<String> distinct = new HashSet<>();

        Acc merge(Acc o) {
            count += o.count;
            minTime = Math.min(minTime, o.minTime);
            maxTime = Math.max(maxTime, o.maxTime);
            errors += o.errors;
            distinct.addAll(o.distinct);
            return this;
        }
    }

    /** Merged groups and the number of documents the query matched. */
    record Grouped(Map<List<String>, Acc> groups, long matched) {
    }

    /** Concurrent manager: one collector per slice. */
    record Manager(GroupSpec spec) implements CollectorManager<GroupCollector, Grouped> {
        @Override
        public GroupCollector newCollector() {
            return new GroupCollector(spec);
        }

        @Override
        public Grouped reduce(Collection<GroupCollector> collectors) {
            Map<List<String>, Acc> all = new HashMap<>();
            collectors.forEach(c -> c.groups.forEach((k, v) -> all.merge(k, v, Acc::merge)));
            return new Grouped(all, collectors.stream().mapToLong(c -> c.matched).sum());
        }
    }

    private final GroupSpec spec;
    private final Map<List<String>, Acc> groups = new HashMap<>();
    private long matched;

    GroupCollector(GroupSpec spec) {
        this.spec = spec;
    }

    @Override
    public ScoreMode scoreMode() {
        return ScoreMode.COMPLETE_NO_SCORES;
    }

    @Override
    public LeafCollector getLeafCollector(LeafReaderContext context) throws IOException {
        return spec.fast() ? new FastLeaf(DocValues.getSorted(context.reader(), spec.by().get(0)))
                : new GeneralLeaf(context.reader());
    }

    private abstract static class BaseLeaf implements LeafCollector {
        @Override
        public void setScorer(Scorable scorer) {
            // counts only
        }
    }

    private final class FastLeaf extends BaseLeaf {
        private final SortedDocValues values;
        private final long[] counts;

        FastLeaf(SortedDocValues values) {
            this.values = values;
            this.counts = new long[values.getValueCount()];
        }

        @Override
        public void collect(int doc) throws IOException {
            matched++;
            if (values.advanceExact(doc)) {
                counts[values.ordValue()]++;
            }
        }

        @Override
        public void finish() {
            IntStream.range(0, counts.length).filter(o -> counts[o] > 0).forEach(o -> {
                Acc a = new Acc();
                a.count = counts[o];
                groups.merge(List.of(term(values, o)), a, Acc::merge);
            });
        }
    }

    private record Key(long bucket, int o1, int o2) {
    }

    private static final class LeafAcc {
        long count;
        long minTime = Long.MAX_VALUE;
        long maxTime = Long.MIN_VALUE;
        long errors;
        final BitSet distinct = new BitSet();
    }

    private final class GeneralLeaf extends BaseLeaf {
        private final List<SortedDocValues> by;
        private final SortedDocValues distinct;
        private final SortedDocValues severity;
        private final NumericDocValues time;
        private final int error;
        private final int fatal;
        private final Map<Key, LeafAcc> leaf = new HashMap<>();

        GeneralLeaf(LeafReader reader) throws IOException {
            by = spec.by().stream().map(f -> sorted(reader, f)).toList();
            distinct = sorted(reader, spec.transaction() ? LogSchema.PATH : spec.distinct());
            severity = sorted(reader, LogSchema.SEVERITY);
            time = DocValues.getNumeric(reader, spec.timeField());
            error = severity.lookupTerm(new BytesRef("ERROR"));
            fatal = severity.lookupTerm(new BytesRef("FATAL"));
        }

        @Override
        public void collect(int doc) throws IOException {
            matched++;
            int o1 = ord(by, 0, doc);
            int o2 = ord(by, 1, doc);
            long t = time.advanceExact(doc) ? time.longValue() : Long.MIN_VALUE;
            if (o1 == -1 || o2 == -1 || (spec.span() > 0 && t == Long.MIN_VALUE)) {
                return;
            }
            LeafAcc a = leaf.computeIfAbsent(new Key(spec.span() > 0 ? Math.floorDiv(t, spec.span()) * spec.span() : 0,
                    o1, o2), k -> new LeafAcc());
            accumulate(a, doc, t);
        }

        private void accumulate(LeafAcc a, int doc, long t) throws IOException {
            a.count++;
            a.minTime = t == Long.MIN_VALUE ? a.minTime : Math.min(a.minTime, t);
            a.maxTime = Math.max(a.maxTime, t);
            int sev = severity.advanceExact(doc) ? severity.ordValue() : -1;
            a.errors += sev >= 0 && (sev == error || sev == fatal) ? 1 : 0;
            if (distinct.advanceExact(doc)) {
                a.distinct.set(distinct.ordValue());
            }
        }

        @Override
        public void finish() {
            leaf.forEach((k, v) -> groups.merge(key(k), resolve(v), Acc::merge));
        }

        private List<String> key(Key k) {
            List<String> values = IntStream.range(0, by.size())
                    .mapToObj(i -> term(by.get(i), i == 0 ? k.o1() : k.o2())).toList();
            return spec.span() > 0 ? java.util.stream.Stream.concat(java.util.stream.Stream.of(
                    String.format("%020d", k.bucket())), values.stream()).toList() : values;
        }

        private Acc resolve(LeafAcc v) {
            Acc a = new Acc();
            a.count = v.count;
            a.minTime = v.minTime;
            a.maxTime = v.maxTime;
            a.errors = v.errors;
            v.distinct.stream().forEach(o -> a.distinct.add(term(distinct, o)));
            return a;
        }
    }

    private static int ord(List<SortedDocValues> by, int i, int doc) throws IOException {
        return i >= by.size() ? 0 : by.get(i).advanceExact(doc) ? by.get(i).ordValue() : -1;
    }

    private static SortedDocValues sorted(LeafReader reader, String field) {
        try {
            return field.isEmpty() ? DocValues.emptySorted() : DocValues.getSorted(reader, field);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String term(SortedDocValues values, int ord) {
        try {
            return values.lookupOrd(ord).utf8ToString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
