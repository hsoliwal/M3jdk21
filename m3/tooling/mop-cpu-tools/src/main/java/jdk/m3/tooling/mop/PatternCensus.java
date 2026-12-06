// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Pattern census: applies a {@link CensusRule rule table} to every source file under a root, in parallel, and counts
 * the covered lines per rule and {@link OwnerClassifier owner}. It is a JDK-only port of the ripgrep census
 * {@code rg -U -P -n --type java <regex> src}: each file is searched whole (multi-line), each covered line is one
 * {@link CensusHit}, and the default file set is ripgrep's {@code java} type ({@code *.java, *.jsp, *.jspx,
 * *.properties}).
 *
 * <p>Command line: {@code PatternCensus <root> <outDir> [--start=src] [--rules=RULES.tsv] [--owners=OWNER_RULES.tsv]
 * [--ext=java,jsp,jspx,properties] [--ascii]}. Writes {@code HITS.tsv} and {@code CENSUS_BY_OWNER.tsv}.
 * {@code --ascii} compiles rules without Unicode-aware classes (ripgrep's {@code --no-pcre2-unicode}).
 */
public final class PatternCensus {
    /** ripgrep's {@code java} file type. */
    public static final Set<String> RIPGREP_JAVA_TYPE = Set.of("java", "jsp", "jspx", "properties");

    private PatternCensus() {
    }

    /**
     * Runs the rules over the files in parallel.
     *
     * @param root   the repository root
     * @param files  the root-relative files to search
     * @param rules  the rules
     * @param owners the owner classifier
     * @return every hit, in {@link CensusHit#ORDER}
     */
    public static List<CensusHit> scan(Path root, List<String> files, List<CensusRule> rules, OwnerClassifier owners) {
        return files.parallelStream().flatMap(f -> scanFile(root, f, rules, owners.ownerOf(f)))
                .sorted(CensusHit.ORDER).toList();
    }

    /**
     * Counts hits per rule and owner: one row per rule id in sorted order, one column per owner in report order.
     *
     * @param hits   the hits
     * @param rules  the rules (rules without hits get zero rows)
     * @param owners the owner classifier
     * @return the rows without a header
     */
    public static List<String> census(List<CensusHit> hits, List<CensusRule> rules, OwnerClassifier owners) {
        Map<String, Map<String, Long>> counts = hits.stream().collect(Collectors.groupingBy(CensusHit::rule,
                Collectors.groupingBy(CensusHit::owner, Collectors.counting())));
        return rules.stream().map(CensusRule::id).sorted().map(id -> id + "\t" + owners.owners().stream()
                .map(o -> counts.getOrDefault(id, Map.of()).getOrDefault(o, 0L).toString())
                .collect(Collectors.joining("\t"))).toList();
    }

    /**
     * The census header for an owner classifier.
     *
     * @param owners the owner classifier
     * @return {@code id} followed by the owners
     */
    public static String censusHeader(OwnerClassifier owners) {
        return "id\t" + String.join("\t", owners.owners());
    }

    /**
     * Command-line entry point.
     *
     * @param args see the class documentation
     */
    public static void main(String[] args) {
        CliOptions options = CliOptions.parse(args);
        Path root = Path.of(options.positional(0));
        Path out = Path.of(options.positional(1));
        int flags = options.flag("--ascii") ? 0 : Pattern.UNICODE_CHARACTER_CLASS;
        List<CensusRule> rules = options.value("--rules").map(p -> CensusRule.load(Path.of(p), flags))
                .orElseGet(() -> flags == 0 ? asciiDefaults() : CensusRule.defaults());
        OwnerClassifier owners = options.value("--owners").map(Path::of).map(OwnerClassifier::load)
                .orElseGet(OwnerClassifier::defaults);
        Set<String> ext = options.value("--ext").map(e -> Set.of(e.split(","))).orElse(RIPGREP_JAVA_TYPE);
        List<String> files = SourceManifest.files(root, options.value("--start").orElse("src"), ext);
        List<CensusHit> hits = scan(root, files, rules, owners);
        write(out, hits, rules, owners);
        System.out.println("CENSUS files=" + files.size() + " rules=" + rules.size() + " hits=" + hits.size());
    }

    private static void write(Path out, List<CensusHit> hits, List<CensusRule> rules, OwnerClassifier owners) {
        Tsv.write(out.resolve("HITS.tsv"), CensusHit.HEADER, hits.stream().map(CensusHit::toTsv).toList());
        Tsv.write(out.resolve("CENSUS_BY_OWNER.tsv"), censusHeader(owners), census(hits, rules, owners));
    }

    private static List<CensusRule> asciiDefaults() {
        return CensusRule.defaults().stream().map(r -> new CensusRule(r.id(), r.category(), r.name(),
                Pattern.compile(r.pattern().pattern()), r.canonicalCandidate(), r.contractCaveat())).toList();
    }

    private static Stream<CensusHit> scanFile(Path root, String file, List<CensusRule> rules, String owner) {
        return SourceText.read(root.resolve(file)).stream()
                .flatMap(text -> rules.stream().flatMap(rule -> hits(text, rule, file, owner)));
    }

    private static Stream<CensusHit> hits(SourceText text, CensusRule rule, String file, String owner) {
        return rule.pattern().matcher(text.text()).results()
                .flatMapToInt(m -> text.linesOf(m.start(), m.end())).distinct().sorted()
                .mapToObj(line -> new CensusHit(rule.id(), owner, file, line));
    }
}
