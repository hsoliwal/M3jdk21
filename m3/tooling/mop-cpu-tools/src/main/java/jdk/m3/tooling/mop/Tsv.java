// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Tab-separated text, the interchange format of every tool in this package: UTF-8, {@code \n} line ends on every
 * platform, one record per line, no quoting. Cells never contain tabs or line breaks; {@link #cell} replaces them.
 */
public final class Tsv {
    private Tsv() {
    }

    /**
     * Makes a value safe for one cell by replacing tab, carriage return and line feed with a space.
     *
     * @param value the raw value
     * @return the cell text
     */
    public static String cell(String value) {
        return value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
    }

    /**
     * Joins cells into one record without a line end.
     *
     * @param cells the cell values, already safe
     * @return the record text
     */
    public static String row(Object... cells) {
        return Arrays.stream(cells).map(String::valueOf).collect(Collectors.joining("\t"));
    }

    /**
     * Writes a header and records, each followed by {@code \n}, creating parent directories.
     *
     * @param file   the destination
     * @param header the header record
     * @param rows   the records, in output order
     * @throws UncheckedIOException if writing fails
     */
    public static void write(Path file, String header, List<String> rows) {
        writeLines(file, Stream.concat(Stream.of(header), rows.stream()).toList());
    }

    /**
     * Writes lines, each followed by {@code \n}, creating parent directories.
     *
     * @param file  the destination
     * @param lines the lines, in output order
     * @throws UncheckedIOException if writing fails
     */
    public static void writeLines(Path file, List<String> lines) {
        String body = lines.stream().map(r -> r + "\n").collect(Collectors.joining());
        try {
            Path parent = file.toAbsolutePath().getParent();
            Files.createDirectories(parent);
            Files.writeString(file, body, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(file.toString(), e);
        }
    }

    /**
     * Reads the records of a TSV file. Blank lines and lines starting with {@code #} (for example an SPDX line) are
     * ignored; the first remaining line is the header and is skipped.
     *
     * @param file the TSV file
     * @return each record split on tabs, keeping trailing empty cells
     * @throws UncheckedIOException if reading fails
     */
    public static List<String[]> records(Path file) {
        try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
            return records(lines);
        } catch (IOException e) {
            throw new UncheckedIOException(file.toString(), e);
        }
    }

    /**
     * Splits already-read lines as {@link #records(Path)} does.
     *
     * @param lines the lines, header first after any comment lines
     * @return each record split on tabs, keeping trailing empty cells
     */
    public static List<String[]> records(Stream<String> lines) {
        return lines.map(Tsv::stripCr).filter(l -> !l.isBlank() && !l.startsWith("#")).skip(1)
                .map(l -> l.split("\t", -1)).toList();
    }

    private static String stripCr(String line) {
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }
}
