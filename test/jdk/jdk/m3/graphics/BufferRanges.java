/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Hitesh Soliwal and contributors
 */

/*
 * @test
 * @summary Buffer ranges are checked in Java, before the native graphics library is called
 * @modules jdk.m3.graphics
 *          jdk.unsupported
 * @run main/othervm -Dm3.graphics.staticLoad=false BufferRanges
 */

import java.lang.reflect.Field;

import jdk.m3.graphics.M3Data;
import jdk.m3.graphics.M3StreamAsset;
import sun.misc.Unsafe;

public class BufferRanges {
    // A data object that knows its size without the library.
    private static final class SizedData extends M3Data {
        long size;

        SizedData() {
            super(1);
        }

        @Override
        public long getSize() {
            return size;
        }
    }

    public static void main(String[] args) throws Exception {
        Field field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        Unsafe unsafe = (Unsafe) field.get(null);

        // The constructors need the library, so leave them out.
        var stream = (M3StreamAsset) unsafe.allocateInstance(M3StreamAsset.class);
        byte[] buffer = new byte[4];
        for (int size : new int[] {5, -1, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            expect(IndexOutOfBoundsException.class, () -> stream.read(buffer, size));
            expect(IndexOutOfBoundsException.class, () -> stream.peek(buffer, size));
        }
        expect(NullPointerException.class, () -> stream.read(null, 0));
        expect(NullPointerException.class, () -> stream.peek(null, 0));
        for (int size : new int[] {0, 3, 4}) {
            // The library is not loaded: a valid range gets as far as the native method.
            expect(UnsatisfiedLinkError.class, () -> stream.read(buffer, size));
            expect(UnsatisfiedLinkError.class, () -> stream.peek(buffer, size));
        }

        var data = (SizedData) unsafe.allocateInstance(SizedData.class);
        data.size = 4;
        long[][] outside = {{0, 5}, {4, 1}, {5, 0}, {-1, 1}, {0, -1}, {1, Long.MAX_VALUE}};
        for (long[] range : outside) {
            expect(IndexOutOfBoundsException.class, () -> data.getBytes(range[0], range[1]));
        }
        for (long[] range : new long[][] {{0, 4}, {4, 0}, {1, 2}}) {
            expect(UnsatisfiedLinkError.class, () -> data.getBytes(range[0], range[1]));
        }
        expect(UnsatisfiedLinkError.class, () -> data.getBytes());

        // More bytes than an array can hold.
        data.size = 1L << 33;
        expect(ArithmeticException.class, () -> data.getBytes(0, 1L << 32));
    }

    private static void expect(Class<? extends Throwable> type, Runnable action) {
        try {
            action.run();
        } catch (Throwable problem) {
            if (problem.getClass() == type) return;
            throw new AssertionError("expected " + type.getName(), problem);
        }
        throw new AssertionError("expected " + type.getName() + ", nothing was thrown");
    }
}
