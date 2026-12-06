// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (_norm, _cosine); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Insertion-ordered sparse term vector: the Python {@code dict[str, float]} whose iteration order
 * fixes the floating-point summation order of {@link #norm()} and {@link #cosine}.
 */
public final class SparseVector {
    private final String[] terms;
    private final double[] values;
    private final Map<String, Integer> index;
    private double cachedNorm = Double.NaN;

    /** @param ordered terms and weights in insertion order */
    public SparseVector(LinkedHashMap<String, Double> ordered) {
        terms = ordered.keySet().toArray(new String[0]);
        values = new double[terms.length];
        index = new HashMap<>(terms.length * 2);
        int i = 0;
        for (double v : ordered.values()) {
            index.put(terms[i], i);
            values[i++] = v;
        }
    }

    /** @return number of entries ({@code len(vector)}) */
    public int size() {
        return terms.length;
    }

    /** @return term at insertion position {@code i} */
    public String term(int i) {
        return terms[i];
    }

    /** @return value at insertion position {@code i} */
    public double value(int i) {
        return values[i];
    }

    /** @return {@code vector.get(term, 0.0)} */
    public double get(String term) {
        Integer i = index.get(term);
        return i == null ? 0.0 : values[i];
    }

    /** @return {@code _norm(vector)} */
    public double norm() {
        if (Double.isNaN(cachedNorm)) {
            PyFloat.Sum s = new PyFloat.Sum();
            for (double v : values) {
                s.add(v * v);
            }
            cachedNorm = Math.sqrt(s.value());
        }
        return cachedNorm;
    }

    /** @return {@code _cosine(left, right)} */
    public static double cosine(SparseVector left, SparseVector right) {
        SparseVector a = left;
        SparseVector b = right;
        if (a.size() > b.size()) {
            a = right;
            b = left;
        }
        PyFloat.Sum dot = new PyFloat.Sum();
        for (int i = 0; i < a.terms.length; i++) {
            dot.add(a.values[i] * b.get(a.terms[i]));
        }
        double denominator = a.norm() * b.norm();
        return denominator != 0.0 ? dot.value() / denominator : 0.0;
    }

    /** @return the terms in insertion order */
    public List<String> terms() {
        return List.of(terms);
    }
}
