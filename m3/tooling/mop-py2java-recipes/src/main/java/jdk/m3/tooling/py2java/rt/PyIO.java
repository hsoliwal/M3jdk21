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

    /** A binary file opened for reading ({@code open(p, "rb")}): sequential {@code read(n)}. */
    public static final class BinaryFile {
        private final java.io.InputStream in;

        BinaryFile(java.io.InputStream in) {
            this.in = in;
        }

        /** @return {@code f.read(n)} ({@code n < 0}: the rest) */
        public byte[] read(long n) {
            try {
                return n < 0 ? in.readAllBytes() : in.readNBytes((int) Math.min(n, Integer.MAX_VALUE - 8));
            } catch (IOException e) {
                throw PyError.of("OSError", String.valueOf(e.getMessage()));
            }
        }
    }

    /** @return {@code open(path, "rb")} */
    public static BinaryFile openBinary(String path) {
        try {
            return new BinaryFile(new java.io.BufferedInputStream(Files.newInputStream(Path.of(path)), 1 << 20));
        } catch (NoSuchFileException e) {
            throw PyError.of("FileNotFoundError", "[Errno 2] No such file or directory: " + PyStr.repr(path));
        } catch (IOException e) {
            throw PyError.of("OSError", String.valueOf(e.getMessage()));
        }
    }

    /** @return {@code Path(p).stat().st_size} */
    public static long size(String p) {
        try {
            return Files.size(Path.of(p));
        } catch (NoSuchFileException e) {
            throw PyError.of("FileNotFoundError", "[WinError 2] The system cannot find the file specified: "
                    + PyStr.repr(p));
        } catch (IOException e) {
            throw PyError.of("OSError", String.valueOf(e.getMessage()));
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

    private static final boolean WINDOWS = System.getProperty("os.name", "").startsWith("Windows");

    /** @return {@code str(pathlib.Path(p))}: the platform's normalized path text (Windows separators) */
    public static String path(String p) {
        if (p.isEmpty()) {
            return ".";
        }
        String s = WINDOWS ? p.replace('/', '\\') : p;
        String sep = WINDOWS ? "\\" : "/";
        String lead = s.startsWith(sep + sep) && WINDOWS ? sep + sep : s.startsWith(sep) ? sep : "";
        String[] parts = s.substring(lead.length()).split(java.util.regex.Pattern.quote(sep));
        List<String> keep = new ArrayList<>();
        for (String part : parts) {
            if (!part.isEmpty() && !part.equals(".")) {
                keep.add(part);
            }
        }
        String body = String.join(sep, keep);
        return lead.isEmpty() && body.isEmpty() ? "." : lead + body;
    }

    /** @return {@code Path(p).name} */
    public static String name(String p) {
        int i = Math.max(p.lastIndexOf('/'), p.lastIndexOf('\\'));
        return p.substring(i + 1);
    }

    /** @return {@code Path(p).suffix} */
    public static String suffix(String p) {
        String n = name(p);
        int dot = n.lastIndexOf('.');
        return dot <= 0 || dot == n.length() - 1 ? "" : n.substring(dot);
    }

    /** @return {@code Path(p).stem} */
    public static String stem(String p) {
        String n = name(p);
        return n.substring(0, n.length() - suffix(p).length());
    }

    /** @return {@code Path(p).exists()} */
    public static boolean exists(String p) {
        return Files.exists(Path.of(p));
    }

    /** @return {@code Path(p).is_file()} */
    public static boolean isFile(String p) {
        return Files.isRegularFile(Path.of(p));
    }

    /** @return {@code Path(p).is_dir()} */
    public static boolean isDir(String p) {
        return Files.isDirectory(Path.of(p));
    }

    /** @return {@code Path(p).is_symlink()} */
    public static boolean isSymlink(String p) {
        return Files.isSymbolicLink(Path.of(p));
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
