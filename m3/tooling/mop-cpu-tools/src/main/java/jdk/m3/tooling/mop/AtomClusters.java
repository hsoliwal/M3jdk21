// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Clusters of atoms sharing one plane value. A cluster is every atom with the same value, when there are at least two;
 * clusters are numbered from 1 in order of their first member in the (deterministic) atom order.
 */
public final class AtomClusters {
    /** The TSV header of {@link #rows}. */
    public static final String HEADER = "plane\tcluster\tmembers\ttokens\tatoms";

    /** The TSV header of {@link #summary}. */
    public static final String SUMMARY_HEADER = "plane\tclusters\tclustered_atoms";

    private AtomClusters() {
    }

    /**
     * Groups atoms by one plane.
     *
     * @param atoms the atoms in report order
     * @param plane the plane
     * @return the clusters, each in atom order
     */
    public static List<List<MethodAtom>> of(List<MethodAtom> atoms, MethodAtom.Plane plane) {
        return atoms.stream().collect(Collectors.groupingBy(a -> a.plane(plane), LinkedHashMap::new,
                Collectors.toList())).values().stream().filter(group -> group.size() > 1).toList();
    }

    /**
     * Renders the clusters of every plane: {@code plane, cluster, members, tokens of the first member, members as
     * path#symbol joined by |}.
     *
     * @param atoms the atoms in report order
     * @return the rows without line ends
     */
    public static List<String> rows(List<MethodAtom> atoms) {
        return Arrays.stream(MethodAtom.Plane.values()).flatMap(plane -> {
            List<List<MethodAtom>> clusters = of(atoms, plane);
            return IntStream.range(0, clusters.size()).mapToObj(i -> row(plane, i + 1, clusters.get(i)));
        }).toList();
    }

    /**
     * Summarizes every plane: cluster count and number of clustered atoms.
     *
     * @param atoms the atoms in report order
     * @return one row per plane
     */
    public static List<String> summary(List<MethodAtom> atoms) {
        return Arrays.stream(MethodAtom.Plane.values()).map(plane -> {
            List<List<MethodAtom>> clusters = of(atoms, plane);
            return Tsv.row(plane, clusters.size(), clusters.stream().mapToInt(List::size).sum());
        }).toList();
    }

    private static String row(MethodAtom.Plane plane, int number, List<MethodAtom> members) {
        String names = members.stream().map(a -> a.path() + "#" + a.symbol()).collect(Collectors.joining("|"));
        return Tsv.row(plane, number, members.size(), members.get(0).tokens(), Tsv.cell(names));
    }
}
