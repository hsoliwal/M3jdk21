// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (_lsa_scores); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic truncated LSA over the sparse TF-IDF term-by-unit matrix: leading right-singular
 * vectors by power iteration on {@code A^T A}, seeded from {@code sin}/{@code cos} of the unit index.
 */
public final class SpectralLanes {
    private final List<SparseVector> vectors;
    private final Libm libm;
    private final Map<String, Integer> termIds = new HashMap<>();
    private final int[][] ids;

    private SpectralLanes(List<SparseVector> vectors, Libm libm) {
        this.vectors = vectors;
        this.libm = libm;
        this.ids = new int[vectors.size()][];
        for (int u = 0; u < vectors.size(); u++) {
            SparseVector v = vectors.get(u);
            ids[u] = new int[v.size()];
            for (int k = 0; k < v.size(); k++) {
                ids[u][k] = termIds.computeIfAbsent(v.term(k), t -> termIds.size());
            }
        }
    }

    /** @return {@code _lsa_scores(vectors)} with 4 components and 48 iterations */
    public static double[] lsa(List<SparseVector> vectors, Libm libm) {
        return new SpectralLanes(vectors, libm).scores(4, 48);
    }

    private double[] scores(int requested, int iterations) {
        int n = vectors.size();
        if (n == 0) {
            return new double[0];
        }
        int components = Math.max(1, Math.min(Math.min(requested, n), Math.max(1, (int) Math.sqrt(n))));
        List<double[]> basis = new ArrayList<>();
        List<Double> singular = new ArrayList<>();
        for (int component = 0; component < components; component++) {
            double[] vector = component(component, iterations, basis);
            double eigenvalue = dot(vector, gramMatvec(vector));
            eigenvalue = eigenvalue > 0.0 ? eigenvalue : 0.0;
            if (eigenvalue <= 1e-15) {
                continue;
            }
            basis.add(vector);
            singular.add(Math.sqrt(eigenvalue));
        }
        double[] scores = new double[n];
        for (int c = 0; c < basis.size(); c++) {
            for (int index = 0; index < n; index++) {
                scores[index] += libm.pySquare(singular.get(c) * basis.get(c)[index]);
            }
        }
        for (int index = 0; index < n; index++) {
            scores[index] = Math.sqrt(scores[index]);
        }
        return scores;
    }

    private double[] component(int component, int iterations, List<double[]> basis) {
        int n = vectors.size();
        double[] seed = new double[n];
        for (int index = 0; index < n; index++) {
            seed[index] = libm.sin((double) ((index + 1) * (component + 1)))
                    + libm.cos((double) ((index + 1) * (component + 2)) * 0.5) + 0.01 * (index + 1);
        }
        double[] vector = normalize(orthogonalize(seed, basis));
        if (!any(vector)) {
            vector = new double[n];
            vector[component % n] = 1.0;
        }
        for (int it = 0; it < iterations; it++) {
            double[] next = normalize(orthogonalize(gramMatvec(vector), basis));
            if (!any(next)) {
                break;
            }
            PyFloat.Sum delta = new PyFloat.Sum();
            for (int k = 0; k < n; k++) {
                delta.add(Math.abs(vector[k] - next[k]));
            }
            vector = next;
            if (delta.value() < 1e-12) {
                break;
            }
        }
        return vector;
    }

    private static boolean any(double[] values) {
        for (double v : values) {
            if (v != 0.0) {
                return true;
            }
        }
        return false;
    }

    private static double dot(double[] left, double[] right) {
        PyFloat.Sum s = new PyFloat.Sum();
        for (int k = 0; k < left.length; k++) {
            s.add(left[k] * right[k]);
        }
        return s.value();
    }

    private static double[] normalize(double[] values) {
        double length = Math.sqrt(dot(values, values));
        double[] out = new double[values.length];
        if (length != 0.0) {
            for (int k = 0; k < values.length; k++) {
                out[k] = values[k] / length;
            }
        }
        return out;
    }

    private static double[] orthogonalize(double[] values, List<double[]> basis) {
        double[] out = values.clone();
        for (double[] prior : basis) {
            double projection = dot(out, prior);
            double[] next = new double[out.length];
            for (int k = 0; k < out.length; k++) {
                next[k] = out[k] - projection * prior[k];
            }
            out = next;
        }
        return out;
    }

    private double[] gramMatvec(double[] values) {
        double[] termMix = new double[termIds.size()];
        for (int u = 0; u < vectors.size(); u++) {
            double coefficient = values[u];
            if (coefficient == 0.0) {
                continue;
            }
            SparseVector v = vectors.get(u);
            for (int k = 0; k < v.size(); k++) {
                termMix[ids[u][k]] += coefficient * v.value(k);
            }
        }
        double[] out = new double[vectors.size()];
        for (int u = 0; u < vectors.size(); u++) {
            SparseVector v = vectors.get(u);
            PyFloat.Sum s = new PyFloat.Sum();
            for (int k = 0; k < v.size(); k++) {
                s.add(v.value(k) * termMix[ids[u][k]]);
            }
            out[u] = s.value();
        }
        return out;
    }
}
