/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary A hash function gives the same values after it was written and read again
 * @modules java.base/jdk.internal.m3.hash
 * @run main HashSerializationTest
 */

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import jdk.internal.m3.hash.LongHashFunction;
import jdk.internal.m3.hash.LongTupleHashFunction;

public final class HashSerializationTest {
    private static final byte[] TEXT = "a text of more than thirty-two bytes".getBytes();

    private HashSerializationTest() { }

    public static void main(String[] args) throws Exception {
        int functions = 0;
        for (Class<?> type : new Class<?>[] {LongHashFunction.class, LongTupleHashFunction.class}) {
            for (Method factory : type.getMethods()) {
                if (!Modifier.isStatic(factory.getModifiers()) || factory.getReturnType() != type) {
                    continue;
                }
                Object[] seeds = new Object[factory.getParameterCount()];
                Arrays.fill(seeds, 0x123456789abcdefL);
                Object function = factory.invoke(null, seeds);
                String name = factory + " " + Arrays.toString(seeds);
                Object copy = copy(function);
                if (function instanceof LongHashFunction one) {
                    check(name, values(one), values((LongHashFunction) copy));
                } else {
                    tuples(name, (LongTupleHashFunction) function, (LongTupleHashFunction) copy);
                }
                functions++;
            }
        }
        if (functions < 25) throw new AssertionError("only " + functions + " functions");
    }

    private static Object copy(Object function) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var out = new ObjectOutputStream(bytes)) {
            out.writeObject(function);
        }
        try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return in.readObject();
        }
    }

    private static long[] values(LongHashFunction function) {
        return new long[] {function.hashVoid(), function.hashByte((byte) 1), function.hashInt(2),
            function.hashLong(3), function.hashBytes(new byte[0]), function.hashBytes(TEXT)};
    }

    private static void tuples(String name, LongTupleHashFunction function,
            LongTupleHashFunction copy) {
        check(name, function.hashVoid(), copy.hashVoid());
        check(name, function.hashLong(3), copy.hashLong(3));
        check(name, function.hashBytes(new byte[0]), copy.hashBytes(new byte[0]));
        check(name, function.hashBytes(TEXT), copy.hashBytes(TEXT));
        for (LongTupleHashFunction each : new LongTupleHashFunction[] {function, copy}) {
            try {
                each.hashVoid(new long[1]);
            } catch (IllegalArgumentException expected) {
                continue;
            }
            throw new AssertionError(name + " wrote into a short array");
        }
    }

    private static void check(String name, long[] expected, long[] actual) {
        if (!Arrays.equals(expected, actual)) {
            throw new AssertionError(name + ": " + Arrays.toString(expected) + " became "
                    + Arrays.toString(actual));
        }
    }
}
