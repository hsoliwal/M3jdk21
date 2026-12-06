// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;

/** Small stdlib modules: {@code unicodedata.normalize}, {@code hashlib.sha256(...).hexdigest()}. */
public final class PyLib {
    private PyLib() { }

    /** @return {@code unicodedata.normalize(form, s)} (JDK Unicode tables) */
    public static String normalize(String form, String s) {
        Normalizer.Form f = switch (form) {
            case "NFC" -> Normalizer.Form.NFC;
            case "NFD" -> Normalizer.Form.NFD;
            case "NFKC" -> Normalizer.Form.NFKC;
            case "NFKD" -> Normalizer.Form.NFKD;
            default -> throw PyError.of("ValueError", "invalid normalization form");
        };
        return Normalizer.normalize(s, f);
    }

    /** @return {@code hashlib.sha256(data).hexdigest()} */
    public static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
