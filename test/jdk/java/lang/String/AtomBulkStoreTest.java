/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 * GPLv2 with the Classpath exception.
 */

/*
 * @test
 * @summary The M3 payload of a new String holds the bytes and the hash that storing it one
 *          unit at a time gave: Latin-1 and UTF-16 sources and targets, Latin-1 bytes stored
 *          one or two bytes a unit, surrogates, sizes
 *          around a word and around the 4 KB copy chunk, source offsets, and the refusal of a
 *          unit above Latin-1 for a Latin-1 target
 * @modules java.base/java.lang:open java.base/jdk.internal.misc
 * @run main/othervm AtomBulkStoreTest
 * @run main/othervm -Xint AtomBulkStoreTest
 */

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Random;

import jdk.internal.misc.Unsafe;

public class AtomBulkStoreTest {
    private static final Unsafe UNSAFE = Unsafe.getUnsafe();
    private static final int[] SIZES =
            {0, 1, 7, 8, 9, 2047, 2048, 2049, 4095, 4096, 4097, (1 << 20) + 3};
    private static final char[] SPECIAL =
            {0, 0x7f, 0x80, 0xff, 0x100, 0xd800, 0xdbff, 0xdc00, 0xdfff, 0xfffe, 0xffff};
    private static Method compactBytes;
    private static Method chars;
    private static Method latin1Bytes;
    private static Field address;
    private static Field width;
    private static Field hash;
    private static int checks;

    public static void main(String[] args) throws ReflectiveOperationException {
        bindAtomFactories();
        Random random = new Random(20261218L);
        for (int size : SIZES) {
            checkEveryCoder(units(random, size, 0xff));
            checkEveryCoder(units(random, size, 0xffff));
        }
        checkLatin1Refusals();
        System.out.println("stored payload checks passed: " + checks);
    }

    private static void bindAtomFactories() throws ReflectiveOperationException {
        Class<?> atom = Class.forName("java.lang.M3StringAtom");
        compactBytes = atom.getDeclaredMethod("localCompactBytes", byte[].class, int.class,
                int.class, byte.class, byte.class, long.class, long.class);
        chars = atom.getDeclaredMethod("localChars", char[].class, int.class, int.class,
                byte.class, long.class, long.class);
        latin1Bytes = atom.getDeclaredMethod("localLatin1Bytes", byte[].class, int.class,
                int.class, byte.class, long.class, long.class);
        address = atom.getDeclaredField("address");
        width = atom.getDeclaredField("storageWidth");
        hash = Class.forName("java.lang.M3StringOwner").getDeclaredField("javaHash");
        for (var member : new java.lang.reflect.AccessibleObject[] {
                compactBytes, chars, latin1Bytes, address, width, hash}) {
            member.setAccessible(true);
        }
    }

    /** Random units below {@code limit}, with the special units and a surrogate pair mixed in. */
    private static char[] units(Random random, int size, int limit) {
        char[] units = new char[size];
        for (int i = 0; i < size; i++) {
            char special = SPECIAL[i % SPECIAL.length];
            boolean useSpecial = i % 3 == 0 && special <= limit;
            units[i] = useSpecial ? special : (char) random.nextInt(limit + 1);
        }
        if (limit > 0xff && size >= 4) {
            units[size / 2] = '\ud83d';
            units[size / 2 + 1] = '\ude00';
        }
        return units;
    }

    private static void checkEveryCoder(char[] units) throws ReflectiveOperationException {
        boolean narrow = true;
        for (char unit : units) narrow &= unit <= 0xff;
        for (int pad : new int[] {0, 3}) {
            for (byte source = 0; source <= 1; source++) {
                for (byte target = 0; target <= 1; target++) {
                    if (narrow || (source == 1 && target == 1)) {
                        checkCompactBytes(units, pad, source, target);
                    }
                }
            }
            for (byte target = 0; target <= 1; target++) {
                if (narrow || target == 1) checkChars(units, pad, target);
                if (narrow) checkLatin1Bytes(units, pad, target);
            }
        }
    }

    private static void checkCompactBytes(char[] units, int pad, byte source, byte target)
            throws ReflectiveOperationException {
        Object atom = compactBytes.invoke(null, value(units, pad, source), pad, units.length,
                source, target, 0L, 0L);
        checkStored(atom, units, target, "compact bytes " + source + "->" + target);
    }

    private static void checkChars(char[] units, int pad, byte target)
            throws ReflectiveOperationException {
        char[] source = new char[pad + units.length];
        System.arraycopy(units, 0, source, pad, units.length);
        Object atom = chars.invoke(null, source, pad, units.length, target, 0L, 0L);
        checkStored(atom, units, target, "chars ->" + target);
    }

    private static void checkLatin1Bytes(char[] units, int pad, byte target)
            throws ReflectiveOperationException {
        Object atom = latin1Bytes.invoke(null, value(units, pad, (byte) 0), pad, units.length,
                target, 0L, 0L);
        checkStored(atom, units, target, "latin1 bytes ->" + target);
    }

    /** A String value of {@code coder} with {@code pad} units before the text. */
    private static byte[] value(char[] units, int pad, byte coder) {
        ByteBuffer value = ByteBuffer.allocate((pad + units.length) << coder);
        value.order(ByteOrder.nativeOrder());
        for (int i = 0; i < units.length; i++) {
            if (coder == 0) {
                value.put(pad + i, (byte) units[i]);
            } else {
                value.putChar((pad + i) << 1, units[i]);
            }
        }
        return value.array();
    }

    /** Compares the payload with the bytes one-unit-at-a-time storing wrote, then frees it. */
    private static void checkStored(Object atom, char[] units, byte coder, String route)
            throws IllegalAccessException {
        long at = address.getLong(atom);
        try {
            byte[] expected = storedOneUnitAtATime(units, coder);
            byte[] actual = new byte[expected.length];
            UNSAFE.copyMemory(null, at, actual, Unsafe.ARRAY_BYTE_BASE_OFFSET, actual.length);
            check(Arrays.equals(expected, actual), route, units.length, "stored bytes");
            check(width.getByte(atom) == coder + 1, route, units.length, "width");
            check(hash.getInt(atom) == new String(units).hashCode(), route, units.length, "hash");
        } finally {
            UNSAFE.freeMemory(at);
        }
    }

    /** The payload as the earlier loop stored it: one byte a unit, or two, high byte first. */
    private static byte[] storedOneUnitAtATime(char[] units, byte coder) {
        byte[] bytes = new byte[units.length << coder];
        for (int i = 0, at = 0; i < units.length; i++) {
            if (coder == 1) bytes[at++] = (byte) (units[i] >>> 8);
            bytes[at++] = (byte) units[i];
        }
        return bytes;
    }

    private static void checkLatin1Refusals() throws ReflectiveOperationException {
        for (int size : new int[] {1, 9, 4097}) {
            char[] units = new char[size];
            Arrays.fill(units, 'a');
            units[size - 1] = (char) 0x100;
            expectRefusal(() -> compactBytes.invoke(null, value(units, 0, (byte) 1), 0, size,
                    (byte) 1, (byte) 0, 0L, 0L));
            expectRefusal(() -> chars.invoke(null, units, 0, size, (byte) 0, 0L, 0L));
        }
    }

    private interface Store {
        Object run() throws ReflectiveOperationException;
    }

    private static void expectRefusal(Store store) throws ReflectiveOperationException {
        try {
            store.run();
            throw new AssertionError("a unit above Latin-1 was stored in a Latin-1 payload");
        } catch (InvocationTargetException refused) {
            if (!(refused.getCause() instanceof IllegalArgumentException cause)
                    || !"Latin1 unit out of range".equals(cause.getMessage())) {
                throw new AssertionError("wrong refusal", refused.getCause());
            }
            checks++;
        }
    }

    private static void check(boolean condition, String route, int size, String what) {
        checks++;
        if (!condition) throw new AssertionError(what + " differ: " + route + ", size " + size);
    }
}
