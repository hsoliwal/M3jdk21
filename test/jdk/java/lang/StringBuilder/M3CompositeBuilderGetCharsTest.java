// SPDX-License-Identifier: Apache-2.0
// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
/*
 * @test id=flat
 * @summary Builder and buffer getChars copy exactly the requested UTF-16 range
 * @modules java.base/java.lang:+open
 * @run main/othervm M3CompositeBuilderGetCharsTest flat
 * @run main/othervm -XX:-CompactStrings M3CompositeBuilderGetCharsTest flat
 */
/*
 * @test id=pieces
 * @summary Valid and invalid getChars calls preserve the composite builder's backing
 * @modules java.base/java.lang:+open
 * @run main/othervm M3CompositeBuilderGetCharsTest forced
 * @run main/othervm -XX:-CompactStrings M3CompositeBuilderGetCharsTest forced
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3CompositeBuilderGetCharsTest public
 */

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Random;

public class M3CompositeBuilderGetCharsTest {
    private enum Mode { FLAT, FORCED, PUBLIC }
    private static int calls;

    // The public entry points lack a common type exposing getChars.
    private static void copy(CharSequence source, int start, int end, char[] target, int offset) {
        if (source instanceof StringBuilder builder) builder.getChars(start, end, target, offset);
        else ((StringBuffer) source).getChars(start, end, target, offset);
    }

    private static int capacity(CharSequence source) {
        return source instanceof StringBuilder builder
                ? builder.capacity() : ((StringBuffer) source).capacity();
    }

    private static Field field(String name) throws ReflectiveOperationException {
        Field result = Class.forName("java.lang.AbstractStringBuilder").getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }

    private static final class Fixture {
        final Mode mode;
        final CharSequence builder;
        final Method appendPiece;
        char[] expected = new char[0];

        Fixture(Mode mode, boolean buffer) throws ReflectiveOperationException {
            this.mode = mode;
            builder = buffer ? new StringBuffer() : new StringBuilder();
            if (mode == Mode.FORCED) {
                appendPiece = Class.forName("java.lang.AbstractStringBuilder")
                        .getDeclaredMethod("m3AppendPiece", String.class, int.class, int.class);
                appendPiece.setAccessible(true);
            } else {
                appendPiece = null;
            }
        }

        void append(char[] input, int start, int end, boolean piece)
                throws ReflectiveOperationException {
            if (!piece || mode == Mode.FLAT) {
                if (builder instanceof StringBuilder b) b.append(input, start, end - start);
                else ((StringBuffer) builder).append(input, start, end - start);
            } else {
                String owner = new String(input);
                if (mode == Mode.FORCED) appendPiece.invoke(builder, owner, start, end);
                else if (builder instanceof StringBuilder b) b.append(owner, start, end);
                else ((StringBuffer) builder).append(owner, start, end);
            }
            int oldLength = expected.length;
            expected = Arrays.copyOf(expected, oldLength + end - start);
            System.arraycopy(input, start, expected, oldLength, end - start);
        }

        void populate(boolean wideFlat, boolean widePiece) throws ReflectiveOperationException {
            char[] data = new char[128];
            for (int i = 0; i < data.length; i++) data[i] = (char) (17 * i % 256);
            if (widePiece) {
                data[4] = '\udc00';
                data[44] = '\u20ac';
                data[67] = '\ud800';
                data[73] = '\ud83d';
                data[74] = '\ude00';
            }
            // Consecutive empty pieces exercise duplicate logical ends, including at the start.
            if (mode == Mode.FORCED) {
                append(data, 9, 9, true);
                append(data, 3, 3, true);
            }
            char[] prefix = {'x', '\0', wideFlat ? '\ud800' : '\u00ff'};
            append(prefix, 0, prefix.length, false);
            append(data, 4, 68, true);
            append(data, 31, 111, true);
            char[] middle = {wideFlat ? '\udc00' : '\u00b5', 'm'};
            append(middle, 0, middle.length, false);
            if (mode == Mode.FORCED) append(data, 64, 64, true);
            append(data, 2, 99, true);
            if (mode == Mode.FORCED) append(data, 7, 7, true);
            char[] tail = {'t', wideFlat ? '\udc01' : '\u00fe', 'z'};
            append(tail, 0, tail.length, false);
        }

        void valid(int start, int end, int offset, int suffix) {
            char[] result = new char[offset + end - start + suffix];
            Arrays.fill(result, '\ua55a');
            char[] wanted = result.clone();
            System.arraycopy(expected, start, wanted, offset, end - start);
            copy(builder, start, end, result, offset);
            if (!Arrays.equals(wanted, result)) {
                throw new AssertionError("wrong destination for " + mode + " [" + start
                        + ", " + end + ") at " + offset);
            }
            calls++;
        }

        void invalid(int start, int end, char[] out, int offset, Class<?> kind) {
            char[] before = out == null ? null : out.clone();
            try {
                copy(builder, start, end, out, offset);
                throw new AssertionError("getChars accepted invalid range");
            } catch (RuntimeException ex) {
                if (ex.getClass() != kind) {
                    throw new AssertionError("expected " + kind.getName(), ex);
                }
            }
            if (!Arrays.equals(before, out)) throw new AssertionError("partial write on exception");
            calls++;
        }

        void verify(boolean expectPieces) throws ReflectiveOperationException {
            Field value = field("value");
            Field count = field("count");
            Field lane = mode == Mode.FLAT ? null : field("m3Lane");
            Object originalLane = lane == null ? null : lane.get(builder);
            if ((originalLane != null) != expectPieces) {
                throw new AssertionError("unexpected piece admission in " + mode);
            }
            byte[] originalValue = (byte[]) value.get(builder);
            byte[] initialBytes = originalValue.clone();
            int originalCount = count.getInt(builder);
            int originalCapacity = capacity(builder);
            int n = expected.length;
            if (builder.length() != n) throw new AssertionError("fixture length");

            char[] out = {'u', 'v'};
            invalid(-1, 0, null, -1, StringIndexOutOfBoundsException.class);
            invalid(1, 0, out, -1, StringIndexOutOfBoundsException.class);
            invalid(0, n + 1, null, Integer.MAX_VALUE, StringIndexOutOfBoundsException.class);
            invalid(0, 0, null, -1, NullPointerException.class);
            invalid(0, 0, out, -1, IndexOutOfBoundsException.class);
            invalid(n, n, out, 3, IndexOutOfBoundsException.class);
            if (n > 0) {
                invalid(0, 1, out, out.length, IndexOutOfBoundsException.class);
                invalid(n - 1, n, out, Integer.MAX_VALUE, IndexOutOfBoundsException.class);
            }
            valid(0, n, 0, 0);
            for (int i = 0; i <= n; i++) {
                valid(i, i, 2, 0);
                if (i < n) valid(i, i + 1, 1, 1);
                if (i + 2 <= n) valid(i, i + 2, 0, 3);
            }
            Random random = new Random(89021);
            for (int i = 0; i < 256; i++) {
                int start = random.nextInt(n + 1);
                valid(start, start + random.nextInt(n - start + 1), i % 3, i % 5);
            }
            if ((lane != null && lane.get(builder) != originalLane)
                    || value.get(builder) != originalValue
                    || !Arrays.equals(originalValue, initialBytes)
                    || count.getInt(builder) != originalCount
                    || capacity(builder) != originalCapacity || builder.length() != n) {
                throw new AssertionError("getChars changed the builder's storage in " + mode);
            }
        }
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        Mode mode = Mode.valueOf(args[0].toUpperCase(java.util.Locale.ROOT));
        for (boolean buffer : new boolean[]{false, true}) {
            Fixture empty = new Fixture(mode, buffer);
            empty.verify(false);
            if (mode == Mode.FORCED) {
                empty.append(new char[]{'x'}, 1, 1, true);
                empty.verify(true);
            }
            for (boolean wideFlat : new boolean[]{false, true}) {
                for (boolean widePiece : new boolean[]{false, true}) {
                    Fixture fixture = new Fixture(mode, buffer);
                    fixture.populate(wideFlat, widePiece);
                    fixture.verify(mode != Mode.FLAT);
                }
            }
        }
        System.out.println("getChars " + mode + " passed " + calls + " calls");
    }
}
