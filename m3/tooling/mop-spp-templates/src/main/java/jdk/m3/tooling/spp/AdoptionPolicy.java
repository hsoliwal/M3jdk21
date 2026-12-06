// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Lane 5 adoption policy: a member subset is adopted when its template keeps at most
 * {@code maxCondShare} of the template lines inside {@code #if} blocks (byte-identical regeneration
 * is proven separately); subsets are chosen greedily by tokens saved, disjoint, size at least two.
 *
 * @param maxCondShare maximum conditional-line share (lane 5: 0.20)
 */
public record AdoptionPolicy(double maxCondShare) {
  /** Lane 5 value of {@code families.MAX_COND_SHARE}. */
  public static final double LANE5_MAX_COND_SHARE = 0.20;

  /**
   * Result of {@link #select}.
   *
   * @param adopted adopted templates in selection order
   * @param residue member ids left out
   */
  public record Selection(List<DerivedTemplate> adopted, List<String> residue) {
  }

  /**
   * Whether a derived template passes the conditional-share bound.
   *
   * @param d derived template
   * @return true when {@code condShare <= maxCondShare}
   */
  public boolean passes(DerivedTemplate d) {
    return d.condShare() <= maxCondShare;
  }

  /**
   * Greedy selection (lane 5 {@code run_all.select}): repeatedly take the passing subset of the
   * remaining members with the most tokens saved (larger subsets first, then lexicographic order on ties).
   *
   * @param spec family
   * @param texts member id to text
   * @return adopted templates and residue
   */
  public Selection select(FamilySpec spec, Map<String, String> texts) {
    List<String> remaining = new ArrayList<>(spec.ids());
    List<DerivedTemplate> adopted = new ArrayList<>();
    while (remaining.size() >= 2) {
      Optional<DerivedTemplate> best = best(spec, remaining, texts);
      if (best.isEmpty()) {
        break;
      }
      adopted.add(best.get());
      remaining.removeAll(best.get().ids());
    }
    return new Selection(adopted, remaining);
  }

  private Optional<DerivedTemplate> best(FamilySpec spec, List<String> remaining, Map<String, String> texts) {
    List<DerivedTemplate> all = Subsets.descending(remaining).parallelStream()
        .map(sub -> DerivedTemplate.derive(spec, sub, texts)).toList();
    DerivedTemplate best = null;
    for (DerivedTemplate d : all) {
      if (passes(d) && (best == null || d.saved() > best.saved())) {
        best = d;
      }
    }
    return Optional.ofNullable(best);
  }

  /** {@code itertools.combinations} enumeration helpers. */
  public static final class Subsets {
    private Subsets() {
    }

    /**
     * Every subset of size {@code n..2}, each size in {@code itertools.combinations} order.
     *
     * @param items items in order
     * @return subsets, largest first
     */
    public static List<List<String>> descending(List<String> items) {
      List<List<String>> out = new ArrayList<>();
      for (int r = items.size(); r >= 2; r--) {
        combinations(items, r, 0, new ArrayList<>(), out);
      }
      return out;
    }

    private static void combinations(List<String> items, int r, int start, List<String> cur, List<List<String>> out) {
      if (cur.size() == r) {
        out.add(List.copyOf(cur));
        return;
      }
      for (int i = start; i < items.size(); i++) {
        cur.add(items.get(i));
        combinations(items, r, i + 1, cur, out);
        cur.remove(cur.size() - 1);
      }
    }
  }
}
