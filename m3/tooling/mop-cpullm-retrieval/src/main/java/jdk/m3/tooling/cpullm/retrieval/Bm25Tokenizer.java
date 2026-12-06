// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code cpu_bm25_retrieve.tokenize}: NFKC, casefold, then maximal runs of code points whose Unicode
 * category is a letter, number or mark; a run is a token when it has two or more code points, or one code
 * point of category {@code N*}.
 */
public final class Bm25Tokenizer {
    private Bm25Tokenizer() { }

    /**
     * @param text text ({@code str})
     * @return tokens in order (duplicates kept)
     */
    public static List<String> tokenize(String text) {
        String normalized = PyUnicode.casefold(PyUnicode.nfkc(text));
        List<String> out = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int[] count = {0};
        normalized.codePoints().forEach(cp -> {
            char major = PyUnicode.majorClass(cp);
            if (major == 'L' || major == 'N' || major == 'M') {
                current.appendCodePoint(cp);
                count[0]++;
            } else {
                flush(current, count, out);
            }
        });
        flush(current, count, out);
        return out;
    }

    private static void flush(StringBuilder current, int[] count, List<String> out) {
        if (count[0] == 0) {
            return;
        }
        String token = current.toString();
        if (count[0] >= 2 || PyUnicode.majorClass(token.codePointAt(0)) == 'N') {
            out.add(token);
        }
        current.setLength(0);
        count[0] = 0;
    }
}
