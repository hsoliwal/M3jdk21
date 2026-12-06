// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Executes the parity matrix: every corpus input (loaded into memory once) through the Python oracle
 * (a child process per job, in the oracle folder, without {@code -I} because the tools import their
 * siblings, with {@code -B} so the folder stays unmodified) and through the in-process Java port, both
 * on a thread pool, then compares stdout bytes after identical newline handling (CRLF to LF) plus the
 * exit status. Writes {@code PARITY.tsv}, raw outputs, the {@code PYTHONHASHSEED} re-runs and a sample
 * of real Java command-line processes compared on raw bytes.
 *
 * <p>Usage: {@code parity --tools DIR --corpus DIR --out DIR [--python EXE] [--threads N]
 * [--hashseeds 0,4242] [--cli-sample N]}.
 */
public final class ParityRunner {
    /** Oracle driver for {@code gate()} keyword arguments (format: threshold, min_coverage). */
    public static final String GATE_DRIVER = "import json,sys;from cpu_answerability_gate import gate;"
            + "p=json.loads(sys.stdin.read());sys.stdout.reconfigure(encoding='utf-8');"
            + "print(json.dumps(gate(p['query'],p['answer'],p['evidence'],threshold=%s,min_coverage=%s),"
            + "ensure_ascii=False,sort_keys=True))";
    /** Oracle driver for {@code synthesize()} (format: min_score, conflict_tol). */
    public static final String RAG_DRIVER = "import json,sys;from cpu_rag_multidoc_synthesize import synthesize;"
            + "p=json.loads(sys.stdin.read());sys.stdout.reconfigure(encoding='utf-8');"
            + "print(json.dumps(synthesize(p,min_score=%s,conflict_tol=%s),ensure_ascii=False,sort_keys=True))";

    /**
     * One parity configuration.
     *
     * @param tool corpus folder
     * @param name config name
     * @param python oracle argv after the interpreter
     * @param java port argv
     */
    record Config(String tool, String name, List<String> python, List<String> java) { }

    static final List<Config> CONFIGS = List.of(
            new Config("ledger", "cli", List.of("cpu_claim_ledger.py"), List.of("ledger")),
            new Config("gate", "cli", List.of("cpu_answerability_gate.py"), List.of("gate")),
            new Config("gate", "lenient", List.of("-c", String.format(GATE_DRIVER, "0.3", "0.2")),
                    List.of("gate", "--threshold", "0.3", "--min-coverage", "0.2")),
            new Config("rag", "default", List.of("-c", String.format(RAG_DRIVER, "0.1", "0.2")), List.of("rag")),
            new Config("rag", "tol0", List.of("-c", String.format(RAG_DRIVER, "0.1", "0.0")),
                    List.of("rag", "--conflict-tol", "0.0")),
            new Config("rag", "strict", List.of("-c", String.format(RAG_DRIVER, "0.5", "0.05")),
                    List.of("rag", "--min-score", "0.5", "--conflict-tol", "0.05")));

    private static final List<Config> SELF_TESTS = List.of(
            new Config("ledger", "self-test", List.of("cpu_claim_ledger.py", "--self-test"), List.of("ledger", "--self-test")),
            new Config("gate", "self-test", List.of("cpu_answerability_gate.py", "--self-test"), List.of("gate", "--self-test")));

    /**
     * One execution's observable result.
     *
     * @param stdout raw stdout bytes
     * @param rc exit status
     */
    record Run(byte[] stdout, int rc) { }

    /**
     * A job of the matrix.
     *
     * @param config configuration
     * @param id input id ({@code self-test} for self-tests)
     * @param stdin input bytes
     */
    record Job(Config config, String id, byte[] stdin) { }

    private final Map<String, String> o;
    private final Path tools;
    private final String python;

    private ParityRunner(Map<String, String> o) {
        this.o = o;
        this.tools = Path.of(o.get("--tools"));
        this.python = o.getOrDefault("--python", "python");
    }

    /** {@return {@code --name value} pairs of {@code args} after the subcommand} */
    static Map<String, String> options(String[] args) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 1; i + 1 < args.length; i += 2) {
            m.put(args[i], args[i + 1]);
        }
        return m;
    }

    /** {@return exit status: 0 when every job is EQUAL} */
    static int main(String[] args) throws IOException {
        ParityRunner r = new ParityRunner(options(args));
        return r.execute();
    }

    private int execute() throws IOException {
        Path out = Path.of(o.get("--out"));
        List<Job> jobs = jobs(Path.of(o.get("--corpus")));
        int threads = Integer.parseInt(o.getOrDefault("--threads", String.valueOf(Runtime.getRuntime().availableProcessors())));
        long t0 = System.nanoTime();
        List<Run> jv = runAll(jobs, threads, j -> javaRun(j, "\n"));
        long t1 = System.nanoTime();
        List<Run> py = runAll(jobs, threads, j -> pythonRun(j, null));
        long t2 = System.nanoTime();
        List<String> rows = new ArrayList<>(List.of("tool\tinput\tconfig\tpy_sha\tjava_sha\tverdict\tfirst_diff\trc_py_java"));
        int equal = 0;
        for (int i = 0; i < jobs.size(); i++) {
            Job j = jobs.get(i);
            byte[] p = lf(py.get(i).stdout());
            byte[] q = jv.get(i).stdout();
            boolean same = java.util.Arrays.equals(p, q) && py.get(i).rc() == jv.get(i).rc();
            equal += same ? 1 : 0;
            rows.add(j.config().tool() + "\t" + j.id() + "\t" + j.config().name() + "\t" + sha256(p) + "\t" + sha256(q) + "\t"
                    + (same ? "EQUAL" : "DIFF") + "\t" + firstDiff(p, q) + "\t" + py.get(i).rc() + "/" + jv.get(i).rc());
            save(out.resolve("out/py/" + key(j)), py.get(i).stdout());
            save(out.resolve("out/java/" + key(j)), q);
        }
        Files.writeString(out.resolve("PARITY.tsv"), String.join("\n", rows) + "\n", StandardCharsets.UTF_8);
        System.out.printf("parity: jobs=%d equal=%d diff=%d java_ms=%d python_ms=%d threads=%d libm=%s%n", jobs.size(), equal,
                jobs.size() - equal, (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000, threads, Libm.platform().profile());
        hashSeeds(out, jobs, py, threads);
        cliSample(out, jobs, py, Integer.parseInt(o.getOrDefault("--cli-sample", "0")));
        return equal == jobs.size() ? 0 : 1;
    }

    private static String key(Job j) {
        return j.config().tool() + "/" + j.config().name() + "/" + j.id() + ".out";
    }

    private List<Job> jobs(Path corpus) throws IOException {
        List<Job> jobs = new ArrayList<>();
        SELF_TESTS.forEach(c -> jobs.add(new Job(c, "self-test", new byte[0])));
        List<String> manifest = Files.readAllLines(corpus.resolve("MANIFEST.tsv"), StandardCharsets.UTF_8);
        for (String line : manifest.subList(1, manifest.size())) {
            String[] f = line.split("\t");
            byte[] bytes = Files.readAllBytes(corpus.resolve(f[0]).resolve(f[1] + ".json"));
            if (!sha256(bytes).equals(f[3])) {
                throw new IllegalStateException("corpus drift: " + f[0] + "/" + f[1]);
            }
            CONFIGS.stream().filter(c -> c.tool().equals(f[0])).forEach(c -> jobs.add(new Job(c, f[1], bytes)));
        }
        return jobs;
    }

    private interface Exec {
        Run run(Job j) throws IOException, InterruptedException;
    }

    private static List<Run> runAll(List<Job> jobs, int threads, Exec exec) {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Run>> futures = new ArrayList<>();
            jobs.forEach(j -> futures.add(pool.submit(() -> exec.run(j))));
            List<Run> out = new ArrayList<>();
            for (Future<Run> f : futures) {
                out.add(f.get());
            }
            return out;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        } finally {
            pool.shutdown();
        }
    }

    private static Run javaRun(Job j, String sep) {
        QaFirewallCli.Result r = QaFirewallCli.run(j.config().java().toArray(String[]::new), j.stdin(), sep);
        return new Run(r.stdout(), r.exitCode());
    }

    private Run pythonRun(Job j, String hashSeed) throws IOException, InterruptedException {
        List<String> cmd = new ArrayList<>(List.of(python, "-B"));
        cmd.addAll(j.config().python());
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(tools.toFile());
        pb.environment().remove("PYTHONHASHSEED");
        if (hashSeed != null) {
            pb.environment().put("PYTHONHASHSEED", hashSeed);
        }
        return exec(pb, j.stdin());
    }

    private static Run exec(ProcessBuilder pb, byte[] stdin) throws IOException, InterruptedException {
        pb.redirectError(ProcessBuilder.Redirect.DISCARD);
        Process p = pb.start();
        Thread writer = Thread.ofVirtual().start(() -> {
            try (OutputStream os = p.getOutputStream()) {
                os.write(stdin);
            } catch (IOException ignored) {
                // the child may exit before reading stdin (self-tests)
            }
        });
        byte[] out;
        try (InputStream in = p.getInputStream()) {
            out = in.readAllBytes();
        }
        int rc = p.waitFor();
        writer.join();
        return new Run(out, rc);
    }

    /** Re-runs the oracle under fixed {@code PYTHONHASHSEED} values; set iteration order must not matter. */
    private void hashSeeds(Path out, List<Job> jobs, List<Run> base, int threads) throws IOException {
        List<String> rows = new ArrayList<>(List.of("hashseed\tjobs\tequal_to_default_run\tdiff"));
        for (String seed : o.getOrDefault("--hashseeds", "").split(",")) {
            if (seed.isBlank()) {
                continue;
            }
            List<Run> again = runAll(jobs, threads, j -> pythonRun(j, seed));
            long same = java.util.stream.IntStream.range(0, jobs.size())
                    .filter(i -> java.util.Arrays.equals(again.get(i).stdout(), base.get(i).stdout()) && again.get(i).rc() == base.get(i).rc())
                    .count();
            rows.add(seed + "\t" + jobs.size() + "\t" + same + "\t" + (jobs.size() - same));
        }
        Files.writeString(out.resolve("ORACLE_HASHSEED.tsv"), String.join("\n", rows) + "\n", StandardCharsets.UTF_8);
    }

    /** Spawns the Java command line for the first {@code n} inputs of each config and compares raw bytes. */
    private void cliSample(Path out, List<Job> jobs, List<Run> py, int n) throws IOException {
        List<String> rows = new ArrayList<>(List.of("tool\tinput\tconfig\tpy_raw_sha\tjava_cli_raw_sha\tverdict\trc_py_java"));
        Map<String, Integer> taken = new LinkedHashMap<>();
        String javaExe = ProcessHandle.current().info().command().orElse("java");
        for (int i = 0; i < jobs.size(); i++) {
            Job j = jobs.get(i);
            String k = j.config().tool() + "/" + j.config().name();
            if (taken.merge(k, 1, Integer::sum) > n) {
                continue;
            }
            List<String> cmd = new ArrayList<>(List.of(javaExe, "--enable-preview", "--enable-native-access=ALL-UNNAMED", "-cp",
                    System.getProperty("java.class.path"), QaFirewallCli.class.getName()));
            cmd.addAll(j.config().java());
            Run r;
            try {
                r = exec(new ProcessBuilder(cmd), j.stdin());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            }
            boolean same = java.util.Arrays.equals(r.stdout(), py.get(i).stdout()) && r.rc() == py.get(i).rc();
            rows.add(j.config().tool() + "\t" + j.id() + "\t" + j.config().name() + "\t" + sha256(py.get(i).stdout()) + "\t"
                    + sha256(r.stdout()) + "\t" + (same ? "EQUAL" : "DIFF") + "\t" + py.get(i).rc() + "/" + r.rc());
        }
        Files.writeString(out.resolve("CLI_SAMPLE.tsv"), String.join("\n", rows) + "\n", StandardCharsets.UTF_8);
    }

    /** {@return {@code b} with every CRLF replaced by LF (CPython text-mode stdout on Windows)} */
    static byte[] lf(byte[] b) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(b.length);
        for (int i = 0; i < b.length; i++) {
            if (!(b[i] == '\r' && i + 1 < b.length && b[i + 1] == '\n')) {
                out.write(b[i]);
            }
        }
        return out.toByteArray();
    }

    static String firstDiff(byte[] a, byte[] b) {
        int n = Math.min(a.length, b.length);
        int i = 0;
        while (i < n && a[i] == b[i]) {
            i++;
        }
        if (i == n && a.length == b.length) {
            return "-";
        }
        return "byte " + i + ": py=" + excerpt(a, i) + " java=" + excerpt(b, i);
    }

    private static String excerpt(byte[] b, int at) {
        String s = new String(b, Math.max(0, at - 8), Math.min(b.length, at + 24) - Math.max(0, at - 8), StandardCharsets.UTF_8);
        return "\"" + s.replace("\\", "\\\\").replace("\t", "\\t").replace("\r", "\\r").replace("\n", "\\n") + "\"";
    }

    /** {@return lowercase hex SHA-256} */
    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void save(Path file, byte[] bytes) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
