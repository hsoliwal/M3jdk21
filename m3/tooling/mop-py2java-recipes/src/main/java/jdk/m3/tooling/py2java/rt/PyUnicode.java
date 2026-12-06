// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

/**
 * CPython's per-code-point Unicode data, read from {@code pyunicode.txt}: the tables
 * {@code gen/gen_pyunicode.py} dumps from the running interpreter (CPython 3.15.2, unicodedata
 * 17.0.0; Java 21's own tables are Unicode 15.0). Covers {@code str.isalnum/isdecimal/isdigit/isspace},
 * {@code str.lower} (with CPython's final-sigma rule), {@code str.casefold} and the data
 * {@link PyNormalizer} needs (combining classes, decompositions, primary composites).
 *
 * <p>Copied from lane P1 ({@code jdk.m3.tooling.cpullm.qa.PyUnicode}, branch
 * {@code mop/cpullm-qa-firewall-20261206}, commit {@code 4002138e}, Apache-2.0); lane T2 adds the
 * {@code @upper}, {@code @alpha}, {@code @numeric}, {@code @printable}, {@code @isupper},
 * {@code @islower} and {@code @istitle} sections (same generator, appended after P1's sections).
 */
public final class PyUnicode {
    static final int MAX = 0x110000;
    private static final int CAPITAL_SIGMA = 0x3a3;

    private static final Tables T = Tables.load();

    private PyUnicode() { }

    /**
     * {@return {@code chr(cp).isalnum()}}
     *
     * @param cp the code point
     */
    public static boolean isAlnum(int cp) {
        return T.alnum.get(cp);
    }

    /**
     * {@return {@code chr(cp).isdecimal()}, i.e. {@code re}'s {@code \d}}
     *
     * @param cp the code point
     */
    public static boolean isDecimal(int cp) {
        return T.decimal.get(cp);
    }

    /**
     * {@return {@code chr(cp).isdigit()}}
     *
     * @param cp the code point
     */
    public static boolean isDigit(int cp) {
        return T.digit.get(cp);
    }

    /**
     * {@return {@code chr(cp).isspace()}, i.e. {@code re}'s {@code \s}}
     *
     * @param cp the code point
     */
    public static boolean isSpace(int cp) {
        return T.space.get(cp);
    }

    /**
     * {@return whether {@code re}'s {@code \w} matches {@code cp}: alphanumeric or underscore}
     *
     * @param cp the code point
     */
    public static boolean isWord(int cp) {
        return cp == '_' || T.alnum.get(cp);
    }

    /** {@return {@code chr(cp).isalpha()}} */
    public static boolean isAlpha(int cp) {
        return T.alpha.get(cp);
    }

    /** {@return {@code chr(cp).isnumeric()}} */
    public static boolean isNumeric(int cp) {
        return T.numeric.get(cp);
    }

    /** {@return {@code chr(cp).isprintable()} (what {@code repr} leaves unescaped)} */
    public static boolean isPrintable(int cp) {
        return T.printable.get(cp);
    }

    /** {@return {@code chr(cp).isupper()}} */
    public static boolean isUpperCp(int cp) {
        return T.isupper.get(cp);
    }

    /** {@return {@code chr(cp).islower()}} */
    public static boolean isLowerCp(int cp) {
        return T.islower.get(cp);
    }

    /** {@return {@code chr(cp).istitle()}} */
    public static boolean isTitleCp(int cp) {
        return T.istitle.get(cp);
    }

    /** {@return {@code unicodedata.category(chr(cp))}} */
    public static String category(int cp) {
        return T.category[cp];
    }

    /** {@return whether {@code cp} is cased (final-sigma rule property)} */
    public static boolean isCased(int cp) {
        return T.cased.get(cp);
    }

    /**
     * {@return {@code s.upper()}: full uppercase mapping per code point}
     *
     * @param s the string
     */
    public static String upper(String s) {
        StringBuilder out = new StringBuilder(s.length());
        s.codePoints().forEach(cp -> append(out, T.upper.get(cp), cp));
        return out.toString();
    }

    /**
     * {@return a copy of the CPython code point set {@code name}: word, alnum, decimal, digit, space}
     *
     * @param name table name
     */
    static BitSet set(String name) {
        BitSet out = switch (name) {
            case "alnum", "word" -> (BitSet) T.alnum.clone();
            case "decimal" -> (BitSet) T.decimal.clone();
            case "digit" -> (BitSet) T.digit.clone();
            case "space" -> (BitSet) T.space.clone();
            default -> throw new IllegalArgumentException(name);
        };
        if ("word".equals(name)) {
            out.set('_');
        }
        return out;
    }

    /** {@return canonical combining class ({@code unicodedata.combining})} */
    static int combining(int cp) {
        return T.ccc[cp] & 0xff;
    }

    /** {@return single-level decomposition mapping, or {@code null}} */
    static int[] decomposition(int cp) {
        return T.decomp.get(cp);
    }

    /** {@return whether the decomposition of {@code cp} is a compatibility one} */
    static boolean isCompat(int cp) {
        return T.compat.get(cp);
    }

    /** {@return whether {@code cp} starts a primary composite pair} */
    static boolean isCompositeFirst(int cp) {
        return T.composeFirst.get(cp);
    }

    /** {@return whether {@code cp} ends a primary composite pair} */
    static boolean isCompositeLast(int cp) {
        return T.composeLast.get(cp);
    }

    /** {@return primary composite of {@code first second}, or 0} */
    static int compose(int first, int second) {
        return T.compose.getOrDefault(((long) first << 21) | second, 0);
    }

    /**
     * {@return {@code s.casefold()} (per code point, no context)}
     *
     * @param s the string
     */
    public static String casefold(String s) {
        StringBuilder out = new StringBuilder(s.length());
        s.codePoints().forEach(cp -> append(out, T.casefold.get(cp), cp));
        return out.toString();
    }

    /**
     * {@return {@code s.lower()}: full lowercase mapping plus the final-sigma rule}
     *
     * @param s the string
     */
    public static String lower(String s) {
        int[] cps = s.codePoints().toArray();
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < cps.length; i++) {
            if (cps[i] == CAPITAL_SIGMA) {
                out.appendCodePoint(finalSigma(cps, i) ? 0x3c2 : 0x3c3);
            } else {
                append(out, T.lower.get(cps[i]), cps[i]);
            }
        }
        return out.toString();
    }

    /** CPython {@code handle_capital_sigma}: {@code \p{cased}\p{CI}* SIGMA !(\p{CI}*\p{cased})}. */
    private static boolean finalSigma(int[] cps, int i) {
        int j = i - 1;
        while (j >= 0 && T.caseIgnorable.get(cps[j])) {
            j--;
        }
        boolean fin = j >= 0 && T.cased.get(cps[j]);
        if (fin && i + 1 < cps.length) {
            j = i + 1;
            while (j < cps.length && T.caseIgnorable.get(cps[j])) {
                j++;
            }
            fin = j == cps.length || !T.cased.get(cps[j]);
        }
        return fin;
    }

    private static void append(StringBuilder out, int[] mapped, int cp) {
        if (mapped == null) {
            out.appendCodePoint(cp);
        } else {
            for (int m : mapped) {
                out.appendCodePoint(m);
            }
        }
    }

    /** {@return the generator header line of the loaded table (interpreter and Unicode version)} */
    public static String provenance() {
        return T.header;
    }

    /** Parsed {@code pyunicode.txt}. */
    private static final class Tables {
        final BitSet alnum = new BitSet(MAX);
        final BitSet decimal = new BitSet(MAX);
        final BitSet digit = new BitSet(MAX);
        final BitSet space = new BitSet(MAX);
        final BitSet caseIgnorable = new BitSet(MAX);
        final BitSet cased = new BitSet(MAX);
        final BitSet compat = new BitSet(MAX);
        final BitSet composeFirst = new BitSet(MAX);
        final BitSet composeLast = new BitSet(MAX);
        final BitSet alpha = new BitSet(MAX);
        final BitSet numeric = new BitSet(MAX);
        final BitSet printable = new BitSet(MAX);
        final BitSet isupper = new BitSet(MAX);
        final BitSet islower = new BitSet(MAX);
        final BitSet istitle = new BitSet(MAX);
        final Map<Integer, int[]> upper = new HashMap<>();
        final String[] category = new String[MAX];
        final byte[] ccc = new byte[MAX];
        final Map<Integer, int[]> lower = new HashMap<>();
        final Map<Integer, int[]> casefold = new HashMap<>();
        final Map<Integer, int[]> decomp = new HashMap<>();
        final Map<Long, Integer> compose = new HashMap<>();
        String header = "";

        static Tables load() {
            Tables t = new Tables();
            try (InputStream in = PyUnicode.class.getResourceAsStream("pyunicode.txt")) {
                if (in == null) {
                    throw new IllegalStateException("pyunicode.txt missing from the class path");
                }
                BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.US_ASCII));
                String section = "";
                for (String line = r.readLine(); line != null; line = r.readLine()) {
                    if (line.startsWith("#")) {
                        t.header = t.header.isEmpty() ? line.substring(1).trim() : t.header;
                    } else if (line.startsWith("@")) {
                        section = line.substring(1);
                    } else if (!line.isEmpty()) {
                        t.row(section, line.split(" "));
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return t;
        }

        private void row(String section, String[] f) {
            int cp = Integer.parseInt(f[0], 16);
            switch (section) {
                case "alnum" -> range(alnum, f);
                case "decimal" -> range(decimal, f);
                case "digit" -> range(digit, f);
                case "space" -> range(space, f);
                case "caseignorable" -> range(caseIgnorable, f);
                case "cased" -> range(cased, f);
                case "ccc" -> ccc[cp] = (byte) Integer.parseInt(f[1]);
                case "lower" -> lower.put(cp, codes(f, 1));
                case "upper" -> upper.put(cp, codes(f, 1));
                case "alpha" -> range(alpha, f);
                case "numeric" -> range(numeric, f);
                case "printable" -> range(printable, f);
                case "isupper" -> range(isupper, f);
                case "islower" -> range(islower, f);
                case "istitle" -> range(istitle, f);
                case "category" -> java.util.Arrays.fill(category, cp, Integer.parseInt(f[1], 16) + 1, f[2].intern());
                case "casefold" -> casefold.put(cp, codes(f, 1));
                case "decomp" -> {
                    compat.set(cp, "k".equals(f[1]));
                    decomp.put(cp, codes(f, 2));
                }
                case "compose" -> {
                    int a = Integer.parseInt(f[1], 16);
                    int b = Integer.parseInt(f[2], 16);
                    composeFirst.set(a);
                    composeLast.set(b);
                    compose.put(((long) a << 21) | b, cp);
                }
                default -> throw new IllegalStateException("unknown section " + section);
            }
        }

        private static void range(BitSet set, String[] f) {
            set.set(Integer.parseInt(f[0], 16), Integer.parseInt(f[1], 16) + 1);
        }

        private static int[] codes(String[] f, int from) {
            int[] out = new int[f.length - from];
            for (int i = from; i < f.length; i++) {
                out[i - from] = Integer.parseInt(f[i], 16);
            }
            return out;
        }
    }
}
