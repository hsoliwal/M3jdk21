/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Parallel inventory of the log corpus. Each lane (child of a corpus root) is walked on its own thread;
 * worktrees, git checkouts, bare repositories, {@code classes} and {@code node_modules} directories are
 * pruned and reported, files above {@link #MAX_BYTES} are reported and skipped.
 */
final class SourceWalker {
    static final long MAX_BYTES = 256L << 20;
    private static final Set<String> EXTS = Set.of("log", "txt", "tsv", "md");
    private static final Pattern BLLSE = Pattern.compile("(?i)^bllse.*\\.tsv$");

    /** A corpus root; lanes are its child directories unless {@code singleLane} names the lane. */
    record Root(String corpus, Path dir, String singleLane, String logicalPrefix, Set<Path> exclude) {
    }

    private SourceWalker() {
    }

    static List<SourceFile> walk(List<Root> roots) {
        return roots.stream().flatMap(SourceWalker::lanes).toList().parallelStream()
                .flatMap(lane -> walkLane(lane).stream())
                .sorted(Comparator.comparing(SourceFile::corpus).thenComparing(SourceFile::path)).toList();
    }

    private record Lane(Root root, Path dir, String name) {
    }

    private static Stream<Lane> lanes(Root root) {
        if (!root.singleLane().isEmpty()) {
            return Stream.of(new Lane(root, root.dir(), root.singleLane()));
        }
        try (Stream<Path> children = Files.list(root.dir())) {
            return children.filter(Files::isDirectory).sorted()
                    .map(d -> new Lane(root, d, d.getFileName().toString())).toList().stream();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<SourceFile> walkLane(Lane lane) {
        List<SourceFile> out = new ArrayList<>();
        try {
            Files.walkFileTree(lane.dir(), new Visitor(lane, out));
        } catch (IOException e) {
            out.add(entry(lane, lane.dir(), 0, 0, "", "SKIP_UNREADABLE"));
        }
        return out;
    }

    private static final class Visitor extends SimpleFileVisitor<Path> {
        private final Lane lane;
        private final List<SourceFile> out;

        Visitor(Lane lane, List<SourceFile> out) {
            this.lane = lane;
            this.out = out;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            String reason = pruneReason(lane, dir);
            if (reason.isEmpty()) {
                return FileVisitResult.CONTINUE;
            }
            out.add(entry(lane, dir, 0, attrs.lastModifiedTime().toMillis(), "", reason));
            return FileVisitResult.SKIP_SUBTREE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
            String ext = ext(file.getFileName().toString());
            if (EXTS.contains(ext) && attrs.isRegularFile()) {
                String status = attrs.size() > MAX_BYTES ? "SKIP_TOO_LARGE" : "INDEX";
                out.add(entry(lane, file, attrs.size(), attrs.lastModifiedTime().toMillis(), ext, status));
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException exc) {
            out.add(entry(lane, file, 0, 0, ext(file.getFileName().toString()), "SKIP_UNREADABLE"));
            return FileVisitResult.CONTINUE;
        }
    }

    private static String pruneReason(Lane lane, Path dir) {
        String name = dir.getFileName().toString();
        return lane.root().exclude().contains(dir) ? "PRUNE_EXCLUDED"
                : dir.equals(lane.dir()) && !lane.root().singleLane().isEmpty() ? ""
                : name.startsWith("wt") ? "PRUNE_WORKTREE_WT"
                : name.endsWith(".git") ? "PRUNE_GIT_REPO"
                : "classes".equals(name) ? "PRUNE_CLASSES"
                : "node_modules".equals(name) ? "PRUNE_NODE_MODULES"
                : Files.exists(dir.resolve(".git")) ? "PRUNE_GIT_CHECKOUT" : "";
    }

    private static SourceFile entry(Lane lane, Path p, long bytes, long mtime, String ext, String status) {
        String rel = lane.root().dir().relativize(p).toString().replace('\\', '/');
        String logical = lane.root().logicalPrefix() + rel;
        return new SourceFile(lane.root().corpus(), lane.name(), logical, p, ext,
                kind(p.getFileName().toString(), ext), bytes, mtime, status);
    }

    static String ext(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    static String kind(String name, String ext) {
        return BLLSE.matcher(name).matches() ? "bllse"
                : "STATUS.tsv".equals(name) ? "status"
                : "VERIFY_CONTRACT.tsv".equals(name) ? "verify_contract"
                : "OUTPUT_CONTRACT.tsv".equals(name) ? "output_contract"
                : "STEPS.tsv".equals(name) ? "steps"
                : name.startsWith("hs_err_pid") ? "hs_err"
                : name.startsWith("replay_pid") ? "replay"
                : name.startsWith("_compile_") || name.startsWith("build-") ? "build_log" : ext;
    }
}
