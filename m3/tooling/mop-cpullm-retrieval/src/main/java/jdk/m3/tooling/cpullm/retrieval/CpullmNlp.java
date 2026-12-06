// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Port of the owner's {@code cpullm_nlp} query compiler: the {@code stdlib} lane (exact regex spans, identifier
 * splitting, code point and UTF-8 byte offsets), the {@code opennlp} lane without configured models (it falls
 * back to the stdlib rows, as the owner's code does), and {@code auto}, which selects {@code stdlib} when NLTK is
 * not importable. The NLTK lane is not ported: {@code backend="nltk"} raises the CPython
 * {@code ModuleNotFoundError}.
 */
public final class CpullmNlp {
    private CpullmNlp() { }

    private static final Pattern WORD = Pattern.compile("[A-Za-z0-9_.$:/-]+");
    private static final Pattern CAMEL = Pattern.compile("([a-z0-9])([A-Z])");
    private static final Pattern SPLIT = Pattern.compile("[_.$:/-]+|\\s+");
    static final Set<String> STOP = Set.of("a", "an", "and", "are", "as", "at", "be", "by", "did", "do", "does",
        "for", "from", "had", "has", "have", "how", "i", "in", "is", "it", "of", "on", "or", "that", "the", "their",
        "then", "this", "to", "was", "we", "were", "what", "when", "where", "which", "who", "why", "with", "you");

    /**
     * CPython {@code str.isspace()} for one code point.
     *
     * @param cp code point
     * @return whether CPython treats it as whitespace
     */
    static boolean isSpace(int cp) {
        return cp >= 0x09 && cp <= 0x0d || cp >= 0x1c && cp <= 0x20 || cp == 0x85 || cp == 0xa0 || cp == 0x1680
            || cp >= 0x2000 && cp <= 0x200a || cp == 0x2028 || cp == 0x2029 || cp == 0x202f || cp == 0x205f
            || cp == 0x3000;
    }

    private static long[] byteOffsets(int[] cps) {
        long[] off = new long[cps.length + 1];
        for (int i = 0; i < cps.length; i++) {
            int c = cps[i];
            off[i + 1] = off[i] + (c < 0x80 ? 1 : c < 0x800 ? 2 : c < 0x10000 ? 3 : 4);
        }
        return off;
    }

    private static Map<String, Object> record(int[] cps, long[] off, int start, int end, String kind) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("kind", kind);
        r.put("text", new String(cps, start, end - start));
        r.put("char_start", (long) start);
        r.put("char_end", (long) end);
        r.put("byte_start", off[start]);
        r.put("byte_end", off[end]);
        return r;
    }

    private static boolean blank(int[] cps, int from, int to) {
        for (int i = from; i < to; i++) {
            if (!isSpace(cps[i])) {
                return false;
            }
        }
        return true;
    }

    /** Matches of {@code (?<=[.!?])\s+|\n+} over code points: {start, end} pairs. */
    private static List<int[]> sentenceBreaks(int[] cps) {
        List<int[]> out = new ArrayList<>();
        int i = 0;
        while (i < cps.length) {
            if (i > 0 && (cps[i - 1] == '.' || cps[i - 1] == '!' || cps[i - 1] == '?') && isSpace(cps[i])) {
                int j = i;
                while (j < cps.length && isSpace(cps[j])) {
                    j++;
                }
                out.add(new int[] {i, j});
                i = j;
            } else if (cps[i] == '\n') {
                int j = i;
                while (j < cps.length && cps[j] == '\n') {
                    j++;
                }
                out.add(new int[] {i, j});
                i = j;
            } else {
                i++;
            }
        }
        return out;
    }

    private static Map<String, Object> trimmed(int[] cps, long[] off, int left, int right) {
        while (left < right && isSpace(cps[left])) {
            left++;
        }
        while (right > left && isSpace(cps[right - 1])) {
            right--;
        }
        return record(cps, off, left, right, "sentence");
    }

    static List<String> identifierParts(String token) {
        String camel = CAMEL.matcher(token).replaceAll("$1 $2");
        List<String> out = new ArrayList<>();
        for (String part : SPLIT.split(camel, -1)) {
            if (part.length() >= 2) {
                out.add(part.toLowerCase(Locale.ROOT));
            }
        }
        return out;
    }

    /**
     * {@code stdlib_analyze(text)}.
     *
     * @param text text
     * @return receipt
     */
    public static Map<String, Object> stdlibAnalyze(String text) {
        int[] cps = text.codePoints().toArray();
        long[] off = byteOffsets(cps);
        List<Object> sentences = new ArrayList<>();
        int cursor = 0;
        for (int[] m : sentenceBreaks(cps)) {
            if (m[0] > cursor && !blank(cps, cursor, m[0])) {
                sentences.add(trimmed(cps, off, cursor, m[0]));
            }
            cursor = m[1];
        }
        if (cursor < cps.length && !blank(cps, cursor, cps.length)) {
            sentences.add(trimmed(cps, off, cursor, cps.length));
        }
        if (sentences.isEmpty() && cps.length > 0) {
            sentences.add(record(cps, off, 0, cps.length, "sentence"));
        }
        List<Object> tokens = new ArrayList<>();
        List<Object> terms = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String ascii = text;
        Matcher m = WORD.matcher(ascii);
        while (m.find()) {
            int start = ascii.codePointCount(0, m.start());
            int end = start + (m.end() - m.start());
            String raw = m.group();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("kind", "token");
            row.put("text", raw);
            row.put("char_start", (long) start);
            row.put("char_end", (long) end);
            row.put("byte_start", off[start]);
            row.put("byte_end", off[end]);
            tokens.add(row);
            List<String> candidates = new ArrayList<>();
            candidates.add(raw.toLowerCase(Locale.ROOT));
            candidates.addAll(identifierParts(raw));
            for (String term : candidates) {
                if (term.length() >= 2 && !STOP.contains(term) && seen.add(term)) {
                    terms.add(term);
                }
            }
        }
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("schema", "synexia.cpullm.nlp.v1");
        p.put("backend", "stdlib");
        p.put("source_sha256", PyJson.sha256Hex(text.getBytes(StandardCharsets.UTF_8)));
        p.put("sentences", sentences);
        p.put("tokens", tokens);
        p.put("terms", terms);
        p.put("diagnostics", new ArrayList<>());
        p.put("cpu_model_calls", 0L);
        return CpullmCommon.receipt(p);
    }

    private static String pyStripLower(String s) {
        int[] cps = s.toLowerCase(Locale.ROOT).codePoints().toArray();
        int a = 0;
        int b = cps.length;
        while (a < b && isSpace(cps[a])) {
            a++;
        }
        while (b > a && isSpace(cps[b - 1])) {
            b--;
        }
        return new String(cps, a, b - a);
    }

    /**
     * {@code analyze(text, backend=...)} with NLTK absent and no OpenNLP models configured.
     *
     * @param text text
     * @param backend auto|stdlib|nltk|opennlp
     * @return receipt
     */
    public static Map<String, Object> analyze(String text, String backend) {
        String selected = pyStripLower(backend);
        if (!Set.of("auto", "stdlib", "nltk", "opennlp").contains(selected)) {
            throw new PyError("ValueError", "backend must be auto|stdlib|nltk|opennlp");
        }
        if (selected.equals("opennlp")) {
            if (System.getenv("OPENNLP_SENT_MODEL") != null || System.getenv("OPENNLP_TOKEN_MODEL") != null) {
                throw new PyError("NotImplementedError", "OpenNLP model lane is not ported");
            }
            Map<String, Object> base = stdlibAnalyze(text);
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("schema", "synexia.cpullm.nlp.v1");
            p.put("backend", "opennlp");
            p.put("source_sha256", PyJson.sha256Hex(text.getBytes(StandardCharsets.UTF_8)));
            p.put("sentences", base.get("sentences"));
            p.put("tokens", base.get("tokens"));
            p.put("terms", base.get("terms"));
            p.put("diagnostics", new ArrayList<>());
            p.put("cpu_model_calls", 0L);
            return CpullmCommon.receipt(p);
        }
        if (selected.equals("nltk")) {
            throw new PyError("ModuleNotFoundError", "No module named 'nltk'");
        }
        return stdlibAnalyze(text);
    }

    /**
     * {@code compile_query(text, backend=...)} without a transform pipeline.
     *
     * @param text query
     * @param backend NLP backend
     * @return receipt
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> compileQuery(String text, String backend) {
        Map<String, Object> result = analyze(text, backend);
        String sha = PyJson.sha256Hex(text.getBytes(StandardCharsets.UTF_8));
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("schema", "synexia.cpullm.query-compile.v2");
        p.put("query", text);
        p.put("query_sha256", sha);
        p.put("query_view", text);
        p.put("query_view_sha256", sha);
        p.put("query_transform", null);
        p.put("backend", result.get("backend"));
        p.put("terms", result.get("terms"));
        p.put("token_count", (long) ((List<Object>) result.get("tokens")).size());
        p.put("diagnostics", result.get("diagnostics"));
        p.put("nlp_receipt_sha256", result.get("receipt_sha256"));
        p.put("cpu_model_calls", 0L);
        return CpullmCommon.receipt(p);
    }

    /**
     * {@code status()} with NLTK and the OpenNLP CLI absent.
     *
     * @return receipt
     */
    public static Map<String, Object> status() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("schema", "synexia.cpullm.nlp-status.v1");
        p.put("stdlib_ready", true);
        p.put("nltk_ready", false);
        p.put("nltk_version", null);
        p.put("opennlp_binary", null);
        p.put("opennlp_sentence_model", System.getenv("OPENNLP_SENT_MODEL"));
        p.put("opennlp_token_model", System.getenv("OPENNLP_TOKEN_MODEL"));
        p.put("opennlp_ready", false);
        return CpullmCommon.receipt(p);
    }
}
