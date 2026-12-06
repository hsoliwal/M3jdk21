// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_web_search_summarize.py (main); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code python cpu_web_search_summarize.py [query] [options]}. Argument parsing follows argparse for the
 * declared options with exact option names ({@code --opt value}, {@code --opt=value}, {@code -n5}); unique-prefix
 * abbreviations are not emulated (they exit 2 as unrecognized). Without {@code --from-file} the Java port has no
 * network leaf, so search lanes fail or skip as recorded in the telemetry.
 */
final class WebSearchCli {
    /** Raised for argparse usage errors (exit status 2). */
    static final class UsageException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        UsageException(String message) {
            super(message);
        }
    }

    private WebSearchCli() { }

    /**
     * @param argv arguments after the tool name
     * @param out standard output
     * @param err standard error
     * @param summarizer summarizer with its effect leaves
     * @return exit status
     * @throws IOException on cache or input failures
     */
    static int main(List<String> argv, PrintStream out, PrintStream err, WebSearchSummarizer summarizer)
            throws IOException {
        if (argv.contains("--self-test")) {
            WebSelfTest.run();
            PyIO.print(out, "cpu_web_search_summarize --self-test OK | deterministic parser + extractor + "
                    + "fake-search branch");
            return 0;
        }
        Map<String, Object> a;
        try {
            a = parse(argv);
        } catch (UsageException e) {
            err.println("error: " + e.getMessage());
            return 2;
        }
        List<Object> local = new ArrayList<>();
        @SuppressWarnings("unchecked")
        List<String> fromFile = (List<String>) a.get("from_file");
        if (fromFile != null) {
            for (String fileArg : fromFile) {
                Path p = Path.of(expandUser(fileArg));
                if (!Files.isRegularFile(p)) {
                    return exit(err, "local file not found: " + fileArg);
                }
                Map<String, Object> src = new LinkedHashMap<>();
                src.put("rank", (long) local.size() + 1);
                src.put("url", asUri(p.toRealPath().toString()));
                src.put("title", p.getFileName().toString());
                src.put("text", PyIO.read(p.toString(), PyIO.Errors.REPLACE));
                src.put("backend", "file");
                local.add(src);
            }
        }
        String query = (String) a.get("query");
        if ((query == null || query.isEmpty()) && local.isEmpty()) {
            PyIO.print(out, ToolDocs.WEB_SEARCH_SUMMARIZE);
            return 2;
        }
        if ((int) a.get("top_docs") <= 0 || (int) a.get("top_sents") <= 0 || (int) a.get("target") <= 0
                || (int) a.get("chunk") <= 0) {
            return exit(err, "top-docs, top-sents, target and chunk must be >= 1");
        }
        if (a.get("size") != null && (int) a.get("size") < 1) {
            return exit(err, "--size must be >= 1");
        }
        WebSearchSummarizer.Request r = new WebSearchSummarizer.Request(query == null ? "" : query,
                local.isEmpty() ? null : local, (int) a.get("top_docs"), (int) a.get("top_sents"),
                (int) a.get("target"), (int) a.get("chunk"), (String) a.get("boundaries"), (Integer) a.get("size"),
                (boolean) a.get("facets"), (boolean) a.get("preserve"), 8, (int) a.get("timeout"),
                (String) a.get("cache"), (boolean) a.get("refresh"), a.get("engines"));
        Map<String, Object> result = summarizer.summarize(r);
        render(out, result, a);
        return 0;
    }

    private static int exit(PrintStream err, String message) {
        err.println(message);
        return 1;
    }

    @SuppressWarnings("unchecked")
    private static void render(PrintStream out, Map<String, Object> result, Map<String, Object> a) {
        if ((boolean) a.get("json")) {
            PyIO.print(out, PyJson.PRETTY.dumps(result));
            return;
        }
        if ("OK".equals(result.get("status"))) {
            PyIO.print(out, (String) result.get("summary"));
            PyIO.print(out, "\nSources:");
            List<Object> sources = (List<Object>) result.get("sources");
            for (int i = 0; i < sources.size(); i++) {
                Map<String, Object> s = (Map<String, Object>) sources.get(i);
                PyIO.print(out, " [" + (i + 1) + "] " + PyValues.str(s.get("title")) + " (" + PyValues.str(s.get("url"))
                        + ") score=" + PyValues.str(s.get("query_score")));
            }
            if ((boolean) a.get("facets")) {
                PyIO.print(out, "\nTop terms:");
                Map<String, Object> f = (Map<String, Object>) result.get("facets");
                for (Object item : PySlice.head((List<Object>) f.get("top_terms"), 6)) {
                    Map<String, Object> t = (Map<String, Object>) item;
                    PyIO.print(out, " - " + t.get("term") + " (" + t.get("count") + ")");
                }
            }
        } else {
            PyIO.print(out, (String) result.get("status"));
            PyIO.print(out, PyValues.str(result.getOrDefault("note", "")));
            if (a.get("size") != null) {
                PyIO.print(out, (String) result.get("summary"));
            }
        }
    }

    /** @return parsed options with Python's defaults */
    static Map<String, Object> parse(List<String> argv) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("query", null);
        a.put("from_file", null);
        a.put("top_docs", 3);
        a.put("top_sents", 5);
        a.put("target", 6);
        a.put("chunk", 40);
        a.put("boundaries", "sentence");
        a.put("size", null);
        a.put("facets", false);
        a.put("preserve", false);
        a.put("json", false);
        a.put("timeout", 14);
        a.put("cache", null);
        a.put("refresh", false);
        a.put("engines", null);
        Map<String, String> valued = Map.of("--top-docs", "top_docs", "--top-sents", "top_sents", "--target",
                "target", "-n", "target", "--chunk", "chunk", "--boundaries", "boundaries", "--size", "size",
                "--search-timeout", "timeout", "--cache", "cache", "--engines", "engines");
        Map<String, String> flags = Map.of("--facets", "facets", "--preserve-boundary-markers", "preserve",
                "--json", "json", "--refresh", "refresh");
        for (int i = 0; i < argv.size(); i++) {
            String arg = argv.get(i);
            String name = arg;
            String inline = null;
            if (arg.startsWith("--") && arg.contains("=")) {
                name = arg.substring(0, arg.indexOf('='));
                inline = arg.substring(arg.indexOf('=') + 1);
            } else if (arg.startsWith("-n") && arg.length() > 2 && !arg.startsWith("--")) {
                name = "-n";
                inline = arg.substring(2);
            }
            if (flags.containsKey(name) && inline == null) {
                a.put(flags.get(name), true);
            } else if (name.equals("--from-file")) {
                List<String> files = new ArrayList<>();
                if (inline != null) {
                    files.add(inline);
                }
                while (inline == null && i + 1 < argv.size() && !looksLikeOption(argv.get(i + 1))) {
                    files.add(argv.get(++i));
                }
                if (files.isEmpty()) {
                    throw new UsageException("argument --from-file: expected at least one argument");
                }
                a.put("from_file", files);
            } else if (valued.containsKey(name)) {
                if (inline == null && (i + 1 >= argv.size() || looksLikeOption(argv.get(i + 1)))) {
                    throw new UsageException("argument " + name + ": expected one argument");
                }
                String v = inline != null ? inline : argv.get(++i);
                String key = valued.get(name);
                a.put(key, List.of("boundaries", "cache", "engines").contains(key) ? v : toInt(name, v));
            } else if (!looksLikeOption(arg) && a.get("query") == null) {
                a.put("query", arg);
            } else {
                throw new UsageException("unrecognized arguments: " + arg);
            }
        }
        return a;
    }

    private static boolean looksLikeOption(String s) {
        return s.startsWith("-") && s.length() > 1 && !s.matches("-[0-9]+(\\.[0-9]*)?");
    }

    private static Integer toInt(String name, String v) {
        try {
            return PyValues.toInt(v).intValueExact();
        } catch (RuntimeException e) {
            throw new UsageException("argument " + name + ": invalid int value: " + PyUrl.repr(v));
        }
    }

    private static String expandUser(String p) {
        if (p.equals("~") || p.startsWith("~/") || p.startsWith("~\\")) {
            return System.getProperty("user.home") + p.substring(1);
        }
        return p;
    }

    /** {@code pathname2url(str(path), add_scheme=True)} for drive-letter and POSIX absolute paths. */
    static String asUri(String path) {
        String p = path.replace('\\', '/');
        if (p.length() >= 2 && p.charAt(1) == ':') {
            return "file:///" + p.substring(0, 2) + quote(p.substring(2));
        }
        return "file://" + quote(p);
    }

    private static String quote(String s) {
        StringBuilder b = new StringBuilder();
        for (byte x : s.getBytes(StandardCharsets.UTF_8)) {
            int c = x & 0xff;
            if (c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || "_.-~/".indexOf(c) >= 0) {
                b.append((char) c);
            } else {
                b.append(String.format("%%%02X", c));
            }
        }
        return b.toString();
    }
}
