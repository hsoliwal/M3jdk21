// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary The grammar precompute proofs pass, and the image tool regenerates the example
 *          grammar and image byte for byte
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          GrammarEbnfProof.java GrammarImageProof.java GrammarImageV2Proof.java
 *          GrammarSpecificationProof.java GrammarStreamingProof.java Rfc8259JsonProof.java
 *          GrammarCandidateProofsTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          -Dm3.regexcursor.examples=${test.src}/examples
 *          jdk.m3.regexcursor.GrammarCandidateProofsTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * JUnit/Maven entry point for the language-spec grammar precompute proofs (com.synexia #18253):
 * each proof runs as it does standalone, and the image tool regenerates the example grammar and
 * image byte for byte, as the candidate's verify.sh does.
 */
class GrammarCandidateProofsTest {
    private static Path examples() {
        return Path.of(System.getProperty("m3.regexcursor.examples", "examples"));
    }

    @Test
    void specification() {
        GrammarSpecificationProof.main(new String[0]);
    }

    @Test
    void ebnf() {
        GrammarEbnfProof.main(new String[0]);
    }

    @Test
    void image() {
        GrammarImageProof.main(new String[0]);
    }

    @Test
    void imageUpgradeAndLegacyReadback() throws Exception {
        GrammarImageV2Proof.main(new String[0]);
    }

    @Test
    void streaming() {
        GrammarStreamingProof.main(new String[0]);
    }

    @Test
    void rfc8259Json() {
        Rfc8259JsonProof.main(new String[0]);
    }

    @Test
    void imageToolRegeneratesTheExamples(@TempDir Path out) throws Exception {
        Path grammar = out.resolve("expression.m3grammar");
        Path image = out.resolve("expression.m3image");
        GrammarImageTool.main(new String[] {
                examples().resolve("expression.lexicon.tsv").toString(),
                examples().resolve("expression.ebnf").toString(), "expression",
                grammar.toString(), image.toString()});
        assertArrayEquals(Files.readAllBytes(examples().resolve("expression.m3grammar")),
                Files.readAllBytes(grammar));
        assertArrayEquals(Files.readAllBytes(examples().resolve("expression.m3image")),
                Files.readAllBytes(image));
    }
}
