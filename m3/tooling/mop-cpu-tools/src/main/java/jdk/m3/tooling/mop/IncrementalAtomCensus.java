// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ForkJoinPool;

/** Durable source-hash cache for per-file atom scans. */
public final class IncrementalAtomCensus {
    private static final String CACHE_FORMAT = "mop-atom-cache-v2";
    private static final String FILE_HEADER = "path\tsource_sha256\tstatus\tsource_bytes\tvalidation_bytes\tatom_count";
    private static final String SUMMARY_HEADER = "metric\tvalue";

    private IncrementalAtomCensus() {
    }

    /** One file's durable cache decision and source receipt. */
    public record FileReceipt(String path, String sourceSha256, Status status, long sourceBytes, long validationBytes,
            int atomCount) {
    }

    /** Whether the atoms were loaded from a valid cache entry or scanned now. */
    public enum Status {
        /** The path and content hash matched a valid cache entry. */
        CACHE_HIT,
        /** No valid entry matched, so the scanner parsed the source. */
        SCANNED
    }

    /** Canonical atoms and measurable per-file reuse for one invocation. */
    public record Result(List<MethodAtom> atoms, List<FileReceipt> files, long fingerprintBytes, long parsedBytes) {
        public Result {
            atoms = List.copyOf(atoms);
            files = List.copyOf(files);
        }

        /** @return number of source files loaded from persistent cache */
        public long cacheHits() {
            return files.stream().filter(f -> f.status() == Status.CACHE_HIT).count();
        }

        /** @return number of source files parsed in this invocation */
        public long scannedFiles() {
            return files.stream().filter(f -> f.status() == Status.SCANNED).count();
        }

        /** @return bytes reread to verify source stability around parser execution */
        public long validationBytes() {
            return files.stream().mapToLong(FileReceipt::validationBytes).sum();
        }

        /**
         * Bytes read to fingerprint the source plus bytes submitted to the parser. A changed file contributes to both
         * counters; a cache hit contributes only to fingerprint bytes.
         *
         * @return logical source bytes processed
         */
        public long bytesProcessed() {
            return fingerprintBytes + parsedBytes + validationBytes();
        }
    }

    /**
     * Fingerprints every manifest file, reuses valid per-file atom rows, and scans only misses. Cache entries are
     * scoped to the normalized source root and scanner identity; each path has one replaceable entry, so changed files
     * do not leave one new cache object per historical revision.
     *
     * @param root the source root
     * @param manifest sorted root-relative source paths
     * @param scanner the pure per-file scanner
     * @param parallelism maximum scan workers, at least one
     * @param cacheDir durable cache parent
     * @return deterministic atoms, source receipts, and byte counters
     */
    public static Result scan(Path root, List<String> manifest, AtomScanner scanner, int parallelism, Path cacheDir) {
        return scan(root, manifest, scanner, parallelism, cacheDir, null);
    }

    /**
     * Fingerprints and scans with an optional cooperative stop file. A stop leaves completed per-file cache entries
     * valid; no aggregate atom outputs are written by this method.
     *
     * @param root the source root
     * @param manifest sorted root-relative source paths
     * @param scanner the pure per-file scanner
     * @param parallelism maximum scan workers, at least one
     * @param cacheDir durable cache parent
     * @param stopFile optional path whose existence stops before the next file is processed
     * @return deterministic atoms, source receipts, and byte counters
     */
    public static Result scan(Path root, List<String> manifest, AtomScanner scanner, int parallelism, Path cacheDir,
            Path stopFile) {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(scanner, "scanner");
        Objects.requireNonNull(cacheDir, "cacheDir");
        if (parallelism < 1) {
            throw new IllegalArgumentException("parallelism must be at least one");
        }
        String scannerIdentity = Objects.requireNonNull(scanner.cacheIdentity(), "scanner.cacheIdentity()")
                .orElse(null);
        if (scannerIdentity != null && scannerIdentity.isBlank()) {
            throw new IllegalArgumentException("scanner cache identity must not be blank");
        }

        Path sourceRoot = root.toAbsolutePath().normalize();
        Path normalizedStopFile = stopFile == null ? null : stopFile.toAbsolutePath().normalize();
        checkStop(normalizedStopFile);
        List<String> files = manifest.stream().sorted(SourceManifest.BYTE_ORDER).toList();
        if (new HashSet<>(files).size() != files.size()) {
            throw new IllegalArgumentException("manifest contains duplicate source paths");
        }
        Path scopedCache = scannerIdentity == null ? null : cacheRoot(sourceRoot, scannerIdentity, cacheDir);
        List<ScannedFile> scanned;
        try (ForkJoinPool pool = new ForkJoinPool(parallelism)) {
            scanned = pool.submit(() -> files.parallelStream()
                    .map(file -> scanOne(sourceRoot, file, scanner, scannerIdentity, scopedCache, normalizedStopFile))
                    .toList()).join();
        }

        List<FileReceipt> receipts = scanned.stream().map(ScannedFile::receipt).toList();
        List<MethodAtom> atoms = scanned.stream().flatMap(file -> file.atoms().stream())
                .sorted(MethodAtom.ORDER).toList();
        return new Result(atoms, receipts,
                receipts.stream().mapToLong(FileReceipt::sourceBytes).sum(),
                receipts.stream().filter(file -> file.status() == Status.SCANNED)
                        .mapToLong(FileReceipt::sourceBytes).sum());
    }

    /** Writes source-level reuse and byte receipts next to the atom outputs. */
    public static void writeReceipts(Path out, Result result) {
        Tsv.write(out.resolve("SOURCE_CACHE.tsv"), FILE_HEADER, result.files().stream()
                .map(file -> Tsv.row(Tsv.cell(file.path()), file.sourceSha256(), file.status(), file.sourceBytes(),
                        file.validationBytes(), file.atomCount()))
                .toList());
        List<String> summary = List.of(
                Tsv.row("files", result.files().size()),
                Tsv.row("cache_hits", result.cacheHits()),
                Tsv.row("scanned_files", result.scannedFiles()),
                Tsv.row("fingerprint_bytes", result.fingerprintBytes()),
                Tsv.row("parser_bytes", result.parsedBytes()),
                Tsv.row("validation_bytes", result.validationBytes()),
                Tsv.row("bytes_processed", result.bytesProcessed()),
                Tsv.row("atoms", result.atoms().size()));
        Tsv.write(out.resolve("CACHE_SUMMARY.tsv"), SUMMARY_HEADER, summary);
    }

    private static ScannedFile scanOne(Path root, String relative, AtomScanner scanner, String scannerIdentity,
            Path cacheRoot, Path stopFile) {
        checkStop(stopFile);
        Path source = SourceManifest.resolveSource(root, relative);
        try {
            byte[] bytes = Files.readAllBytes(source);
            String sourceHash = Sha256.hex(bytes);
            Path cacheFile = null;
            if (scannerIdentity != null) {
                cacheFile = cacheFile(cacheRoot, relative);
                List<MethodAtom> cached = readCache(cacheFile, relative, sourceHash, scannerIdentity);
                if (cached != null) {
                    return new ScannedFile(new FileReceipt(relative, sourceHash, Status.CACHE_HIT, bytes.length, 0,
                            cached.size()), cached);
                }
            }

            List<MethodAtom> atoms = scanner.scan(root, List.of(relative)).stream().sorted(MethodAtom.ORDER).toList();
            checkStop(stopFile);
            if (atoms.stream().anyMatch(atom -> !atom.path().equals(relative))) {
                throw new IllegalStateException("scanner returned atoms for a different file: " + relative);
            }
            byte[] verifiedBytes = Files.readAllBytes(source);
            if (!sourceHash.equals(Sha256.hex(verifiedBytes))) {
                throw new IOException("source changed while it was being scanned: " + relative);
            }
            if (scannerIdentity != null) {
                writeCache(cacheFile, relative, sourceHash, scannerIdentity, atoms);
            }
            return new ScannedFile(new FileReceipt(relative, sourceHash, Status.SCANNED, bytes.length,
                    verifiedBytes.length, atoms.size()), atoms);
        } catch (IOException e) {
            throw new UncheckedIOException(source.toString(), e);
        }
    }

    private static Path cacheRoot(Path root, String scannerIdentity, Path cacheDir) {
        String scope = Sha256.text(root.toString() + "\n" + scannerIdentity + "\n" + CACHE_FORMAT);
        return cacheDir.toAbsolutePath().normalize().resolve(CACHE_FORMAT).resolve(scope.substring(0, 24));
    }

    private static Path cacheFile(Path cacheRoot, String relative) {
        String pathHash = Sha256.text(relative);
        return cacheRoot.resolve(pathHash.substring(0, 2)).resolve(pathHash + ".tsv");
    }

    private static void checkStop(Path stopFile) {
        if (stopFile != null && Files.exists(stopFile)) {
            throw new ScanStoppedException(stopFile);
        }
    }

    private static List<MethodAtom> readCache(Path file, String relative, String sourceHash,
            String scannerIdentity)
            throws IOException {
        if (Files.isSymbolicLink(file) || !Files.isRegularFile(file)) {
            return null;
        }
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        String atomRowsPrefix = "# atom_rows_sha256\t";
        if (lines.size() < 6
                || !lines.get(0).equals("# " + CACHE_FORMAT)
                || !lines.get(1).equals("# path\t" + Tsv.cell(relative))
                || !lines.get(2).equals("# source_sha256\t" + sourceHash)
                || !lines.get(3).equals("# scanner_identity\t" + Tsv.cell(scannerIdentity))
                || !lines.get(4).startsWith(atomRowsPrefix)
                || !lines.get(5).equals(MethodAtom.HEADER)
                || !Sha256.text(String.join("\n", lines.subList(6, lines.size())))
                        .equals(lines.get(4).substring(atomRowsPrefix.length()))) {
            return null;
        }
        List<MethodAtom> atoms = new ArrayList<>();
        for (String line : lines.subList(6, lines.size())) {
            if (line.isBlank()) {
                continue;
            }
            String[] cells = line.split("\t", -1);
            if (cells.length != 9 || !cells[0].equals(relative)) {
                return null;
            }
            try {
                atoms.add(MethodAtom.of(cells));
            } catch (IllegalArgumentException invalidRow) {
                return null;
            }
        }
        return atoms.stream().sorted(MethodAtom.ORDER).toList();
    }

    private static void writeCache(Path file, String relative, String sourceHash, String scannerIdentity,
            List<MethodAtom> atoms) throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("# " + CACHE_FORMAT);
        lines.add("# path\t" + Tsv.cell(relative));
        lines.add("# source_sha256\t" + sourceHash);
        lines.add("# scanner_identity\t" + Tsv.cell(scannerIdentity));
        List<String> atomRows = atoms.stream().map(MethodAtom::toTsv).toList();
        lines.add("# atom_rows_sha256\t" + Sha256.text(String.join("\n", atomRows)));
        lines.add(MethodAtom.HEADER);
        lines.addAll(atomRows);

        Files.createDirectories(file.toAbsolutePath().getParent());
        Path temporary = Files.createTempFile(file.toAbsolutePath().getParent(), "mop-cache-", ".tmp");
        try {
            Tsv.writeLines(temporary, lines);
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private record ScannedFile(FileReceipt receipt, List<MethodAtom> atoms) {
    }

    private static final class ScanStoppedException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        ScanStoppedException(Path stopFile) {
            super("MOP scan stopped by file: " + stopFile);
        }
    }
}
