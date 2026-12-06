// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Hand-written parity inputs (raw stdin bytes as text): template, negation, numeric and Unicode edge
 * cases (Greek final sigma, dotted capital I, fullwidth and Arabic-Indic digits, ligatures, NBSP,
 * astral characters), abbreviations, parentheses, mixed id types, duplicate JSON keys, and inputs on
 * which both implementations must fail with exit status 1. Java sources stay ASCII.
 */
final class ParityFixtures {
    private ParityFixtures() { }

    /** {@return fixture id to JSON text for {@code cpu_claim_ledger.py}} */
    static Map<String, String> ledger() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("selftest-shape", "[{\"document_id\": \"d1\", \"chunk_id\": \"c1\", \"text\": \"The cat sat. The dog ran.\"}]");
        m.put("contradictions", "[{\"document_id\": \"d2\", \"chunk_id\": \"c1\", \"text\": \"The limit is 7 per user. The cache is not enabled.\"},"
                + " {\"document_id\": \"d1\", \"chunk_id\": \"c1\", \"text\": \"The limit is 5 per user. The cache is enabled.\"},"
                + " {\"document_id\": \"d3\", \"chunk_id\": \"c9\", \"text\": \"Dr. Smith is here. 3.14 is pi; the server has 4 cores.\"}]");
        m.put("unicode", "[{\"document_id\": \"u\", \"chunk_id\": \"1\", \"text\": \"\u039f\u0394\u039f\u03a3 \u0395\u0399\u039d\u0391\u0399 "
                + "\u039a\u039b\u0395\u0399\u03a3\u03a4\u0397. The \u03a3\u039f\u03a6\u039f\u03a3 is wise. \u0130STANBUL is large. "
                + "The price is \uff15 per unit. The \ufb01le is \u00a0large. x\u00b2 is 4. The value is \u0663 per day.\"}]");
        m.put("abbreviations", "[{\"text\": \"Use e.g. this (see Fig. 2. here) is fine. Mr. X is tall! Is it? Yes; no. "
                + "The ratio is 1.5 for cats. Etc. is not a word. vs. that is odd.\"}]");
        m.put("default-ids", "[{\"text\": \"Water is wet. Fire is hot.\"}, {\"chunk_id\": \"b\", \"text\": \"Ice is cold.\"}]");
        m.put("empty-list", "[]");
        m.put("empty-dict", "{}");
        m.put("numeric-copula", "[{\"document_id\": \"n\", \"chunk_id\": \"1\", \"text\": \"The answer is 42. The answer is 43. "
                + "The answer is 42 points. The answer is not 42.\"}]");
        m.put("have-negation", "[{\"document_id\": \"h\", \"chunk_id\": \"1\", \"text\": \"The system never has bugs. "
                + "The system has bugs. Nobody has 3 apples. It contains 12 eggs. It includes 13 eggs.\"}]");
        m.put("int-ids", "[{\"document_id\": 2, \"chunk_id\": 1, \"text\": \"Cats are mammals. The cat might be asleep.\"},"
                + " {\"document_id\": 1, \"chunk_id\": 10, \"text\": \"Cats are reptiles. 5 lives per cat.\"}]");
        m.put("duplicate-keys", "[{\"text\": \"ignored\", \"document_id\": \"x\", \"text\": \"The sky is blue. The sky is not blue.\"}]");
        m.put("astral", "[{\"document_id\": \"e\", \"chunk_id\": \"1\", \"text\": \"The \ud83d\ude00 is happy. The \ud835\udd18x is fancy. "
                + "Emoji \\ud83d\\ude00 are escaped.\"}]");
        m.put("crlf-whitespace", "[\r\n {\"document_id\": \"w\",\r\n  \"text\": \"Line one is here.\\r\\nLine two is there.\"}\r\n]\r\n");
        m.put("err-missing-text", "[{\"document_id\": \"a\"}]");
        m.put("err-dict-keys", "{\"text\": \"The sky is blue.\"}");
        m.put("err-bom", "\ufeff[]");
        return m;
    }

    /** {@return fixture id to JSON text for {@code cpu_answerability_gate.py}} */
    static Map<String, String> gate() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("selftest", gate("Population in 1999?", "", "The sky is blue and calm."));
        m.put("answer", gate("What color is the sky today?", "blue", "The sky is blue and calm today. Grass is green."));
        m.put("dates", gate("What happened on 2024-03-15 in March?", "launch", "On 2024-03-15 the launch happened in march."));
        m.put("quotes", gate("Where is the 'red door' located?", "hall", "The red door is located in the hall."));
        m.put("quote-missing", gate("Where is \\\"blue gate\\\" now?", "yard", "The red door is in the yard now."));
        m.put("negation", gate("Which service is not running?", "cache", "The cache service is running."));
        m.put("signed", gate("Is growth +5.5% or -3% this year?", "growth", "This year growth was +5.5% and costs fell -3%."));
        m.put("fullwidth", gate("What is the \ufb01le size in \uff12\uff10\uff12\uff14?", "5 MB", "The file size in 2024 is 5 MB."));
        m.put("sigma", gate("What does '\u039f\u0394\u039f\u03a3' mean?", "road", "\u03bf\u03b4\u03bf\u03c2 means road in greek."));
        m.put("empty-evidence", gate("x", "y", ""));
        m.put("stopword-answer", gate("Who wrote the report?", "the of", "The report was written by Ana."));
        m.put("blank-answer", gate("Who wrote the report?", "   ", "The report was written by Ana."));
        m.put("months", gate("Did it ship in may or june 2026?", "june", "It shipped in June 2026 after May tests."));
        m.put("err-missing-evidence", "{\"query\": \"q\", \"answer\": \"a\"}");
        m.put("err-int-query", "{\"query\": 5, \"answer\": \"a\", \"evidence\": \"e\"}");
        return m;
    }

    private static String gate(String query, String answer, String evidence) {
        return "{\"query\": \"" + query + "\", \"answer\": \"" + answer + "\", \"evidence\": \"" + evidence + "\"}";
    }

    /** {@return fixture id to JSON text for {@code synthesize()}} */
    static Map<String, String> rag() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("empty", "[]");
        m.put("complementary", "[" + span("The cache is enabled by default.", "d1", "c1", 0, 31, "0.9") + ", "
                + span("The cache is enabled by default.", "d2", "c4", 10, 41, "0.7") + ", "
                + span("Eviction uses an LRU policy.", "d2", "c5", 50, 78, "0.6") + "]");
        m.put("conflict", "[" + span("The limit is 5.", "d1", "c1", 0, 15, "0.8") + ", "
                + span("The limit is 7.", "d2", "c1", 0, 15, "0.75") + "]");
        m.put("conflict-far", "[" + span("The limit is 5.", "d1", "c1", 0, 15, "0.9") + ", "
                + span("The limit is 7.", "d2", "c1", 0, 15, "0.3") + "]");
        m.put("low-single", "[" + span("Unrelated trivia appears here.", "d1", "c1", 0, 30, "0.05") + "]");
        m.put("int-scores", "[" + span("Alpha beta gamma delta.", "d1", "c1", 0, 23, "1") + ", "
                + span("Epsilon zeta eta theta.", "d2", "c2", 0, 23, "0") + ", "
                + span("Alpha beta gamma delta!", "d3", "c3", 5, 28, "-1") + "]");
        m.put("extra-keys-unicode", "[{\"claim_text\": \"The Stra\u00dfe is wide.\", \"doc_id\": \"\u00e4\", \"chunk_id\": \"1\", "
                + "\"start\": 0, \"end\": 20, \"score\": 0.5, \"meta\": {\"b\": [1, 2.5, null, true], \"a\": \"\u20ac\ud83d\ude00\"}}, "
                + "{\"claim_text\": \"The STRASSE is narrow.\", \"doc_id\": \"\u00f6\", \"chunk_id\": \"2\", \"start\": 3, "
                + "\"end\": 25, \"score\": 0.55, \"z\": 1e400}]");
        m.put("unicode-cluster", "[{\"claim_text\": \"\u0130stanbul \u039f\u0394\u039f\u03a3 caf\u00e9 is busy.\", \"doc_id\": \"g\", "
                + "\"chunk_id\": \"1\", \"start\": 0, \"end\": 30, \"score\": 0.7}, {\"claim_text\": \"\u0130stanbul \u039f\u0394\u039f\u03a3 "
                + "cafe\u0301 is busy!\", \"doc_id\": \"h\", \"chunk_id\": \"1\", \"start\": 0, \"end\": 31, \"score\": 0.71}]");
        m.put("subset-clause", "[" + span("Rust compiler checks borrow rules strictly.", "d1", "c1", 0, 43, "0.9") + ", "
                + span("Rust compiler checks borrow rules.", "d2", "c1", 0, 34, "0.8") + ", "
                + span("Rust compiler checks borrow rules strictly and fast.", "d3", "c7", 2, 50, "0.95") + "]");
        m.put("numeric-ids", "[{\"claim_text\": \"Mars has two moons.\", \"doc_id\": 7, \"chunk_id\": 2, \"start\": 3.0, \"end\": 22, \"score\": 0.4}, "
                + "{\"claim_text\": \"Mars has two moons, Phobos and Deimos.\", \"doc_id\": 7, \"chunk_id\": 1, \"start\": 0, \"end\": 40, \"score\": true}]");
        m.put("err-missing-score", "[" + span("The limit is 5.", "d1", "c1", 0, 15, "0.8").replace(", \"score\": 0.8", "") + ", "
                + span("The limit is 7.", "d2", "c1", 0, 15, "0.75") + "]");
        m.put("err-dict", "{\"claim_text\": \"x\"}");
        return m;
    }

    private static String span(String text, String doc, String chunk, int start, int end, String score) {
        return "{\"claim_text\": \"" + text + "\", \"doc_id\": \"" + doc + "\", \"chunk_id\": \"" + chunk + "\", \"start\": "
                + start + ", \"end\": " + end + ", \"score\": " + score + "}";
    }
}
