// SPDX-License-Identifier: Apache-2.0
// Translated from cpullm_common.py (sha_bytes, sha_json, sha_file, receipt);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/** SHA-256 identities of {@code cpullm_common}: bytes, text, files, canonical JSON and receipts. */
public final class Sha {
    private static final HexFormat HEX = HexFormat.of();

    private Sha() { }

    /** @return a fresh SHA-256 digest */
    public static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** @return lowercase hex of {@code raw} */
    public static String hex(byte[] raw) {
        return HEX.formatHex(raw);
    }

    /** @return {@code sha_bytes(raw)} */
    public static String bytes(byte[] raw) {
        return hex(newDigest().digest(raw));
    }

    /** @return {@code sha_bytes(raw[from:to])} */
    public static String bytes(byte[] raw, int from, int to) {
        MessageDigest d = newDigest();
        d.update(raw, from, to - from);
        return hex(d.digest());
    }

    /** @return {@code sha_bytes(text.encode("utf-8"))} */
    public static String text(String text) {
        return bytes(text.getBytes(StandardCharsets.UTF_8));
    }

    /** @return {@code sha_json(value)} */
    public static String json(Object value) {
        return JsonOut.sha(value);
    }

    /**
     * @return {@code sha_file(path)}
     * @throws IOException on read failure
     */
    public static String file(Path path) throws IOException {
        MessageDigest d = newDigest();
        byte[] block = new byte[1 << 20];
        try (InputStream in = Files.newInputStream(path)) {
            int n;
            while ((n = in.read(block)) > 0) {
                d.update(block, 0, n);
            }
        }
        return hex(d.digest());
    }

    /** @return {@code receipt(payload)}: a copy with {@code receipt_sha256 = sha_json(copy)} appended */
    public static Map<String, Object> receipt(Map<String, ?> payload) {
        Map<String, Object> result = new LinkedHashMap<>(payload);
        result.put("receipt_sha256", json(result));
        return result;
    }
}
