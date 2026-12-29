/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 * GPLv2 with the Classpath exception.
 */

/*
 * @test
 * @summary Verify M3 atom range copies across byte orders, widths and unaligned native addresses
 * @modules java.base/java.lang:open java.base/java.nio:open
 * @run main/othervm M3StringAtomBulkReadTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage M3StringAtomBulkReadTest
 * @run main/othervm -Xint -XX:-CompactStrings M3StringAtomBulkReadTest
 */

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

public class M3StringAtomBulkReadTest {
    private static final int SIZE = 300;
    private static final char[] UNITS = {0, 0x80, 0xff, 0x100, 0x5432, 0xd800, 0xdc03, 0xffff};
    private static Method mapped;
    private static Method getChars;
    private static Method getBytes;
    private static Field address;
    private static int checks;

    public static void main(String[] args) throws ReflectiveOperationException {
        Class<?> atom = Class.forName("java.lang.M3StringAtom");
        mapped = atom.getDeclaredMethod("mapped", Object.class, long.class, byte.class,
                boolean.class, int.class, byte.class, int.class, long.class, long.class);
        getChars = atom.getDeclaredMethod("getChars", int.class, int.class, char[].class, int.class);
        getBytes = atom.getDeclaredMethod("getBytes", int.class, int.class, byte[].class, int.class, byte.class);
        address = Buffer.class.getDeclaredField("address");
        mapped.setAccessible(true);
        getChars.setAccessible(true);
        getBytes.setAccessible(true);
        address.setAccessible(true);
        for (int width : new int[] {1, 2}) {
            for (ByteOrder order : new ByteOrder[] {ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN}) {
                for (int pad : new int[] {0, 1, 3}) {
                    verify(width, order, pad);
                }
            }
        }
        System.out.println("M3 atom range checks passed: " + checks);
    }

    private static void verify(int width, ByteOrder order, int pad) throws ReflectiveOperationException {
        ByteBuffer storage = ByteBuffer.allocateDirect(pad + SIZE * width).order(order);
        char[] units = new char[SIZE];
        for (int i = 0; i < SIZE; i++) {
            char value = UNITS[i % UNITS.length];
            if (width == 1) {
                value &= 0xff;
                storage.put(pad + i, (byte) value);
            } else {
                storage.putChar(pad + 2 * i, value);
            }
            units[i] = value;
        }
        Object atom = mapped.invoke(null, storage, address.getLong(storage) + pad, (byte) width,
                order == ByteOrder.BIG_ENDIAN, SIZE, (byte) (width - 1), 0, 0L, 0L);
        for (int count : new int[] {0, 1, 31, 63, 64, 65, 128, 257, SIZE}) {
            for (int start : new int[] {0, (SIZE - count) / 2, SIZE - count}) {
                for (int target : new int[] {0, 1, 2, 7}) {
                    char[] expected = new char[count + target + 2];
                    Arrays.fill(expected, (char) 0xdead);
                    char[] actual = expected.clone();
                    System.arraycopy(units, start, expected, target, count);
                    getChars.invoke(atom, start, start + count, actual, target);
                    if (!Arrays.equals(expected, actual)) throw new AssertionError("char range");
                    checks++;
                    for (byte coder : new byte[] {0, 1}) {
                        byte[] reference = new byte[((count + target) << coder) + 3];
                        Arrays.fill(reference, (byte) 0xaa);
                        byte[] copied = reference.clone();
                        ByteBuffer dest = ByteBuffer.wrap(reference).order(ByteOrder.nativeOrder());
                        for (int i = 0; i < count; i++) {
                            if (coder == 0) {
                                dest.put(target + i, (byte) units[start + i]);
                            } else {
                                dest.putChar((target + i) * 2, units[start + i]);
                            }
                        }
                        getBytes.invoke(atom, start, start + count, copied, target, coder);
                        if (!Arrays.equals(reference, copied)) throw new AssertionError("byte range");
                        checks++;
                    }
                }
            }
        }
        byte[] bytes = new byte[128];
        char[] chars = new char[64];
        failure(IndexOutOfBoundsException.class, getBytes, atom, -1, 64, bytes, 0, (byte) 0);
        failure(IndexOutOfBoundsException.class, getBytes, atom, 0, SIZE + 1, bytes, 0, (byte) 1);
        failure(IndexOutOfBoundsException.class, getBytes, atom, 10, 5, bytes, 0, (byte) 0);
        failure(IndexOutOfBoundsException.class, getBytes, atom, 0, 64, bytes, 1, (byte) 1);
        failure(IndexOutOfBoundsException.class, getBytes, atom, 0, 64, bytes, Integer.MIN_VALUE, (byte) 1);
        failure(IndexOutOfBoundsException.class, getBytes, atom, 0, 64, bytes, Integer.MAX_VALUE, (byte) 1);
        failure(IllegalArgumentException.class, getBytes, atom, 0, 64, bytes, 0, (byte) 2);
        failure(NullPointerException.class, getBytes, atom, 0, 0, null, 0, (byte) 1);
        failure(IndexOutOfBoundsException.class, getChars, atom, 0, 65, chars, 0);
        failure(NullPointerException.class, getChars, atom, 0, 0, null, 0);
        if (!Arrays.equals(bytes, new byte[128]) || !Arrays.equals(chars, new char[64])) {
            throw new AssertionError("rejected copy modified its destination");
        }
        checks++;
    }

    private static void failure(Class<? extends Throwable> expected, Method method, Object atom,
            Object... args) throws ReflectiveOperationException {
        try {
            method.invoke(atom, args);
        } catch (InvocationTargetException failure) {
            if (!expected.isInstance(failure.getCause())) throw failure;
            checks++;
            return;
        }
        throw new AssertionError("missing " + expected.getName());
    }
}
