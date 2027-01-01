// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * A contiguous shard plan over a sorted manifest: file {@code i} (0-based) of {@code n} goes to shard
 * {@code floor(i * k / n)}, so every shard holds a contiguous run of the manifest and sizes differ by at most one.
 * Shards are named {@code s000}, {@code s001}, ...; a shard that receives no file (when {@code k > n}) is omitted.
 */
public final class ShardPlan {
    /**
     * One shard: a name and its files in manifest order.
     *
     * @param name  the shard name
     * @param files the root-relative files
     */
    public record Shard(String name, List<String> files) {
    }

    private ShardPlan() {
    }

    /**
     * Plans the shards.
     *
     * @param manifest the sorted manifest
     * @param shards   the shard count {@code k}, at least 1
     * @return the non-empty shards in name order
     */
    public static List<Shard> plan(List<String> manifest, int shards) {
        int n = manifest.size();
        Map<Integer, List<String>> byShard = IntStream.range(0, n).boxed().collect(Collectors.groupingBy(
                i -> index(i, n, shards), TreeMap::new, Collectors.mapping(manifest::get, Collectors.toList())));
        return byShard.entrySet().stream().map(e -> new Shard(name(e.getKey()), List.copyOf(e.getValue()))).toList();
    }

    /**
     * The shard index of one manifest position.
     *
     * @param position the 0-based position
     * @param size     the manifest size
     * @param shards   the shard count
     * @return {@code floor(position * shards / size)}
     */
    public static int index(int position, int size, int shards) {
        return (int) ((long) position * shards / size);
    }

    /**
     * Renders the plan as {@code shard\tpath} rows in manifest order.
     *
     * @param plan the shards
     * @return the rows without line ends
     */
    public static List<String> rows(List<Shard> plan) {
        return plan.stream().flatMap(s -> s.files().stream().map(f -> s.name() + "\t" + f)).toList();
    }

    private static String name(int index) {
        return String.format("s%03d", index);
    }
}
