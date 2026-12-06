// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.next.core;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import jdk.m3.tooling.cpullm.next.summary.PyFloat;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/**
 * Streaming, byte-exact counterpart of CPython {@code json.dumps(value, ensure_ascii=False,
 * sort_keys=True, ...)} for the value model {@link Map} (string keys), {@link List}, {@code Object[]}
 * (a Python tuple), {@link String}, {@link Integer}, {@link Long}, {@link Double}, {@link Boolean} and
 * {@code null}. Output goes straight to UTF-8 bytes, so artifacts larger than a Java string (the tree of
 * a 45k-file repository) can be written and hashed.
 */
public final class JsonOut {
    /** Separator and indentation profile. */
    public enum Style {
        /** {@code separators=(",", ":")}, no indent: {@code cpullm_common.canonical}. */
        CANONICAL(-1, ",", ":"),
        /** {@code indent=2} with {@code (",", ": ")}: {@code atomic_json(pretty=True)} and {@code _emit}. */
        PRETTY(2, ",", ": "),
        /** Default separators {@code (", ", ": ")}, no indent: {@code json.dumps(v, sort_keys=True)}. */
        SPACED(-1, ", ", ": ");

        private final int indent;
        private final String item;
        private final String key;

        Style(int indent, String item, String key) {
            this.indent = indent;
            this.item = item;
            this.key = key;
        }
    }

    private final Style style;
    private final boolean ensureAscii;
    private final Utf8Sink sink;

    private JsonOut(Style style, boolean ensureAscii, Utf8Sink sink) {
        this.style = style;
        this.ensureAscii = ensureAscii;
        this.sink = sink;
    }

    /** @return {@code canonical(value)} */
    public static String canonical(Object value) {
        return new String(bytes(value, Style.CANONICAL), StandardCharsets.UTF_8);
    }

    /** @return the UTF-8 bytes of {@code value} in {@code style} */
    public static byte[] bytes(Object value, Style style) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        write(value, style, false, out);
        return out.toByteArray();
    }

    /** @return {@code json.dumps(value, sort_keys=True)} with {@code ensure_ascii=True} (default spacing) */
    public static String spacedAscii(Object value) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        write(value, Style.SPACED, true, out);
        return out.toString(StandardCharsets.UTF_8);
    }

    /** @return {@code json.dumps(value, sort_keys=True, ensure_ascii=False)} with default spacing */
    public static String spaced(Object value) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        write(value, Style.SPACED, false, out);
        return out.toString(StandardCharsets.UTF_8);
    }

    /** Writes {@code value} to {@code out} (not closed). */
    public static void write(Object value, Style style, boolean ensureAscii, OutputStream out) {
        Utf8Sink sink = new Utf8Sink(out, null);
        new JsonOut(style, ensureAscii, sink).value(value, 0);
        sink.flush();
    }

    /** @return {@code sha_json(value)}: SHA-256 of {@code canonical(value)} without materializing it */
    public static String sha(Object value) {
        MessageDigest digest = Sha.newDigest();
        Utf8Sink sink = new Utf8Sink(null, digest);
        new JsonOut(Style.CANONICAL, false, sink).value(value, 0);
        sink.flush();
        return Sha.hex(digest.digest());
    }

    /** @return SHA-256 of {@code prefix + canonical(value)} */
    public static String shaPrefixed(String prefix, Object value) {
        MessageDigest digest = Sha.newDigest();
        Utf8Sink sink = new Utf8Sink(null, digest);
        sink.text(prefix);
        new JsonOut(Style.CANONICAL, false, sink).value(value, 0);
        sink.flush();
        return Sha.hex(digest.digest());
    }

    private void value(Object v, int depth) {
        if (v == null) {
            sink.ascii("null");
        } else if (v instanceof String s) {
            string(s);
        } else if (v instanceof Boolean b) {
            sink.ascii(b ? "true" : "false");
        } else if (v instanceof Double d) {
            if (!Double.isFinite(d)) {
                throw new IllegalArgumentException("Out of range float values are not JSON compliant");
            }
            sink.ascii(PyFloat.repr(d));
        } else if (v instanceof Integer || v instanceof Long) {
            sink.ascii(v.toString());
        } else if (v instanceof Map<?, ?> map) {
            map(map, depth);
        } else if (v instanceof List<?> list) {
            list(list, depth);
        } else if (v instanceof Object[] tuple) {
            list(java.util.Arrays.asList(tuple), depth);
        } else {
            throw new IllegalArgumentException("not JSON serializable: " + v.getClass());
        }
    }

    private void map(Map<?, ?> map, int depth) {
        if (map.isEmpty()) {
            sink.ascii("{}");
            return;
        }
        List<String> keys = new ArrayList<>(map.size());
        for (Object key : map.keySet()) {
            keys.add((String) key);
        }
        keys.sort(PyText.CODE_POINT_ORDER);
        sink.ascii("{");
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) {
                sink.ascii(style.item);
            }
            newline(depth + 1);
            string(keys.get(i));
            sink.ascii(style.key);
            value(map.get(keys.get(i)), depth + 1);
        }
        newline(depth);
        sink.ascii("}");
    }

    private void list(List<?> list, int depth) {
        if (list.isEmpty()) {
            sink.ascii("[]");
            return;
        }
        sink.ascii("[");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                sink.ascii(style.item);
            }
            newline(depth + 1);
            value(list.get(i), depth + 1);
        }
        newline(depth);
        sink.ascii("]");
    }

    private void newline(int depth) {
        if (style.indent >= 0) {
            sink.ascii("\n");
            for (int i = 0; i < style.indent * depth; i++) {
                sink.ascii(" ");
            }
        }
    }

    private void string(String s) {
        sink.ascii("\"");
        int n = s.length();
        int run = 0;
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            String esc = switch (c) {
                case '"' -> "\\\"";
                case '\\' -> "\\\\";
                case '\n' -> "\\n";
                case '\r' -> "\\r";
                case '\t' -> "\\t";
                case '\b' -> "\\b";
                case '\f' -> "\\f";
                default -> c < 0x20 || ensureAscii && c > 0x7e ? String.format("\\u%04x", (int) c) : null;
            };
            if (esc != null) {
                sink.text(s, run, i);
                sink.ascii(esc);
                run = i + 1;
            }
        }
        sink.text(s, run, n);
        sink.ascii("\"");
    }

    /** UTF-8 encoder writing to an output stream and/or a digest through one buffer. */
    static final class Utf8Sink {
        private final OutputStream out;
        private final MessageDigest digest;
        private final byte[] buf = new byte[1 << 16];
        private int len;

        Utf8Sink(OutputStream out, MessageDigest digest) {
            this.out = out;
            this.digest = digest;
        }

        void ascii(String s) {
            for (int i = 0; i < s.length(); i++) {
                put((byte) s.charAt(i));
            }
        }

        void text(String s) {
            text(s, 0, s.length());
        }

        void text(String s, int from, int to) {
            for (int i = from; i < to; i++) {
                char c = s.charAt(i);
                if (c < 0x80) {
                    put((byte) c);
                } else if (c < 0x800) {
                    put((byte) (0xc0 | c >> 6));
                    put((byte) (0x80 | c & 0x3f));
                } else if (Character.isHighSurrogate(c) && i + 1 < to && Character.isLowSurrogate(s.charAt(i + 1))) {
                    int cp = Character.toCodePoint(c, s.charAt(++i));
                    put((byte) (0xf0 | cp >> 18));
                    put((byte) (0x80 | cp >> 12 & 0x3f));
                    put((byte) (0x80 | cp >> 6 & 0x3f));
                    put((byte) (0x80 | cp & 0x3f));
                } else if (Character.isSurrogate(c)) {
                    throw new IllegalArgumentException("surrogates not allowed");
                } else {
                    put((byte) (0xe0 | c >> 12));
                    put((byte) (0x80 | c >> 6 & 0x3f));
                    put((byte) (0x80 | c & 0x3f));
                }
            }
        }

        private void put(byte b) {
            if (len == buf.length) {
                flush();
            }
            buf[len++] = b;
        }

        void flush() {
            if (len == 0) {
                return;
            }
            if (digest != null) {
                digest.update(buf, 0, len);
            }
            if (out != null) {
                try {
                    out.write(buf, 0, len);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            len = 0;
        }
    }
}
