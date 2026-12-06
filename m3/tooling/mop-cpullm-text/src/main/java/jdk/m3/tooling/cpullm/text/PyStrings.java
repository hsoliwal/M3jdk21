// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** CPython {@code str} checks and hashing shared by the ports. */
final class PyStrings {
    private PyStrings() { }

    /** @return {@code s.encode("utf-8", "ignore")}: lone surrogates dropped */
    static byte[] utf8Ignore(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                b.append(c).append(s.charAt(++i));
            } else if (!Character.isSurrogate(c)) {
                b.append(c);
            }
        }
        return b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    /** @return lowercase hex SHA-256 of {@code raw} */
    static String sha256(byte[] raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * {@code _require_text(value, field_name, nonempty=...)}: {@code str}, optionally non-empty, and
     * strictly UTF-8 encodable (no lone surrogates).
     *
     * @param value value
     * @param field field name for messages
     * @param nonempty whether empty text is rejected
     * @return the text
     */
    static String requireText(Object value, String field, boolean nonempty) {
        if (!(value instanceof String s)) {
            throw PyException.typeError(field + " must be str");
        }
        if (nonempty && s.isEmpty()) {
            throw PyException.valueError(field + " must not be empty");
        }
        requireEncodable(s);
        return s;
    }

    /**
     * {@code s.encode("utf-8", errors="strict")} validity: raises CPython's {@code UnicodeEncodeError}
     * message for the first run of lone surrogates (positions in code points).
     *
     * @param s text
     */
    static void requireEncodable(String s) {
        int pos = 0;
        for (int i = 0; i < s.length(); pos++) {
            int cp = s.codePointAt(i);
            if (cp >= 0xD800 && cp <= 0xDFFF) {
                int start = pos;
                int j = i;
                while (j < s.length() && Character.isSurrogate(s.charAt(j))
                        && !(Character.isHighSurrogate(s.charAt(j)) && j + 1 < s.length()
                        && Character.isLowSurrogate(s.charAt(j + 1)))) {
                    j++;
                    pos++;
                }
                String what = pos - start == 1 ? "character '" + (char) 92 + "u" + HexFormat.of().toHexDigits(s.charAt(i))
                        + "' in position " + start : "characters in position " + start + "-" + (pos - 1);
                throw new PyException("UnicodeEncodeError", "'utf-8' codec can't encode " + what
                        + ": surrogates not allowed");
            }
            i += Character.charCount(cp);
        }
    }
}
