// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A deterministic source manifest: the regular files under {@code root/start} with an accepted extension, as
 * root-relative paths with {@code /} separators, sorted by their UTF-8 bytes (the order of {@code LC_ALL=C sort}).
 * The same tree therefore always yields the same manifest, on every platform.
 */
public final class SourceManifest {
    /** Orders strings by unsigned UTF-8 bytes, as the C locale does. */
    public static final Comparator<String> BYTE_ORDER = (a, b) -> Arrays.compareUnsigned(
            a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));

    private SourceManifest() {
    }

    /**
     * Lists the manifest.
     *
     * @param root       the repository root; paths are relative to it
     * @param start      the sub-directory to walk, relative to the root ({@code ""} for all)
     * @param extensions the accepted extensions without the dot, compared case-sensitively
     * @return the sorted relative paths
     * @throws UncheckedIOException if the walk fails
     */
    public static List<String> files(Path root, String start, Set<String> extensions) {
        try (Stream<Path> walk = Files.walk(root.resolve(start))) {
            return walk.filter(Files::isRegularFile).filter(p -> extensions.contains(extension(p)))
                    .map(p -> relative(root, p)).sorted(BYTE_ORDER).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(root.toString(), e);
        }
    }

    /**
     * The extension of a file name: the text after the last dot, empty without a dot.
     *
     * @param file the file
     * @return the extension as written
     */
    public static String extension(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1);
    }

    /**
     * A root-relative path with {@code /} separators.
     *
     * @param root the root
     * @param file a file under the root
     * @return the relative path
     */
    public static String relative(Path root, Path file) {
        return Arrays.stream(root.relativize(file).toString().split("[\\\\/]")).collect(Collectors.joining("/"));
    }
}
