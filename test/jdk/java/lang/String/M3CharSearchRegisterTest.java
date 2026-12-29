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
 * @summary The single-unit search block index of an M3 source is built on the source's repeat
 *          search, not its first (A32): inside the 256..32768-unit block range the first
 *          indexOf/lastIndexOf registers the source without blocks, the second allocates them and
 *          later searches reuse that same index; sources outside the range never register. Every
 *          answer agrees with the flat String. The check is structural (the source's cache slot),
 *          not timing, and covers atoms, tuples and slices of both coders. With M3 String
 *          storage off no String has M3 storage, so no source registers.
 * @modules java.base/java.lang:+open
 *          java.base/jdk.internal.misc
 * @run main/othervm M3CharSearchRegisterTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3CharSearchRegisterTest
 */

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReferenceArray;

import jdk.internal.misc.Unsafe;

public class M3CharSearchRegisterTest {
    private static final Unsafe UNSAFE = Unsafe.getUnsafe();
    private static long checks;
    private static Method internChars, concat, slice, owner, coordinate;
    private static long valueOffset, coderOffset, m3Offset;
    private static AtomicReferenceArray<?> cache;
    private static Field entryOwner, entryCoordinate, entryLength, entryBlocks;

    public static void main(String[] args) throws Exception {
        bind();
        Random random = new Random(0x41333252L);
        for (int length : new int[] {256, 257, 1000, 4097, 32768}) {
            for (int kind = 0; kind < 2; kind++) {
                for (int shape = 0; shape < 3; shape++) {
                    String text = spell(random, length, kind);
                    searched(text, storage(text, shape, random), random);
                }
            }
        }
        for (int length : new int[] {1, 64, 255, 32769, 40000}) {
            for (int shape = 0; shape < 3; shape++) {
                String text = spell(random, length, shape & 1);
                Object storage = storage(text, shape, random);
                String m3 = shaped(text, storage);
                char unit = text.charAt(length / 2);
                for (int use = 0; use < 3; use++) {
                    check(m3.indexOf(unit) == text.indexOf(unit), length + " outside indexOf");
                    check(m3.lastIndexOf(unit) == text.lastIndexOf(unit), length + " outside lastIndexOf");
                }
                check(slot(storage) == null, length + " units: a source outside the block range registered");
            }
        }
        System.out.println("M3CharSearchRegisterTest checks=" + checks);
    }

    /** Storage on: the register checks. Off: answers agree and no source registers. */
    private static void searched(String flat, Object storage, Random random) throws Exception {
        if (storageOn()) {
            inRange(flat, storage, random);
            return;
        }
        String m3 = shaped(flat, storage);
        char present = flat.charAt(random.nextInt(flat.length()));
        check(m3.indexOf(present) == flat.indexOf(present), "storage off indexOf");
        check(m3.lastIndexOf(present) == flat.lastIndexOf(present), "storage off lastIndexOf");
        check(slot(storage) == null, flat.length() + " units: registered with storage off");
    }

    /** Whether this VM runs with -XX:+UseM3StringStorage. */
    private static boolean storageOn() throws Exception {
        Method requested = accessible(String.class.getDeclaredMethod("m3StorageRequested"));
        return (boolean) requested.invoke(null);
    }

    private static void inRange(String flat, Object storage, Random random) throws Exception {
        String m3 = shaped(flat, storage);
        int length = flat.length();
        String label = length + " units coder " + (flat.chars().allMatch(c -> c < 0x100) ? "L" : "U");
        char present = flat.charAt(random.nextInt(length));
        check(m3.indexOf(present) == flat.indexOf(present), label + " first indexOf");
        Object first = slot(storage);
        check(first != null, label + ": the first search did not register the source");
        check(entryBlocks.get(first) == null, label + ": the first search built the block index");
        check(m3.indexOf(present, length / 3) == flat.indexOf(present, length / 3), label + " second indexOf");
        Object second = slot(storage);
        Object blocks = second == null ? null : entryBlocks.get(second);
        check(blocks != null, label + ": the repeat search did not build the block index");
        check(entryLength.getInt(second) == length, label + " registered length");
        for (int use = 0; use < 3; use++) {
            char unit = use == 0 ? present : use == 1 ? '\u0001' : flat.charAt(length - 1);
            check(m3.lastIndexOf(unit) == flat.lastIndexOf(unit), label + " lastIndexOf " + use);
            check(m3.indexOf(unit, length - 70) == flat.indexOf(unit, length - 70), label + " tail indexOf " + use);
            Object later = slot(storage);
            check(later != null && entryBlocks.get(later) == blocks, label + ": a later search rebuilt the index");
        }
    }

    /** The cache entry holding exactly this storage's owner and coordinate, or null. */
    private static Object slot(Object storage) throws Exception {
        Object own = owner.invoke(storage);
        long at = (long) coordinate.invoke(storage);
        Object found = null;
        for (int i = 0; i < cache.length(); i++) {
            Object entry = cache.get(i);
            if (entry != null && ((WeakReference<?>) entryOwner.get(entry)).get() == own
                    && entryCoordinate.getLong(entry) == at) {
                check(found == null, "one slot per owner coordinate");
                found = entry;
            }
        }
        return found;
    }

    private static Object storage(String text, int shape, Random random) throws Exception {
        if (shape == 0) return atom(text);
        if (shape == 1) return tupleOf(text, random, 3);
        String padded = "<\u4e00" + text + "\u00e9>";
        return slice.invoke(tupleOf(padded, random, 2), 2, 2 + text.length());
    }

    private static void bind() throws Exception {
        Class<?> pool = Class.forName("java.lang.M3StringPool");
        Class<?> m3 = Class.forName("java.lang.M3String");
        internChars = accessible(pool.getDeclaredMethod("internChars", char[].class, int.class, int.class));
        concat = accessible(m3.getDeclaredMethod("concat", m3));
        slice = accessible(m3.getDeclaredMethod("slice", int.class, int.class));
        owner = accessible(m3.getDeclaredMethod("owner"));
        coordinate = accessible(m3.getDeclaredMethod("coordinate"));
        valueOffset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("value"));
        coderOffset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("coder"));
        m3Offset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("m3"));
        Class<?> precompute = Class.forName("java.lang.M3StringPositionPrecompute");
        Field field = precompute.getDeclaredField("CACHE");
        field.setAccessible(true);
        cache = (AtomicReferenceArray<?>) field.get(null);
        Class<?> entry = Class.forName("java.lang.M3StringPositionPrecompute$Entry");
        entryOwner = field(entry, "owner");
        entryCoordinate = field(entry, "coordinate");
        entryLength = field(entry, "length");
        entryBlocks = field(entry, "blocks");
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    /** A physically flat String: with M3 storage on, new String may share the atom under test. */
    private static String spell(Random random, int length, int kind) throws Exception {
        char[] out = new char[length];
        for (int i = 0; i < length; i++) {
            out[i] = (char) (kind == 0 ? 'a' + random.nextInt(26)
                    : random.nextInt(4) == 0 ? 0x4e00 + random.nextInt(0x1000) : 'a' + random.nextInt(26));
        }
        return shaped(new String(out), null);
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
