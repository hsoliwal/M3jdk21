/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * A source file held in RAM with its detected encoding: BOM (UTF-8, UTF-16LE/BE), BOM-less UTF-16LE
 * (PowerShell Tee output), or UTF-8 with U+FFFD replacement of malformed input. Files whose first 8 KiB
 * carry NUL bytes without a UTF-16 shape are binary. UTF-8 lines split on LF (a trailing CR is dropped),
 * so byte-range chunks of one file number their lines exactly like the whole file.
 *
 * @param source  inventory entry
 * @param bytes   file content (empty when skipped)
 * @param charset detected charset name, or {@code binary}
 * @param offset  BOM length to skip
 */
record LoadedSource(SourceFile source, byte[] bytes, String charset, int offset) {
    private static final int SNIFF = 8192;

    /** One numbered line. */
    record Line(int no, String text) {
    }

    /** Reads at most the inventoried size (lanes may still be appending). */
    static LoadedSource load(SourceFile source) {
        try (InputStream in = Files.newInputStream(source.file())) {
            return detect(source, in.readNBytes((int) source.bytes()));
        } catch (IOException | UncheckedIOException | OutOfMemoryError e) {
            return new LoadedSource(source.withStatus("SKIP_UNREADABLE"), new byte[0], "", 0);
        }
    }

    private static LoadedSource detect(SourceFile s, byte[] b) {
        return startsWith(b, 0xEF, 0xBB, 0xBF) ? new LoadedSource(s, b, "UTF-8", 3)
                : startsWith(b, 0xFF, 0xFE) ? new LoadedSource(s, b, "UTF-16LE", 2)
                : startsWith(b, 0xFE, 0xFF) ? new LoadedSource(s, b, "UTF-16BE", 2)
                : !hasNul(b) ? new LoadedSource(s, b, "UTF-8", 0)
                : utf16Shape(b) ? new LoadedSource(s, b, "UTF-16LE", 0)
                : new LoadedSource(s.withStatus("SKIP_BINARY"), new byte[0], "binary", 0);
    }

    private static boolean startsWith(byte[] b, int... prefix) {
        return b.length >= prefix.length
                && IntStream.range(0, prefix.length).allMatch(i -> (b[i] & 0xFF) == prefix[i]);
    }

    private static boolean hasNul(byte[] b) {
        return IntStream.range(0, Math.min(b.length, SNIFF)).anyMatch(i -> b[i] == 0);
    }

    private static boolean utf16Shape(byte[] b) {
        int n = Math.min(b.length, SNIFF) / 2;
        long oddNul = IntStream.range(0, n).filter(i -> b[2 * i + 1] == 0).count();
        long evenNul = IntStream.range(0, n).filter(i -> b[2 * i] == 0).count();
        return n > 0 && oddNul * 10 >= n * 9L && evenNul * 10 < n;
    }

    boolean utf8() {
        return "UTF-8".equals(charset);
    }

    int indexOf(byte value, int from, int to) {
        return IntStream.range(from, to).filter(i -> bytes[i] == value).findFirst().orElse(to);
    }

    long countLf(int from, int to) {
        return IntStream.range(from, to).filter(i -> bytes[i] == '\n').count();
    }

    /** Lines in [from, to) of a UTF-8 source, numbered from {@code firstNo}. */
    Stream<Line> utf8Lines(int from, int to, int firstNo) {
        return StreamSupport.stream(new Utf8Lines(this, from, to, firstNo), false);
    }

    /** Lines of a UTF-16 source, numbered from 1; the caller closes the stream. */
    Stream<Line> readerLines() {
        Charset cs = Charset.forName(charset);
        BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ByteArrayInputStream(bytes, offset, bytes.length - offset),
                cs.newDecoder().onMalformedInput(CodingErrorAction.REPLACE)
                        .onUnmappableCharacter(CodingErrorAction.REPLACE)), 1 << 16);
        AtomicInteger no = new AtomicInteger();
        return reader.lines().map(t -> new Line(no.incrementAndGet(), t));
    }

    private static final class Utf8Lines extends Spliterators.AbstractSpliterator<Line> {
        private final LoadedSource src;
        private final int to;
        private int pos;
        private int no;

        Utf8Lines(LoadedSource src, int from, int to, int firstNo) {
            super(Long.MAX_VALUE, Spliterator.ORDERED | Spliterator.NONNULL);
            this.src = src;
            this.to = to;
            this.pos = from;
            this.no = firstNo;
        }

        @Override
        public boolean tryAdvance(Consumer<? super Line> action) {
            if (pos >= to) {
                return false;
            }
            int lf = src.indexOf((byte) '\n', pos, to);
            int end = lf > pos && src.bytes()[lf - 1] == '\r' ? lf - 1 : lf;
            action.accept(new Line(no++, new String(src.bytes(), pos, end - pos, StandardCharsets.UTF_8)));
            pos = lf + 1;
            return true;
        }
    }
}
