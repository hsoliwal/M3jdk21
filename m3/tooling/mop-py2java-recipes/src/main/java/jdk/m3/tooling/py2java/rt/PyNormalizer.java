// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.util.Arrays;

/**
 * {@code unicodedata.normalize("NFC"|"NFKC", s)} as CPython 3.15 computes it: a port of
 * {@code nfd_nfkd} (stack decomposition, Hangul arithmetic, insertion-sort canonical ordering) and
 * {@code nfc_nfkc} (Hangul L+V(+T), then pairwise composition with CPython's blocking rule) over the
 * CPython-derived tables in {@link PyUnicode}. The quick-check shortcut of {@code normalize} is
 * omitted: on already-normalized input the full algorithm returns the input unchanged.
 *
 * <p>Copied from lane P1 ({@code jdk.m3.tooling.cpullm.qa.PyNormalizer}, commit {@code 4002138e},
 * Apache-2.0); lane T2 adds {@link #nfd} and {@link #nfkd}.
 */
public final class PyNormalizer {
    private static final int S_BASE = 0xAC00;
    private static final int L_BASE = 0x1100;
    private static final int V_BASE = 0x1161;
    private static final int T_BASE = 0x11A7;
    private static final int L_COUNT = 19;
    private static final int V_COUNT = 21;
    private static final int T_COUNT = 28;
    private static final int N_COUNT = V_COUNT * T_COUNT;
    private static final int S_COUNT = L_COUNT * N_COUNT;

    private PyNormalizer() { }

    /**
     * {@return {@code unicodedata.normalize("NFC", s)}}
     *
     * @param s the string
     */
    public static String nfc(String s) {
        return s.isEmpty() ? s : toString(compose(decompose(s.codePoints().toArray(), false)));
    }

    /**
     * {@return {@code unicodedata.normalize("NFKC", s)}}
     *
     * @param s the string
     */
    public static String nfkc(String s) {
        return s.isEmpty() ? s : toString(compose(decompose(s.codePoints().toArray(), true)));
    }

    /**
     * {@return {@code unicodedata.normalize("NFD", s)}}
     *
     * @param s the string
     */
    public static String nfd(String s) {
        return s.isEmpty() ? s : toString(decompose(s.codePoints().toArray(), false));
    }

    /**
     * {@return {@code unicodedata.normalize("NFKD", s)}}
     *
     * @param s the string
     */
    public static String nfkd(String s) {
        return s.isEmpty() ? s : toString(decompose(s.codePoints().toArray(), true));
    }

    /** CPython {@code nfd_nfkd}: full (compatibility when {@code k}) decomposition, canonically ordered. */
    static int[] decompose(int[] input, boolean k) {
        int[] out = new int[Math.max(16, input.length * 2)];
        int o = 0;
        int[] stack = new int[64];
        for (int code0 : input) {
            int sp = 0;
            stack[sp++] = code0;
            while (sp > 0) {
                int code = stack[--sp];
                if (out.length - o < 4) {
                    out = Arrays.copyOf(out, out.length * 2);
                }
                if (code >= S_BASE && code < S_BASE + S_COUNT) {
                    int sIndex = code - S_BASE;
                    out[o++] = L_BASE + sIndex / N_COUNT;
                    out[o++] = V_BASE + (sIndex % N_COUNT) / T_COUNT;
                    int t = T_BASE + sIndex % T_COUNT;
                    if (t != T_BASE) {
                        out[o++] = t;
                    }
                    continue;
                }
                int[] d = PyUnicode.decomposition(code);
                if (d == null || PyUnicode.isCompat(code) && !k) {
                    out[o++] = code;
                    continue;
                }
                if (stack.length - sp < d.length) {
                    stack = Arrays.copyOf(stack, stack.length * 2 + d.length);
                }
                for (int c = d.length - 1; c >= 0; c--) {
                    stack[sp++] = d[c];
                }
            }
        }
        int[] result = Arrays.copyOf(out, o);
        sortCanonically(result);
        return result;
    }

    /** CPython's in-place insertion sort of combining marks (stable by combining class). */
    private static void sortCanonically(int[] data) {
        if (data.length == 0) {
            return;
        }
        int prev = PyUnicode.combining(data[0]);
        for (int i = 1; i < data.length; i++) {
            int cur = PyUnicode.combining(data[i]);
            if (prev == 0 || cur == 0 || prev <= cur) {
                prev = cur;
                continue;
            }
            int o = i - 1;
            while (true) {
                int tmp = data[o + 1];
                data[o + 1] = data[o];
                data[o] = tmp;
                o--;
                if (o < 0) {
                    break;
                }
                prev = PyUnicode.combining(data[o]);
                if (prev == 0 || prev <= cur) {
                    break;
                }
            }
            prev = PyUnicode.combining(data[i]);
        }
    }

    /** CPython {@code nfc_nfkc} composition over decomposed, canonically ordered data. */
    static int[] compose(int[] data) {
        int len = data.length;
        int[] output = new int[len];
        boolean[] skipped = new boolean[len];
        int o = 0;
        int i = 0;
        while (i < len) {
            if (skipped[i]) {
                i++;
                continue;
            }
            int code = data[i];
            if (code >= L_BASE && code < L_BASE + L_COUNT && i + 1 < len
                    && data[i + 1] >= V_BASE && data[i + 1] < V_BASE + V_COUNT) {
                code = S_BASE + ((code - L_BASE) * V_COUNT + data[i + 1] - V_BASE) * T_COUNT;
                i += 2;
                if (i < len && T_BASE < data[i] && data[i] < T_BASE + T_COUNT) {
                    code += data[i] - T_BASE;
                    i++;
                }
                output[o++] = code;
                continue;
            }
            output[o++] = code;
            if (PyUnicode.isCompositeFirst(code)) {
                composeFrom(data, skipped, output, o, i);
            }
            i++;
        }
        return Arrays.copyOf(output, o);
    }

    /** Inner loop of {@code nfc_nfkc}: combine {@code output[o-1]} with unblocked followers. */
    private static void composeFrom(int[] data, boolean[] skipped, int[] output, int o, int i) {
        int comb = 0;
        int i1 = i + 1;
        while (i1 < data.length) {
            int code1 = data[i1];
            int comb1 = PyUnicode.combining(code1);
            if (comb != 0) {
                if (comb1 == 0) {
                    break;
                }
                if (comb >= comb1) {
                    i1++;
                    continue;
                }
            }
            int composite = PyUnicode.isCompositeLast(code1) ? PyUnicode.compose(output[o - 1], code1) : 0;
            if (composite == 0) {
                if (comb1 == 0) {
                    break;
                }
                comb = comb1;
                i1++;
                continue;
            }
            output[o - 1] = composite;
            skipped[i1] = true;
            i1++;
            if (!PyUnicode.isCompositeFirst(composite)) {
                break;
            }
        }
    }

    private static String toString(int[] cps) {
        return new String(cps, 0, cps.length);
    }
}
