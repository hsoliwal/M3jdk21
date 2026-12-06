// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code _min_cover} branch and bound of {@code cpu_pattern_synthesis_compile.py}, over bit masks.
 * Leaves are sorted by code point, so comparing the Python key {@code (len(chosen), tuple(chosen))}
 * equals comparing (length, ascending leaf-index sequence). The search order, the prune test and
 * the update rule are the Python's, line for line.
 */
final class MinCover {
    private final long[] masks;
    private final int[] chosen;
    private int[] best;

    private MinCover(long[] masks) {
        this.masks = masks;
        this.chosen = new int[masks.length];
    }

    static List<String> solve(Collection<String> target, Map<String, ? extends Collection<String>> leafAtoms) {
        List<String> leaves = new ArrayList<>(leafAtoms.keySet());
        leaves.sort(PyText.CODE_POINT_ORDER);
        Map<String, Integer> bit = new HashMap<>();
        leafAtoms.values().forEach(atoms -> atoms.forEach(a -> bit.putIfAbsent(a, bit.size())));
        target.forEach(a -> bit.putIfAbsent(a, bit.size()));
        if (bit.size() > Long.SIZE) {
            throw PyError.domain("more than 64 distinct atoms");
        }
        long[] masks = leaves.stream().mapToLong(l -> mask(leafAtoms.get(l), bit)).toArray();
        MinCover search = new MinCover(masks);
        search.bnb(mask(target, bit), 0, 0);
        List<String> out = new ArrayList<>();
        if (search.best != null) {
            for (int i : search.best) {
                out.add(leaves.get(i));
            }
        }
        return out;
    }

    private static long mask(Collection<String> atoms, Map<String, Integer> bit) {
        long m = 0;
        for (String a : atoms) {
            m |= 1L << bit.get(a);
        }
        return m;
    }

    private void bnb(long remaining, int depth, int idx) {
        if (remaining == 0) {
            if (best == null || less(depth)) {
                best = Arrays.copyOf(chosen, depth);
            }
            return;
        }
        if (best != null && depth + 1 >= best.length + 1 && depth + 1 > best.length) {
            return;
        }
        for (int i = idx; i < masks.length; i++) {
            long cover = masks[i] & remaining;
            if (cover != 0) {
                chosen[depth] = i;
                bnb(remaining & ~cover, depth + 1, i + 1);
            }
        }
    }

    /** {@code (depth, tuple(chosen[:depth])) < best}. */
    private boolean less(int depth) {
        if (depth != best.length) {
            return depth < best.length;
        }
        for (int i = 0; i < depth; i++) {
            if (chosen[i] != best[i]) {
                return chosen[i] < best[i];
            }
        }
        return false;
    }
}
