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

    /** @return {@code unicodedata.category(ch)} (CPython's table; TypeError unless one character) */
    public static String category(String ch) {
        if (ch.codePointCount(0, ch.length()) != 1) {
            throw PyError.of("TypeError", "category() argument must be a unicode character, not str");
        }
        return PyUnicode.category(ch.codePointAt(0));
    }

    /** @return {@code bisect.bisect_left(a, x)} (Python {@code <} order) */
    public static long bisectLeft(java.util.List<?> a, Object x) {
        int lo = 0;
        int hi = a.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (Py.lt(a.get(mid), x)) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    /** @return {@code bisect.bisect_right(a, x)} */
    public static long bisectRight(java.util.List<?> a, Object x) {
        int lo = 0;
        int hi = a.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (Py.lt(x, a.get(mid))) {
                hi = mid;
            } else {
                lo = mid + 1;
            }
        }
        return lo;
    }

    /** {@code bisect.insort(a, x)} (insort_right) */
    public static <T> void insort(java.util.List<T> a, T x) {
        a.add((int) bisectRight(a, x), x);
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
