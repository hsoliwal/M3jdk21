// SPDX-License-Identifier: Apache-2.0
import java.nio.file.*;
import java.util.*;
import jdk.m3.tooling.cpullm.retrieval.Bm25Tokenizer;
public class TokCheck {
    static String enc(List<String> toks) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < toks.size(); i++) {
            if (i > 0) b.append('|');
            StringBuilder t = new StringBuilder();
            toks.get(i).codePoints().forEach(c -> { if (t.length() > 0) t.append(' '); t.append(Integer.toHexString(c)); });
            b.append(t);
        }
        return b.toString();
    }
    public static void main(String[] a) throws Exception {
        long n = 0, bad = 0;
        for (String l : Files.readAllLines(Path.of(a[0]))) {
            String[] f = l.split("\t", -1);
            int cp = Integer.parseInt(f[0], 16);
            String c = Character.toString(cp);
            String[] mine = {enc(Bm25Tokenizer.tokenize(c)), enc(Bm25Tokenizer.tokenize(c + "a")), enc(Bm25Tokenizer.tokenize(c + c))};
            for (int k = 0; k < 3; k++) {
                n++;
                if (!mine[k].equals(f[k + 1])) { bad++; if (bad <= 10) System.out.println("MISMATCH cp=" + f[0] + " variant=" + k + " py=" + f[k + 1] + " java=" + mine[k]); }
            }
        }
        System.out.println("inputs=" + n + " mismatches=" + bad);
    }
}
