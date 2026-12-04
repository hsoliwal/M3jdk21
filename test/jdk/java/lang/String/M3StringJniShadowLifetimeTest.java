/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Hitesh Soliwal and contributors
 *
 * @test
 * @summary M3 JNI compatibility shadows are fresh, isolated, range-correct and never replace canonical owner coordinates
 * @run main/othervm --add-opens=java.base/java.lang=ALL-UNNAMED -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage M3StringJniShadowLifetimeTest
 * @run main/othervm --add-opens=java.base/java.lang=ALL-UNNAMED -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage -XX:-CompactStrings M3StringJniShadowLifetimeTest
 */

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteOrder;
import java.util.Arrays;

public class M3StringJniShadowLifetimeTest {
    private static final Field STRING_M3;
    private static final Field STRING_VALUE;
    private static final Field STRING_CODER;
    private static final boolean COMPACT_STRINGS;
    private static final Constructor<String> M3_STRING;
    private static final Method SLICE;
    private static final Field M3_OWNER;
    private static final Field M3_VALUE;
    private static final Method CHAR_SHADOW;
    private static final Method BYTE_SHADOW;
    private static final Method CODER;
    private static long checks;

    static {
        try {
            STRING_M3 = String.class.getDeclaredField("m3");
            STRING_M3.setAccessible(true);
            STRING_VALUE = String.class.getDeclaredField("value");
            STRING_VALUE.setAccessible(true);
            STRING_CODER = String.class.getDeclaredField("coder");
            STRING_CODER.setAccessible(true);
            Field compactStrings = String.class.getDeclaredField("COMPACT_STRINGS");
            compactStrings.setAccessible(true);
            COMPACT_STRINGS = compactStrings.getBoolean(null);
            Class<?> m3 = Class.forName("java.lang.M3String");
            M3_OWNER = m3.getDeclaredField("owner");
            M3_OWNER.setAccessible(true);
            M3_VALUE = m3.getDeclaredField("value");
            M3_VALUE.setAccessible(true);
            CHAR_SHADOW = m3.getDeclaredMethod("charShadow");
            CHAR_SHADOW.setAccessible(true);
            BYTE_SHADOW = m3.getDeclaredMethod("materialize");
            BYTE_SHADOW.setAccessible(true);
            M3_STRING = String.class.getDeclaredConstructor(m3);
            M3_STRING.setAccessible(true);
            SLICE = m3.getDeclaredMethod("slice", int.class, int.class);
            SLICE.setAccessible(true);
            CODER = m3.getDeclaredMethod("coder");
            CODER.setAccessible(true);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    public static void main(String[] args) throws Exception {
        char[] whole = {'a', 'l', 'p', 'h', 'a', '-', '\u0100', '-',
                '\uD83D', '\uDE42', '-', 'o', 'm', 'e', 'g', 'a'};
        verify(new String(whole), whole, "whole");
        char[] parentUnits = {'0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '-',
                '\u0100', '-', '\uD83D', '\uDE42', '-', 't', 'a', 'i', 'l'};
        String parent = new String(parentUnits);
        verify(parent.substring(3, parent.length() - 4),
                Arrays.copyOfRange(parentUnits, 3, parentUnits.length - 4), "range");
        char[] joinedUnits = {'l', 'e', 'f', 't', '-', '\u0100',
                '\uD83D', '\uDE42', '-', 'r', 'i', 'g', 'h', 't'};
        String joined = new String(joinedUnits, 0, 6)
                .concat(new String(joinedUnits, 6, joinedUnits.length - 6));
        verify(joined, joinedUnits, "tuple");

        // The owner coder is an upper bound, not the byte-export coder of a range.
        // Bind a real Latin1 range of one UTF16 owner without admitting a different owner.
        String wideParent = new String(new char[] {'\u0100', 'A', 0, '\u00ff', 'B', '\u0101'});
        Object wideM3 = requireM3(wideParent);
        Object latinRange = SLICE.invoke(wideM3, 1, 5);
        check((byte) CODER.invoke(latinRange) == 1, "Latin1 range retains UTF16 owner coder");
        same(M3_OWNER.get(wideM3), M3_OWNER.get(latinRange), "Latin1 range shares wide owner");
        verify(M3_STRING.newInstance(latinRange), new char[] {'A', 0, '\u00ff', 'B'},
                "Latin1-range-of-UTF16-owner");
        verify(M3_STRING.newInstance(SLICE.invoke(wideM3, 1, 1)), new char[0], "empty-range");
        char[] hostile = {0, '\ud800', 'X', '\udc00', '\uffff'};
        verify(new String(hostile), hostile, "NUL-and-unpaired-surrogates");
        System.out.println("M3_STRING_JNI_SHADOW_LIFETIME_PASS|checks=" + checks);
    }

    private static void verify(String value, char[] expectedChars, String label) throws Exception {
        Object m3 = requireM3(value);
        Object owner = M3_OWNER.get(m3);
        long coordinate = M3_VALUE.getLong(m3);
        check(Arrays.equals(value.toCharArray(), expectedChars), label + " independent UTF-16 oracle");
        byte coder = STRING_CODER.getByte(value);
        byte[] retained = (byte[]) STRING_VALUE.get(value);
        verifyBytes(retained, coder, expectedChars, label + " retained bytes before exports");

        char[] firstChars = (char[]) CHAR_SHADOW.invoke(m3);
        char[] secondChars = (char[]) CHAR_SHADOW.invoke(m3);
        check(firstChars != secondChars, label + " char shadows must be fresh");
        check(Arrays.equals(firstChars, expectedChars), label + " first char shadow");
        check(Arrays.equals(secondChars, expectedChars), label + " second char shadow");
        if (firstChars.length != 0) firstChars[0] ^= 0x55;
        check(value.equals(new String(expectedChars)), label + " char shadow mutation isolation");
        check(Arrays.equals((char[]) CHAR_SHADOW.invoke(m3), expectedChars),
                label + " char shadow rematerialization");

        byte[] firstBytes = (byte[]) BYTE_SHADOW.invoke(m3);
        byte[] secondBytes = (byte[]) BYTE_SHADOW.invoke(m3);
        check(firstBytes != secondBytes, label + " byte shadows must be fresh");
        check(firstBytes != retained && secondBytes != retained,
                label + " byte exports never alias retained String bytes");
        verifyBytes(firstBytes, coder, expectedChars, label + " first byte export");
        verifyBytes(secondBytes, coder, expectedChars, label + " second byte export");
        check(Arrays.equals(firstBytes, secondBytes), label + " byte shadow deterministic");
        if (firstBytes.length != 0) firstBytes[0] ^= 0x5a;
        check(value.equals(new String(expectedChars)), label + " byte shadow mutation isolation");
        check(Arrays.equals((byte[]) BYTE_SHADOW.invoke(m3), secondBytes),
                label + " byte shadow rematerialization");

        for (int round = 0; round < 128; round++) {
            char[] chars = (char[]) CHAR_SHADOW.invoke(m3);
            byte[] bytes = (byte[]) BYTE_SHADOW.invoke(m3);
            if (chars.length != 0) chars[chars.length - 1] ^= round;
            if (bytes.length != 0) bytes[bytes.length - 1] ^= round;
        }

        same(m3, requireM3(value), label + " canonical view unchanged after shadow churn");
        same(retained, STRING_VALUE.get(value), label + " retained String bytes unchanged by exports");
        check(STRING_CODER.getByte(value) == coder, label + " retained coder unchanged");
        verifyBytes(retained, coder, expectedChars, label + " retained bytes after exports");
        same(owner, M3_OWNER.get(requireM3(value)), label + " owner unchanged after JNI shadows");
        check(coordinate == M3_VALUE.getLong(requireM3(value)),
                label + " coordinate unchanged after JNI shadows");
        check(Arrays.equals(value.toCharArray(), expectedChars),
                label + " canonical content unchanged after shadow churn");
    }

    private static void verifyBytes(byte[] bytes, byte coder, char[] expected, String label) {
        byte expectedCoder = (byte) (COMPACT_STRINGS ? 0 : 1);
        for (char unit : expected) if (unit > 0xff) expectedCoder = 1;
        check(coder == expectedCoder, label + " canonical range coder");
        check(bytes != null && bytes.length == (expected.length << coder), label + " byte count");
        boolean littleEndian = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;
        for (int i = 0; i < expected.length; i++) {
            int unit = bytes[i << coder] & 0xff;
            if (coder == 1) {
                int other = bytes[2 * i + 1] & 0xff;
                unit = littleEndian ? unit | (other << 8) : (unit << 8) | other;
            }
            checks++;
            if (unit != expected[i]) throw new AssertionError(label + " UTF-16 unit " + i);
        }
    }

    private static Object requireM3(String value) throws IllegalAccessException {
        value.length();
        Object m3 = STRING_M3.get(value);
        check(m3 != null, "String must be M3-backed");
        return m3;
    }

    private static void same(Object expected, Object actual, String label) {
        check(expected == actual, label);
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
}
