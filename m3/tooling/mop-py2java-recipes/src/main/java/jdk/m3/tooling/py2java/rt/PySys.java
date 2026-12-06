// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * {@code sys} and {@code print} as CPython 3.15 behaves in UTF-8 mode on this platform: stdin is
 * decoded as UTF-8 with {@code surrogateescape} and universal newlines; stdout encodes UTF-8 with
 * {@code surrogateescape} (or {@code strict} after {@code reconfigure(encoding=...)}) and writes
 * {@code \n} as the platform line separator.
 */
public final class PySys {
    private static List<String> argv = List.of("");
    private static boolean stdoutStrict;

    private PySys() { }

    /** Binds {@code sys.argv}: {@code [script, args...]}. */
    public static void init(String script, String[] args) {
        List<String> a = new ArrayList<>();
        a.add(script);
        Collections.addAll(a, args);
        argv = a;
    }

    /** @return {@code sys.argv} */
    public static List<String> argv() {
        return argv;
    }

    /** {@code sys.exit(code)}: flushes stdout and terminates. */
    public static void exit(long code) {
        System.out.flush();
        System.exit((int) code);
    }

    /** {@code sys.exit(message)}: a non-int status prints the message to stderr and exits with 1. */
    public static void exitWith(String message) {
        throw PyError.of("SystemExit", message);
    }

    /** {@code sys.stdout.reconfigure(encoding=...)}: errors become strict. */
    public static void stdoutReconfigure(String encoding) {
        String e = encoding.toLowerCase(Locale.ROOT).replace('_', '-');
        if (!"utf-8".equals(e) && !"utf8".equals(e)) {
            Py.residue("sys.stdout.reconfigure(encoding=" + encoding + ")");
        }
        stdoutStrict = true;
    }

    /** @return {@code sys.stdin.read()} */
    public static String stdinRead() {
        try {
            byte[] raw = System.in.readAllBytes();
            String text = decodeSurrogateEscape(raw);
            return text.indexOf('\r') < 0 ? text : text.replace("\r\n", "\n").replace('\r', '\n');
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** CPython's UTF-8 decoder with {@code surrogateescape}: each byte of an invalid sequence -> U+DC80.. */
    static String decodeSurrogateEscape(byte[] bytes) {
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
            int end = Math.max(i + 1, j - 1);
            for (int b = i; b < end; b++) {
                out.append((char) (0xDC00 + (bytes[b] & 0xff)));
            }
            i = end;
        }
        return out.toString();
    }

    /** {@code print(text)}. */
    public static void print(String text) {
        print(System.out, text);
    }

    /** {@code print(text, end=end)}. */
    public static void print(String text, String end) {
        print(System.out, text, end);
    }

    /** {@code sys.stdout.write(text)}: returns the number of code points written. */
    public static long write(String text) {
        print(System.out, text, "");
        return PyStr.len(text);
    }

    /** {@code sys.stderr.write(text)}. */
    public static long writeErr(String text) {
        print(System.err, text, "");
        return PyStr.len(text);
    }

    /** {@code print(text, file=stream)}: encodes first, so nothing is written when encoding fails. */
    public static void print(PrintStream stream, String text) {
        print(stream, text, "\n");
    }

    /** {@code print(text, end=end, file=stream)}. */
    public static void print(PrintStream stream, String text, String end) {
        String body = text + end;
        String sep = System.lineSeparator();
        byte[] bytes = encode("\n".equals(sep) ? body : body.replace("\n", sep));
        stream.write(bytes, 0, bytes.length);
        stream.flush();
    }

    private static byte[] encode(String s) {
        StringBuilder clean = new StringBuilder(s.length());
        List<Integer> escapes = new ArrayList<>();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean lone = Character.isSurrogate(c) && !(Character.isHighSurrogate(c) && i + 1 < s.length()
                    && Character.isLowSurrogate(s.charAt(i + 1)));
            if (lone && Character.isLowSurrogate(c) && i > 0 && Character.isHighSurrogate(s.charAt(i - 1))) {
                lone = false;
            }
            if (lone && (stdoutStrict || c < 0xDC80 || c > 0xDCFF)) {
                throw PyError.of("UnicodeEncodeError", "'utf-8' codec can't encode character: surrogates not allowed");
            }
            if (lone) {
                escapes.add(clean.length());
                clean.append('\u0000');
            } else {
                clean.append(c);
            }
        }
        if (escapes.isEmpty()) {
            return strict(clean.toString());
        }
        return Py.residue("stdout surrogateescape output");
    }

    private static byte[] strict(String s) {
        try {
            ByteBuffer buf = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .encode(CharBuffer.wrap(s));
            byte[] out = new byte[buf.remaining()];
            buf.get(out);
            return out;
        } catch (CharacterCodingException e) {
            throw PyError.of("UnicodeEncodeError", "'utf-8' codec can't encode");
        }
    }
}
