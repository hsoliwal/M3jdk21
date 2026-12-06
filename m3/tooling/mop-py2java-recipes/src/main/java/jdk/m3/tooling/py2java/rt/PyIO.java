// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * CPython file reading: {@code open(path, encoding="utf-8", errors=...)} in text mode (UTF-8 with an error
 * policy, universal newlines) and {@code "rb"}. The decoder is lane P1's {@code PyIO.decode}
 * ({@code jdk.m3.tooling.cpullm.qa.PyIO}, commit {@code 4002138e}; originally lane J3's, CPython-exact:
 * one U+FFFD per maximal invalid subpart for {@code replace}); file reading follows lane J3's {@code PyIO.read}.
 */
public final class PyIO {
    private PyIO() { }

    /** A text file opened for reading: the whole decoded content (files are read eagerly). */
    public static final class TextFile {
        private final String text;
        private boolean consumed;

        TextFile(String text) {
            this.text = text;
        }

        /** @return {@code f.read()} (the rest of the file) */
        public String read() {
            String out = consumed ? "" : text;
            consumed = true;
            return out;
        }

        /** @return {@code f.readlines()} / iteration: lines with their {@code \n} */
        public List<String> lines() {
            List<String> out = new ArrayList<>();
            if (consumed) {
                return out;
            }
            consumed = true;
            int from = 0;
            while (from < text.length()) {
                int nl = text.indexOf('\n', from);
                int end = nl < 0 ? text.length() : nl + 1;
                out.add(text.substring(from, end));
                from = end;
            }
            return out;
        }
    }

    /** @return {@code open(path, encoding=encoding, errors=errors)} in text mode for reading */
    public static TextFile open(String path, String encoding, String errors) {
        String e = encoding == null ? "utf-8" : encoding.toLowerCase(java.util.Locale.ROOT).replace('_', '-');
        if (!"utf-8".equals(e) && !"utf8".equals(e)) {
            return Py.residue("open(encoding=" + encoding + ")");
        }
        String text = decode(readBytes(path), errors == null ? "strict" : errors);
        return new TextFile(text.indexOf('\r') < 0 ? text : text.replace("\r\n", "\n").replace('\r', '\n'));
    }

    /** @return {@code open(path, "rb").read()} */
    public static byte[] readBytes(String path) {
        try {
            return Files.readAllBytes(Path.of(path));
        } catch (NoSuchFileException e) {
            throw PyError.of("FileNotFoundError", "[Errno 2] No such file or directory: " + PyStr.repr(path));
        } catch (IOException e) {
            throw PyError.of("OSError", String.valueOf(e.getMessage()));
        }
    }

    /**
     * CPython's UTF-8 decoder: each maximal invalid subpart (Unicode Table 3-7 ranges) becomes one U+FFFD
     * ({@code replace}), is dropped ({@code ignore}), escapes byte by byte ({@code surrogateescape}) or fails
     * ({@code strict}).
     */
    public static String decode(byte[] bytes, String errors) {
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
            int next = Math.max(i + 1, j - 1);
            switch (errors) {
                case "strict" -> throw PyError.of("UnicodeDecodeError", "'utf-8' codec can't decode byte 0x"
                        + String.format("%02x", lead) + " in position " + i + ": invalid start byte");
                case "replace" -> out.append('�');
                case "surrogateescape" -> {
                    for (int b = i; b < next; b++) {
                        out.append((char) (0xDC00 + (bytes[b] & 0xff)));
                    }
                }
                case "ignore" -> { }
                default -> {
                    return Py.residue("decode errors=" + errors);
                }
            }
            i = next;
        }
        return out.toString();
    }
}
