// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Rule applications and typed residue of one transpilation (deterministic order). */
final class Report {
    /** One residue: a construct no rule covers; the generated code calls {@code Py.residue} there. */
    record Residue(String kind, int line, int col, String construct, String detail) { }

    private final Map<String, Integer> hits = new TreeMap<>();
    private final List<Residue> residues = new ArrayList<>();
    private boolean enabled;

    void enable(boolean on) {
        enabled = on;
    }

    void hit(Rule r) {
        if (enabled) {
            hits.merge(r.id(), 1, Integer::sum);
        }
    }

    void residue(String kind, Node n, String detail) {
        if (enabled) {
            residues.add(new Residue(kind, n == null ? 0 : n.line(), n == null ? 0 : n.col(),
                    n == null ? "-" : n.type(), detail));
        }
    }

    Map<String, Integer> hits() {
        return hits;
    }

    List<Residue> residues() {
        return residues;
    }

    int totalHits() {
        return hits.values().stream().mapToInt(Integer::intValue).sum();
    }
}
