// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Python {@code bytes} as {@code byte[]}: {@code repr}, {@code decode}, concatenation, {@code struct.pack}. */
public final class PyBytes {
    private PyBytes() { }

    /** @return {@code repr(b)} */
    public static String repr(byte[] b) {
        boolean sq = false;
        boolean dq = false;
        for (byte x : b) {
            sq |= x == '\'';
            dq |= x == '"';
        }
        char q = sq && !dq ? '"' : '\'';
        StringBuilder out = new StringBuilder("b").append(q);
        for (byte x : b) {
            int c = x & 0xff;
            if (c == q || c == '\\') {
                out.append('\\').append((char) c);
            } else if (c == '\t') {
                out.append("\\t");
            } else if (c == '\n') {
                out.append("\\n");
            } else if (c == '\r') {
                out.append("\\r");
            } else if (c < 0x20 || c >= 0x7f) {
                out.append(String.format("\\x%02x", c));
            } else {
                out.append((char) c);
            }
        }
        return out.append(q).toString();
    }

    /** @return {@code b[start:stop]} (Python clamping; omitted bounds as Long.MIN_VALUE / Long.MAX_VALUE) */
    public static byte[] slice(byte[] b, long start, long stop) {
        int lo = PyColl.sliceIndex(start, b.length, 0);
        int hi = PyColl.sliceIndex(stop, b.length, b.length);
        return hi <= lo ? new byte[0] : java.util.Arrays.copyOfRange(b, lo, hi);
    }

    /** @return {@code a + b} */
    public static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    /** @return {@code b.decode("utf-8")} (strict) */
    public static String decode(byte[] b) {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString();
        } catch (java.nio.charset.CharacterCodingException e) {
            throw PyError.of("UnicodeDecodeError", "'utf-8' codec can't decode bytes");
        }
    }

    /** @return {@code struct.pack(fmt, value)} for one integer field ({@code <Q <q <I <i >Q >I ...}) */
    public static byte[] pack(String fmt, long value) {
        if (fmt.length() != 2) {
            return Py.residue("struct.pack format " + fmt);
        }
        ByteOrder order = switch (fmt.charAt(0)) {
            case '<' -> ByteOrder.LITTLE_ENDIAN;
            case '>', '!' -> ByteOrder.BIG_ENDIAN;
            default -> null;
        };
        if (order == null) {
            return Py.residue("struct.pack native alignment " + fmt);
        }
        char code = fmt.charAt(1);
        int size = switch (code) {
            case 'Q', 'q' -> 8;
            case 'I', 'i', 'L', 'l' -> 4;
            case 'H', 'h' -> 2;
            case 'B', 'b' -> 1;
            default -> 0;
        };
        if (size == 0) {
            return Py.residue("struct.pack code " + code);
        }
        boolean unsigned = Character.isUpperCase(code);
        if (size < 8) {
            long lo = unsigned ? 0 : -(1L << (size * 8 - 1));
            long hi = unsigned ? (1L << (size * 8)) - 1 : (1L << (size * 8 - 1)) - 1;
            if (value < lo || value > hi) {
                throw PyError.of("struct.error", "argument out of range");
            }
        } else if (unsigned && value < 0) {
            throw PyError.of("struct.error", "argument out of range");
        }
        ByteBuffer buf = ByteBuffer.allocate(8).order(order);
        buf.putLong(order == ByteOrder.LITTLE_ENDIAN ? value : value << (64 - size * 8));
        byte[] all = buf.array();
        byte[] out = new byte[size];
        System.arraycopy(all, 0, out, 0, size);
        return out;
    }
}
