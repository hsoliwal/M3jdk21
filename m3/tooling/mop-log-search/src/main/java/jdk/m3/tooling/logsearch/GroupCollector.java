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
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.apache.lucene.index.DocValues;
import org.apache.lucene.index.LeafReader;
import org.apache.lucene.index.LeafReaderContext;
import org.apache.lucene.index.NumericDocValues;
import org.apache.lucene.index.SortedSetDocValues;
import org.apache.lucene.search.Collector;
import org.apache.lucene.search.CollectorManager;
import org.apache.lucene.search.LeafCollector;
import org.apache.lucene.search.Scorable;
import org.apache.lucene.search.ScoreMode;
import org.apache.lucene.util.BytesRef;

/**
 * Doc-values group-by collector (Splunk {@code stats/top/rare/timechart/transaction}, {@code density}).
 * Keyword fields are read as sorted-set doc values (single-valued sorted fields are wrapped), so
 * multi-valued fields count once per value. Each segment accumulates by ordinal and resolves ordinals to
 * strings once, in {@link LeafCollector#finish()}; slices run concurrently on the searcher's executor and
 * are merged in {@link Manager#reduce}.
 */
final class GroupCollector implements Collector {
    /** Accumulated values of one group. */
    static final class Acc {
        long count;
        long minTime = Long.MAX_VALUE;
        long maxTime = Long.MIN_VALUE;
        long errors;
        long flagged;
        final Set<String> distinct = new HashSet<>();

        Acc merge(Acc o) {
            count += o.count;
            minTime = Math.min(minTime, o.minTime);
            maxTime = Math.max(maxTime, o.maxTime);
            errors += o.errors;
            flagged += o.flagged;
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
        return spec.fast() ? new FastLeaf(sorted(context.reader(), spec.by().get(0)))
                : new GeneralLeaf(context.reader());
    }

    private abstract static class BaseLeaf implements LeafCollector {
        @Override
        public void setScorer(Scorable scorer) {
            // counts only
        }
    }

    private final class FastLeaf extends BaseLeaf {
        private final SortedSetDocValues values;
        private final long[] counts;

        FastLeaf(SortedSetDocValues values) {
            this.values = values;
            this.counts = new long[(int) values.getValueCount()];
        }

        @Override
        public void collect(int doc) throws IOException {
            matched++;
            if (values.advanceExact(doc)) {
                IntStream.range(0, values.docValueCount()).forEach(i -> counts[(int) next(values)]++);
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

    private record Key(long bucket, long o1, long o2) {
    }

    private static final class LeafAcc {
        long count;
        long minTime = Long.MAX_VALUE;
        long maxTime = Long.MIN_VALUE;
        long errors;
        long flagged;
        final BitSet distinct = new BitSet();
    }

    private final class GeneralLeaf extends BaseLeaf {
        private final List<SortedSetDocValues> by;
        private final SortedSetDocValues distinct;
        private final SortedSetDocValues severity;
        private final SortedSetDocValues flag;
        private final NumericDocValues time;
        private final long error;
        private final long fatal;
        private final Map<Key, LeafAcc> leaf = new HashMap<>();

        GeneralLeaf(LeafReader reader) throws IOException {
            by = spec.by().stream().map(f -> sorted(reader, f)).toList();
            distinct = sorted(reader, spec.transaction() ? LogSchema.PATH : spec.distinct());
            severity = sorted(reader, spec.transaction() ? LogSchema.SEVERITY : "");
            flag = sorted(reader, spec.flag());
            time = DocValues.getNumeric(reader, spec.timeField());
            error = severity.lookupTerm(new BytesRef("ERROR"));
            fatal = severity.lookupTerm(new BytesRef("FATAL"));
        }

        @Override
        public void collect(int doc) throws IOException {
            matched++;
            long[] o1 = ords(by, 0, doc);
            long[] o2 = ords(by, 1, doc);
            long t = time.advanceExact(doc) ? time.longValue() : Long.MIN_VALUE;
            if (o1.length == 0 || o2.length == 0 || (spec.span() > 0 && t == Long.MIN_VALUE)) {
                return;
            }
            long bucket = spec.span() > 0 ? Math.floorDiv(t, spec.span()) * spec.span() : 0;
            boolean err = isError(doc);
            boolean flagged = flag.advanceExact(doc);
            long[] dist = ords(List.of(distinct), 0, doc);
            LongStream.of(o1).forEach(a -> LongStream.of(o2).forEach(b -> accumulate(
                    leaf.computeIfAbsent(new Key(bucket, a, b), k -> new LeafAcc()), t, err, flagged, dist)));
        }

        private boolean isError(int doc) throws IOException {
            long[] s = ords(List.of(severity), 0, doc);
            return LongStream.of(s).anyMatch(o -> o >= 0 && (o == error || o == fatal));
        }

        private void accumulate(LeafAcc a, long t, boolean err, boolean flagged, long[] dist) {
            a.count++;
            a.minTime = t == Long.MIN_VALUE ? a.minTime : Math.min(a.minTime, t);
            a.maxTime = Math.max(a.maxTime, t);
            a.errors += err ? 1 : 0;
            a.flagged += flagged ? 1 : 0;
            LongStream.of(dist).filter(o -> o >= 0).forEach(o -> a.distinct.set((int) o));
        }

        @Override
        public void finish() {
            leaf.forEach((k, v) -> groups.merge(key(k), resolve(v), Acc::merge));
        }

        private List<String> key(Key k) {
            List<String> values = IntStream.range(0, by.size())
                    .mapToObj(i -> term(by.get(i), i == 0 ? k.o1() : k.o2())).toList();
            return spec.span() > 0 ? Stream.concat(Stream.of(String.format("%020d", k.bucket())),
                    values.stream()).toList() : values;
        }

        private Acc resolve(LeafAcc v) {
            Acc a = new Acc();
            a.count = v.count;
            a.minTime = v.minTime;
            a.maxTime = v.maxTime;
            a.errors = v.errors;
            a.flagged = v.flagged;
            v.distinct.stream().forEach(o -> a.distinct.add(term(distinct, o)));
            return a;
        }
    }

    /** Ordinals of document {@code doc} in field {@code i}; {0} when the field is not grouped on, {} when missing. */
    private static long[] ords(List<SortedSetDocValues> fields, int i, int doc) throws IOException {
        if (i >= fields.size()) {
            return new long[] {0};
        }
        SortedSetDocValues v = fields.get(i);
        return v.advanceExact(doc) ? LongStream.range(0, v.docValueCount()).map(k -> next(v)).toArray() : new long[0];
    }

    private static long next(SortedSetDocValues v) {
        try {
            return v.nextOrd();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static SortedSetDocValues sorted(LeafReader reader, String field) {
        try {
            return field.isEmpty() ? DocValues.emptySortedSet() : DocValues.getSortedSet(reader, field);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String term(SortedSetDocValues values, long ord) {
        try {
            return values.lookupOrd(ord).utf8ToString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
