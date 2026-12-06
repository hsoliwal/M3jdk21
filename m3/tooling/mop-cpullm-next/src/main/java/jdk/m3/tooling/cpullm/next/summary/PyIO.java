// SPDX-License-Identifier: Apache-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
package jdk.m3.tooling.cpullm.next.summary;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** CPython text I/O: UTF-8 decoding with an error policy, universal newlines, and {@code print()}. */
public final class PyIO {
    /** Decoding error policy ({@code errors=}). */
    public enum Errors {
        /** {@code errors="strict"}. */
        STRICT,
        /** {@code errors="replace"}: U+FFFD per malformed sequence. */
        REPLACE,
        /** {@code errors="ignore"}: malformed bytes dropped. */
        IGNORE
    }

    private PyIO() { }

    /** @return a file ({@code null} or {@code "-"}: stdin) read as Python text mode with {@code errors} */
    public static String read(String path, Errors errors) throws IOException {
        byte[] bytes = path == null || "-".equals(path) || path.isEmpty() ? readAll(System.in)
                : Files.readAllBytes(Path.of(path));
        return PyText.universalNewlines(decode(bytes, errors));
    }

    private static byte[] readAll(InputStream in) throws IOException {
        return in.readAllBytes();
    }

    /**
     * CPython's UTF-8 decoder: each maximal invalid subpart (Unicode Table 3-7 ranges) becomes one
     * U+FFFD ({@code replace}), is dropped ({@code ignore}) or fails ({@code strict}).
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
            if (errors == Errors.REPLACE) {
                out.append('\uFFFD');
            }
            i = Math.max(i + 1, j - 1);
        }
        return out.toString();
    }

    /**
     * {@code print(text)} to a text-mode stream: UTF-8, {@code \n} written as the platform line separator
     * (CPython's stdout translates {@code \n} to {@code \r\n} on Windows).
     */
    public static void print(PrintStream out, String text) {
        String body = text + "\n";
        String sep = System.lineSeparator();
        byte[] bytes = ("\n".equals(sep) ? body : body.replace("\n", sep)).getBytes(StandardCharsets.UTF_8);
        out.write(bytes, 0, bytes.length);
        out.flush();
    }
}
