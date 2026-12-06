// SPDX-License-Identifier: Apache-2.0
import java.nio.file.*;
import java.util.*;
import jdk.m3.tooling.cpullm.retrieval.Fts5Unicode61;
public class FtsCheck {
    public static void main(String[] a) throws Exception {
        long n = 0, bad = 0;
        for (String l : Files.readAllLines(Path.of(a[0]))) {
            if (l.startsWith("#")) continue;
            String[] f = l.split("\t", -1);
            int cp = Integer.parseInt(f[0], 16);
            List<String> toks = Fts5Unicode61.tokenize("a" + Character.toString(cp) + "b");
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < toks.size(); i++) {
                if (i > 0) b.append('|');
                StringBuilder t = new StringBuilder();
                toks.get(i).codePoints().forEach(c -> { if (t.length() > 0) t.append(' '); t.append(Integer.toHexString(c)); });
                b.append(t);
            }
            n++;
            if (!b.toString().equals(f[1])) { bad++; if (bad < 5) System.out.println("MISMATCH " + f[0] + " " + f[1] + " vs " + b); }
        }
        System.out.println("inputs=" + n + " mismatches=" + bad);
    }
}
