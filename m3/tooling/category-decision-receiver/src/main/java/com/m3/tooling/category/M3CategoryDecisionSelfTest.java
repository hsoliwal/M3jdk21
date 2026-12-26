// SPDX-License-Identifier: Apache-2.0
package com.m3.tooling.category;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

/** Dependency-free Java 21 refusal, dry-run, create and fixed-point proof. */
public final class M3CategoryDecisionSelfTest {
    private M3CategoryDecisionSelfTest() {}

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("m3-category-proof");
        try {
            String row = "ATOM_PATTERN\tatom_pattern\thsoliwal/com.synexia\t"
                    + "synexia-m3-recipe/pom.xml\t" + "0".repeat(40)
                    + "\tOpenRewrite;JDT\tEXISTING_OWNER\tUNKNOWN_UNMEASURED\t"
                    + "JAVA21;API;JUNIT;FIXED_POINT\tREFERENCE_ONLY\t"
                    + "REUSE_EXISTING_UNQUALIFIED\tPreferExistingRecipe\n";
            Path source = root.resolve("source.tsv");
            Files.writeString(source, M3CategoryDecisionRecipe.HEADER + "\n" + row);
            var verified = M3CategoryDecisionRecipe.verify(source);
            Path oversizedSource = root.resolve("oversized-source.tsv");
            Files.write(oversizedSource, new byte[1_048_577]);
            Path oversizedSourceReceiver = root.resolve("oversized-source-receiver");
            refuse(() -> M3CategoryDecisionRecipe.receive(
                    oversizedSource, oversizedSourceReceiver, verified.sha256(), true));
            if (Files.exists(oversizedSourceReceiver)) {
                throw new AssertionError("oversized source receiver mutation");
            }
            if (verified.categories() != 1) throw new AssertionError("category count");
            Path receiver = root.resolve("receiver");
            var dry = M3CategoryDecisionRecipe.receive(source, receiver, verified.sha256(), false);
            if (dry.state() != M3CategoryDecisionRecipe.State.WOULD_CREATE) {
                throw new AssertionError("dry-run");
            }
            Path target = receiver.resolve(M3CategoryDecisionRecipe.RECEIVER_PATH);
            if (Files.exists(target)) throw new AssertionError("dry-run mutation");
            if (M3CategoryDecisionRecipe.receive(source, receiver, verified.sha256(), true)
                    .state() != M3CategoryDecisionRecipe.State.APPLIED) {
                throw new AssertionError("create-only receiving");
            }
            if (M3CategoryDecisionRecipe.receive(source, receiver, verified.sha256(), true)
                    .state() != M3CategoryDecisionRecipe.State.FIXED_POINT) {
                throw new AssertionError("fixed point");
            }
            refuse(() -> M3CategoryDecisionRecipe.receive(
                    source, receiver, "f".repeat(64), true));
            Files.write(target, new byte[1_048_577]);
            try {
                M3CategoryDecisionRecipe.receive(source, receiver, verified.sha256(), true);
                throw new AssertionError("oversized receiver accepted");
            } catch (IllegalStateException expected) {
                if (!"receiver byte budget".equals(expected.getMessage())) throw expected;
            }
            Files.writeString(target, "drift\n");
            refuse(() -> M3CategoryDecisionRecipe.receive(
                    source, receiver, verified.sha256(), true));
            refuse(() -> verifyVariant(source, row + row));
            refuse(() -> verifyVariant(source, row.replace("REFERENCE_ONLY", "COPY_SOURCE")));
            refuse(() -> verifyVariant(source,
                    row.replace("REUSE_EXISTING_UNQUALIFIED", "QUALIFIED")));
            refuse(() -> verifyVariant(source,
                    row.replace("synexia-m3-recipe/pom.xml", "../secret")));
            System.out.println("M3_CATEGORY_DECISION_SELFTEST_PASS");
        } finally {
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(file);
                }
            }
        }
    }

    private static void verifyVariant(Path path, String row) throws Exception {
        Files.writeString(path, M3CategoryDecisionRecipe.HEADER + "\n" + row);
        M3CategoryDecisionRecipe.verify(path);
    }

    @FunctionalInterface private interface Attempt { void execute() throws Exception; }

    private static void refuse(Attempt attempt) throws Exception {
        try {
            attempt.execute();
        } catch (IllegalArgumentException | IllegalStateException expected) {
            return;
        }
        throw new AssertionError("missing fail-closed refusal");
    }
}
