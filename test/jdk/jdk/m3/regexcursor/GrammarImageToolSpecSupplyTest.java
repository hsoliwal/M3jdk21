/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary GrammarImageTool end-to-end input, deterministic sealed images, start-rule isolation and refusal
 * @modules java.base/jdk.m3.regexcursor
 * @run main/othervm GrammarImageToolSpecSupplyTest
 */

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.Stream;
import jdk.m3.regexcursor.GrammarImageTool;
import jdk.m3.regexcursor.GrammarSpecification;

/** Target-native test: run the original JDK compiler and its original image reader. */
public final class GrammarImageToolSpecSupplyTest {
    private static int checks;

    private GrammarImageToolSpecSupplyTest() { }

    public static void main(String[] args) throws Exception {
        Path work = Files.createTempDirectory("m3-grammar-tool-");
        try {
            Path lexicon = work.resolve("lexicon.tsv");
            Path grammar = work.resolve("grammar.ebnf");
            Files.writeString(lexicon, "language\tBoolean\nrevision\t1\n"
                    + "literal\t1\tfalse\t:\n"
                    + "literal\t2\tfalse\t;\n"
                    + "literal\t3\tfalse\tBEGIN\n"
                    + "literal\t4\tfalse\tno\n"
                    + "literal\t5\tfalse\tyes\n", StandardCharsets.UTF_8);
            Files.writeString(grammar,
                    "start = 'BEGIN', ':', choice, ';'; choice = 'yes' | 'no';\n",
                    StandardCharsets.UTF_8);

            Path syntax = work.resolve("syntax.m3grammar");
            Path image = work.resolve("complete.m3image");
            compile(lexicon, grammar, "start", syntax, image);
            byte[] syntaxBytes = Files.readAllBytes(syntax);
            byte[] fullBytes = Files.readAllBytes(image);
            yes(magic(syntaxBytes, "M3G1", 1));
            yes(magic(fullBytes, "M3GR", 2));
            GrammarSpecification loaded = GrammarSpecification.fromImage(fullBytes,
                    GrammarSpecification.imageSha256(fullBytes));
            yes("Boolean".equals(loaded.language()));
            yes("1".equals(loaded.revision()));
            yes(loaded.hasSyntax());
            yes(loaded.terminalCount() == 5);
            for (int[] valid : new int[][] {{3, 1, 4, 2}, {3, 1, 5, 2}}) {
                yes(loaded.accepts(valid));
            }
            // Independent exhaustive two-sentence language oracle, length 0..5.
            for (int n = 0, combinations = 1; n <= 5; n++, combinations *= 5) {
                for (int candidate = 0; candidate < combinations; candidate++) {
                    int[] ids = new int[n];
                    int remaining = candidate;
                    for (int j = 0; j < n; j++) {
                        ids[j] = 1 + remaining % 5;
                        remaining /= 5;
                    }
                    boolean expected = n == 4 && ids[0] == 3 && ids[1] == 1
                            && (ids[2] == 4 || ids[2] == 5) && ids[3] == 2;
                    yes(loaded.accepts(ids) == expected);
                }
            }
            var scan = loaded.bind("BEGIN:no;");
            yes(scan.classify(0, 5) == 3);
            yes(scan.classify(5, 6) == 1);
            yes(scan.classify(6, 8) == 4);
            yes(scan.classify(8, 9) == 2);

            Path syntax2 = work.resolve("syntax2.m3grammar");
            Path image2 = work.resolve("complete2.m3image");
            compile(lexicon, grammar, "start", syntax2, image2);
            yes(Arrays.equals(syntaxBytes, Files.readAllBytes(syntax2)));
            yes(Arrays.equals(fullBytes, Files.readAllBytes(image2)));

            Path choiceImage = work.resolve("choice.m3image");
            compile(lexicon, grammar, "choice", work.resolve("choice.m3grammar"), choiceImage);
            byte[] other = Files.readAllBytes(choiceImage);
            yes(!Arrays.equals(fullBytes, other));
            GrammarSpecification choice = GrammarSpecification.fromImage(other,
                    GrammarSpecification.imageSha256(other));
            yes(choice.accepts(new int[] {4}));
            yes(choice.accepts(new int[] {5}));
            yes(!choice.accepts(new int[] {3, 1, 4, 2}));
            yes(!loaded.accepts(new int[] {4}));

            byte[] damaged = fullBytes.clone();
            damaged[damaged.length - 1] ^= 1;
            refuses(() -> GrammarSpecification.fromImage(damaged,
                    GrammarSpecification.imageSha256(fullBytes)));
            refuses(() -> GrammarSpecification.fromImage(fullBytes, "0".repeat(64)));
            Files.writeString(work.resolve("invalid.ebnf"),
                    "start = 'NOT_IN_LEXICON';", StandardCharsets.UTF_8);
            refuses(() -> compile(lexicon, work.resolve("invalid.ebnf"), "start",
                    work.resolve("invalid.m3grammar"), work.resolve("invalid.m3image")));
            yes(!Files.exists(work.resolve("invalid.m3image")));
            System.out.println("GrammarImageToolSpecSupplyTest PASS checks=" + checks);
        } finally {
            try (Stream<Path> paths = Files.walk(work)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
    }

    private static void compile(Path lexicon, Path grammar, String start,
                                Path syntax, Path complete) throws Exception {
        GrammarImageTool.main(new String[] {lexicon.toString(), grammar.toString(),
                start, syntax.toString(), complete.toString()});
    }

    private static boolean magic(byte[] image, String value, int version) {
        return image.length > 40 && new String(image, 0, 4, StandardCharsets.US_ASCII).equals(value)
                && image[4] == 0 && image[5] == 0 && image[6] == 0 && image[7] == version;
    }

    private static void yes(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("grammar image test check #" + checks);
    }

    private static void refuses(ThrowingAction action) throws Exception {
        checks++;
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("expected grammar refusal check #" + checks);
    }

    @FunctionalInterface
    private interface ThrowingAction {
        void run() throws Exception;
    }
}
