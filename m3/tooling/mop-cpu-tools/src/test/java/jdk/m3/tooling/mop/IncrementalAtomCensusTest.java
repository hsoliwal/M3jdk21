// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Durable per-file reuse with canonical output across clean and changed runs. */
class IncrementalAtomCensusTest {
    private static final String A = "package p; class A { int a() { return 1; } }\n";
    private static final String B = "package p; class B { int b() { return 2; } }\n";
    private static final String C = "package p; class C { int c() { return 3; } }\n";

    @Test
    void coldFreshInstanceAndChangedBatchReuseOnlyUnchangedFiles(@TempDir Path root) throws IOException {
        write(root, "src/p/A.java", A);
        write(root, "src/p/B.java", B);
        write(root, "src/p/C.java", C);
        List<String> manifest = SourceManifest.files(root, "src", Set.of("java"));
        Path cache = root.resolve("durable-cache");

        IncrementalAtomCensus.Result cold = IncrementalAtomCensus.scan(
                root, manifest, new JavacAtomScanner(), 3, cache);
        assertEquals(0, cold.cacheHits());
        assertEquals(3, cold.scannedFiles());
        assertEquals(cold.fingerprintBytes(), cold.parsedBytes());

        IncrementalAtomCensus.Result freshInstance = IncrementalAtomCensus.scan(
                root, manifest, new JavacAtomScanner(), 2, cache);
        assertEquals(3, freshInstance.cacheHits());
        assertEquals(0, freshInstance.scannedFiles());
        assertEquals(0, freshInstance.parsedBytes());
        assertEquals(cold.atoms(), freshInstance.atoms());

        write(root, "src/p/B.java", "package p; class B { int b() { return 20; } }\n");
        IncrementalAtomCensus.Result changed = IncrementalAtomCensus.scan(
                root, manifest, new JavacAtomScanner(), 3, cache);
        assertEquals(2, changed.cacheHits());
        assertEquals(1, changed.scannedFiles());
        assertEquals(Files.size(root.resolve("src/p/B.java")), changed.parsedBytes());
        assertEquals(Files.size(root.resolve("src/p/B.java")), changed.validationBytes());
        long changedCorpusBytes = 0;
        for (String file : manifest) {
            changedCorpusBytes += Files.size(root.resolve(file));
        }
        assertEquals(changedCorpusBytes, changed.fingerprintBytes());
        assertEquals(cold.atoms().size(), changed.atoms().size());
        assertNotEquals(cold.atoms(), changed.atoms());
        assertEquals(List.of("CACHE_HIT", "SCANNED", "CACHE_HIT"),
                changed.files().stream().map(file -> file.status().name()).toList());
        assertTrue(changed.bytesProcessed() > changed.fingerprintBytes());
        assertEquals(changed.fingerprintBytes() + changed.parsedBytes() + changed.validationBytes(),
                changed.bytesProcessed());
    }

    @Test
    void cacheIdentitySeparatesScannersWithTheSameDisplayName(@TempDir Path root) throws IOException {
        write(root, "src/p/One.java", "package p; class One { int value() { return 1; } }\n");
        List<String> manifest = SourceManifest.files(root, "src", Set.of("java"));
        Path cache = root.resolve("shared-cache");

        IncrementalAtomCensus.Result first = IncrementalAtomCensus.scan(root, manifest,
                scannerWithIdentity("scanner-v1", true), 1, cache);
        IncrementalAtomCensus.Result changedIdentity = IncrementalAtomCensus.scan(root, manifest,
                scannerWithIdentity("scanner-v2", false), 1, cache);
        IncrementalAtomCensus.Result freshSameIdentity = IncrementalAtomCensus.scan(root, manifest,
                scannerWithIdentity("scanner-v2", false), 1, cache);

        assertEquals(0, first.cacheHits());
        assertEquals(1, first.scannedFiles());
        assertFalse(first.atoms().isEmpty());
        assertEquals(0, changedIdentity.cacheHits());
        assertEquals(1, changedIdentity.scannedFiles());
        assertTrue(changedIdentity.atoms().isEmpty());
        assertEquals(1, freshSameIdentity.cacheHits());
        assertEquals(0, freshSameIdentity.scannedFiles());
        assertTrue(freshSameIdentity.atoms().isEmpty());
    }

    @Test
    void validButCorruptCacheRowsAreRescanned(@TempDir Path root) throws IOException {
        write(root, "src/p/Corrupt.java", "package p; class Corrupt { int value() { return 1; } }\n");
        List<String> manifest = SourceManifest.files(root, "src", Set.of("java"));
        Path cache = root.resolve("durable-cache");

        IncrementalAtomCensus.Result original = IncrementalAtomCensus.scan(root, manifest,
                new JavacAtomScanner(), 1, cache);
        assertEquals(1, original.scannedFiles());
        assertFalse(original.atoms().isEmpty());

        Path cacheFile;
        try (var entries = Files.walk(cache)) {
            cacheFile = entries.filter(path -> path.toString().endsWith(".tsv")).findFirst().orElseThrow();
        }
        List<String> lines = Files.readAllLines(cacheFile);
        String[] atomCells = lines.get(6).split("\t", -1);
        atomCells[1] = atomCells[1] + "Corrupt";
        lines.set(6, String.join("\t", atomCells));
        Files.writeString(cacheFile, String.join("\n", lines) + "\n");

        IncrementalAtomCensus.Result recovered = IncrementalAtomCensus.scan(root, manifest,
                new JavacAtomScanner(), 1, cache);

        assertEquals(0, recovered.cacheHits());
        assertEquals(1, recovered.scannedFiles());
        assertEquals(original.atoms(), recovered.atoms());
    }

    @Test
    void scannerWithoutCacheIdentityIsAlwaysScanned(@TempDir Path root) throws IOException {
        write(root, "src/p/Uncached.java", "package p; class Uncached { void run() { } }\n");
        List<String> manifest = SourceManifest.files(root, "src", Set.of("java"));
        Path cache = root.resolve("uncached-directory");
        AtomicInteger calls = new AtomicInteger();
        AtomScanner scanner = new AtomScanner() {
            @Override
            public String name() {
                return "uncached-display-name";
            }

            @Override
            public List<MethodAtom> scan(Path scanRoot, List<String> files) {
                calls.incrementAndGet();
                return new JavacAtomScanner().scan(scanRoot, files);
            }
        };

        IncrementalAtomCensus.Result first = IncrementalAtomCensus.scan(root, manifest, scanner, 1, cache);
        IncrementalAtomCensus.Result second = IncrementalAtomCensus.scan(root, manifest, scanner, 1, cache);

        assertEquals(0, first.cacheHits());
        assertEquals(1, first.scannedFiles());
        assertEquals(0, second.cacheHits());
        assertEquals(1, second.scannedFiles());
        assertEquals(2, calls.get());
        assertFalse(Files.exists(cache.resolve("mop-atom-cache-v2")));
    }

    @Test
    void cacheScopeSeparatesRepositoriesWithTheSameRelativePath(@TempDir Path root) throws IOException {
        Path first = root.resolve("first");
        Path second = root.resolve("second");
        write(first, "src/p/One.java", "package p; class One { int value() { return 1; } }\n");
        write(second, "src/p/One.java", "package p; class One { int value() { return 2; } }\n");
        Path cache = root.resolve("shared-cache");

        IncrementalAtomCensus.Result firstRun = IncrementalAtomCensus.scan(first,
                SourceManifest.files(first, "src", Set.of("java")), new JavacAtomScanner(), 1, cache);
        IncrementalAtomCensus.Result secondRun = IncrementalAtomCensus.scan(second,
                SourceManifest.files(second, "src", Set.of("java")), new JavacAtomScanner(), 1, cache);

        assertEquals(0, firstRun.cacheHits());
        assertEquals(0, secondRun.cacheHits());
        assertEquals(1, secondRun.scannedFiles());
        assertNotEquals(firstRun.atoms(), secondRun.atoms());
    }

    @Test
    void stopFilePreventsWorkAndDoesNotPublishPartialCache(@TempDir Path root) throws IOException {
        write(root, "src/p/Stopped.java", "package p; class Stopped { void run() { } }\n");
        Path stopFile = root.resolve("stop.requested");
        Files.createFile(stopFile);
        Path cache = root.resolve("durable-cache");
        AtomicInteger calls = new AtomicInteger();
        AtomScanner scanner = new AtomScanner() {
            @Override
            public String name() {
                return "test-scanner";
            }

            @Override
            public List<MethodAtom> scan(Path scanRoot, List<String> files) {
                calls.incrementAndGet();
                return List.of();
            }
        };

        assertThrows(IllegalStateException.class, () -> IncrementalAtomCensus.scan(root,
                SourceManifest.files(root, "src", Set.of("java")), scanner, 1, cache, stopFile));

        assertEquals(0, calls.get());
        assertFalse(Files.exists(cache));
    }

    private static AtomScanner scannerWithIdentity(String identity, boolean emitAtoms) {
        return new AtomScanner() {
            @Override
            public String name() {
                return "same-display-name";
            }

            @Override
            public Optional<String> cacheIdentity() {
                return Optional.of(identity);
            }

            @Override
            public List<MethodAtom> scan(Path root, List<String> files) {
                return emitAtoms ? new JavacAtomScanner().scan(root, files) : List.of();
            }
        };
    }

    private static void write(Path root, String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
