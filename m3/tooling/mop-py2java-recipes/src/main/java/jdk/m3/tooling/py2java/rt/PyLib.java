// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Small stdlib modules: {@code unicodedata.normalize}, {@code hashlib.sha256(...).hexdigest()}. */
public final class PyLib {
    private PyLib() { }

    /** @return {@code unicodedata.normalize(form, s)} (CPython 3.15 / unicodedata 17.0.0 tables) */
    public static String normalize(String form, String s) {
        return switch (form) {
            case "NFC" -> PyNormalizer.nfc(s);
            case "NFD" -> PyNormalizer.nfd(s);
            case "NFKC" -> PyNormalizer.nfkc(s);
            case "NFKD" -> PyNormalizer.nfkd(s);
            default -> throw PyError.of("ValueError", "invalid normalization form");
        };
    }

    /** A {@code hashlib} hash object: {@code update}, {@code hexdigest}, {@code digest}. */
    public static final class Hasher {
        private final MessageDigest md;

        Hasher(String algorithm) {
            try {
                md = MessageDigest.getInstance(algorithm);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }

        /** {@code h.update(data)} */
        public void update(byte[] data) {
            md.update(data);
        }

        /** @return {@code h.hexdigest()} (the object stays usable) */
        public String hexdigest() {
            return HexFormat.of().formatHex(digest());
        }

        /** @return {@code h.digest()} */
        public byte[] digest() {
            try {
                return ((MessageDigest) md.clone()).digest();
            } catch (CloneNotSupportedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** @return {@code hashlib.<alg>()} */
    public static Hasher hasher(String algorithm) {
        return new Hasher(algorithm);
    }

    /** @return {@code hashlib.<alg>(data)} */
    public static Hasher hasher(String algorithm, byte[] data) {
        Hasher h = new Hasher(algorithm);
        h.update(data);
        return h;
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
