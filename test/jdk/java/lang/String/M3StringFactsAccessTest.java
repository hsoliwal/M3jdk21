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
 * @summary JavaLangAccess.stringM3Facts (L6): the fixed-size facts snapshot of an M3-backed
 *          String (atoms, nested tuples, slices; ASCII, Latin-1, BMP, surrogate pairs, lone
 *          surrogates, NUL, whitespace edges; 0..5000 units) and of exact sub-ranges agrees with
 *          the flat String oracle for length, code points, unpaired surrogates, Java hash, 31^n,
 *          ASCII/Latin-1, standard and modified UTF-8 lengths, prefix/suffix units and trim/strip
 *          bounds, copies the canonical owner's facts and identity scalars exactly, retains only
 *          primitives, answers null for flat Strings, and checks null and range arguments like
 *          String range operations. With M3 String storage off no String has M3 storage, so
 *          every String answers null.
 * @modules java.base/java.lang:+open
 *          java.base/jdk.internal.access
 *          java.base/jdk.internal.misc
 * @run main M3StringFactsAccessTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3StringFactsAccessTest
 */

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.util.Random;

import jdk.internal.access.JavaLangAccess;
import jdk.internal.access.SharedSecrets;
import jdk.internal.misc.Unsafe;

public class M3StringFactsAccessTest {
    private static final Unsafe UNSAFE = Unsafe.getUnsafe();
    private static final JavaLangAccess JLA = SharedSecrets.getJavaLangAccess();
    private static long checks;
    private static Method internChars, concat, slice, facts, structuralHash64, coordinate;
    private static long valueOffset, coderOffset, m3Offset;

    public static void main(String[] args) throws Exception {
        bind();
        for (RecordComponent component
                : JavaLangAccess.M3StringFactsSnapshot.class.getRecordComponents()) {
            check(component.getType().isPrimitive(), "snapshot retains a reference: " + component);
        }
        Random random = new Random(0x4c3646414354L);
        arguments(spell(random, 40, 0));
        for (int length : new int[] {0, 1, 2, 3, 4, 5, 17, 63, 64, 65, 255, 256, 1000, 5000}) {
            for (int alphabet = 0; alphabet < 5; alphabet++) {
                // Physically flat: with M3 storage on, a built String can carry M3 storage.
                String text = shaped(edges(random, spell(random, length, alphabet)), null);
                check(JLA.stringM3Facts(text) == null, "flat String has facts");
                check(text.isEmpty() || JLA.stringM3Facts(text, 0, text.length()) == null,
                        "flat range has facts");
                Object padded = tupleOf("<" + text + ">", random, 2);
                Object[] shapes = {atom(text), tupleOf(text, random, 1 + random.nextInt(3)),
                        slice.invoke(padded, 1, 1 + text.length())};
                for (Object storage : shapes) {
                    String m3 = shaped(text, storage);
                    verify(text, storage, JLA.stringM3Facts(m3),
                            "whole " + length + "/" + alphabet);
                    for (int round = 0; round < 4 && !text.isEmpty(); round++) {
                        int begin = random.nextInt(text.length() + 1);
                        int end = begin + random.nextInt(text.length() - begin + 1);
                        Object range = slice.invoke(storage, begin, end);
                        verify(text.substring(begin, end), range, JLA.stringM3Facts(m3, begin, end),
                                "range " + begin + ".." + end + " of " + length + "/" + alphabet);
                    }
                    arguments(m3);
                }
            }
        }
        System.out.println("M3StringFactsAccessTest checks=" + checks);
    }

    /** Storage on: the full facts check. Off: no String has M3 storage, so none has facts. */
    private static void verify(String flat, Object storage, JavaLangAccess.M3StringFactsSnapshot s,
            String label) throws Exception {
        if (storageOn()) verifyFacts(flat, storage, s, label);
        else check(s == null, label + ": facts with M3 storage off");
    }

    /** Whether this VM runs with -XX:+UseM3StringStorage. */
    private static boolean storageOn() throws Exception {
        Method requested = accessible(String.class.getDeclaredMethod("m3StorageRequested"));
        return (boolean) requested.invoke(null);
    }

    private static void verifyFacts(String flat, Object storage,
            JavaLangAccess.M3StringFactsSnapshot s, String label)
            throws Exception {
        check(s != null, label + ": M3 String has no facts");
        int n = flat.length();
        check(s.utf16Length() == n, label + " utf16Length");
        check(s.codePointCount() == flat.codePointCount(0, n), label + " codePointCount");
        int unpaired = 0, hash31 = 1;
        long modified = 0;
        boolean ascii = true, latin1 = true;
        for (int i = 0; i < n; i++) {
            char c = flat.charAt(i);
            hash31 *= 31;
            ascii &= c < 0x80;
            latin1 &= c < 0x100;
            modified += c != 0 && c < 0x80 ? 1 : c < 0x800 ? 2 : 3;
            if (Character.isHighSurrogate(c) && i + 1 < n
                    && Character.isLowSurrogate(flat.charAt(i + 1))) {
                modified += 3;
                hash31 *= 31;
                i++;
            } else if (Character.isSurrogate(c)) {
                unpaired++;
            }
        }
        // The standard encoder, which writes its replacement for each lone surrogate.
        long utf8 = flat.getBytes(StandardCharsets.UTF_8).length;
        check(s.unpairedSurrogateCount() == unpaired, label + " unpairedSurrogateCount");
        check(s.javaHash() == flat.hashCode(), label + " javaHash");
        check(s.hash31Power() == hash31, label + " hash31Power");
        check(s.ascii() == ascii && s.latin1() == latin1, label + " ascii/latin1");
        check(s.utf8Length() == utf8, label + " utf8Length " + s.utf8Length() + " vs " + utf8);
        check(s.modifiedUtf8Length() == modified, label + " modifiedUtf8Length "
                + s.modifiedUtf8Length() + " vs " + modified);
        long prefix = 0, suffix = 0;
        for (int i = 0; i < 4 && i < n; i++) prefix |= (long) flat.charAt(i) << (48 - 16 * i);
        for (int i = 0; i < 4 && i < n; i++) suffix |= (long) flat.charAt(n - 1 - i) << (16 * i);
        check(s.prefix4() == prefix, label + " prefix4");
        check(s.suffix4() == suffix, label + " suffix4");
        checkBounds(flat, s.trimStart(), s.trimEnd(), flat.trim(), label + " trim bounds");
        checkBounds(flat, s.stripStart(), s.stripEnd(), flat.strip(), label + " strip bounds");
        // The snapshot is an exact copy of the canonical owner's facts and identity scalars.
        Object owned = facts.invoke(storage);
        for (RecordComponent component
                : JavaLangAccess.M3StringFactsSnapshot.class.getRecordComponents()) {
            String name = component.getName();
            Object expected;
            if (name.equals("ownerStructuralHash64")) expected = structuralHash64.invoke(storage);
            else if (name.equals("coordinate")) expected = coordinate.invoke(storage);
            else {
                Field field = owned.getClass().getDeclaredField(name);
                field.setAccessible(true);
                expected = field.get(owned);
            }
            check(expected.equals(component.getAccessor().invoke(s)), label + " copied " + name);
        }
    }

    private static void arguments(String text) {
        expect(NullPointerException.class, () -> JLA.stringM3Facts(null), "null text");
        expect(NullPointerException.class, () -> JLA.stringM3Facts(null, 0, 0), "null range text");
        int n = text.length();
        int[][] bad = {{-1, 0}, {0, n + 1}, {1, 0}, {n + 1, n + 1}, {Integer.MIN_VALUE, 0}, {0,
                Integer.MAX_VALUE}};
        for (int[] range : bad) {
            if (range[0] == 1 && n == 0) continue;
            expect(IndexOutOfBoundsException.class, () ->
                    JLA.stringM3Facts(text, range[0], range[1]),
                    "range " + range[0] + ".." + range[1] + " of " + n);
        }
    }

    private static String edges(Random random, String core) {
        String[] pads = {"", " ", "\t\n", "\u2003", "\u0000 ", "  \u3000"};
        return pads[random.nextInt(pads.length)] + core + pads[random.nextInt(pads.length)];
    }

    private static String spell(Random random, int length, int alphabet) {
        StringBuilder out = new StringBuilder(length);
        while (out.length() < length) {
            int pick = random.nextInt(16);
            switch (alphabet) {
                case 0 -> out.append((char) (' ' + random.nextInt(95)));
                case 1 -> out.append(pick < 12 ? (char) ('a' + random.nextInt(26))
                        : (char) (0xa0 + random.nextInt(0x60)));
                case 2 -> out.append(pick < 8 ? (char) ('a' + random.nextInt(26))
                        : (char) (0x100 + random.nextInt(0x2f00)));
                case 3 -> {
                    if (pick < 6) out.append((char) ('a' + random.nextInt(26)));
                    else if (pick < 12) out.appendCodePoint(0x10000 + random.nextInt(0xfffff));
                    else if (pick < 14) out.append((char) (0xd800 + random.nextInt(0x400)));
                    else out.append((char) (0xdc00 + random.nextInt(0x400)));
                }
                default -> out.append(pick < 4 ? ' ' : pick < 6 ? '\u0000' : pick < 8 ? '\u2028'
                        : (char) ('a' + random.nextInt(3)));
            }
        }
        return out.length() > length ? out.substring(0, length) : out.toString();
    }

    private static void bind() throws Exception {
        Class<?> pool = Class.forName("java.lang.M3StringPool");
        Class<?> m3 = Class.forName("java.lang.M3String");
        internChars = accessible(pool.getDeclaredMethod("internChars", char[].class, int.class,
                int.class));
        concat = accessible(m3.getDeclaredMethod("concat", m3));
        slice = accessible(m3.getDeclaredMethod("slice", int.class, int.class));
        facts = accessible(m3.getDeclaredMethod("facts"));
        structuralHash64 = accessible(m3.getDeclaredMethod("structuralHash64"));
        coordinate = accessible(m3.getDeclaredMethod("coordinate"));
        valueOffset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("value"));
        coderOffset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("coder"));
        m3Offset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("m3"));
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

    private static void expect(Class<? extends Throwable> kind, Runnable action, String label) {
        checks++;
        try {
            action.run();
        } catch (Throwable t) {
            if (kind.isInstance(t)) return;
            throw new AssertionError(label + ": " + t, t);
        }
        throw new AssertionError(label + ": no " + kind.getSimpleName());
    }

    /**
     * Half-open bounds whose kept text equals the public operation. The owner encodes a
     * non-empty range that is entirely trimmed (or stripped) as start == length, end == 0.
     */
    private static void checkBounds(String flat, int start, int end, String expected,
            String label) {
        int n = flat.length();
        boolean shaped = start < end
                ? 0 <= start && end <= n
                : (n == 0 ? start == 0 && end == 0 : start == n && end == 0);
        String kept = start < end ? flat.substring(start, end) : "";
        check(shaped && kept.equals(expected), label + " " + start + ".." + end + " of " + n);
    }

    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }
}
