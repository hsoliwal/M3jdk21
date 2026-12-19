// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// Modified for M3JDK: attributed package relocation and product module integration.
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.llm.internal;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class Sha256 {
    private Sha256() {}
    public static String digest(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /**
     * UTF-8 if that keeps the text, else byte 0xff and UTF-16: UTF-8 replaces an unpaired
     * surrogate by a question mark. No UTF-8 text starts with 0xff.
     */
    public static byte[] textBytes(String text) {
        byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
        if (new String(utf8, StandardCharsets.UTF_8).equals(text)) return utf8;
        ByteBuffer units = ByteBuffer.allocate(1 + text.length() * Character.BYTES)
                .put((byte) 0xff);
        units.asCharBuffer().put(text);
        return units.array();
    }
}
