// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Runs every job of a manifest on a fixed thread pool, entirely in memory, writes each Java output
 * next to the oracle's and one {@code PARITY.tsv} row per job: byte equality of the two outputs.
 * Manifest rows: {@code id<TAB>tool<TAB>origin<TAB>job path}.
 */
public final class ParityBatch {
    /** TSV header. */
    public static final String HEADER = "id\ttool\torigin\tverdict\tpython_sha256\tjava_sha256\tpython_bytes"
            + "\tjava_bytes\tfirst_diff_byte\toutcome\tjava_us";

    private ParityBatch() { }

    /** One job of the manifest. */
    private record Job(String id, String tool, String origin, Path path) { }

    /**
     * Runs the batch.
     *
     * @param manifest manifest TSV
     * @param pyOut oracle output directory ({@code <id>.out})
     * @param javaOut Java output directory (written)
     * @param parity {@code PARITY.tsv} to write
     * @param threads pool size
     * @return the number of non-EQUAL rows
     * @throws IOException on I/O failure
     * @throws InterruptedException when interrupted
     */
    public static int run(Path manifest, Path pyOut, Path javaOut, Path parity, int threads)
            throws IOException, InterruptedException {
        List<Job> jobs = new ArrayList<>();
        for (String line : Files.readAllLines(manifest, StandardCharsets.UTF_8)) {
            String[] f = line.split("\t", -1);
            if (f.length == 4 && !"id".equals(f[0])) {
                jobs.add(new Job(f[0], f[1], f[2], Path.of(f[3])));
            }
        }
        Files.createDirectories(javaOut);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<String>> rows = new ArrayList<>();
            jobs.forEach(j -> rows.add(pool.submit(() -> row(j, pyOut, javaOut))));
            StringBuilder tsv = new StringBuilder(HEADER).append('\n');
            int bad = 0;
            for (Future<String> f : rows) {
                String r = f.get();
                bad += r.split("\t", -1)[3].equals("EQUAL") ? 0 : 1;
                tsv.append(r).append('\n');
            }
            Files.write(parity, tsv.toString().getBytes(StandardCharsets.UTF_8));
            return bad;
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        } finally {
            pool.shutdown();
        }
    }

    private static String row(Job j, Path pyOut, Path javaOut) {
        try {
            String text = new String(Files.readAllBytes(j.path()), StandardCharsets.UTF_8);
            long t0 = System.nanoTime();
            byte[] java = PyValue.utf8SurrogatePass(JobRunner.run(PyJsonLoads.loads(text)));
            long us = (System.nanoTime() - t0) / 1000;
            Files.write(javaOut.resolve(j.id() + ".out"), java);
            Path py = pyOut.resolve(j.id() + ".out");
            byte[] python = Files.exists(py) ? Files.readAllBytes(py) : null;
            String verdict = python == null ? "MISSING_PYTHON" : java.length == python.length
                    && java.length == mismatch(java, python) ? "EQUAL" : "DIFF";
            String outcome = new String(java, StandardCharsets.UTF_8).startsWith("ERROR\t")
                    ? "ERROR:" + new String(java, StandardCharsets.UTF_8).split("\t", 3)[1] : "OK";
            return String.join("\t", j.id(), j.tool(), j.origin(), verdict, python == null ? "-" : sha(python),
                    sha(java), python == null ? "-" : String.valueOf(python.length), String.valueOf(java.length),
                    python == null || "EQUAL".equals(verdict) ? "-" : String.valueOf(mismatch(java, python)),
                    outcome, String.valueOf(us));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static int mismatch(byte[] a, byte[] b) {
        int n = Math.min(a.length, b.length);
        for (int i = 0; i < n; i++) {
            if (a[i] != b[i]) {
                return i;
            }
        }
        return n;
    }

    private static String sha(byte[] b) {
        return HexFormat.of().formatHex(PatternTemplateCompiler.sha256().digest(b));
    }
}
