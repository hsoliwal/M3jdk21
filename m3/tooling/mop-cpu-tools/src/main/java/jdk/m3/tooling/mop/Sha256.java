// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Lower-case hexadecimal SHA-256 digests of bytes, text (UTF-8) and files, as {@code sha256sum} prints them. */
public final class Sha256 {
    private Sha256() {
    }

    /**
     * Digests raw bytes.
     *
     * @param bytes the input
     * @return 64 lower-case hexadecimal digits
     */
    public static String hex(byte[] bytes) {
        return HexFormat.of().formatHex(digest().digest(bytes));
    }

    /**
     * Digests the UTF-8 encoding of a string.
     *
     * @param text the input
     * @return 64 lower-case hexadecimal digits
     */
    public static String text(String text) {
        return hex(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Digests a file's bytes.
     *
     * @param file the file
     * @return 64 lower-case hexadecimal digits
     * @throws UncheckedIOException if the file cannot be read
     */
    public static String file(Path file) {
        try {
            return hex(Files.readAllBytes(file));
        } catch (IOException e) {
            throw new UncheckedIOException(file.toString(), e);
        }
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("every Java platform provides SHA-256", impossible);
        }
    }
}
