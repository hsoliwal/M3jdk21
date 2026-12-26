// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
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
        Path absoluteRoot = root.toAbsolutePath().normalize();
        try (Stream<Path> walk = Files.walk(absoluteRoot.resolve(start))) {
            return walk.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .map(path -> relative(absoluteRoot, path))
                    .map(relative -> relative(absoluteRoot, resolveSource(absoluteRoot, relative)))
                    .filter(relative -> extensions.contains(extension(Path.of(relative))))
                    .sorted(BYTE_ORDER).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(root.toString(), e);
        }
    }

    /**
     * Resolves one root-relative source file while rejecting path traversal and symbolic links at every component.
     * The physical file must remain under the real source root and must be a regular file. This is a point-in-time
     * path check; callers must keep the source tree stable while path-based compiler APIs consume the file.
     *
     * @param root the source root
     * @param relative the portable root-relative path
     * @return the normalized path below {@code root}
     * @throws IllegalArgumentException when the path is absolute, escapes the root, crosses a symbolic link, or is not
     *         a regular source file
     * @throws UncheckedIOException when the root or source cannot be resolved
     */
    public static Path resolveSource(Path root, String relative) {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(relative, "relative");
        String portable = relative.replace('\\', '/');
        if (portable.isBlank() || portable.startsWith("/") || portable.matches("^[A-Za-z]:.*")) {
            throw new IllegalArgumentException("source path must be root-relative: " + relative);
        }
        Path relativePath = Path.of(portable);
        if (relativePath.isAbsolute()) {
            throw new IllegalArgumentException("source path must be root-relative: " + relative);
        }
        for (Path component : relativePath) {
            if (component.toString().equals("..")) {
                throw new IllegalArgumentException("source path escapes root: " + relative);
            }
        }
        Path absoluteRoot = root.toAbsolutePath().normalize();
        Path source = absoluteRoot.resolve(relativePath).normalize();
        if (!source.startsWith(absoluteRoot) || source.equals(absoluteRoot)) {
            throw new IllegalArgumentException("source path escapes root: " + relative);
        }
        try {
            Path realRoot = absoluteRoot.toRealPath();
            Path componentPath = absoluteRoot;
            for (Path component : absoluteRoot.relativize(source)) {
                componentPath = componentPath.resolve(component);
                if (Files.isSymbolicLink(componentPath)) {
                    throw new IllegalArgumentException("symbolic source path is not allowed: " + relative);
                }
            }
            if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalArgumentException("source path is not a regular file: " + relative);
            }
            Path realSource = source.toRealPath();
            if (!realSource.startsWith(realRoot)) {
                throw new IllegalArgumentException("source path resolves outside root: " + relative);
            }
            return source;
        } catch (IOException e) {
            throw new UncheckedIOException("could not resolve source path " + relative, e);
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
