// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Manifest order, shard plan, plane definitions and shard-count independence of the atom census. */
class ShardedAtomCensusTest {
    private static final String SAMPLE = String.join("\n",
            "class Sample {",
            "    int sum(int[] values) { int total = 0; for (int v : values) { total += v; } return total; }",
            "    int add(int[] items) { int acc = 0; for (int it : items) { acc += it; } return acc; }",
            "    int seeded(int[] items) { int acc = 7; for (int it : items) { acc += it; } return acc; }",
            "    int product(int[] items) { int acc = 0; for (int it : items) { acc *= it; } return acc; }",
            "    int call(int[] items) { return java.util.Arrays.stream(items).sum(); }",
            "    Runnable r = new Runnable() { public void run() { } };",
            "}", "");

    @Test
    void manifestOrderIsUtf8ByteOrder() {
        List<String> sorted = List.of("a/b", "a_b", "B", "�", "😀").stream()
                .sorted(SourceManifest.BYTE_ORDER).toList();
        assertEquals(List.of("B", "a/b", "a_b", "�", "😀"), sorted);
    }

    @Test
    void shardPlanIsContiguousAndBalanced() {
        List<String> manifest = IntStream.range(0, 103).mapToObj(i -> String.format("f%03d", i)).toList();
        List<ShardPlan.Shard> plan = ShardPlan.plan(manifest, 10);
        assertEquals(10, plan.size());
        assertEquals(manifest, plan.stream().flatMap(s -> s.files().stream()).toList());
        assertTrue(plan.stream().mapToInt(s -> s.files().size()).allMatch(n -> n == 10 || n == 11));
        assertEquals(2, ShardPlan.index(30, 103, 10));
        assertEquals(3, ShardPlan.index(31, 103, 10));
        assertEquals(List.of("s000", "s001", "s003"), ShardPlan.plan(List.of("a", "b", "c"), 5).stream()
                .map(ShardPlan.Shard::name).toList());
    }

    @Test
    void planesSeparateRenamingLiteralsAndBehaviour(@TempDir Path root) throws IOException {
        write(root, "src/Sample.java", SAMPLE);
        Map<String, MethodAtom> byName = new JavacAtomScanner().scan(root, List.of("src/Sample.java")).stream()
                .collect(Collectors.toMap(a -> a.symbol().substring(a.symbol().indexOf('#') + 1), Function.identity()));
        MethodAtom sum = byName.get("sum(int[])");
        MethodAtom add = byName.get("add(int[])");
        assertNotEquals(sum.exact(), add.exact());
        assertEquals(sum.logic(), add.logic());
        assertEquals(sum.structure(), add.structure());
        assertEquals(sum.simhash(), add.simhash());
        assertEquals(add.logic(), byName.get("seeded(int[])").logic());
        assertNotEquals(add.logic(), byName.get("product(int[])").logic());
        assertEquals(add.structure(), byName.get("seeded(int[])").structure());
        assertEquals("Sample.<anon>#run()", byName.values().stream().filter(a -> a.symbol().endsWith("run()"))
                .findFirst().orElseThrow().symbol());
        assertEquals(2, sum.line());
        assertEquals(Sha256.text(SAMPLE.lines().toList().get(1).strip()), sum.exact());
    }

    @Test
    void exactPlaneReadsCrlfAsLf(@TempDir Path root) throws IOException {
        write(root, "src/Lf.java", "class Lf {\n    void m() {\n    }\n}\n");
        write(root, "src/Crlf.java", "class Crlf {\r\n    void m() {\r\n    }\r\n}\r\n");
        List<MethodAtom> atoms = new JavacAtomScanner().scan(root, List.of("src/Crlf.java", "src/Lf.java"));
        assertEquals(2, atoms.size());
        assertEquals(atoms.get(0).exact(), atoms.get(1).exact());
        assertEquals(Sha256.text("void m() {\n    }"), atoms.get(0).exact());
    }

    @Test
    void globalOutputsDoNotDependOnShardCount(@TempDir Path root) throws IOException {
        IntStream.range(0, 7).forEach(i -> write(root, "src/p" + i + "/S.java", SAMPLE.replace("Sample", "S")));
        write(root, "src/native.c", "int f(void) { return 0; }\n");
        assertEquals(census(root, 1), census(root, 5));
        List<String> summary = Files.readAllLines(root.resolve("out5/PLANE_SUMMARY.tsv"));
        assertEquals("EXACT\t6\t42", summary.get(1));
    }

    private static String census(Path root, int shards) throws IOException {
        Path out = root.resolve("out" + shards);
        List<ShardPlan.Shard> plan = ShardedAtomCensus.plan(root, "src", Set.of("java", "c"), shards, out);
        ShardedAtomCensus.scanShards(root, plan, new JavacAtomScanner(), 3, out);
        ShardedAtomCensus.fanIn(plan, out);
        return Files.readString(out.resolve("ATOM_HASHES.tsv")) + Files.readString(out.resolve("CLUSTERS.tsv"));
    }

    private static void write(Path root, String relative, String content) {
        try {
            Path file = root.resolve(relative);
            Files.createDirectories(file.getParent());
            Files.writeString(file, content);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
