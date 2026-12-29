/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 * GPLv2 with the Classpath exception.
 */

/*
 * @test
 * @summary Compare native atom payloads against checked byte and char array slices
 * @modules java.base/java.lang:open java.base/java.nio:open
 * @run main/othervm M3StringAtomHeapEqualityTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage M3StringAtomHeapEqualityTest
 * @run main/othervm -Xint -XX:-CompactStrings M3StringAtomHeapEqualityTest
 */

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

public class M3StringAtomHeapEqualityTest {
    private static final int[] LENGTHS = {0, 1, 3, 4, 7, 8, 9, 15, 16, 17, 31, 32, 33, 63, 64, 65, 129, 257};
    private static final char[] UNITS = {0, 0xff, 0x80, 0x7f, 0x100, 0xfeff, 0xd800, 0xdc00, 0xffff};
    private static final int HEAP_OFFSET = 3;
    private static final byte LATIN = 0;
    private static final byte UTF16 = 1;
    private static MethodHandle mapped;
    private static MethodHandle compact;
    private static MethodHandle latin;
    private static MethodHandle chars;
    private static MethodHandle whole;
    private static Field address;
    private static int checks;

    public static void main(String[] args) throws Throwable {
        Class<?> type = Class.forName("java.lang.M3StringAtom");
        mapped = method(type, "mapped", Object.class, long.class, byte.class, boolean.class,
                int.class, byte.class, int.class, long.class, long.class);
        compact = method(type, "contentEqualsCompactBytes", byte[].class, int.class, int.class, byte.class, byte.class);
        latin = method(type, "contentEqualsLatin1Bytes", byte[].class, int.class, int.class, byte.class);
        chars = method(type, "contentEquals", char[].class, int.class, int.class, byte.class);
        whole = method(type, "contentEquals", byte[].class, byte.class);
        address = Buffer.class.getDeclaredField("address");
        address.setAccessible(true);
        for (int length : LENGTHS) {
            for (boolean big : new boolean[] {false, true}) {
                for (int nativeOffset : new int[] {0, 1, 3}) {
                    exercise(length, 1, big, LATIN, false, nativeOffset);
                    exercise(length, 1, big, UTF16, false, nativeOffset);
                    exercise(length, 2, big, LATIN, false, nativeOffset);
                    exercise(length, 2, big, UTF16, false, nativeOffset);
                    exercise(length, 2, big, UTF16, true, nativeOffset);
                }
            }
        }
        validation();
        System.out.println("M3 atom heap equality checks passed: " + checks);
    }

    private static MethodHandle method(Class<?> type, String name, Class<?>... params) throws Exception {
        var candidate = type.getDeclaredMethod(name, params);
        candidate.setAccessible(true);
        return MethodHandles.lookup().unreflect(candidate);
    }

    private static Object atom(char[] units, int width, boolean big, byte coder, int offset) throws Throwable {
        var bytes = ByteBuffer.allocateDirect(units.length * width + offset + 8)
                .order(big ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < units.length; i++) {
            if (width == 1) {
                bytes.put(offset + i, (byte) units[i]);
            } else {
                bytes.putChar(offset + 2 * i, units[i]);
            }
        }
        return mapped.invoke(bytes, address.getLong(bytes) + offset, (byte) width, big,
                units.length, coder, 0, 1L, 0L);
    }

    private static void exercise(int length, int width, boolean big, byte coder, boolean wide, int nativeOffset)
            throws Throwable {
        char[] units = new char[length];
        for (int i = 0; i < length; i++) {
            units[i] = (char) (UNITS[i % UNITS.length] & (wide ? 0xffff : 0xff));
        }
        Object atom = atom(units, width, big, coder, nativeOffset);
        char[] guarded = new char[HEAP_OFFSET + length + 4];
        Arrays.fill(guarded, '\u7ace');
        System.arraycopy(units, 0, guarded, HEAP_OFFSET, length);
        check((boolean) chars.invoke(atom, guarded, HEAP_OFFSET, length, coder), "char equality");
        for (int i = 0; i < length; i++) {
            guarded[HEAP_OFFSET + i] ^= 1;
            check(!(boolean) chars.invoke(atom, guarded, HEAP_OFFSET, length, coder), "char mismatch");
            guarded[HEAP_OFFSET + i] ^= 1;
        }

        for (byte sourceCoder : new byte[] {LATIN, UTF16}) {
            int origin = HEAP_OFFSET << sourceCoder;
            int byteLength = length << sourceCoder;
            byte[] data = new byte[origin + byteLength + 5];
            Arrays.fill(data, (byte) 0x5a);
            ByteBuffer buffer = ByteBuffer.wrap(data).order(ByteOrder.nativeOrder());
            boolean representable = true;
            for (int i = 0; i < length; i++) {
                if (sourceCoder == LATIN) {
                    representable &= units[i] <= 0xff;
                    data[origin + i] = (byte) units[i];
                } else {
                    buffer.putChar(origin + 2 * i, units[i]);
                }
            }
            check((boolean) compact.invoke(atom, data, HEAP_OFFSET, length, sourceCoder, coder) == representable,
                    "compact equality");
            if (sourceCoder == LATIN) {
                check((boolean) latin.invoke(atom, data, HEAP_OFFSET, length, coder) == representable,
                        "Latin-1 equality");
            }
            byte[] naked = Arrays.copyOfRange(data, origin, origin + byteLength);
            if (sourceCoder == coder) {
                check((boolean) whole.invoke(atom, naked, coder) == representable, "whole equality");
                if (sourceCoder == UTF16) {
                    check((boolean) whole.invoke(atom, Arrays.copyOf(naked, byteLength + 1), coder) == representable,
                            "unused odd byte");
                }
            }
            for (int i = 0; i < byteLength; i++) {
                data[origin + i] ^= 1;
                check(!(boolean) compact.invoke(atom, data, HEAP_OFFSET, length, sourceCoder, coder), "compact mismatch");
                if (sourceCoder == LATIN) {
                    check(!(boolean) latin.invoke(atom, data, HEAP_OFFSET, length, coder), "Latin-1 mismatch");
                }
                if (sourceCoder == coder) {
                    naked[i] ^= 1;
                    check(!(boolean) whole.invoke(atom, naked, coder), "whole mismatch");
                    naked[i] ^= 1;
                }
                data[origin + i] ^= 1;
            }
        }
    }

    private static void validation() throws Throwable {
        Object atom = atom(new char[] {'a', 'b'}, 1, true, LATIN, 1);
        byte[] bytes = {'a', 'b', 'c'};
        char[] units = {'a', 'b', 'c'};
        check(!(boolean) whole.invoke(atom, (byte[]) null, UTF16), "whole coder precedes null");
        expect(NullPointerException.class, () -> { boolean ignored = (boolean) whole.invoke(atom, (byte[]) null, LATIN); });
        expect(NullPointerException.class, () -> { boolean ignored = (boolean) latin.invoke(atom, (byte[]) null, 0, 0, UTF16); });
        expect(NullPointerException.class, () -> { boolean ignored = (boolean) compact.invoke(atom, (byte[]) null, 0, 0, (byte) 9, UTF16); });
        expect(NullPointerException.class, () -> { boolean ignored = (boolean) chars.invoke(atom, (char[]) null, 0, 0, UTF16); });
        check(!(boolean) compact.invoke(atom, bytes, -1, 8, (byte) 9, LATIN), "compact invalid coder precedes bounds");
        for (int[] range : new int[][] {{-1, 1}, {0, -1}, {1, Integer.MAX_VALUE}, {Integer.MAX_VALUE, 1}}) {
            expect(IndexOutOfBoundsException.class, () -> { boolean ignored = (boolean) compact.invoke(atom, bytes, range[0], range[1], LATIN, UTF16); });
            expect(IndexOutOfBoundsException.class, () -> { boolean ignored = (boolean) latin.invoke(atom, bytes, range[0], range[1], UTF16); });
            expect(IndexOutOfBoundsException.class, () -> { boolean ignored = (boolean) chars.invoke(atom, units, range[0], range[1], UTF16); });
        }
        expect(IndexOutOfBoundsException.class, () -> { boolean ignored = (boolean) compact.invoke(atom, bytes, 0, 2, UTF16, LATIN); });
        // The trusted mapped factory accepts a coder byte. Exercise the historical scalar
        // convention with enough heap storage for all eight UTF-16 units and additional padding.
        char[] spelling = {'u', 'n', 'k', 'n', 'o', 'w', 'n', '!'};
        Object unusual = atom(spelling, 2, ByteOrder.nativeOrder() == ByteOrder.BIG_ENDIAN, (byte) 2, 1);
        byte[] padded = new byte[spelling.length * 4];
        ByteBuffer view = ByteBuffer.wrap(padded).order(ByteOrder.nativeOrder());
        for (int i = 0; i < spelling.length; i++) view.putChar(i * 2, spelling[i]);
        check((boolean) whole.invoke(unusual, padded, (byte) 2), "nonstandard coder scalar equality");
        view.putChar(2, 'X');
        check(!(boolean) whole.invoke(unusual, padded, (byte) 2), "nonstandard coder scalar inequality");
        check(!(boolean) whole.invoke(atom, bytes, LATIN), "whole length");
        check(!(boolean) chars.invoke(atom, units, 0, 1, LATIN), "char length");
        check(!(boolean) latin.invoke(atom, bytes, 0, 1, LATIN), "Latin-1 length");
        check(!(boolean) compact.invoke(atom, bytes, 0, 1, LATIN, LATIN), "compact length");
        check(!(boolean) chars.invoke(atom, units, 0, 2, UTF16), "char target coder");
        check(!(boolean) latin.invoke(atom, bytes, 0, 2, UTF16), "Latin-1 target coder");
        check(!(boolean) compact.invoke(atom, bytes, 0, 2, LATIN, UTF16), "compact target coder");
    }

    private interface Call { void run() throws Throwable; }

    private static void expect(Class<? extends Throwable> type, Call call) throws Throwable {
        try {
            call.run();
        } catch (Throwable e) {
            if (!type.isInstance(e)) throw e;
            checks++;
            return;
        }
        throw new AssertionError("Expected " + type.getName());
    }

    private static void check(boolean result, String context) {
        if (!result) throw new AssertionError(context);
        checks++;
    }
}
