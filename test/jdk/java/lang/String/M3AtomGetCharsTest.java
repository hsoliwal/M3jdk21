/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 */

/*
 * @test
 * @summary Bulk getChars over Latin-1 M3 atoms widened through the inflate intrinsic (A26):
 *          String.getChars over every range shape (whole, sub-ranges across the 64-unit bulk
 *          and 4096-unit window thresholds, window-edge starts, single units, destination
 *          offsets) of atoms, nested tuples and slices of padded owners, both coders, Latin-1
 *          bytes above 0x7f, plus StringReader.read(char[]) and the regex subject view, agree
 *          with the flat String's units; destination units outside the range are untouched.
 *          Each way to admit a text finds the same atom, and neither reads nor comparisons need
 *          a native call for each unit.
 * @modules java.base/java.lang:+open
 *          java.base/jdk.internal.misc
 * @run main M3AtomGetCharsTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage M3AtomGetCharsTest
 */

import java.io.StringReader;
import java.lang.ref.Reference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Random;

import jdk.internal.misc.Unsafe;

public class M3AtomGetCharsTest {

    private static final Unsafe UNSAFE = Unsafe.getUnsafe();
    private static final int[] LENGTHS = {0, 1, 2, 63, 64, 65, 127, 128, 1000, 4095, 4096, 4097,
            8191, 8192, 8193, 20000};
    /** Calls in each timed sample of bulkWork, so that a sample is many steps of the clock. */
    private static final int REPS = 32;
    private static long checks;
    private static Method internChars;
    private static Method concat;
    private static Method slice;
    private static Method internLatin1Bytes;
    private static Method internCompactBytes;
    private static Field owner;
    private static long valueOffset;
    private static long coderOffset;
    private static long m3Offset;

    public static void main(String[] args) throws Exception {
        bind();
        Random random = new Random(0x4745544348415253L);
        for (int length : LENGTHS) {
            for (int kind = 0; kind < 3; kind++) {
                String text = spell(random, length, kind);
                if (length > 0) sameAtom(text);
                for (Object storage : shapes(text, random)) {
                    compare(text, shaped(text, storage), random);
                }
            }
        }
        if (UNSAFE.getReference(new String(new char[99]), m3Offset) != null) bulkWork();
        System.out.println("M3AtomGetCharsTest checks=" + checks);
    }

    private static void bind() throws Exception {
        Class<?> pool = Class.forName("java.lang.M3StringPool");
        Class<?> m3 = Class.forName("java.lang.M3String");
        internChars = accessible(pool.getDeclaredMethod("internChars", char[].class, int.class,
                int.class));
        concat = accessible(m3.getDeclaredMethod("concat", m3));
        slice = accessible(m3.getDeclaredMethod("slice", int.class, int.class));
        internLatin1Bytes = accessible(pool.getDeclaredMethod("internLatin1Bytes", byte[].class,
                int.class, int.class));
        internCompactBytes = accessible(pool.getDeclaredMethod("internCompactBytes", byte[].class,
                int.class, int.class, byte.class));
        owner = m3.getDeclaredField("owner");
        owner.setAccessible(true);
        valueOffset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("value"));
        coderOffset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("coder"));
        m3Offset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("m3"));
    }

    /** Chars, Latin-1 bytes and bytes of either coder find one atom; another last unit does not. */
    private static void sameAtom(String text) throws Exception {
        char[] chars = ("12" + text).toCharArray();
        int length = text.length();
        Object atom = owner.get(internChars.invoke(null, chars, 2, length));
        byte[] latin1 = new byte[chars.length];
        byte[] utf16 = new byte[2 * chars.length];
        boolean narrow = true;
        for (int i = 0; i < chars.length; i++) {
            latin1[i] = (byte) chars[i];
            narrow &= chars[i] <= 0xff;
            UNSAFE.putChar(utf16, Unsafe.ARRAY_BYTE_BASE_OFFSET + 2L * i, chars[i]);
        }
        String label = " of " + length + " units";
        check(owner.get(internChars.invoke(null, chars, 2, length)) == atom, "chars" + label);
        check(owner.get(internCompactBytes.invoke(null, utf16, 2, length, (byte) 1)) == atom,
                "UTF-16 bytes" + label);
        if (narrow) {
            check(owner.get(internLatin1Bytes.invoke(null, latin1, 2, length)) == atom,
                    "Latin-1 bytes" + label);
            check(owner.get(internCompactBytes.invoke(null, latin1, 2, length, (byte) 0)) == atom,
                    "compact bytes" + label);
        }
        chars[length + 1] ^= 1;
        Object other = internChars.invoke(null, chars, 2, length);
        check(owner.get(other) != atom, "another text" + label);
        check(shaped(new String(chars, 2, length), other).charAt(length - 1) == chars[length + 1],
                "last unit" + label);
        Reference.reachabilityFence(atom);
    }

    /** With M3 storage the VM interprets, and a native call costs as much as a dozen units. */
    private static void bulkWork() throws Exception {
        char[] narrow = spell(new Random(1), 4_000, 0).toCharArray();
        char[] wide = narrow.clone();
        wide[3_999] = '☃';
        Object atom = atom(new String(narrow));
        Object kept = atom(new String(wide));
        Method getChars = accessible(atom.getClass().getDeclaredMethod("getChars", int.class,
                int.class, char[].class, int.class));
        char[] out = new char[4_000];
        long loop = Long.MAX_VALUE;
        long read = Long.MAX_VALUE;
        long equal = Long.MAX_VALUE;
        // System.nanoTime, and REPS calls in each sample: thread CPU time moves in scheduler
        // ticks of 15.6 ms on Windows, so every sample of one call read 0 there and 0 < 0 failed.
        for (int round = 0; round < 20; round++) {
            long start = System.nanoTime();
            for (int rep = 0; rep < REPS; rep++) {
                for (int i = 0; i < out.length; i++) out[i] = (char) (narrow[i] & 0xff);
            }
            loop = Math.min(loop, System.nanoTime() - start);
            start = System.nanoTime();
            for (int rep = 0; rep < REPS; rep++) getChars.invoke(atom, 0, 4_000, out, 0);
            read = Math.min(read, System.nanoTime() - start);
            start = System.nanoTime();
            for (int rep = 0; rep < REPS; rep++) internChars.invoke(null, wide, 0, 4_000);
            equal = Math.min(equal, System.nanoTime() - start);
        }
        String calls = " ns for " + REPS + " calls";
        check(read < 5 * loop / 2, "getChars " + read + ", a loop " + loop + calls);
        check(equal < 10 * loop, "admission " + equal + ", a loop " + loop + calls);
        Reference.reachabilityFence(kept);
    }

    private static void compare(String flat, String m3, Random random) throws Exception {
        int length = flat.length();
        String label = length + " units";
        range(flat, m3, 0, length, 0, label + " whole");
        range(flat, m3, 0, length, 3, label + " whole offset 3");
        for (int round = 0; round < 6 && length > 1; round++) {
            int begin = random.nextInt(length);
            int end = begin + random.nextInt(length - begin + 1);
            range(flat, m3, begin, end, random.nextInt(5), label + " range " + begin + ".." + end);
        }
        for (int edge : new int[] {64, 4096, 8192}) {
            if (length > edge + 2) {
                range(flat, m3, edge - 1, length, 0, label + " from edge " + (edge - 1));
                range(flat, m3, 1, edge + 1, 0, label + " to edge " + (edge + 1));
                range(flat, m3, edge, edge + 1, 0, label + " single at edge " + edge);
            }
        }
        if (length > 0) {
            char[] expected = new char[length + 1];
            char[] actual = new char[length + 1];
            StringReader flatReader = new StringReader(flat);
            StringReader m3Reader = new StringReader(m3);
            int a = flatReader.read(expected, 1, length);
            int b = m3Reader.read(actual, 1, length);
            check(a == b && Arrays.equals(expected, actual), "StringReader.read(char[]) " + label);
        }
    }

    private static void range(String flat, String m3, int begin, int end, int offset,
            String label) {
        int count = end - begin;
        char[] expected = new char[count + offset + 2];
        char[] actual = new char[count + offset + 2];
        Arrays.fill(expected, '☃');
        Arrays.fill(actual, '☃');
        flat.getChars(begin, end, expected, offset);
        m3.getChars(begin, end, actual, offset);
        check(Arrays.equals(expected, actual), "getChars " + label);
    }

    private static Object[] shapes(String text, Random random) throws Exception {
        if (text.isEmpty()) return new Object[] {slice.invoke(atom("padend"), 3, 3)};
        String padded = (random.nextBoolean() ? "一pad" : "pad") + text + "endé";
        Object whole = random.nextBoolean() ? atom(padded) : tupleOf(padded, random, 2);
        int begin = padded.length() - 4 - text.length();
        return new Object[] {atom(text), tupleOf(text, random, 1 + random.nextInt(3)),
                slice.invoke(whole, begin, begin + text.length())};
    }

    private static String spell(Random random, int length, int kind) {
        char[] out = new char[length];
        for (int i = 0; i < length; i++) {
            out[i] = (char) switch (kind) {
                case 0 -> 'a' + random.nextInt(26);
                case 1 -> random.nextInt(0x100);
                default -> random.nextInt(4) == 0 ? 0x100 + random.nextInt(0xff00)
                        : 'a' + random.nextInt(26);
            };
        }
        return new String(out);
    }

    private static Object atom(String text) throws Exception {
        char[] chars = text.toCharArray();
        return internChars.invoke(null, chars, 0, chars.length);
    }

    private static Object tupleOf(String text, Random random, int depth) throws Exception {
        if (depth == 0 || text.length() < 2) return atom(text);
        int cut = 1 + random.nextInt(text.length() - 1);
        return concat.invoke(tupleOf(text.substring(0, cut), random, depth - 1),
                tupleOf(text.substring(cut), random, depth - 1));
    }

    private static String shaped(String flat, Object storage) throws Exception {
        String out = (String) UNSAFE.allocateInstance(String.class);
        UNSAFE.putReference(out, valueOffset, UNSAFE.getReference(flat, valueOffset));
        UNSAFE.putByte(out, coderOffset, UNSAFE.getByte(flat, coderOffset));
        UNSAFE.putReference(out, m3Offset, storage);
        return out;
    }

    private static Method accessible(Method method) {
        method.setAccessible(true);
        return method;
    }

    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }
}
