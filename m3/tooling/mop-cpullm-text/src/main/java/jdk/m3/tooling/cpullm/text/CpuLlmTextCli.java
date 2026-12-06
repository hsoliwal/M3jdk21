// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Entry point. {@code text-engine ...} and {@code web-search-summarize ...} reproduce the Python CLIs;
 * {@code hybrid-rerank} is a Java-only CLI over {@link HybridReranker} (the Python module has none);
 * {@code parity-run} executes a parity job file (see {@link ParityJobs}).
 */
public final class CpuLlmTextCli {
    private CpuLlmTextCli() { }

    /**
     * Runs one tool and exits with its status.
     *
     * @param args {@code <tool> [arguments...]}
     * @throws Exception on I/O failures
     */
    public static void main(String[] args) throws Exception {
        System.exit(run(Arrays.asList(args), System.out, System.err));
    }

    /**
     * Runs one tool.
     *
     * @param args {@code <tool> [arguments...]}
     * @param out standard output
     * @param err standard error
     * @return exit status
     * @throws Exception on I/O failures
     */
    public static int run(List<String> args, PrintStream out, PrintStream err) throws Exception {
        if (args.isEmpty()) {
            err.println("usage: text-engine|web-search-summarize|hybrid-rerank|parity-run ...");
            return 2;
        }
        List<String> rest = args.subList(1, args.size());
        switch (args.get(0)) {
            case "text-engine":
                return TextEngineCli.main(rest, out);
            case "web-search-summarize":
                return WebSearchCli.main(rest, out, err, new WebSearchSummarizer(new WebSearchBackends(
                        WebSearchBackends.HttpGet.OFFLINE, WebSearchBackends.HttpGetJson.OFFLINE, System.getenv(),
                        WebSearchBackends.Clock.SYSTEM)));
            case "hybrid-rerank":
                return hybrid(rest, out, err);
            case "parity-run":
                return ParityJobs.run(Path.of(rest.get(0)), Path.of(rest.get(1)), Integer.parseInt(rest.get(2)));
            default:
                err.println("unknown tool: " + args.get(0));
                return 2;
        }
    }

    /** {@code hybrid-rerank --aliases F --alias-sha256 H --query Q --chunks F.json [--top-k N]}. */
    private static int hybrid(List<String> a, PrintStream out, PrintStream err) throws IOException {
        String aliases = null;
        String sha = null;
        String query = null;
        String chunks = null;
        int topK = 10;
        for (int i = 0; i + 1 < a.size(); i += 2) {
            switch (a.get(i)) {
                case "--aliases" -> aliases = a.get(i + 1);
                case "--alias-sha256" -> sha = a.get(i + 1);
                case "--query" -> query = a.get(i + 1);
                case "--chunks" -> chunks = a.get(i + 1);
                case "--top-k" -> topK = Integer.parseInt(a.get(i + 1));
                default -> {
                    err.println("unknown option " + a.get(i));
                    return 2;
                }
            }
        }
        if (query == null || chunks == null || a.size() % 2 != 0) {
            err.println("usage: hybrid-rerank [--aliases F --alias-sha256 H] --query Q --chunks F.json [--top-k N]");
            return 2;
        }
        try {
            HybridReranker r = new HybridReranker(aliases == null ? null : Path.of(aliases), sha, 60,
                    new BigDecimal("1.5"), new BigDecimal("0.75"));
            List<?> list = (List<?>) PyJsonLoads.loads(new String(Files.readAllBytes(Path.of(chunks)),
                    StandardCharsets.UTF_8));
            byte[] body = HybridReranker.serialize(r.rerank(query, list, topK));
            out.write(body, 0, body.length);
            out.flush();
            return 0;
        } catch (PyException e) {
            err.println(e.pythonType() + ": " + e.getMessage());
            return 1;
        }
    }
}
