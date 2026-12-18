// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary The grammar image tool gives the images of the API and refuses malformed lexicon rows
 *          and arguments
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          GrammarImageToolInputTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.GrammarImageToolInputTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link GrammarImageTool}: a lexicon with a contextual literal compiles to the same images as
 * the in-process API, and each malformed lexicon row or argument list is refused with its
 * diagnostic before any image is written.
 */
class GrammarImageToolInputTest {
    private static final String EBNF = "decl = \"var\" , name , [ \"(\" , name , \")\" ] ;\n";
    private static final String HEADER = "language\tdemo\nrevision\t1\n";
    private static final String TOKENS = "literal\t1\tfalse\t(\nliteral\t2\tfalse\t)\n"
            + "literal\t3\ttrue\tvar\nregex\t4\t0\t0\t[a-z]+\nsymbol\tname\t4\n";

    @TempDir
    Path folder;

    private String[] arguments(String lexicon) throws IOException {
        Path tsv = Files.writeString(folder.resolve("lexicon.tsv"), lexicon);
        Path ebnf = Files.writeString(folder.resolve("grammar.ebnf"), EBNF);
        return new String[] {tsv.toString(), ebnf.toString(), "decl",
                folder.resolve("out/syntax.m3grammar").toString(),
                folder.resolve("out/complete.m3image").toString()};
    }

    private String refused(String lexicon) throws IOException {
        String[] args = arguments(lexicon);
        String message = assertThrows(IllegalArgumentException.class,
                () -> GrammarImageTool.main(args)).getMessage();
        assertFalse(Files.exists(folder.resolve("out")), "no image is written");
        return message;
    }

    @Test
    void contextualLiteralLexiconMatchesTheApi() throws IOException {
        String[] args = arguments("# demo\n\n" + HEADER + TOKENS);
        GrammarImageTool.main(args);

        EbnfGrammar.Normalized normalized = EbnfGrammar.normalize(EBNF, "decl",
                Map.of("(", 1, ")", 2, "var", 3, "name", 4));
        List<StaticGrammarLexicon.Literal> literals = List.of(
                new StaticGrammarLexicon.Literal("(", 1, false),
                new StaticGrammarLexicon.Literal(")", 2, false),
                new StaticGrammarLexicon.Literal("var", 3, true));
        List<GrammarSpecification.RegexRule> regex =
                List.of(new GrammarSpecification.RegexRule(4, "[a-z]+", 0, 0));
        GrammarSpecification api = GrammarSpecification.compile("demo", "1", literals, regex,
                normalized.startSymbol(), normalized.productions());
        byte[] syntax = Files.readAllBytes(Path.of(args[3]));
        byte[] complete = Files.readAllBytes(Path.of(args[4]));
        assertArrayEquals(api.syntaxImage(), syntax);
        assertArrayEquals(api.image(), complete);

        GrammarSpecification loaded = GrammarSpecification.compileWithSyntaxImage("demo", "1",
                literals, regex, normalized.startSymbol(), normalized.productions(), syntax);
        assertTrue(loaded.contextual(3));
        assertFalse(loaded.contextual(4));
        assertTrue(loaded.accepts(new int[] {3, 4}));
        assertTrue(loaded.accepts(new int[] {3, 4, 1, 4, 2}));
        assertFalse(loaded.accepts(new int[] {3, 1}));
        assertFalse(loaded.accepts(new int[] {3, 4, 1, 4}));
        GrammarSpecification restored = GrammarSpecification.fromImage(complete,
                GrammarSpecification.imageSha256(complete));
        assertEquals(api.grammarSha256(), restored.grammarSha256());
        assertTrue(restored.contextual(3));
    }

    @Test
    void argumentCountAndFileSize() throws IOException {
        String usage = "Usage: GrammarImageTool lexicon.tsv grammar.ebnf startRule "
                + "syntax.m3grammar [complete.m3image]";
        assertEquals(usage, assertThrows(IllegalArgumentException.class,
                () -> GrammarImageTool.main(new String[] {"a", "b", "c"})).getMessage());
        char[] comment = new char[1_048_577];
        Arrays.fill(comment, '#');
        assertEquals("language specification file exceeds size limit",
                refused(new String(comment)));
    }

    @Test
    void malformedLexiconRows() throws IOException {
        assertEquals("duplicate language metadata", refused(HEADER + "language\tother\n" + TOKENS));
        assertEquals("duplicate language metadata", refused("language\tdemo\textra\n"));
        assertEquals("duplicate revision metadata", refused(HEADER + "revision\t2\n" + TOKENS));
        assertEquals("literal row must have four columns", refused(HEADER + "literal\t1\tfalse\n"));
        assertEquals("regex row must have five columns", refused(HEADER + "regex\t4\t0\t0\n"));
        assertEquals("symbol row must have three columns", refused(HEADER + "symbol\tname\n"));
        assertEquals("unknown lexicon row token", refused(HEADER + "token\tname\n"));
        assertEquals("language and revision metadata required", refused("revision\t1\n" + TOKENS));
        assertEquals("symbol references unknown token 9",
                refused(HEADER + TOKENS + "symbol\tlist\t9\n"));
        assertEquals("duplicate symbol name with conflicting IDs var",
                refused(HEADER + TOKENS + "symbol\tvar\t4\n"));
    }
}
