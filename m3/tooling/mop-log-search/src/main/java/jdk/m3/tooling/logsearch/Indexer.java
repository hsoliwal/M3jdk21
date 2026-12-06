/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntUnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.apache.lucene.index.IndexWriter;

/**
 * Concurrent ingestion into one {@link IndexWriter}: UTF-8 files above {@link #CHUNK} bytes are cut at
 * line boundaries into chunks (line numbers carried over), chunks run largest-first on a fixed pool of N
 * indexing threads, every thread adds documents to the shared writer (one DWPT per thread).
 */
final class Indexer {
    static final int CHUNK = 4 << 20;

    /** A byte range of one source with its first line number and TSV header layout. */
    record Chunk(LoadedSource src, int from, int to, int firstNo, TsvLayout layout) {
        long size() {
            return to - from;
        }
    }

    /** Per-source counters: lines read, documents added, lines truncated to {@link LogSchema#MAX_RAW}. */
    record Count(String path, long lines, long docs, long truncated) {
        Count plus(Count o) {
            return new Count(path, lines + o.lines, docs + o.docs, truncated + o.truncated);
        }
    }

    private Indexer() {
    }

    static List<Chunk> plan(List<LoadedSource> sources) {
        return sources.stream().filter(s -> s.source().indexable()).flatMap(Indexer::chunks)
                .sorted(Comparator.comparingLong(Chunk::size).reversed()
                        .thenComparing(c -> c.src().source().path()).thenComparingInt(Chunk::from))
                .toList();
    }

    private static Stream<Chunk> chunks(LoadedSource s) {
        TsvLayout layout = TsvLayout.of(header(s));
        int n = s.bytes().length;
        if (!s.utf8() || n - s.offset() <= CHUNK) {
            return Stream.of(new Chunk(s, s.offset(), n, 1, layout));
        }
        List<Integer> cuts = Stream.concat(Stream.of(s.offset()), IntStream.iterate(s.offset() + CHUNK,
                p -> p < n, p -> p + CHUNK).map(p -> Math.min(n, s.indexOf((byte) '\n', p, n) + 1))
                .boxed()).distinct().filter(p -> p < n).toList();
        IntUnaryOperator end = i -> i + 1 < cuts.size() ? cuts.get(i + 1) : n;
        long[] lf = IntStream.range(0, cuts.size()).parallel()
                .mapToLong(i -> s.countLf(cuts.get(i), end.applyAsInt(i))).toArray();
        Arrays.parallelPrefix(lf, Long::sum);
        return IntStream.range(0, cuts.size()).mapToObj(i -> new Chunk(s, cuts.get(i), end.applyAsInt(i),
                1 + (i == 0 ? 0 : (int) lf[i - 1]), layout));
    }

    private static String header(LoadedSource s) {
        if (!"tsv".equals(s.source().ext())) {
            return "";
        }
        try (Stream<LoadedSource.Line> lines = s.utf8() ? s.utf8Lines(s.offset(), s.bytes().length, 1)
                : s.readerLines()) {
            return lines.findFirst().map(LoadedSource.Line::text).orElse("");
        }
    }

    static Map<String, Count> run(IndexWriter writer, List<Chunk> chunks, int threads) {
        AtomicInteger seq = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "index-" + seq.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
        try {
            List<Callable<Count>> tasks = chunks.stream().map(c -> (Callable<Count>) () -> index(writer, c)).toList();
            return pool.invokeAll(tasks).stream().map(Indexer::get)
                    .collect(Collectors.toMap(Count::path, c -> c, Count::plus));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } finally {
            pool.shutdown();
        }
    }

    /**
     * Flushes the remaining per-thread buffers on {@code threads} threads ({@link IndexWriter#flushNextBuffer()}
     * until none is left), so that commit does not flush them one by one on the committing thread.
     *
     * @return segments flushed
     */
    static long flush(IndexWriter writer, int threads) {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Callable<Long>> tasks = IntStream.range(0, threads).mapToObj(i -> (Callable<Long>) () ->
                    Stream.generate(() -> flushNext(writer)).takeWhile(Boolean::booleanValue).count()).toList();
            return pool.invokeAll(tasks).stream().mapToLong(f -> getLong(f)).sum();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } finally {
            pool.shutdown();
        }
    }

    private static boolean flushNext(IndexWriter writer) {
        try {
            return writer.flushNextBuffer();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static long getLong(Future<Long> f) {
        try {
            return f.get();
        } catch (InterruptedException | ExecutionException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Count get(Future<Count> f) {
        try {
            return f.get();
        } catch (InterruptedException | ExecutionException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Count index(IndexWriter writer, Chunk c) {
        long[] n = new long[3];
        try (Stream<LoadedSource.Line> lines = c.src().utf8() ? c.src().utf8Lines(c.from(), c.to(), c.firstNo())
                : c.src().readerLines()) {
            lines.forEach(line -> add(writer, c, line, n));
        }
        return new Count(c.src().source().path(), n[0], n[1], n[2]);
    }

    private static void add(IndexWriter writer, Chunk c, LoadedSource.Line line, long[] n) {
        n[0]++;
        String text = line.text().strip();
        if (text.isEmpty()) {
            return;
        }
        String raw = text.length() > LogSchema.MAX_RAW ? text.substring(0, LogSchema.MAX_RAW) : text;
        n[2] += raw.length() < text.length() ? 1 : 0;
        SourceFile s = c.src().source();
        LogRecord r = "tsv".equals(s.ext()) && line.no() > 1 ? c.layout().record(raw, s.kind())
                : LineClassifier.classify(raw, s.kind());
        addDocument(writer, LogSchema.document(s, line.no(), r, raw));
        n[1]++;
    }

    private static void addDocument(IndexWriter writer, org.apache.lucene.document.Document d) {
        try {
            writer.addDocument(d);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
