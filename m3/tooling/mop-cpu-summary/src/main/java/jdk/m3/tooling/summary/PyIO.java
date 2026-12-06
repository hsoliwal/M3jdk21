// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.summary;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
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

    /** @return UTF-8 decoded text under the policy */
    public static String decode(byte[] bytes, Errors errors) throws CharacterCodingException {
        CodingErrorAction action = switch (errors) {
            case STRICT -> CodingErrorAction.REPORT;
            case REPLACE -> CodingErrorAction.REPLACE;
            case IGNORE -> CodingErrorAction.IGNORE;
        };
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(action).onUnmappableCharacter(action)
                .replaceWith("�").decode(ByteBuffer.wrap(bytes)).toString();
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
