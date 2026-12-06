// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Deterministic parity corpus: {@link ParityFixtures} plus inputs derived from a snapshot of real
 * documents with a seeded {@link SplittableRandom} (one stream per document and purpose, so the
 * corpus is a pure function of the snapshot bytes and the seed). Writes
 * {@code <out>/<tool>/<id>.json} and {@code <out>/MANIFEST.tsv}.
 *
 * <p>Usage: {@code corpus --docs DIR --out DIR [--seed N]}.
 */
public final class ParityCorpus {
    /** Default seed. */
    public static final long SEED = 20261206L;
    private static final Pattern PARAGRAPH = Pattern.compile("\\n[ \\t]*\\n+");
    private static final Pattern SENTENCE = Pattern.compile("(?<=[.!?])\\s+");
    private static final Pattern WORD = Pattern.compile("[A-Za-z][A-Za-z'-]{2,}");
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");
    private static final String[] MONTHS = {"january", "march", "may", "june", "october"};

    private final long seed;
    private final List<String> names = new ArrayList<>();
    private final List<String> texts = new ArrayList<>();
    private final Map<String, String> inputs = new LinkedHashMap<>();

    private ParityCorpus(long seed) {
        this.seed = seed;
    }

    /** {@return exit status} */
    static int main(String[] args) throws IOException {
        Map<String, String> o = ParityRunner.options(args);
        ParityCorpus c = new ParityCorpus(Long.parseLong(o.getOrDefault("--seed", String.valueOf(SEED))));
        c.load(Path.of(o.get("--docs")));
        c.generate();
        c.write(Path.of(o.get("--out")));
        System.out.println("corpus: docs=" + c.names.size() + " inputs=" + c.inputs.size() + " seed=" + c.seed);
        return 0;
    }

    private void load(Path root) throws IOException {
        List<Path> files;
        try (Stream<Path> s = Files.walk(root)) {
            files = s.filter(Files::isRegularFile).toList();
        }
        List<String> rel = new ArrayList<>(files.stream().map(p -> root.relativize(p).toString().replace('\\', '/')).toList());
        rel.sort(PyText.CODE_POINT_ORDER);
        for (String r : rel) {
            try {
                texts.add(PyIO.decode(Files.readAllBytes(root.resolve(r)), PyIO.Errors.STRICT).replace("\r\n", "\n"));
                names.add(r);
            } catch (CharacterCodingException e) {
                System.err.println("skip (not UTF-8): " + r);
            }
        }
    }

    private SplittableRandom rng(int doc, int purpose) {
        return new SplittableRandom(seed * 1_000_003L + doc * 31L + purpose);
    }

    private void generate() {
        ParityFixtures.ledger().forEach((k, v) -> inputs.put("ledger/fx-" + k, v));
        ParityFixtures.gate().forEach((k, v) -> inputs.put("gate/fx-" + k, v));
        ParityFixtures.rag().forEach((k, v) -> inputs.put("rag/fx-" + k, v));
        for (int d = 0; d < names.size(); d++) {
            inputs.put(String.format("ledger/doc-%03d", d), json(ledgerChunks(d, rng(d, 1))));
            inputs.put(String.format("gate/doc-%03d-a", d), json(gateSupported(d, rng(d, 2))));
            inputs.put(String.format("gate/doc-%03d-b", d), json(gateAdversarial(d, rng(d, 3))));
            inputs.put(String.format("rag/doc-%03d", d), json(ragSpans(d, rng(d, 4))));
        }
        for (int k = 0; k < 30; k++) {
            inputs.put(String.format("ledger/mix-%02d", k), json(ledgerMix(rng(100_000 + k, 5))));
        }
    }

    private static String json(Object value) {
        return PyJson.UNICODE.dumps(value);
    }

    private List<String> paragraphs(int d) {
        return List.of(PARAGRAPH.split(texts.get(d)));
    }

    private List<String> sentences(int d) {
        List<String> out = new ArrayList<>();
        for (String p : paragraphs(d)) {
            for (String s : SENTENCE.split(p.strip())) {
                if (s.length() >= 20 && s.length() <= 600) {
                    out.add(s);
                }
            }
        }
        return out.isEmpty() ? List.of(texts.get(d).substring(0, Math.min(400, texts.get(d).length()))) : out;
    }

    private static List<String> matches(Pattern p, String s) {
        List<String> out = new ArrayList<>();
        Matcher m = p.matcher(s);
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }

    private static <T> T pick(List<T> items, SplittableRandom r) {
        return items.get(r.nextInt(items.size()));
    }

    private Map<String, Object> chunk(int d, int p, String text) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("document_id", names.get(d));
        c.put("chunk_id", String.format("p%04d", p));
        c.put("text", text);
        return c;
    }

    private List<Object> ledgerChunks(int d, SplittableRandom r) {
        List<String> paras = paragraphs(d);
        List<Object> chunks = new ArrayList<>();
        for (int p = 0; p < paras.size(); p++) {
            chunks.add(chunk(d, p, paras.get(p)));
        }
        Collections.shuffle(chunks, new java.util.Random(r.nextLong()));
        return chunks;
    }

    private List<Object> ledgerMix(SplittableRandom r) {
        List<Object> chunks = new ArrayList<>();
        for (int k = 0; k < 3; k++) {
            int d = r.nextInt(names.size());
            List<String> paras = paragraphs(d);
            for (int j = 0; j < 5; j++) {
                int p = r.nextInt(paras.size());
                chunks.add(chunk(d, p, paras.get(p)));
            }
            chunks.add(chunk(d, 9000 + k, synthetic(d, r)));
        }
        return chunks;
    }

    /** Template sentences that exercise copula/have/per claims, negation, modality and numeric conflicts. */
    private String synthetic(int d, SplittableRandom r) {
        List<String> words = matches(WORD, texts.get(d).substring(0, Math.min(20_000, texts.get(d).length())));
        List<String> w = words.isEmpty() ? List.of("widget", "gadget", "module") : words;
        String a = pick(w, r).toLowerCase(java.util.Locale.ROOT);
        String b = pick(w, r).toLowerCase(java.util.Locale.ROOT);
        int n = r.nextInt(100);
        return "The " + a + " is " + n + " per " + b + ". The " + a + " is " + (n + 1 + r.nextInt(3)) + " per " + b
                + ". The " + b + " is not " + a + ". The " + b + " is " + a + ". " + Character.toUpperCase(a.charAt(0))
                + a.substring(1) + " has " + n + " " + b + ". The " + a + " may be " + b + ". " + n + " " + b + " per " + a + ".";
    }

    private Map<String, Object> gateInput(String query, String answer, String evidence) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("query", query);
        m.put("answer", answer);
        m.put("evidence", evidence);
        return m;
    }

    private Map<String, Object> gateSupported(int d, SplittableRandom r) {
        List<String> sents = sentences(d);
        int k = r.nextInt(sents.size());
        String evidence = String.join(" ", sents.subList(Math.max(0, k - 2), Math.min(sents.size(), k + 3)));
        String s = sents.get(k);
        List<String> words = matches(WORD, s);
        StringBuilder q = new StringBuilder("What");
        for (String w : words) {
            if (r.nextInt(3) == 0) {
                q.append(' ').append(w);
            }
        }
        List<String> nums = matches(NUMBER, s);
        if (!nums.isEmpty() && r.nextInt(10) < 4) {
            q.append(" in ").append(pick(nums, r));
        }
        if (words.size() > 2 && r.nextInt(5) == 0) {
            int i = r.nextInt(words.size() - 1);
            q.append(" \"").append(words.get(i)).append(' ').append(words.get(i + 1)).append('"');
        }
        String answer = words.isEmpty() ? s.substring(0, Math.min(12, s.length())) : answerSpan(words, r);
        return gateInput(q.append('?').toString(), answer, evidence);
    }

    private static String answerSpan(List<String> words, SplittableRandom r) {
        int i = r.nextInt(words.size());
        return String.join(" ", words.subList(i, Math.min(words.size(), i + 1 + r.nextInt(3))));
    }

    private Map<String, Object> gateAdversarial(int d, SplittableRandom r) {
        Map<String, Object> base = gateSupported(d, r);
        String q = (String) base.get("query");
        String a = (String) base.get("answer");
        String e = (String) base.get("evidence");
        switch (r.nextInt(7)) {
            case 0 -> e = String.join(" ", sentences(r.nextInt(names.size())).subList(0, 1));
            case 1 -> q = q + " in 1999";
            case 2 -> q = "Why is it not true that " + q;
            case 3 -> q = q + " 'zebra crossing'";
            case 4 -> q = q + " on 2026-12-06 in " + MONTHS[r.nextInt(MONTHS.length)];
            case 5 -> a = r.nextBoolean() ? "" : "the of and";
            default -> e = texts.get(d);
        }
        return gateInput(q, a, e);
    }

    private Map<String, Object> span(String text, int d, int p, int start, Object score) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("claim_text", text);
        m.put("doc_id", names.get(d));
        m.put("chunk_id", String.format("p%04d", p));
        m.put("start", start);
        m.put("end", start + PyText.cpLen(text));
        m.put("score", score);
        return m;
    }

    private static Object score(SplittableRandom r) {
        return r.nextInt(20) == 0 ? (Object) r.nextInt(2) : (Object) (Math.round(r.nextDouble() * 1000) / 1000.0);
    }

    private List<Object> ragSpans(int d, SplittableRandom r) {
        List<Object> spans = new ArrayList<>();
        int[] docs = {d, r.nextInt(names.size()), r.nextInt(names.size())};
        for (int doc : docs) {
            List<String> paras = paragraphs(doc);
            for (int j = 3 + r.nextInt(5); j > 0; j--) {
                int p = r.nextInt(paras.size());
                List<String> sents = List.of(SENTENCE.split(paras.get(p).strip()));
                String s = pick(sents, r);
                spans.add(span(s.isBlank() ? paras.get(p) : s, doc, p, Math.max(0, paras.get(p).indexOf(s)), score(r)));
            }
        }
        if (r.nextBoolean()) {
            Map<?, ?> copy = (Map<?, ?>) pick(spans, r);
            spans.add(span((String) copy.get("claim_text"), docs[1], 7777, 0, score(r)));
        }
        if (r.nextInt(100) < 35) {
            String w = matches(WORD, texts.get(d)).stream().findFirst().orElse("widget").toLowerCase(java.util.Locale.ROOT);
            double s = Math.round(r.nextDouble() * 1000) / 1000.0;
            spans.add(span("The " + w + " is " + r.nextInt(50) + " units.", docs[0], 8888, 0, s));
            spans.add(span("The " + w + " is " + (50 + r.nextInt(50)) + " units.", docs[2], 8889, 0, Math.round((s + 0.1) * 1000) / 1000.0));
        }
        Collections.shuffle(spans, new java.util.Random(r.nextLong()));
        return spans;
    }

    private void write(Path out) throws IOException {
        List<String> manifest = new ArrayList<>(List.of("tool\tid\tbytes\tsha256"));
        for (Map.Entry<String, String> e : inputs.entrySet()) {
            byte[] bytes = e.getValue().getBytes(StandardCharsets.UTF_8);
            Path f = out.resolve(e.getKey() + ".json");
            Files.createDirectories(f.getParent());
            Files.write(f, bytes);
            String[] parts = e.getKey().split("/", 2);
            manifest.add(parts[0] + "\t" + parts[1] + "\t" + bytes.length + "\t" + ParityRunner.sha256(bytes));
        }
        try {
            Files.writeString(out.resolve("MANIFEST.tsv"), String.join("\n", manifest) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
