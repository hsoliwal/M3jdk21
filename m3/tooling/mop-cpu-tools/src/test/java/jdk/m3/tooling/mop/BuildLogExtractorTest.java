// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Positive and negative controls of the build-log extractor. */
class BuildLogExtractorTest {
    private static final String BROKEN = String.join("\n",
            "public class Broken {",
            "    void run() {",
            "        int x = \"text\";",
            "        int y = 2;",
            "        undefinedCall();",
            "    }",
            "}", "");

    private final BuildLogExtractor extractor = new BuildLogExtractor();

    @Test
    void realJavacFailureLogYieldsTwoOfTwoErrorsWithExactLines(@TempDir Path dir) throws IOException {
        Path source = Files.writeString(dir.resolve("Broken.java"), BROKEN);
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int exit = ToolProvider.getSystemJavaCompiler().run(null, null, err, "-d", dir.toString(), source.toString());
        String log = err.toString(StandardCharsets.UTF_8);
        List<BuildIssue> errors = extractor.extract("javac.log", log).stream()
                .filter(i -> i.severity() == Severity.ERROR).toList();
        assertNotEquals(0, exit);
        assertTrue(log.contains("2 errors"), log);
        assertEquals(2, errors.size(), log);
        assertEquals(List.of(3, 5), errors.stream().map(BuildIssue::line).toList());
        assertTrue(errors.stream().allMatch(i -> i.tool().equals("javac") && i.file().endsWith("Broken.java")));
        assertEquals(List.of("incompatible-types", "cannot-find-symbol"), errors.stream().map(BuildIssue::rule).toList());
    }

    @Test
    void targetTablePositiveControls() {
        assertIssue("Foo.java:42: error: cannot find symbol", "javac", "Foo.java", 42, 0, "cannot-find-symbol",
                Severity.ERROR);
        assertIssue("[ERROR] Bar.java:[10,5] ';' expected", "maven", "Bar.java", 10, 5, "expected", Severity.ERROR);
        assertIssue("[WARN] Baz.java:3:1: Missing Javadoc [MissingJavadoc]", "checkstyle", "Baz.java", 3, 1,
                "MissingJavadoc", Severity.WARNING);
        assertIssue("Qux.java:15: Avoid unused imports", "pmd", "Qux.java", 15, 0, "avoid-unused-imports",
                Severity.WARNING);
        assertIssue("NP_NULL_ON_SOME_PATH at X.java:[22]", "spotbugs", "X.java", 22, 0, "NP_NULL_ON_SOME_PATH",
                Severity.WARNING);
        assertIssue("app.js:5:10 error Unexpected token semi", "eslint", "app.js", 5, 10, "semi", Severity.ERROR);
        assertIssue("main.c:10:5: warning: unused variable", "gcc", "main.c", 10, 5, "unused-variable",
                Severity.WARNING);
        assertIssue("main.cpp(10): error C2065: 'x': undeclared identifier", "msvc", "main.cpp", 10, 0, "C2065",
                Severity.ERROR);
    }

    @Test
    void dialectVariantsKeepPrintedRulesAndPaths() {
        assertIssue("D:\\w\\src\\Foo.java:7: warning: [removal] Thread.stop() is deprecated", "javac",
                "D:\\w\\src\\Foo.java", 7, 0, "removal", Severity.WARNING);
        assertIssue("[ERROR] /D:/w/Foo.java:[3,12] cannot find symbol", "maven", "/D:/w/Foo.java", 3, 12,
                "cannot-find-symbol", Severity.ERROR);
        assertIssue("a.cc:4:2: error: no member named 'x' [-Wfoo]", "gcc", "a.cc", 4, 2, "-Wfoo", Severity.ERROR);
        assertIssue("src/a.ts:1:2: Missing semicolon. [Error/semi]", "eslint", "src/a.ts", 1, 2, "semi",
                Severity.ERROR);
        assertIssue("M D NP_NULL: Possible null  At Foo.java:[line 22]", "spotbugs", "Foo.java", 22, 0, "NP_NULL",
                Severity.WARNING);
        assertIssue("\u001B[1;31m[ERROR]\u001B[m Foo.java:[2,1] class, interface, enum, or record expected", "maven",
                "Foo.java", 2, 1, "class-interface-enum-or-record-expected", Severity.ERROR);
    }

    @Test
    void locationLessNegativeControlLogIsCapturedWithoutPositions() {
        String log = String.join("\n",
                "error: module not found: jdk.m3.collections",
                "error: invalid flag: -Xbogus",
                "error: file not found: Missing.java",
                "[ERROR] Failed to execute goal org.apache.maven.plugins:maven-compiler-plugin:3.13.0:compile "
                        + "(default-compile) on project demo: Compilation failure",
                "[INFO] BUILD FAILURE",
                "[ERROR] Plugin org.apache.maven.plugins:maven-clean-plugin:3.2.0 or one of its dependencies could "
                        + "not be resolved:",
                "[INFO] BUILD SUCCESS", "2 errors", "1 warning", "Note: Some input files use unchecked operations.",
                "[ERROR] -> [Help 1]", "[INFO] Compiling 3 source files", "  symbol:   method undefinedCall()",
                "  location: class Broken", "");
        List<BuildIssue> issues = extractor.extract("negative.log", log);
        assertEquals(List.of("module-not-found", "invalid-flag", "file-not-found", "goal-failed", "build-failure",
                "plugin-unresolved"), issues.stream().map(BuildIssue::rule).toList());
        assertTrue(issues.stream().allMatch(i -> i.file().isEmpty() && i.line() == 0 && i.column() == 0));
        assertTrue(issues.stream().allMatch(i -> i.severity() == Severity.ERROR));
        assertEquals("negative.log\tERROR\tjavac\t\t\t\tmodule-not-found\tmodule not found: jdk.m3.collections",
                issues.get(0).toTsv());
    }

    @Test
    void dedupKeepsFirstPerFileLineRuleAndDistinctLocationLessMessages() {
        String log = String.join("\n", "A.java:1: error: cannot find symbol", "A.java:1: error: cannot find symbol",
                "A.java:2: error: cannot find symbol", "error: module not found: a", "error: module not found: b",
                "error: module not found: a");
        List<BuildIssue> unique = BuildLogExtractor.dedup(extractor.extract("x.log", log));
        assertEquals(4, unique.size());
        assertEquals(List.of(1, 2, 0, 0), unique.stream().map(BuildIssue::line).toList());
    }

    @Test
    void writesTsvForLogFiles(@TempDir Path dir) throws IOException {
        Path log = Files.writeString(dir.resolve("b.log"), "Foo.java:9: error: x\tvalue\n");
        Path out = dir.resolve("BLLSE.tsv");
        BuildLogExtractor.main(new String[] {out.toString(), log.toString()});
        List<String> lines = Files.readAllLines(out);
        assertEquals(BuildIssue.HEADER, lines.get(0));
        assertEquals(log + "\tERROR\tjavac\tFoo.java\t9\t\tx-value\tx value", lines.get(1));
    }

    private void assertIssue(String line, String tool, String file, int lineNo, int col, String rule, Severity sev) {
        List<BuildIssue> issues = extractor.extract("t.log", line);
        assertEquals(1, issues.size(), line);
        BuildIssue i = issues.get(0);
        assertEquals(List.of(tool, file, lineNo, col, rule, sev),
                List.of(i.tool(), i.file(), i.line(), i.column(), i.rule(), i.severity()), line);
    }
}
