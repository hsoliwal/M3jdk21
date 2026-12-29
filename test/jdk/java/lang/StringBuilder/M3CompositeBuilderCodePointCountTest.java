// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0
/*
 * @test id=forcedPieces
 * @summary Counting Unicode code points in a builder range preserves its pieces and flat buffer
 * @modules java.base/java.lang:+open
 * @run main/othervm M3CompositeBuilderCodePointCountTest
 * @run main/othervm -XX:-CompactStrings M3CompositeBuilderCodePointCountTest
 */
/*
 * @test id=publicAppend
 * @summary Count code points after a public append lifts an admitted String into a piece
 * @modules java.base/java.lang:+open
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage M3CompositeBuilderCodePointCountTest publicAppend
 */

import java.lang.reflect.Field;
import java.lang.reflect.Method;

public class M3CompositeBuilderCodePointCountTest {
    private static final char HIGH = '\ud83d';
    private static final char LOW = '\ude00';

    private static final Class<?> OWNER = StringBuilder.class.getSuperclass();
    private static final Field LANE;
    private static final Field VALUE;
    private static final Method APPEND_PIECE;

    static {
        try {
            LANE = OWNER.getDeclaredField("m3Lane");
            VALUE = OWNER.getDeclaredField("value");
            APPEND_PIECE = OWNER.getDeclaredMethod("m3AppendPiece", String.class, int.class, int.class);
            LANE.setAccessible(true);
            VALUE.setAccessible(true);
            APPEND_PIECE.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static final class Fixture {
        final CharSequence target;
        final StringBuilder expected = new StringBuilder();

        Fixture(boolean buffer) {
            target = buffer ? new StringBuffer() : new StringBuilder();
        }

        void flat(char... units) {
            if (target instanceof StringBuilder b) b.append(units);
            else ((StringBuffer) target).append(units);
            expected.append(units);
        }

        void piece(String source, int from, int to) throws ReflectiveOperationException {
            APPEND_PIECE.invoke(target, source, from, to);
            expected.append(source.toCharArray(), from, to - from);
        }

        int count(int start, int end) {
            return target instanceof StringBuilder b ? b.codePointCount(start, end)
                    : ((StringBuffer) target).codePointCount(start, end);
        }

        void set(int index, char ch) {
            if (target instanceof StringBuilder b) b.setCharAt(index, ch);
            else ((StringBuffer) target).setCharAt(index, ch);
            expected.setCharAt(index, ch);
        }
    }

    private static void verify(Fixture f, boolean composite, boolean exhaustive)
            throws ReflectiveOperationException {
        char[] units = new char[f.expected.length()];
        f.expected.getChars(0, units.length, units, 0);
        Object lane = LANE.get(f.target);
        Object backing = VALUE.get(f.target);
        if ((lane != null) != composite || f.target.length() != units.length) {
            throw new AssertionError("Incorrect fixture representation or length");
        }

        int n = units.length;
        int[][] invalid = {{-1, 0}, {0, n + 1}, {n + 1, n}, {1, 0},
                {Integer.MIN_VALUE, Integer.MAX_VALUE}, {0, Integer.MIN_VALUE}};
        for (int[] range : invalid) {
            int start = range[0];
            int end = range[1];
            IndexOutOfBoundsException expected;
            try {
                f.expected.codePointCount(start, end);
                throw new AssertionError("Invalid reference range accepted");
            } catch (IndexOutOfBoundsException e) {
                expected = e;
            }
            try {
                f.count(start, end);
                throw new AssertionError("Invalid target range accepted");
            } catch (IndexOutOfBoundsException e) {
                if (e.getClass() != expected.getClass()
                        || !java.util.Objects.equals(e.getMessage(), expected.getMessage())) {
                    throw new AssertionError("Range exception differs from flat builder", e);
                }
            }
        }
        if (LANE.get(f.target) != lane || VALUE.get(f.target) != backing) {
            throw new AssertionError("Invalid range changed builder storage");
        }
        for (int start = 0; start <= n; start++) {
            if (exhaustive) {
                for (int end = start; end <= n; end++) checkRange(f, units, start, end);
            } else {
                checkRange(f, units, start, start);
                checkRange(f, units, start, Math.min(n, start + 3));
                checkRange(f, units, start, n);
            }
        }
        if (LANE.get(f.target) != lane || VALUE.get(f.target) != backing) {
            throw new AssertionError("Valid range changed builder storage");
        }
        for (int i = 0; i < n; i++) {
            if (f.target.charAt(i) != units[i]) {
                throw new AssertionError("Counting changed the UTF-16 unit at " + i);
            }
        }
    }

    private static void checkRange(Fixture f, char[] units, int start, int end) {
        int wanted = Character.codePointCount(units, start, end - start);
        int actual = f.count(start, end);
        if (actual != wanted) {
            throw new AssertionError(f.target.getClass().getName() + " [" + start + ", " + end
                    + ") expected " + wanted + ", got " + actual);
        }
    }

    private static void seams(boolean buffer) throws ReflectiveOperationException {
        Fixture f = new Fixture(buffer);
        verify(f, false, true);
        f.piece("", 0, 0);
        f.piece("empty", 1, 1);
        verify(f, true, true);
        f.flat('x', '\u00ff');
        f.piece("ignored", 2, 2);
        f.piece("*\u0000\u00e9!", 1, 3);
        f.flat('y');
        verify(f, true, true);

        // Pair across flat/piece, piece/piece and piece/flat. Include consecutive highs,
        // lone lows, an empty piece between halves, a pair inside a piece and slice guards.
        f.flat(HIGH, HIGH);
        f.piece("!\ude00\ude00\ud83d?", 1, 4);
        f.piece("", 0, 0);
        f.piece("!\ude00\ud83d\ude00\ud83d?", 1, 5);
        f.flat(LOW, HIGH, 'z', LOW);
        verify(f, true, true);

        // Only the immutable piece requires UTF-16 coding in this fixture.
        Fixture widePiece = new Fixture(buffer);
        widePiece.flat('a');
        widePiece.piece("!\ud83d\ud83d\ude00?", 1, 4);
        widePiece.flat('b');
        verify(widePiece, true, true);

        // Only the mutable flat buffer requires UTF-16 coding in this fixture.
        Fixture wideFlat = new Fixture(buffer);
        wideFlat.flat(HIGH, LOW);
        wideFlat.piece("abc", 0, 3);
        wideFlat.flat(HIGH);
        verify(wideFlat, true, true);
        wideFlat.flat(LOW);
        verify(wideFlat, true, true);
        wideFlat.set(0, 'a');
        verify(wideFlat, LANE.get(wideFlat.target) != null, true);
    }

    private static void publicAppend(boolean buffer) throws ReflectiveOperationException {
        Fixture f = new Fixture(buffer);
        char[] units = new char[1024];
        for (int i = 0; i < units.length; i++) units[i] = (char) ('a' + i % 26);
        String source = new String(units);
        f.flat('x');
        if (f.target instanceof StringBuilder b) b.append(source);
        else ((StringBuffer) f.target).append(source);
        f.expected.append(units);
        f.flat(HIGH, LOW);
        verify(f, true, false);
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        for (boolean buffer : new boolean[] {false, true}) {
            seams(buffer);
            if (args.length != 0) publicAppend(buffer);
        }
    }
}
