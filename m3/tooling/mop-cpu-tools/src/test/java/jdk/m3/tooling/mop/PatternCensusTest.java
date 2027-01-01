// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Rule table, owner split, line counting and file selection of the pattern census. */
class PatternCensusTest {
    private static final String COPY_LOOP = "for (int i = 0; i < n; i++) {\n    dst[i] = src[i];\n}\n";

    @Test
    void bundledRuleTableCompilesAllTwentyRules() {
        List<CensusRule> rules = CensusRule.defaults();
        assertEquals(20, rules.size());
        assertEquals("B01", rules.get(0).id());
        assertTrue(rules.stream().allMatch(r -> (r.pattern().flags() & Pattern.UNICODE_CHARACTER_CLASS) != 0));
    }

    @Test
    void ownerRulesPreferVendoredThenM3ThenUpstream() {
        OwnerClassifier owners = OwnerClassifier.defaults();
        assertEquals(List.of("M3", "UPSTREAM", "VENDORED"), owners.owners());
        assertEquals("VENDORED", owners.ownerOf("src/jdk.m3.graphics/share/native/skia/A.java"));
        assertEquals("VENDORED", owners.ownerOf("src/jdk.m3.search/providers/classes/A.java"));
        assertEquals("M3", owners.ownerOf("src/java.base/share/classes/jdk/internal/m3/A.java"));
        assertEquals("M3", owners.ownerOf("src/java.base/share/classes/java/util/M3Sorts.java"));
        assertEquals("UPSTREAM", owners.ownerOf("src/java.base/share/classes/java/util/HashMap.java"));
    }

    @Test
    void multiLineMatchCountsEveryCoveredLineOnce(@TempDir Path root) throws IOException {
        write(root, "src/jdk.m3.x/A.java", "class A {\n" + COPY_LOOP + "int m = (lo + hi) / 2 + (lo + hi) / 2;\n}\n");
        List<CensusHit> hits = PatternCensus.scan(root, files(root), CensusRule.defaults(), OwnerClassifier.defaults());
        assertEquals(List.of(2, 3), lines(hits, "A01"));
        assertEquals(List.of(5), lines(hits, "A06"));
        assertTrue(hits.stream().allMatch(h -> h.owner().equals("M3") && h.path().equals("src/jdk.m3.x/A.java")));
    }

    @Test
    void searchesRipgrepJavaTypeOnlyAndSkipsBinaryFiles(@TempDir Path root) throws IOException {
        write(root, "src/a/B.properties", "x = (a + b - 1) / b\n");
        write(root, "src/a/C.txt", "x = (a + b - 1) / b\n");
        write(root, "src/a/D.java", "x = (a + b - 1) / b\u0000\n");
        List<CensusHit> hits = PatternCensus.scan(root, files(root), CensusRule.defaults(), OwnerClassifier.defaults());
        assertEquals(List.of("src/a/B.properties"), hits.stream().map(CensusHit::path).toList());
        assertEquals("I03", hits.get(0).rule());
    }

    @Test
    void censusRowsListEveryRuleWithOwnerColumns(@TempDir Path root) throws IOException {
        write(root, "src/vendor/x/A.java", "if ((x & (x - 1)) == 0) {}\n");
        write(root, "src/java.base/B.java", "if ((y & (y - 1)) == 0) {}\n");
        OwnerClassifier owners = OwnerClassifier.defaults();
        List<CensusRule> rules = CensusRule.defaults();
        List<String> rows = PatternCensus.census(PatternCensus.scan(root, files(root), rules, owners), rules, owners);
        assertEquals("id\tM3\tUPSTREAM\tVENDORED", PatternCensus.censusHeader(owners));
        assertEquals(20, rows.size());
        assertEquals("A01\t0\t0\t0", rows.get(0));
        assertTrue(rows.contains("B01\t0\t1\t1"), rows.toString());
    }

    @Test
    void sourceTextLineIndexMatchesByteLevelLines() {
        SourceText text = SourceText.of("a\r\nbb\n\nc");
        assertEquals(1, text.lineOf(0));
        assertEquals(1, text.lineOf(2));
        assertEquals(2, text.lineOf(3));
        assertEquals(3, text.lineOf(6));
        assertEquals(4, text.lineOf(7));
        assertEquals(4, text.lineOf(8));
        assertEquals(List.of(1), text.linesOf(0, 3).boxed().toList());
        assertEquals(List.of(1, 2), text.linesOf(0, 4).boxed().toList());
    }

    private static List<String> files(Path root) {
        return SourceManifest.files(root, "src", PatternCensus.RIPGREP_JAVA_TYPE);
    }

    private static List<Integer> lines(List<CensusHit> hits, String rule) {
        return hits.stream().filter(h -> h.rule().equals(rule)).map(CensusHit::line).toList();
    }

    private static void write(Path root, String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
