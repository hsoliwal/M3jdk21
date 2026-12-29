// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import jdk.m3.regexcursor.GrammarSpecification;

/** Real java.base GrammarSpecification acceptance after the patched tool emits images. */
public final class M3AbnfSpecRuntimeProof {
    private M3AbnfSpecRuntimeProof() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("image path required");
        byte[] sealed = Files.readAllBytes(Path.of(args[0]));
        String sha = GrammarSpecification.imageSha256(sealed);
        GrammarSpecification spec = GrammarSpecification.fromImage(sealed, sha);
        if (!"Boolean".equals(spec.language()) || !"1".equals(spec.revision())) {
            throw new AssertionError("grammar identity not preserved");
        }
        // The source adapter assigned sorted literal IDs:
        // : -> 1, ; -> 2, BEGIN -> 3, no -> 4, yes -> 5.
        for (int[] accepted : new int[][] {
                {3, 1, 4, 2}, {3, 1, 5, 2}}) {
            if (!spec.accepts(accepted)) {
                throw new AssertionError("expected LL(1) acceptance: " + Arrays.toString(accepted));
            }
        }
        for (int[] rejected : new int[][] {
                {3, 1, 1, 2}, {3, 1, 4}, {4, 1, 5, 2}, {3, 1, 4, 2, 2}}) {
            if (spec.accepts(rejected)) {
                throw new AssertionError("invalid token sequence accepted: " + Arrays.toString(rejected));
            }
        }
        CharSequence source = "BEGIN:no;";
        GrammarSpecification.Session tokens = spec.bind(source);
        if (tokens.classify(0, 5) != 3 || tokens.classify(5, 6) != 1
                || tokens.classify(6, 8) != 4 || tokens.classify(8, 9) != 2) {
            throw new AssertionError("lexicon token classification disagrees with image");
        }
        byte[] corrupt = sealed.clone();
        corrupt[corrupt.length - 1] ^= 1;
        try {
            GrammarSpecification.fromImage(corrupt, sha);
            throw new AssertionError("corrupt image unexpectedly admitted");
        } catch (IllegalArgumentException expected) {
            // This is the actual java.base image integrity gate.
        }
        System.out.println("M3_SPEC_SUPPLY_REAL_JAVA_BASE_PASS");
    }
}
