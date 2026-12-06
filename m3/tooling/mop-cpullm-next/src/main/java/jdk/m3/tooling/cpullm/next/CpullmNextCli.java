// SPDX-License-Identifier: Apache-2.0
// Translated from cpullm_next.py (_parser, main, _emit): build and ask; other commands are HOLD in this port.
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import jdk.m3.tooling.cpullm.next.ask.AskEngine;
import jdk.m3.tooling.cpullm.next.build.RepositoryBuilder;
import jdk.m3.tooling.cpullm.next.core.JsonOut;

/**
 * {@code cpullm-next} command line: {@code build} and {@code ask} with the reference's options and JSON output;
 * {@code synth}, {@code unix*}, {@code tools}, {@code workspace-tools}, {@code browser} and {@code doctor} exit 2
 * with a HOLD message (owned by sibling lanes or out of scope).
 */
public final class CpullmNextCli {
    private static final List<String> HOLD = List.of("synth", "unix", "unix-plan", "unix-replay",
            "unix-transfer-receipt", "unix-contract", "unix-verify-types", "unix-compose", "unix-compose-replay",
            "tools", "workspace-tools", "browser", "doctor");

    private CpullmNextCli() { }

    /**
     * Entry point.
     *
     * @param args arguments as for {@code cpullm_next.py}
     */
    public static void main(String[] args) {
        int rc;
        Metrics metrics = Metrics.start();
        try {
            rc = run(args, System.out);
        } catch (IllegalArgumentException | RepositoryBuilder.CpuLlmException e) {
            System.err.println("cpullm-next: error: " + e.getMessage());
            rc = 2;
        } catch (RepositoryBuilder.IndexIntegrityException e) {
            System.err.println("sqlite3.IntegrityError: " + e.getMessage());
            rc = 1;
        } catch (IOException e) {
            System.err.println("cpullm-next: I/O error: " + e.getMessage());
            rc = 1;
        }
        if (metrics != null) {
            try {
                metrics.finish(args.length > 0 ? args[0] : "", rc);
            } catch (IOException e) {
                System.err.println("cpullm-next: metrics not written: " + e.getMessage());
            }
        }
        System.exit(rc);
    }

    /**
     * Runs one command.
     *
     * @param args arguments
     * @param stdout destination of {@code _emit} without {@code --output}
     * @return exit code
     * @throws IOException on I/O failure
     */
    public static int run(String[] args, PrintStream stdout) throws IOException {
        if (args.length == 0) {
            throw new IllegalArgumentException("the following arguments are required: command");
        }
        String command = args[0];
        if (HOLD.contains(command)) {
            System.err.println("cpullm-next: '" + command + "' is HOLD in the Java port (lanes P1-P3/out of scope)");
            return 2;
        }
        Args a = new Args(Arrays.copyOfRange(args, 1, args.length));
        if ("build".equals(command)) {
            Path root = Path.of(a.positional(0, "root")).toRealPath();
            Path state = a.has("--state") ? Path.of(a.get("--state")) : root.resolve(".cpullm-next");
            int workers = a.intOr("--workers", Math.max(1, (int) (Runtime.getRuntime().availableProcessors() * 0.8)));
            RepositoryBuilder.Options o = new RepositoryBuilder.Options(workers, a.intOr("--chunk-bytes", 4096),
                    a.intOr("--fanout", 4), a.intOr("--keep", 3), a.intOr("--node-summary-bytes", 1600),
                    a.intOr("--projection-bytes", 24_000), a.intOr("--lsem-leaf-bytes", 16_384),
                    a.choice("--summary-policy", "adaptive", List.of("adaptive", "ensemble", "fast")),
                    a.intOr("--ensemble-from-depth", 4),
                    RepositoryBuilder.PythonMode.valueOf(a.choice("--python-lsem", "hold", List.of("hold", "skip"))
                            .toUpperCase(java.util.Locale.ROOT)),
                    !a.flag("--no-cache"),
                    "keep-first".equals(a.choice("--index-duplicates", "fail", List.of("fail", "keep-first"))));
            ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, workers));
            try {
                emit(RepositoryBuilder.build(root, state, o, javaArgvAsPython(args), pool), a.getOrNull("--output"),
                        stdout);
            } finally {
                pool.shutdownNow();
            }
            return 0;
        }
        if ("ask".equals(command)) {
            String state = a.positional(0, "state");
            String query = a.positional(1, "query");
            a.choice("--retrieval-backend", "auto", List.of("auto", "sqlite", "lucene"));
            a.choice("--nlp-backend", "auto", List.of("auto", "stdlib", "nltk", "opennlp"));
            AskEngine engine = AskEngine.load(Path.of(state));
            emit(engine.ask(query, a.intOr("--top", 24)), a.getOrNull("--output"), stdout);
            return 0;
        }
        if ("ask-batch".equals(command)) {
            return askBatch(a);
        }
        if ("fts-vocab".equals(command)) {
            AskEngine engine = AskEngine.load(Path.of(a.positional(0, "state")));
            List<String> lines = new ArrayList<>();
            for (Map.Entry<String, long[]> e : engine.index().vocabularyStats().entrySet()) {
                lines.add(e.getKey() + "\t" + e.getValue()[0] + "\t" + e.getValue()[1]);
            }
            lines.sort(java.util.Comparator.comparing(s -> s.substring(0, s.indexOf('\t')),
                    jdk.m3.tooling.cpullm.next.summary.PyText.CODE_POINT_ORDER));
            Files.writeString(Path.of(a.positional(1, "output")),
                    lines.isEmpty() ? "" : String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
            return 0;
        }
        throw new IllegalArgumentException("invalid choice: '" + command + "'");
    }

    /**
     * Java-only {@code ask-batch STATE QUERIES.jsonl OUTDIR [--top N] [--latency FILE]}: loads the state once and
     * writes {@code OUTDIR/<i>.json} exactly as {@code ask --output} would, one per JSON-string line of QUERIES.
     */
    private static int askBatch(Args a) throws IOException {
        AskEngine engine = AskEngine.load(Path.of(a.positional(0, "state")));
        List<String> queries = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of(a.positional(1, "queries")), StandardCharsets.UTF_8)) {
            if (!line.isEmpty()) {
                queries.add((String) jdk.m3.tooling.cpullm.next.core.JsonIn.parse(line));
            }
        }
        Path outDir = Path.of(a.positional(2, "outdir"));
        Files.createDirectories(outDir);
        int top = a.intOr("--top", 24);
        StringBuilder latency = new StringBuilder("index\tns\tstatus\n");
        for (int i = 0; i < queries.size(); i++) {
            long t0 = System.nanoTime();
            Map<String, Object> answer = engine.ask(queries.get(i), top);
            long ns = System.nanoTime() - t0;
            emit(answer, outDir.resolve(i + ".json").toString(), System.out);
            latency.append(i).append('\t').append(ns).append('\t').append(answer.get("status")).append('\n');
        }
        if (a.has("--latency")) {
            Files.writeString(Path.of(a.get("--latency")), latency.toString(), StandardCharsets.UTF_8);
        }
        System.err.println("ask-batch: " + queries.size() + " queries; libm=" + engine.libmProfile());
        return 0;
    }

    /** @return argv as the reference records it ({@code main(argv)} passes the arguments after the script) */
    private static List<String> javaArgvAsPython(String[] args) {
        String override = System.getProperty("jdk.m3.tooling.cpullm.next.argv0");
        List<String> out = new ArrayList<>();
        if (override != null) {
            out.add(override);
        }
        out.addAll(Arrays.asList(args));
        return out;
    }

    /** {@code _emit(value, output)}: sorted, indent 2, UTF-8, trailing newline. */
    public static void emit(Map<String, Object> value, String output, PrintStream stdout) throws IOException {
        byte[] body = textMode(JsonOut.bytes(value, JsonOut.Style.PRETTY));
        if (output != null) {
            try (OutputStream out = Files.newOutputStream(Path.of(output))) {
                out.write(body);
            }
        } else {
            stdout.write(body);
            stdout.flush();
        }
    }

    /**
     * CPython text-mode output ({@code Path.write_text} and {@code print}): a final {@code \n} is appended and
     * every {@code \n} becomes the platform line separator ({@code \r\n} on Windows). JSON escapes newlines inside
     * strings, so only layout newlines are translated.
     */
    static byte[] textMode(byte[] json) {
        byte[] sep = System.lineSeparator().getBytes(StandardCharsets.US_ASCII);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(json.length + json.length / 16 + 4);
        for (byte b : json) {
            if (b == '\n') {
                out.writeBytes(sep);
            } else {
                out.write(b);
            }
        }
        out.writeBytes(sep);
        return out.toByteArray();
    }

    /** argparse-like option reader: {@code --name value}, {@code --name=value}, positionals. */
    static final class Args {
        private final Map<String, String> options = new LinkedHashMap<>();
        private final List<String> positionals = new ArrayList<>();

        Args(String[] args) {
            for (int i = 0; i < args.length; i++) {
                String s = args[i];
                if (s.startsWith("--")) {
                    int eq = s.indexOf('=');
                    if (eq > 0) {
                        options.put(s.substring(0, eq), s.substring(eq + 1));
                    } else if ("--no-cache".equals(s)) {
                        options.put(s, "true");
                    } else {
                        if (i + 1 >= args.length) {
                            throw new IllegalArgumentException("argument " + s + ": expected one argument");
                        }
                        options.put(s, args[++i]);
                    }
                } else {
                    positionals.add(s);
                }
            }
        }

        boolean has(String key) {
            return options.containsKey(key);
        }

        boolean flag(String key) {
            return options.containsKey(key);
        }

        String get(String key) {
            return options.get(key);
        }

        String getOrNull(String key) {
            return options.get(key);
        }

        String positional(int i, String name) {
            if (positionals.size() <= i) {
                throw new IllegalArgumentException("the following arguments are required: " + name);
            }
            return positionals.get(i);
        }

        int intOr(String key, int fallback) {
            return options.containsKey(key) ? Integer.parseInt(options.get(key)) : fallback;
        }

        String choice(String key, String fallback, List<String> allowed) {
            String v = options.getOrDefault(key, fallback);
            if (!allowed.contains(v)) {
                throw new IllegalArgumentException("argument " + key + ": invalid choice: '" + v + "'");
            }
            return v;
        }
    }

    static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }
}
