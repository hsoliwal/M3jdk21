// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.next.ask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import jdk.m3.tooling.cpullm.next.core.Futures;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.summary.Libm;

/**
 * In-memory emulation of the reference's SQLite FTS5 table {@code unit_fts(unit_id UNINDEXED, path UNINDEXED,
 * kind UNINDEXED, text, tokenize='unicode61')} and its {@code bm25()} auxiliary function (k1 = 1.2, b = 0.75,
 * IDF floored at 1e-6, phrase instances counted with overlap). The unicode61 token-character and fold table is
 * generated from the oracle's own SQLite ({@code harness/fts_table.py}); IDF uses the platform C {@code log}.
 */
public final class Fts5Index {
    private static final double K1 = 1.2;
    private static final double B = 0.75;
    private static final int[] RANGE_START;
    private static final int[] RANGE_END;
    private static final int[] RANGE_DELTA;
    private static final int SEPARATOR = Integer.MIN_VALUE;
    private static final int DROP = Integer.MAX_VALUE;

    static {
        List<String> lines = resource();
        RANGE_START = new int[lines.size()];
        RANGE_END = new int[lines.size()];
        RANGE_DELTA = new int[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            String[] f = lines.get(i).split("\t", -1);
            RANGE_START[i] = Integer.parseInt(f[0], 16);
            RANGE_END[i] = Integer.parseInt(f[1], 16);
            RANGE_DELTA[i] = "S".equals(f[2]) ? SEPARATOR : "Z".equals(f[3]) ? DROP : Integer.parseInt(f[3]);
        }
    }

    private final Map<String, Integer> vocabulary = new HashMap<>();
    private final int[][] rowTokens;
    private final int[][] postings;
    private final long totalTokens;

    private static List<String> resource() {
        try (java.io.InputStream in = Fts5Index.class.getResourceAsStream(
                "/jdk/m3/tooling/cpullm/next/core/fts5_unicode61.tsv")) {
            if (in == null) {
                throw new IllegalStateException("missing fts5_unicode61.tsv");
            }
            String text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            List<String> out = new ArrayList<>();
            for (String line : text.split("\n")) {
                if (!line.isEmpty()) {
                    out.add(line);
                }
            }
            return out;
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** @return the folded code point, {@link #SEPARATOR} or {@link #DROP} for {@code cp} */
    static int fold(int cp) {
        if (cp < 0x80) {
            if (cp >= 'A' && cp <= 'Z') {
                return cp + 32;
            }
            return cp >= 'a' && cp <= 'z' || cp >= '0' && cp <= '9' ? cp : SEPARATOR;
        }
        int lo = 0;
        int hi = RANGE_START.length - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (cp < RANGE_START[mid]) {
                hi = mid - 1;
            } else if (cp > RANGE_END[mid]) {
                lo = mid + 1;
            } else {
                int d = RANGE_DELTA[mid];
                return d == SEPARATOR || d == DROP ? d : cp + d;
            }
        }
        return SEPARATOR;
    }

    /** @return unicode61 tokens of {@code text} (folded, diacritics removed, empty tokens dropped) */
    public static List<String> tokenize(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder token = new StringBuilder();
        boolean inToken = false;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            int f = fold(cp);
            if (f == SEPARATOR) {
                if (inToken && token.length() > 0) {
                    out.add(token.toString());
                }
                token.setLength(0);
                inToken = false;
                continue;
            }
            inToken = true;
            if (f != DROP) {
                token.appendCodePoint(f);
            }
        }
        if (inToken && token.length() > 0) {
            out.add(token.toString());
        }
        return out;
    }

    /**
     * Indexes the {@code text} column of every row.
     *
     * @param texts row texts in rowid order
     * @param pool executor for tokenization
     */
    public Fts5Index(List<String> texts, ExecutorService pool) {
        int n = texts.size();
        List<Callable<List<List<String>>>> tasks = new ArrayList<>();
        int slice = Math.max(1, n / 256 + 1);
        for (int from = 0; from < n; from += slice) {
            int a = from;
            int b = Math.min(n, from + slice);
            tasks.add(() -> {
                List<List<String>> part = new ArrayList<>(b - a);
                for (int k = a; k < b; k++) {
                    part.add(tokenize(texts.get(k)));
                }
                return part;
            });
        }
        rowTokens = new int[n][];
        int row = 0;
        long total = 0;
        for (List<List<String>> part : Futures.all(pool, tasks)) {
            for (List<String> toks : part) {
                int[] ids = new int[toks.size()];
                for (int k = 0; k < ids.length; k++) {
                    Integer id = vocabulary.get(toks.get(k));
                    if (id == null) {
                        id = vocabulary.size();
                        vocabulary.put(toks.get(k), id);
                    }
                    ids[k] = id;
                }
                rowTokens[row++] = ids;
                total += ids.length;
            }
        }
        totalTokens = total;
        int[] df = new int[vocabulary.size()];
        for (int[] ids : rowTokens) {
            int[] distinct = Arrays.stream(ids).distinct().toArray();
            for (int id : distinct) {
                df[id]++;
            }
        }
        postings = new int[vocabulary.size()][];
        for (int id = 0; id < df.length; id++) {
            postings[id] = new int[df[id]];
        }
        int[] fill = new int[df.length];
        for (int r = 0; r < rowTokens.length; r++) {
            for (int id : Arrays.stream(rowTokens[r]).distinct().toArray()) {
                postings[id][fill[id]++] = r;
            }
        }
    }

    /** @return number of rows */
    public int rowCount() {
        return rowTokens.length;
    }

    /** @return total tokens over all rows */
    public long totalTokens() {
        return totalTokens;
    }

    /** @return distinct terms with their document count and instance count ({@code fts5vocab 'row'}) */
    public Map<String, long[]> vocabularyStats() {
        Map<String, long[]> out = new HashMap<>();
        long[] cnt = new long[vocabulary.size()];
        for (int[] ids : rowTokens) {
            for (int id : ids) {
                cnt[id]++;
            }
        }
        for (Map.Entry<String, Integer> e : vocabulary.entrySet()) {
            out.put(e.getKey(), new long[] {postings[e.getValue()].length, cnt[e.getValue()]});
        }
        return out;
    }

    /** Scored row: index and {@code bm25()} rank (negative). */
    public record Scored(int row, double rank) { }

    /**
     * {@code WHERE unit_fts MATCH '"p1" OR "p2" ...'} with {@code bm25(unit_fts)}.
     *
     * @param phrases phrase strings (each tokenized as a quoted FTS5 string)
     * @param libm platform C math for {@code log}
     * @return every matching row with its rank, in rowid order
     */
    public List<Scored> match(List<String> phrases, Libm libm) {
        int np = phrases.size();
        int[][] phraseIds = new int[np][];
        for (int i = 0; i < np; i++) {
            List<String> toks = tokenize(phrases.get(i));
            int[] ids = new int[toks.size()];
            boolean known = true;
            for (int k = 0; k < ids.length; k++) {
                Integer id = vocabulary.get(toks.get(k));
                if (id == null) {
                    known = false;
                    break;
                }
                ids[k] = id;
            }
            phraseIds[i] = known ? ids : null;
        }
        Map<Integer, double[]> freq = new HashMap<>();
        long nRow = rowTokens.length;
        double[] idf = new double[np];
        for (int i = 0; i < np; i++) {
            int[] ids = phraseIds[i];
            long nHit = 0;
            if (ids != null && ids.length > 0) {
                int[] candidates = postings[rarest(ids)];
                for (int r : candidates) {
                    int inst = instances(rowTokens[r], ids);
                    if (inst > 0) {
                        nHit++;
                        freq.computeIfAbsent(r, k -> new double[np])[i] = inst;
                    }
                }
            }
            double v = libm.log((nRow - nHit + 0.5) / (nHit + 0.5));
            idf[i] = v <= 0.0 ? 1e-6 : v;
        }
        double avgdl = (double) totalTokens / (double) nRow;
        List<Integer> rows = new ArrayList<>(freq.keySet());
        rows.sort(Integer::compare);
        List<Scored> out = new ArrayList<>(rows.size());
        for (int r : rows) {
            double[] f = freq.get(r);
            double d = rowTokens[r].length;
            double score = 0.0;
            for (int i = 0; i < np; i++) {
                score += idf[i] * ((f[i] * (K1 + 1.0)) / (f[i] + K1 * (1 - B + B * d / avgdl)));
            }
            out.add(new Scored(r, -1.0 * score));
        }
        return out;
    }

    private int rarest(int[] ids) {
        int best = ids[0];
        for (int id : ids) {
            if (postings[id].length < postings[best].length) {
                best = id;
            }
        }
        return best;
    }

    private static int instances(int[] row, int[] phrase) {
        int count = 0;
        for (int p = 0; p + phrase.length <= row.length; p++) {
            boolean ok = true;
            for (int k = 0; k < phrase.length; k++) {
                if (row[p + k] != phrase[k]) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                count++;
            }
        }
        return count;
    }

    /** @return {@code len(text.encode())}; exposed for receipts */
    static int utf8(String s) {
        return PyStr.utf8Len(s);
    }
}
