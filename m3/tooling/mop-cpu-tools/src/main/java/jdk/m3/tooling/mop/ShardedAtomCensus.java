// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ForkJoinPool;

/**
 * Sharded atom census, in four stages:
 * <ol>
 *   <li>a deterministic {@link SourceManifest} (C-locale order);</li>
 *   <li>a contiguous {@link ShardPlan};</li>
 *   <li>parallel per-shard scanning with an {@link AtomScanner} (default {@link JavacAtomScanner}), each shard written
 *       to {@code shards/<shard>/ATOM_HASHES.tsv};</li>
 *   <li>serial fan-in in shard order into {@code ATOM_HASHES.tsv}, {@code CLUSTERS.tsv} and
 *       {@code PLANE_SUMMARY.tsv}.</li>
 * </ol>
 * Shards share nothing, and fan-in reads shard files in name order, so the global outputs depend only on the source
 * bytes, the extension set and the scanner; not on shard count, thread count or scheduling.
 *
 * <p>Command line: {@code ShardedAtomCensus <root> <outDir> [--start=src] [--ext=java] [--shards=320]
 * [--parallel=80] [--cache-dir=<durable-directory>] [--stop-file=<path>] [--plan-only]}. {@code --plan-only} stops
 * after writing {@code MANIFEST.txt} and {@code SHARD_PLAN.tsv}. Supplying {@code --cache-dir} enables validated
 * per-file atom reuse and writes explicit cache receipts; omitting it preserves the full-scan path. An optional
 * {@code --stop-file} is checked between file scans and requires {@code --cache-dir}.
 */
public final class ShardedAtomCensus {
    private static final String ATOMS = "ATOM_HASHES.tsv";

    private ShardedAtomCensus() {
    }

    /**
     * Stages 1 and 2: writes {@code MANIFEST.txt} and {@code SHARD_PLAN.tsv} (header-less, as the shell batch did).
     *
     * @param root       the repository root
     * @param start      the sub-directory to census
     * @param extensions the accepted extensions
     * @param shards     the shard count
     * @param out        the output directory
     * @return the plan
     */
    public static List<ShardPlan.Shard> plan(Path root, String start, Set<String> extensions, int shards, Path out) {
        List<String> manifest = SourceManifest.files(root, start, extensions);
        List<ShardPlan.Shard> plan = ShardPlan.plan(manifest, shards);
        Tsv.writeLines(out.resolve("MANIFEST.txt"), manifest);
        Tsv.writeLines(out.resolve("SHARD_PLAN.tsv"), ShardPlan.rows(plan));
        return plan;
    }

    /**
     * Stage 3: scans every shard in parallel on a dedicated pool.
     *
     * @param root     the repository root
     * @param plan     the shards
     * @param scanner  the scanner
     * @param parallel the number of worker threads
     * @param out      the output directory
     */
    public static void scanShards(Path root, List<ShardPlan.Shard> plan, AtomScanner scanner, int parallel,
            Path out) {
        try (ForkJoinPool pool = new ForkJoinPool(parallel)) {
            pool.submit(() -> plan.parallelStream().forEach(shard -> Tsv.write(shardFile(out, shard),
                    MethodAtom.HEADER, scanner.scan(root, shard.files()).stream().map(MethodAtom::toTsv).toList())))
                    .join();
        }
    }

    /**
     * Stage 4: serial fan-in of the shard files in shard order.
     *
     * @param plan the shards
     * @param out  the output directory
     * @return every atom in report order
     */
    public static List<MethodAtom> fanIn(List<ShardPlan.Shard> plan, Path out) {
        List<MethodAtom> atoms = plan.stream().map(s -> shardFile(out, s)).filter(Files::isRegularFile)
                .flatMap(f -> Tsv.records(f).stream()).map(MethodAtom::of).sorted(MethodAtom.ORDER).toList();
        writeOutputs(out, atoms);
        return atoms;
    }

    static void writeOutputs(Path out, List<MethodAtom> atoms) {
        Tsv.write(out.resolve(ATOMS), MethodAtom.HEADER, atoms.stream().map(MethodAtom::toTsv).toList());
        Tsv.write(out.resolve("CLUSTERS.tsv"), AtomClusters.HEADER, AtomClusters.rows(atoms));
        Tsv.write(out.resolve("PLANE_SUMMARY.tsv"), AtomClusters.SUMMARY_HEADER, AtomClusters.summary(atoms));
    }

    /**
     * Command-line entry point.
     *
     * @param args see the class documentation
     */
    public static void main(String[] args) {
        CliOptions o = CliOptions.parse(args);
        Path root = Path.of(o.positional(0)).toAbsolutePath().normalize();
        Path out = Path.of(o.positional(1));
        Set<String> ext = Set.copyOf(o.value("--ext").map(e -> List.of(e.split(","))).orElse(List.of("java")));
        List<ShardPlan.Shard> plan = plan(root, o.value("--start").orElse("src"), ext, o.intValue("--shards", 320), out);
        long files = plan.stream().mapToLong(s -> s.files().size()).sum();
        if (o.flag("--plan-only")) {
            System.out.println("PLAN files=" + files + " shards=" + plan.size());
            return;
        }
        if (o.value("--stop-file").isPresent() && o.value("--cache-dir").isEmpty()) {
            throw new IllegalArgumentException("--stop-file requires --cache-dir for resumable file checkpoints");
        }
        JavacAtomScanner scanner = new JavacAtomScanner();
        int parallelism = o.intValue("--parallel", Runtime.getRuntime().availableProcessors());
        if (o.value("--cache-dir").isPresent()) {
            List<String> manifest = plan.stream().flatMap(shard -> shard.files().stream()).toList();
            IncrementalAtomCensus.Result result = IncrementalAtomCensus.scan(root, manifest, scanner, parallelism,
                    Path.of(o.value("--cache-dir").orElseThrow()),
                    o.value("--stop-file").map(Path::of).orElse(null));
            writeOutputs(out, result.atoms());
            IncrementalAtomCensus.writeReceipts(out, result);
            System.out.println("ATOMS files=" + files + " plan_shards=" + plan.size() + " atoms=" + result.atoms().size()
                    + " cache_hits=" + result.cacheHits() + " scanned=" + result.scannedFiles()
                    + " fingerprint_bytes=" + result.fingerprintBytes() + " parser_bytes=" + result.parsedBytes()
                    + " bytes_processed=" + result.bytesProcessed());
            return;
        }
        scanShards(root, plan, scanner, parallelism, out);
        List<MethodAtom> atoms = fanIn(plan, out);
        System.out.println("ATOMS files=" + files + " shards=" + plan.size() + " atoms=" + atoms.size());
    }

    private static Path shardFile(Path out, ShardPlan.Shard shard) {
        return out.resolve("shards").resolve(shard.name()).resolve(ATOMS);
    }
}
