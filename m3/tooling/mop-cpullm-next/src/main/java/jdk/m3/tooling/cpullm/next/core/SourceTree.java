// SPDX-License-Identifier: Apache-2.0
// Translated from cpullm_common.py (file_manifest) and cpullm_next.py (_walk, EXCLUDE_DIRS);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/** Source enumeration with the reference's exclusion, suffix and ordering rules. */
public final class SourceTree {
    /** {@code cpullm_next.EXCLUDE_DIRS}. */
    public static final Set<String> EXCLUDE_DIRS = Set.of(".git", ".hg", ".svn", "node_modules", "target", "build",
            "dist", "__pycache__", ".venv", "venv", ".mypy_cache", ".pytest_cache", ".ruff_cache", ".cpullm-next",
            ".cpu-python-lsem", ".cpu-python-lsem-cache", ".cpu-java-skeleton-cache");
    /** {@code cpullm_next.TEXT_SUFFIXES}. */
    public static final Set<String> TEXT_SUFFIXES = Set.of(".md", ".txt", ".rst", ".adoc", ".html", ".htm", ".csv",
            ".tsv", ".json", ".jsonl", ".yaml", ".yml", ".xml", ".toml", ".ini", ".cfg");

    private SourceTree() { }

    /** @return {@code PurePath.as_posix()} */
    public static String posix(Path path) {
        return path.toString().replace('\\', '/');
    }

    /** @return {@code Path(name).suffix} (CPython 3.15: leading dots stripped first) */
    public static String suffix(String name) {
        int lead = 0;
        while (lead < name.length() && name.charAt(lead) == '.') {
            lead++;
        }
        int dot = name.lastIndexOf('.');
        return dot >= lead ? name.substring(dot) : "";
    }

    /** One manifest row source. */
    public record FileEntry(String path, Path file, long bytes) { }

    /** All regular files under {@code root}, excluding files inside directories named in {@code exclude}. */
    public static List<FileEntry> files(Path root, Set<String> exclude) throws IOException {
        List<FileEntry> out = new ArrayList<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (!attrs.isRegularFile()) {
                    return FileVisitResult.CONTINUE;
                }
                Path rel = root.relativize(file);
                for (int i = 0; i < rel.getNameCount() - 1; i++) {
                    if (exclude.contains(rel.getName(i).toString())) {
                        return FileVisitResult.CONTINUE;
                    }
                }
                out.add(new FileEntry(posix(rel), file, attrs.size()));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) {
                return FileVisitResult.CONTINUE;
            }
        });
        out.sort((a, b) -> PyText.compareCodePoints(a.path(), b.path()));
        return out;
    }

    /** {@code file_manifest(root, exclude_dirs=EXCLUDE_DIRS)}: rows {path, bytes, sha256}, hashed on {@code pool}. */
    public static List<Object> manifest(Path root, ExecutorService pool) throws IOException {
        List<FileEntry> entries = files(root, EXCLUDE_DIRS);
        List<Future<String>> hashes = new ArrayList<>(entries.size());
        for (FileEntry e : entries) {
            hashes.add(pool.submit(() -> {
                try {
                    return Sha.file(e.file());
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            }));
        }
        List<Object> out = new ArrayList<>(entries.size());
        for (int i = 0; i < entries.size(); i++) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("path", entries.get(i).path());
            row.put("bytes", entries.get(i).bytes());
            row.put("sha256", Futures.get(hashes.get(i)));
            out.add(row);
        }
        return out;
    }

    /** {@code _walk(root, suffixes)}: pruned walk, suffix filter on {@code Path.suffix.lower()}. */
    public static List<FileEntry> walk(Path root, Set<String> suffixes) throws IOException {
        List<FileEntry> out = new ArrayList<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                return !dir.equals(root) && EXCLUDE_DIRS.contains(dir.getFileName().toString())
                        ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.isDirectory()) {
                    return FileVisitResult.CONTINUE;
                }
                String suffix = PyText.lower(suffix(file.getFileName().toString()));
                if (suffixes == null || suffixes.contains(suffix)) {
                    out.add(new FileEntry(posix(root.relativize(file)), file, attrs.size()));
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) {
                return FileVisitResult.CONTINUE;
            }
        });
        out.sort((a, b) -> PyText.compareCodePoints(a.path(), b.path()));
        return out;
    }
}
