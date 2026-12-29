// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0
/*
 * @test id=forced
 * @summary Substring and subSequence preserve flat and immutable builder segments
 * @modules java.base/java.lang:+open
 * @run main/othervm M3CompositeBuilderSubstringTest
 * @run main/othervm -XX:-CompactStrings M3CompositeBuilderSubstringTest
 */
/*
 * @test id=admitted
 * @summary Public append and range reads retain M3 builder storage
 * @modules java.base/java.lang:+open
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3CompositeBuilderSubstringTest admitted
 */
import java.lang.reflect.Field;
import java.lang.reflect.Method;

public class M3CompositeBuilderSubstringTest {
    private static final Class<?> ASB = StringBuilder.class.getSuperclass();
    private static final Field LANE;
    private static final Field VALUE;
    private static final Field CODER;
    private static final Method PIECE;
    static {
        try {
            LANE = ASB.getDeclaredField("m3Lane");
            VALUE = ASB.getDeclaredField("value");
            CODER = String.class.getDeclaredField("coder");
            PIECE = ASB.getDeclaredMethod("m3AppendPiece", String.class, int.class, int.class);
            LANE.setAccessible(true);
            VALUE.setAccessible(true);
            CODER.setAccessible(true);
            PIECE.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static String range(CharSequence source, int from, int to, int op) {
        if (source instanceof StringBuilder builder) {
            return switch (op) {
                case 0 -> builder.substring(from, to);
                case 1 -> builder.substring(from);
                default -> builder.subSequence(from, to).toString();
            };
        }
        StringBuffer buffer = (StringBuffer) source;
        return switch (op) {
            case 0 -> buffer.substring(from, to);
            case 1 -> buffer.substring(from);
            default -> buffer.subSequence(from, to).toString();
        };
    }

    private static void append(CharSequence source, char ch) {
        if (source instanceof StringBuilder b) b.append(ch);
        else ((StringBuffer) source).append(ch);
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void invalid(CharSequence source, int a, int b, int op) {
        try {
            range(source, a, b, op);
            throw new AssertionError("invalid range accepted");
        } catch (StringIndexOutOfBoundsException expected) { }
    }

    private static void forced(CharSequence source, boolean wide) throws Exception {
        String piece = wide ? "Z\u0100\ud83d\ude01\ud800XYQ" : "ZabcdefQ";
        String other = wide ? "\udc00xy" : "\u00ffxy";
        append(source, '1');
        PIECE.invoke(source, piece, 1, piece.length() - 1);
        PIECE.invoke(source, piece, 0, 0);
        append(source, '2');
        append(source, '3');
        PIECE.invoke(source, other, 0, other.length());
        PIECE.invoke(source, piece, piece.length() - 3, piece.length() - 1);
        append(source, wide ? '\udfff' : '\u0080');
        String expected = "1" + piece.substring(1, piece.length() - 1) + "23" + other
                + piece.substring(piece.length() - 3, piece.length() - 1)
                + (wide ? '\udfff' : '\u0080');
        Object lane = LANE.get(source);
        Object value = VALUE.get(source);
        for (int op = 0; op < 3; op++) {
            invalid(source, -1, 2, op);
            invalid(source, Integer.MAX_VALUE, 1, op);
            if (op != 1) {
                invalid(source, 2, 1, op);
                invalid(source, 0, Integer.MAX_VALUE, op);
            }
            for (int i = 0; i <= expected.length(); i++) {
                for (int j = op == 1 ? expected.length() : i; j <= expected.length(); j++) {
                    String res = range(source, i, j, op);
                    String ref = new String(expected.toCharArray(), i, j - i);
                    check(res.equals(ref), "UTF-16 content");
                    check(CODER.getByte(res) == CODER.getByte(ref), "compact result coder");
                    if (i == j) check(res == "", "canonical empty string");
                }
            }
        }
        String frozen = range(source, 0, source.length(), 0);
        check(lane != null && LANE.get(source) == lane && VALUE.get(source) == value,
                "range read changed the builder representation");
        if (source instanceof StringBuilder b) b.setCharAt(0, 'x');
        else ((StringBuffer) source).setCharAt(0, 'x');
        check(frozen.equals(expected), "substring retained mutable bytes");
    }

    private static void admitted(CharSequence source) throws Exception {
        char[] chars = new char[384];
        for (int i = 0; i < chars.length; i++) chars[i] = (char) (0x120 + i);
        String owner = new String(chars);
        if (source instanceof StringBuilder b) b.append(owner, 32, 352);
        else ((StringBuffer) source).append(owner, 32, 352);
        Object lane = LANE.get(source);
        check(lane != null, "public append failed to create a lane");
        Field cache = StringBuffer.class.getDeclaredField("toStringCache");
        cache.setAccessible(true);
        Object cached = null;
        if (source instanceof StringBuffer buffer) {
            buffer.toString();
            cached = cache.get(buffer);
            check(cached != null, "StringBuffer cache was not populated");
        }
        String slice = range(source, 3, 13, 0);
        check(slice.equals(new String(chars, 35, 10)), "wrong source offset");
        check(range(source, 0, 0, 1).equals(new String(chars, 32, 320)), "whole piece");
        check(LANE.get(source) == lane, "public substring flattened the lane");
        if (source instanceof StringBuffer) check(cache.get(source) == cached, "cache changed");
    }

    public static void main(String[] args) throws Exception {
        for (boolean buffer : new boolean[]{false, true}) {
            if (args.length != 0) {
                admitted(buffer ? new StringBuffer() : new StringBuilder());
            } else {
                for (boolean wide : new boolean[]{false, true}) {
                    forced(buffer ? new StringBuffer() : new StringBuilder(), wide);
                }
            }
        }
    }
}
