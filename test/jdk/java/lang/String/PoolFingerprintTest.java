/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 * GPLv2 with the Classpath exception.
 */

/*
 * @test
 * @summary The pool fingerprint of text admitted from a String value is the one that mixing
 *          one unit at a time gave: Latin-1 and UTF-16 values, a UTF-16 value whose range
 *          fits Latin-1, lone surrogates and a pair, sizes around the 2048-unit window and
 *          source offsets; the same text admitted from a char[] finds the same atom. With
 *          compact strings off, the pool keeps every text in UTF-16.
 * @modules java.base/java.lang:open
 * @run main/othervm PoolFingerprintTest
 * @run main/othervm -Xint PoolFingerprintTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage PoolFingerprintTest
 * @run main/othervm -XX:-CompactStrings PoolFingerprintTest
 */

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

public class PoolFingerprintTest {
    private static final int[] SIZES =
            {1, 7, 8, 9, 2047, 2048, 2049, 4095, 4096, 4097, (1 << 20) + 3};
    private static final char[] SPECIAL =
            {0, 0x7f, 0x80, 0xff, 0x100, 0xd800, 0xdbff, 0xdc00, 0xdfff, 0xfffe, 0xffff};
    private static Method compactBytes;
    private static Method chars;
    private static Field owner;
    private static Field hash;
    private static Class<?> atomClass;
    private static boolean compactStrings;
    private static int checks;

    public static void main(String[] args) throws ReflectiveOperationException {
        bind();
        Random random = new Random(20261219L);
        for (int size : SIZES) {
            for (int pad : new int[] {0, 3}) {
                checkText(units(random, size, 0xff), pad);
                checkText(units(random, size, 0xffff), pad);
            }
        }
        if (checks == 0) throw new AssertionError("no atom was checked");
        System.out.println("fingerprint checks passed: " + checks);
    }

    private static void bind() throws ReflectiveOperationException {
        Class<?> pool = Class.forName("java.lang.M3StringPool");
        compactBytes = pool.getDeclaredMethod("internCompactBytes",
                byte[].class, int.class, int.class, byte.class);
        chars = pool.getDeclaredMethod("internChars", char[].class, int.class, int.class);
        owner = Class.forName("java.lang.M3String").getDeclaredField("owner");
        hash = Class.forName("java.lang.M3StringOwner").getDeclaredField("structuralHash64");
        atomClass = Class.forName("java.lang.M3StringAtom");
        Field compact = String.class.getDeclaredField("COMPACT_STRINGS");
        for (var member : new java.lang.reflect.AccessibleObject[] {
                compactBytes, chars, owner, hash, compact}) {
            member.setAccessible(true);
        }
        compactStrings = compact.getBoolean(null);
    }

    /** Random units up to {@code limit}, with the special units and a surrogate pair mixed in. */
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

    /** Admits the text from each value coder that can hold it and from a char[]. */
    private static void checkText(char[] units, int pad) throws ReflectiveOperationException {
        boolean narrow = true;
        for (char unit : units) narrow &= unit <= 0xff;
        // The pool stores text in Latin-1 only when compact strings are on (String.COMPACT_STRINGS)
        byte target = narrow && compactStrings ? (byte) 0 : (byte) 1;
        Object fromChars = chars.invoke(null, padded(units, pad), pad, units.length);
        if (narrow) checkValue(units, pad, (byte) 0, target, fromChars);
        checkValue(units, pad, (byte) 1, target, fromChars);
    }

    private static void checkValue(char[] units, int pad, byte source, byte target,
            Object fromChars) throws ReflectiveOperationException {
        Object admitted = compactBytes.invoke(null, value(units, pad, source), pad,
                units.length, source);
        Object atom = owner.get(admitted);
        if (!atomClass.isInstance(atom)) return; // short Latin-1 text is an immediate
        String route = "value coder " + source + ", size " + units.length + ", pad " + pad;
        check(hash.getLong(atom) == oneUnitAtATime(units, target), "fingerprint", route);
        check(owner.get(fromChars) == atom, "same atom as the char[] admission", route);
    }

    /** The fingerprint as the earlier loop mixed it: one unit at a time from the seed. */
    private static long oneUnitAtATime(char[] units, byte target) {
        long hash64 = mix64(0x9e3779b97f4a7c15L ^ target
                ^ Integer.toUnsignedLong(units.length << target));
        for (char unit : units) hash64 = mix64(hash64 ^ unit);
        return hash64;
    }

    private static long mix64(long value) {
        long mixed = value;
        mixed ^= mixed >>> 30;
        mixed *= 0xbf58476d1ce4e5b9L;
        mixed ^= mixed >>> 27;
        mixed *= 0x94d049bb133111ebL;
        return mixed ^ (mixed >>> 31);
    }

    private static char[] padded(char[] units, int pad) {
        char[] source = new char[pad + units.length];
        System.arraycopy(units, 0, source, pad, units.length);
        return source;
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

    private static void check(boolean condition, String what, String route) {
        checks++;
        if (!condition) throw new AssertionError(what + " differs: " + route);
    }
}
