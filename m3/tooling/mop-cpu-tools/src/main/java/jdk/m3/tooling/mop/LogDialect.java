// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The build-log line formats the extractor recognizes, in matching order: the first dialect whose pattern matches a
 * whole (trimmed, colour-stripped) line wins. Every pattern uses the same named groups, each optional per dialect:
 * {@code file}, {@code line}, {@code col}, {@code sev}, {@code rule}, {@code msg}.
 *
 * <p>Coverage (one example each; see the tests for the full positive and negative controls):
 * <table>
 *   <caption>Dialects</caption>
 *   <tr><th>dialect</th><th>example</th></tr>
 *   <tr><td>javac</td><td>{@code Foo.java:42: error: cannot find symbol}</td></tr>
 *   <tr><td>javac raw</td><td>{@code Foo.java:12:5: compiler.err.cant.resolve.location: ...},
 *       {@code - compiler.note.deprecated.filename: Foo.java}</td></tr>
 *   <tr><td>Maven</td><td>{@code [ERROR] Bar.java:[10,5] ';' expected}</td></tr>
 *   <tr><td>Checkstyle</td><td>{@code [WARN] Baz.java:3:1: Missing Javadoc [MissingJavadoc]}</td></tr>
 *   <tr><td>PMD</td><td>{@code Qux.java:15: Avoid unused imports}</td></tr>
 *   <tr><td>SpotBugs</td><td>{@code NP_NULL_ON_SOME_PATH at X.java:[22]}</td></tr>
 *   <tr><td>ESLint</td><td>{@code app.js:5:10 error Unexpected token semi}</td></tr>
 *   <tr><td>gcc/clang</td><td>{@code main.c:10:5: warning: unused variable}</td></tr>
 *   <tr><td>MSVC</td><td>{@code main.cpp(10): error C2065: 'x': undeclared identifier}</td></tr>
 *   <tr><td>JUnit root</td><td>{@code => java.lang.StackOverflowError}</td></tr>
 *   <tr><td>location-less</td><td>{@code error: module not found: m}, {@code [ERROR] Failed to execute goal ...},
 *       {@code [ERROR] Plugin g:a:v or one of its dependencies could not be resolved}, {@code [INFO] BUILD FAILURE}
 *       </td></tr>
 * </table>
 */
public enum LogDialect {
    /** Maven compiler output: {@code [ERROR] path:[line,col] message}. */
    MAVEN_LOCATED("maven", "^\\[(?<sev>ERROR|WARNING|WARN|INFO)\\]\\s+(?<file>.+?):\\[(?<line>\\d+),(?<col>\\d+)\\]"
            + "\\s*(?<msg>.*)$", Severity.ERROR, ""),
    /** Checkstyle plain output: {@code [WARN] path:line[:col]: message [Rule]}. */
    CHECKSTYLE("checkstyle", "^\\[(?<sev>ERROR|WARN|WARNING|INFO)\\]\\s+(?<file>.+?):(?<line>\\d+):(?:(?<col>\\d+):)?"
            + "\\s+(?<msg>.*?)\\s+\\[(?<rule>\\w+)\\]$", Severity.WARNING, ""),
    /** Location-less Maven goal failure: {@code [ERROR] Failed to execute goal ...}. */
    MAVEN_GOAL_FAILED("maven", "^\\[ERROR\\]\\s+(?<msg>Failed to execute goal\\b.*)$", Severity.ERROR, "goal-failed"),
    /** Location-less Maven reactor verdict: {@code [INFO] BUILD FAILURE}. */
    MAVEN_BUILD_FAILURE("maven", "^\\[(?:INFO|ERROR)\\]\\s+(?<msg>BUILD FAILURE)$", Severity.ERROR, "build-failure"),
    /** Location-less Maven plugin resolution failure: {@code [ERROR] Plugin g:a:v or one of its dependencies ...}. */
    MAVEN_PLUGIN_UNRESOLVED("maven", "^\\[ERROR\\]\\s+(?<msg>Plugin \\S+ or one of its dependencies could not be "
            + "resolved.*)$", Severity.ERROR, "plugin-unresolved"),
    /** javac: {@code path.java:line: error|warning: message}. */
    JAVAC("javac", "^(?<file>.+?\\.java):(?<line>\\d+): (?<sev>error|warning): (?<msg>.*)$", Severity.ERROR, ""),
    /**
     * javac {@code -XDrawDiagnostics}: {@code path:line:col: compiler.err.key: args}, {@code path:-:-: key} for class
     * files, and position-less {@code - compiler.note.key[: args]}. The rule is the full diagnostic key;
     * {@code compiler.err} is an error, {@code compiler.warn} a warning, {@code compiler.note} and
     * {@code compiler.misc} are {@link Severity#INFO}.
     */
    JAVAC_RAW("javac", "^(?:-|(?<file>.+?):(?:(?<line>\\d+):(?<col>\\d+)|-:-):)\\s+(?<rule>compiler\\."
            + "(?:(?<sev>err|warn)|note|misc)\\.[\\w.]+)(?::\\s*(?<msg>.*))?$", Severity.INFO, ""),
    /** gcc and clang: {@code path:line:col: severity: message [-Wflag]}. */
    GCC("gcc", "^(?<file>.+?\\.(?:c|cc|cpp|cxx|c\\+\\+|h|hh|hpp|hxx|inl|m|mm)):(?<line>\\d+):(?<col>\\d+): "
            + "(?<sev>fatal error|error|warning|note): (?<msg>.*?)(?: \\[(?<rule>-W[^\\]]+)\\])?$", Severity.ERROR, ""),
    /** MSVC: {@code path(line[,col]): error Cnnnn: message}. */
    MSVC("msvc", "^(?<file>.+?\\.(?:c|cc|cpp|cxx|h|hh|hpp|hxx|inl))\\((?<line>\\d+)(?:,(?<col>\\d+))?\\)\\s?: "
            + "(?<sev>fatal error|error|warning) (?<rule>[A-Z]+\\d+): (?<msg>.*)$", Severity.ERROR, ""),
    /** ESLint unix formatter: {@code path:line:col: message [Error/rule]}. */
    ESLINT_UNIX("eslint", "^(?<file>.+?\\.(?:js|jsx|mjs|cjs|ts|tsx|vue)):(?<line>\\d+):(?<col>\\d+): (?<msg>.*?) "
            + "\\[(?<sev>Error|Warning)/(?<rule>[^\\]]+)\\]$", Severity.ERROR, ""),
    /** ESLint compact table form: {@code path:line:col severity message rule}; the last word is the rule. */
    ESLINT("eslint", "^(?<file>.+?\\.(?:js|jsx|mjs|cjs|ts|tsx|vue)):(?<line>\\d+):(?<col>\\d+):?\\s+"
            + "(?<sev>error|warning)\\s+(?<msg>.+?)(?:\\s+(?<rule>(?:@[\\w-]+/)?[a-z][\\w-]*(?:/[\\w-]+)?))?$",
            Severity.ERROR, ""),
    /** SpotBugs: {@code RULE at File.java:[22]} and {@code M D RULE: message  At File.java:[line 22]}. */
    SPOTBUGS("spotbugs", "^(?:[HML] [A-Z]{1,2} )?(?<rule>[A-Z][A-Z0-9_]{2,})(?::\\s+(?<msg>.*?))?\\s+[Aa]t\\s+"
            + "(?<file>[^\\s:]+?\\.java):\\[(?:lines?\\s+)?(?<line>\\d+)(?:-\\d+)?\\].*$", Severity.WARNING, ""),
    /** PMD text renderer: {@code path:line: [Rule:] message}. */
    PMD("pmd", "^(?<file>.+?\\.(?:java|jsp|xml|cls|trigger|js|vm|sql)):(?<line>\\d+):\\s+"
            + "(?:(?<rule>[A-Z][A-Za-z0-9]+):\\s+)?(?<msg>.+)$", Severity.WARNING, ""),
    /** Location-less JUnit root exception: {@code => java.lang.StackOverflowError}. */
    JUNIT_ROOT_EXCEPTION("junit", "^=>\\\\s+(?<msg>(?:[A-Za-z_$][\\\\w$]*\\\\.)*[A-Za-z_$][\\\\w$]*(?:Error|Exception)(?:\\\\s*:\\\\s*.*)?)$",
            Severity.ERROR, "junit-exception-root"),
    /** Location-less javac diagnostics: {@code error: module not found: m}, {@code error: invalid flag: -x}. */
    JAVAC_GLOBAL("javac", "^(?<sev>error|warning): (?<msg>.+)$", Severity.ERROR, ""),
    /** Location-less compiler-driver and linker diagnostics: {@code gcc: fatal error: no input files}. */
    GCC_GLOBAL("gcc", "^(?:[\\w.+-]*(?:gcc|g\\+\\+|clang|clang\\+\\+|cc1|cc1plus|collect2|ld|cl|link)(?:\\.exe)?): "
            + "(?<sev>fatal error|error|warning): (?<msg>.+)$", Severity.ERROR, "");

    private final String tool;
    private final Pattern pattern;
    private final Severity fallback;
    private final String fixedRule;

    LogDialect(String tool, String regex, Severity fallback, String fixedRule) {
        this.tool = tool;
        this.pattern = Pattern.compile(regex);
        this.fallback = fallback;
        this.fixedRule = fixedRule;
    }

    /**
     * The tool name written to the {@code tool} column.
     *
     * @return the tool name
     */
    public String tool() {
        return tool;
    }

    /**
     * Parses one cleaned log line.
     *
     * @param log  the log name for the record
     * @param line the line, trimmed and without colour escapes
     * @return the record when this dialect matches the whole line
     */
    public Optional<BuildIssue> parse(String log, String line) {
        Matcher m = pattern.matcher(line);
        return m.matches() ? Optional.of(issue(log, m)) : Optional.empty();
    }

    private BuildIssue issue(String log, Matcher m) {
        String message = group(m, "msg");
        String rule = RuleIds.of(group(m, "rule"), fixedRule, message);
        return new BuildIssue(log, severity(m), tool, group(m, "file"), number(m, "line"), number(m, "col"), rule,
                message);
    }

    private Severity severity(Matcher m) {
        String word = group(m, "sev");
        return word.isEmpty() ? fallback : Severity.of(word);
    }

    private int number(Matcher m, String name) {
        String digits = group(m, name);
        return digits.isEmpty() ? 0 : Integer.parseInt(digits);
    }

    private String group(Matcher m, String name) {
        return pattern.namedGroups().containsKey(name) ? Objects.toString(m.group(name), "") : "";
    }
}
