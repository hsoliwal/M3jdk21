// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import java.io.PrintStream;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

/**
 * CPython text I/O: UTF-8 decoding with an error policy, universal newlines, and {@code print()}.
 *
 * <p>Adapted from {@code jdk.m3.tooling.summary.PyIO} (same owner; branch
 * {@code mop/cpu-summary-java-20261206}, commit {@code edbbd81d}): the CPython-exact decoder is
 * unchanged; {@code surrogateescape} (the {@code sys.stdin} policy of CPython 3.15's default UTF-8
 * mode) and {@link #stdinText} are added, file reading is dropped.
 */
public final class PyIO {
    /** Decoding error policy ({@code errors=}). */
    public enum Errors {
        /** {@code errors="strict"}. */
        STRICT,
        /** {@code errors="replace"}: U+FFFD per malformed sequence. */
        REPLACE,
        /** {@code errors="ignore"}: malformed bytes dropped. */
        IGNORE,
        /** {@code errors="surrogateescape"}: each malformed byte {@code b} becomes U+DC00+b. */
        SURROGATEESCAPE
    }

    private PyIO() { }

    /**
     * {@code sys.stdin.read()} of CPython 3.15 on these bytes: UTF-8 ({@code surrogateescape}) and
     * universal newlines ({@code \r\n} and {@code \r} become {@code \n}).
     *
     * @param bytes raw standard input
     * @return the text Python reads
     */
    public static String stdinText(byte[] bytes) {
        try {
            String text = decode(bytes, Errors.SURROGATEESCAPE);
            return text.indexOf('\r') < 0 ? text : text.replace("\r\n", "\n").replace('\r', '\n');
        } catch (CharacterCodingException e) {
            throw new IllegalStateException("surrogateescape never fails", e);
        }
    }

    /**
     * CPython's UTF-8 decoder: each maximal invalid subpart (Unicode Table 3-7 ranges) becomes one
     * U+FFFD ({@code replace}), is dropped ({@code ignore}), escapes byte by byte
     * ({@code surrogateescape}) or fails ({@code strict}).
     *
     * @param bytes encoded text
     * @param errors error policy
     * @return decoded text
     * @throws CharacterCodingException for invalid input under {@link Errors#STRICT}
     */
    public static String decode(byte[] bytes, Errors errors) throws CharacterCodingException {
        StringBuilder out = new StringBuilder(bytes.length);
        int i = 0;
        while (i < bytes.length) {
            int lead = bytes[i] & 0xff;
            int need = lead < 0x80 ? 0 : lead >= 0xc2 && lead <= 0xdf ? 1 : lead >= 0xe0 && lead <= 0xef ? 2
                    : lead >= 0xf0 && lead <= 0xf4 ? 3 : -1;
            int cp = need <= 0 ? lead : lead & (0x3f >> need);
            int j = i + 1;
            boolean valid = need >= 0;
            for (int k = 0; valid && k < need; k++, j++) {
                int lo = k == 0 && lead == 0xe0 ? 0xa0 : k == 0 && lead == 0xf0 ? 0x90 : 0x80;
                int hi = k == 0 && lead == 0xed ? 0x9f : k == 0 && lead == 0xf4 ? 0x8f : 0xbf;
                valid = j < bytes.length && (bytes[j] & 0xff) >= lo && (bytes[j] & 0xff) <= hi;
                cp = valid ? cp << 6 | bytes[j] & 0x3f : cp;
            }
            if (valid) {
                out.appendCodePoint(cp);
                i = j;
                continue;
            }
            if (errors == Errors.STRICT) {
                throw new CharacterCodingException();
            }
            int next = Math.max(i + 1, j - 1);
            if (errors == Errors.REPLACE) {
                out.append('\ufffd');
            } else if (errors == Errors.SURROGATEESCAPE) {
                for (int b = i; b < next; b++) {
                    out.append((char) (0xDC00 + (bytes[b] & 0xff)));
                }
            }
            i = next;
        }
        return out.toString();
    }

    /**
     * The bytes of one {@code print} call.
     *
     * @param text one line of output
     * @param lineSeparator what {@code \n} becomes ({@code "\n"}, or {@code "\r\n"} for Windows text mode)
     * @return the bytes {@code print(text)} writes after {@code sys.stdout.reconfigure(encoding="utf-8")}
     */
    public static byte[] printBytes(String text, String lineSeparator) {
        String body = text + "\n";
        return ("\n".equals(lineSeparator) ? body : body.replace("\n", lineSeparator)).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * {@code print(text)} to a text-mode stream: UTF-8, {@code \n} written as the platform line separator
     * (CPython's stdout translates {@code \n} to {@code \r\n} on Windows).
     *
     * @param out stream
     * @param text one line
     */
    public static void print(PrintStream out, String text) {
        byte[] bytes = printBytes(text, System.lineSeparator());
        out.write(bytes, 0, bytes.length);
        out.flush();
    }
}
