// SPDX-License-Identifier: Apache-2.0
// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
/*
 * @test id=flat
 * @summary Code point offsets agree with a UTF-16 array for both public builder types
 * @modules java.base/java.lang:+open
 * @run main/othervm M3CompositeBuilderCodePointOffsetTest flat
 * @run main/othervm -XX:-CompactStrings M3CompositeBuilderCodePointOffsetTest flat
 */
/*
 * @test id=pieces
 * @summary Crossing builder piece boundaries preserves surrogate pairs and existing storage
 * @modules java.base/java.lang:+open
 * @run main/othervm M3CompositeBuilderCodePointOffsetTest forced
 * @run main/othervm -XX:-CompactStrings M3CompositeBuilderCodePointOffsetTest forced
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *                   M3CompositeBuilderCodePointOffsetTest public
 */

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;

public class M3CompositeBuilderCodePointOffsetTest {
    private static int checks;

    private static Field field(String name) throws ReflectiveOperationException {
        Field f = StringBuilder.class.getSuperclass().getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static final class Sample {
        final CharSequence source;
        final String mode;
        final Method push;
        char[] units = new char[0];

        Sample(boolean buffer, String mode) throws ReflectiveOperationException {
            source = buffer ? new StringBuffer(8) : new StringBuilder(8);
            this.mode = mode;
            if ("forced".equals(mode)) {
                push = StringBuilder.class.getSuperclass()
                        .getDeclaredMethod("m3AppendPiece", String.class, int.class, int.class);
                push.setAccessible(true);
            } else {
                push = null;
            }
        }

        void append(char[] data, int start, int end, boolean piece)
                throws ReflectiveOperationException {
            int n = end - start;
            if (piece && !"flat".equals(mode)) {
                String owner = new String(data);
                if (push != null) push.invoke(source, owner, start, end);
                else if (source instanceof StringBuilder b) b.append(owner, start, end);
                else ((StringBuffer) source).append(owner, start, end);
            } else if (source instanceof StringBuilder b) {
                b.append(data, start, n);
            } else {
                ((StringBuffer) source).append(data, start, n);
            }
            int begin = units.length;
            units = Arrays.copyOf(units, begin + n);
            System.arraycopy(data, start, units, begin, n);
        }

        void populate(boolean wideFlat, boolean widePiece) throws ReflectiveOperationException {
            char[] data = new char[96];
            Arrays.fill(data, '\u00ff');
            char[] prefix = {'p', wideFlat ? '\udbff' : 'x'};
            char[] gap = {wideFlat ? '\udc00' : 'y', wideFlat ? '\ud800' : 'z'};
            if (widePiece) {
                // Both ends of every span can pair across the next flat chunk or piece.
                data[3] = '\udc00';
                data[17] = '\ud800';
                data[18] = '\udfff';
                data[21] = '\udfff';
                data[31] = '\ud800';
                data[66] = '\ud800';
                data[67] = '\udc00'; // Outside the slice; keep its preceding high surrogate.
            }
            append(prefix, 0, 2, false);
            append(data, 3, 67, true);
            if (push != null) append(data, 7, 7, true);
            append(data, 3, 67, true);
            append(gap, 0, gap.length, false);
            append(data, 3, 67, true);
            append(gap, 0, gap.length, false);
        }

        void check(int start, int offset) {
            int expected;
            try {
                expected = Character.offsetByCodePoints(units, 0, units.length, start, offset);
            } catch (IndexOutOfBoundsException invalid) {
                expected = -1;
            }
            int actual;
            try {
                actual = source instanceof StringBuilder b ? b.offsetByCodePoints(start, offset)
                        : ((StringBuffer) source).offsetByCodePoints(start, offset);
            } catch (IndexOutOfBoundsException invalid) {
                if (invalid.getClass() != IndexOutOfBoundsException.class) {
                    throw new AssertionError("different exception class", invalid);
                }
                actual = -1;
                if (expected >= 0) throw new AssertionError("valid offset rejected", invalid);
                checks++;
                return;
            }
            if (expected < 0 || actual != expected) {
                throw new AssertionError("index=" + start + " offset=" + offset
                        + " expected=" + expected + " actual=" + actual);
            }
            checks++;
        }

        void verify(boolean admitted) throws ReflectiveOperationException {
            int len = units.length;
            Field lane = "flat".equals(mode) ? null : field("m3Lane");
            Object pieces = lane == null ? null : lane.get(source);
            if ((pieces != null) != admitted) throw new AssertionError("fixture admission " + mode);
            Field value = field("value");
            Field count = field("count");
            byte[] flat = (byte[]) value.get(source);
            byte[] before = flat.clone();
            int flatCount = count.getInt(source);
            for (int i = 0; i <= len; i++) {
                int left = Character.codePointCount(units, 0, i);
                int right = Character.codePointCount(units, i, len - i);
                for (int d : new int[]{0, 1, -1, 2, -2, -left, right, -left - 1, right + 1}) {
                    check(i, d);
                }
            }
            for (int i : new int[]{Integer.MIN_VALUE, -1, 0, len / 2, len, len + 1,
                    Integer.MAX_VALUE}) {
                check(i, 0);
                check(i, Integer.MIN_VALUE);
                check(i, Integer.MAX_VALUE);
            }
            if ((lane != null && lane.get(source) != pieces) || value.get(source) != flat
                    || count.getInt(source) != flatCount || source.length() != len
                    || !Arrays.equals(before, flat)) {
                throw new AssertionError("offsetByCodePoints changed builder storage");
            }
        }
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        String mode = args[0];
        for (boolean buffer : new boolean[]{false, true}) {
            Sample empty = new Sample(buffer, mode);
            empty.verify(false);
            if (empty.push != null) {
                empty.append(new char[]{'q'}, 1, 1, true);
                empty.verify(true);
            }
            for (boolean wideFlat : new boolean[]{false, true}) {
                for (boolean widePiece : new boolean[]{false, true}) {
                    Sample sample = new Sample(buffer, mode);
                    sample.populate(wideFlat, widePiece);
                    sample.verify(!"flat".equals(mode));
                }
            }
        }
        System.out.println("offsetByCodePoints " + mode + " passed " + checks + " comparisons");
    }
}
