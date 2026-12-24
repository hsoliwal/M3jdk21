// SPDX-License-Identifier: Apache-2.0
package com.m3.tooling.category;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Set;

/**
 * Category-first read-only validation and a source-sealed, create-only TSV receiver recipe.
 * Catalogue evidence is candidate-only, never source-copy or semantic admission authority.
 */
public final class M3CategoryDecisionRecipe {
    public static final String HEADER = "category\tproblem_category\towner_repo\towner_path"
            + "\towner_blob_sha1\talternatives\tselected\tcomplexity\tcontract_gates"
            + "\tdonor_policy\tdisposition\trationale";
    public static final String RECEIVER_PATH =
            "m3/tooling/category-decision-receiver/catalogue/CATEGORY_REVIEW.tsv";
    private static final int MAX_BYTES = 1_048_576;
    public enum State { VERIFIED, WOULD_CREATE, APPLIED, FIXED_POINT }

    public record Receipt(int categories, String sha256, State state) {
        public Receipt {
            if (categories < 1) throw new IllegalArgumentException("empty catalogue");
            hashShape(sha256, 64);
            Objects.requireNonNull(state, "state");
        }
    }

    private M3CategoryDecisionRecipe() {}

    public static Receipt verify(Path catalogue) throws IOException {
        return verifyBytes(readCatalogue(catalogue));
    }

    /** Reads a validated source once so verification and receiving use identical bytes. */
    private static byte[] readCatalogue(Path catalogue) throws IOException {
        if (catalogue == null || Files.isSymbolicLink(catalogue)
                || !Files.isRegularFile(catalogue) || Files.size(catalogue) > MAX_BYTES) {
            throw new IllegalArgumentException("catalogue must be a bounded regular file");
        }
        return readBounded(catalogue, "catalogue");
    }

    private static Receipt verifyBytes(byte[] bytes) {
        if (bytes.length == 0) {
            throw new IllegalArgumentException("catalogue byte budget");
        }
        String content = utf8(bytes);
        if (!content.endsWith("\n") || content.indexOf('\r') >= 0
                || content.indexOf('\0') >= 0 || content.charAt(0) == '\ufeff') {
            throw new IllegalArgumentException("noncanonical catalogue encoding");
        }
        String[] lines = content.split("\n", -1);
        if (lines.length < 3 || !HEADER.equals(lines[0])
                || !lines[lines.length - 1].isEmpty()) {
            throw new IllegalArgumentException("invalid catalogue header or rows");
        }
        String previous = "";
        Set<String> seen = new HashSet<>();
        for (int i = 1; i < lines.length - 1; i++) {
            String[] cells = lines[i].split("\t", -1);
            if (cells.length != 12) throw new IllegalArgumentException("field count at " + i);
            String category = cells[0];
            if (!category.matches("[A-Z][A-Z0-9_]{2,79}")
                    || category.compareTo(previous) <= 0 || !seen.add(category)) {
                throw new IllegalArgumentException("duplicate or unsorted category: " + category);
            }
            previous = category;
            if (!cells[1].matches("[a-z][a-z0-9_]{2,95}")) {
                throw new IllegalArgumentException("problem category");
            }
            if (!Set.of("hsoliwal/com.synexia", "hsoliwal/M3jdk21").contains(cells[2])) {
                throw new IllegalArgumentException("unrecognized owner");
            }
            path(cells[3]);
            hashShape(cells[4], 40);
            for (int col : new int[] {5, 6, 7, 8, 11}) {
                if (cells[col].isBlank()) throw new IllegalArgumentException("missing decision field");
            }
            String[] gates = cells[8].split(";", -1);
            Set<String> gateSet = new HashSet<>();
            for (String gate : gates) {
                if (!gate.matches("[A-Z][A-Z0-9_]{1,63}") || !gateSet.add(gate)) {
                    throw new IllegalArgumentException("invalid/duplicate qualification gate");
                }
            }
            if (!gateSet.containsAll(Set.of("JAVA21", "API", "JUNIT"))) {
                throw new IllegalArgumentException("missing core qualification gates");
            }
            if (!Set.of("NO_SOURCE_COPY", "REFERENCE_ONLY").contains(cells[9])
                    || !Set.of("REUSE_EXISTING_UNQUALIFIED", "HOLD", "REFERENCE_ONLY")
                            .contains(cells[10])) {
                throw new IllegalArgumentException("unqualified source copying or promotion");
            }
            if (cells[10].equals("REUSE_EXISTING_UNQUALIFIED")
                    && !cells[6].equals("EXISTING_OWNER")) {
                throw new IllegalArgumentException("owner not established");
            }
        }
        return new Receipt(lines.length - 2, sha(bytes), State.VERIFIED);
    }

    /** A one-file source-sealed receiving recipe; never overwrites differing receiver bytes. */
    public static Receipt receive(
            Path source, Path receiverRoot, String reviewedSha256, boolean apply)
            throws IOException {
        hashShape(reviewedSha256, 64);
        byte[] sourceBytes = readCatalogue(source);
        Receipt admitted = verifyBytes(sourceBytes);
        if (!admitted.sha256().equals(reviewedSha256)) {
            throw new IllegalStateException("stale reviewed source");
        }
        Path root = Objects.requireNonNull(receiverRoot, "receiverRoot")
                .toAbsolutePath().normalize();
        Path dest = root.resolve(RECEIVER_PATH).normalize();
        if (!dest.startsWith(root)) throw new IllegalArgumentException("receiver escape");
        checkSymlinks(root, dest.getParent());
        if (Files.exists(dest, LinkOption.NOFOLLOW_LINKS)) {
            if (Files.isSymbolicLink(dest) || !Files.isRegularFile(dest)) {
                throw new IllegalStateException("receiver drift");
            }
            byte[] existing;
            try {
                existing = readBounded(dest, "receiver");
            } catch (IllegalArgumentException oversized) {
                throw new IllegalStateException("receiver byte budget", oversized);
            }
            if (!admitted.sha256().equals(sha(existing))) {
                throw new IllegalStateException("receiver drift");
            }
            return new Receipt(admitted.categories(), admitted.sha256(), State.FIXED_POINT);
        }
        if (!apply) return new Receipt(admitted.categories(), admitted.sha256(), State.WOULD_CREATE);
        Files.createDirectories(dest.getParent());
        checkSymlinks(root, dest.getParent());
        try {
            Files.write(dest, sourceBytes,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (FileAlreadyExistsException raced) {
            throw new IllegalStateException("concurrent receiver writer", raced);
        }
        if (!verify(dest).sha256().equals(admitted.sha256())) {
            throw new IllegalStateException("receiver verification failed");
        }
        return new Receipt(admitted.categories(), admitted.sha256(), State.APPLIED);
    }

    /** Reads at most the admitted byte budget plus one detection byte. */
    private static byte[] readBounded(Path path, String label) throws IOException {
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES || input.read() != -1) {
                throw new IllegalArgumentException(label + " byte budget");
            }
            return bytes;
        }
    }

    private static void checkSymlinks(Path root, Path parent) {
        Path current = root;
        if (Files.isSymbolicLink(current)) {
            throw new IllegalArgumentException("symlink receiver root");
        }
        for (Path part : root.relativize(parent)) {
            current = current.resolve(part);
            if (Files.isSymbolicLink(current)) {
                throw new IllegalArgumentException("symlink receiver ancestor");
            }
        }
    }

    private static void path(String value) {
        if (value.isBlank() || value.startsWith("/") || value.contains("\\")
                || value.contains("//")) throw new IllegalArgumentException("unsafe owner path");
        for (String piece : value.split("/", -1)) {
            if (piece.isEmpty() || piece.equals(".") || piece.equals("..")) {
                throw new IllegalArgumentException("owner path traversal");
            }
        }
    }

    private static String utf8(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException invalid) {
            throw new IllegalArgumentException("invalid UTF-8", invalid);
        }
    }

    private static void hashShape(String value, int length) {
        if (value == null || !value.matches("[0-9a-f]{" + length + "}")) {
            throw new IllegalArgumentException("unreviewed hash");
        }
    }

    private static String sha(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 2 && args[0].equals("--verify")) {
            Receipt receipt = verify(Path.of(args[1]));
            System.out.println("M3_CATEGORY_RECIPE_VERIFIED\t" + receipt.categories()
                    + "\t" + receipt.sha256());
            return;
        }
        if (args.length == 5 && args[0].equals("--receive")
                && Set.of("--apply", "--dry-run").contains(args[4])) {
            Receipt receipt = receive(Path.of(args[1]), Path.of(args[2]),
                    args[3], args[4].equals("--apply"));
            System.out.println("M3_CATEGORY_RECIPE_" + receipt.state()
                    + "\t" + receipt.categories() + "\t" + receipt.sha256());
            return;
        }
        throw new IllegalArgumentException(
                "usage: --verify TSV | --receive TSV RECEIVER_ROOT SHA256 --apply|--dry-run");
    }
}
