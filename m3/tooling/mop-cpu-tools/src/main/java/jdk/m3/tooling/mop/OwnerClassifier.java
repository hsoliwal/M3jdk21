// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Classifies a repository-relative path ({@code /} separators) into an owner such as {@code M3}, {@code UPSTREAM} or
 * {@code VENDORED}. Rules come from a TSV table {@code owner, priority, regex}: the rule with the lowest priority whose
 * expression is found anywhere in the path wins. Table order is the report column order.
 *
 * <p>The bundled table reproduces the owner split of the 2026-12-06 ripgrep census: {@code VENDORED} when the path
 * contains {@code third_party|externals|/providers/|/vendor/|skia}, else {@code M3} when it contains
 * {@code jdk.m3|/m3/|/M3[A-Z]|mindex|jdk/m3}, else {@code UPSTREAM}.
 */
public final class OwnerClassifier {
    /** The bundled owner table, as a class-path resource next to this class. */
    public static final String DEFAULT_TABLE = "OWNER_RULES.tsv";

    private record Rule(String owner, int priority, Pattern pattern) {
    }

    private final List<String> owners;
    private final List<Rule> byPriority;

    private OwnerClassifier(List<String[]> records) {
        List<Rule> rules = records.stream()
                .map(c -> new Rule(c[0], Integer.parseInt(c[1]), Pattern.compile(c[2]))).toList();
        this.owners = rules.stream().map(Rule::owner).distinct().toList();
        this.byPriority = rules.stream().sorted(Comparator.comparingInt(Rule::priority)).toList();
    }

    /**
     * Loads an owner table file.
     *
     * @param table the TSV file
     * @return the classifier
     */
    public static OwnerClassifier load(Path table) {
        return new OwnerClassifier(Tsv.records(table));
    }

    /**
     * Loads the bundled owner table.
     *
     * @return the classifier
     * @throws UncheckedIOException if the resource cannot be read
     */
    public static OwnerClassifier defaults() {
        try (InputStream in = OwnerClassifier.class.getResourceAsStream(DEFAULT_TABLE)) {
            return new OwnerClassifier(Tsv.records(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()));
        } catch (IOException e) {
            throw new UncheckedIOException(DEFAULT_TABLE, e);
        }
    }

    /**
     * The owners in report column order.
     *
     * @return the distinct owner names
     */
    public List<String> owners() {
        return owners;
    }

    /**
     * Classifies a path.
     *
     * @param path the repository-relative path with {@code /} separators
     * @return the owner of the first matching rule by priority, or {@code UNCLASSIFIED} when none matches
     */
    public String ownerOf(String path) {
        return byPriority.stream().filter(r -> r.pattern().matcher(path).find()).map(Rule::owner).findFirst()
                .orElse("UNCLASSIFIED");
    }
}
