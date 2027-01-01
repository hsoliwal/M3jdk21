// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * A searchable text file with a line index, decoded the way ripgrep decodes before searching: a UTF-16 byte-order
 * mark selects UTF-16; otherwise a file with a NUL byte is binary and not searched; otherwise UTF-8 with malformed
 * sequences replaced and a UTF-8 byte-order mark dropped. Lines end at {@code \n}; a {@code \r} stays part of its
 * line, as in a byte-level search.
 *
 * @param text       the decoded text
 * @param lineStarts the char offset at which each line starts, ascending, first element 0
 */
public record SourceText(String text, int[] lineStarts) {
    /**
     * Reads a file.
     *
     * @param file the file
     * @return the text, or empty for a binary file
     * @throws UncheckedIOException if the file cannot be read
     */
    public static Optional<SourceText> read(Path file) {
        try {
            return decode(Files.readAllBytes(file)).map(SourceText::of);
        } catch (IOException e) {
            throw new UncheckedIOException(file.toString(), e);
        }
    }

    /**
     * Indexes the lines of a decoded text.
     *
     * @param text the text
     * @return the indexed text
     */
    public static SourceText of(String text) {
        int[] breaks = IntStream.range(0, text.length()).filter(i -> text.charAt(i) == '\n').map(i -> i + 1).toArray();
        int[] starts = IntStream.concat(IntStream.of(0), Arrays.stream(breaks)).toArray();
        return new SourceText(text, starts);
    }

    /**
     * The 1-based line that contains a char offset.
     *
     * @param offset the offset, 0 up to the text length
     * @return the line number
     */
    public int lineOf(int offset) {
        int found = Arrays.binarySearch(lineStarts, offset);
        return found >= 0 ? found + 1 : -found - 1;
    }

    /**
     * The lines a match covers: from the line of its first char to the line of its last char (an empty match covers
     * the line it starts on). A match that ends with {@code \n} does not reach the next line.
     *
     * @param start the match start offset
     * @param end   the match end offset, exclusive
     * @return the covered 1-based line numbers, ascending
     */
    public IntStream linesOf(int start, int end) {
        return IntStream.rangeClosed(lineOf(start), lineOf(Math.max(start, end - 1)));
    }

    private static Optional<String> decode(byte[] bytes) {
        Optional<Charset> utf16 = utf16(bytes);
        if (utf16.isPresent()) {
            return Optional.of(new String(bytes, 2, bytes.length - 2, utf16.get()));
        }
        if (IntStream.range(0, bytes.length).anyMatch(i -> bytes[i] == 0)) {
            return Optional.empty();
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        return Optional.of(text.startsWith("﻿") ? text.substring(1) : text);
    }

    private static Optional<Charset> utf16(byte[] b) {
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE) {
            return Optional.of(StandardCharsets.UTF_16LE);
        }
        boolean be = b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF;
        return be ? Optional.of(StandardCharsets.UTF_16BE) : Optional.empty();
    }
}
