/*
 * Copyright (c) 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: GPL-2.0-only WITH Classpath-exception-2.0
 */

/*
 * @test
 * @summary Primitive hash capacity preserves its floor, power-of-two boundaries and overflow refusal
 * @modules java.base/jdk.internal.m3:open
 * @run main/othervm IntAlgorithmsCapacityTest
 * @run main/othervm -Xint IntAlgorithmsCapacityTest
 */

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Random;

public class IntAlgorithmsCapacityTest {
    private static final int MAX_CAPACITY = 1 << 30;
    private static final int MAX_LENGTH = MAX_CAPACITY / 2;

    public static void main(String[] args) throws Throwable {
        Class<?> owner = Class.forName("jdk.internal.m3.IntAlgorithms");
        MethodHandle atom = MethodHandles.privateLookupIn(owner, MethodHandles.lookup())
                .findStatic(owner, "tableCapacity", MethodType.methodType(int.class, int.class));

        for (int exponent = 0; exponent <= 30; exponent++) {
            int boundary = 1 << exponent;
            for (int offset = -3; offset <= 3; offset++) {
                check(atom, boundary + offset);
            }
        }
        for (int length : new int[]{Integer.MIN_VALUE, -1, 0, 1, 2, Integer.MAX_VALUE}) {
            check(atom, length);
        }
        Random random = new Random(0x4d33434150L);
        for (int i = 0; i < 4000; i++) {
            check(atom, random.nextInt(MAX_LENGTH));
            check(atom, random.nextInt());
        }
    }

    private static void check(MethodHandle atom, int length) throws Throwable {
        if (length > MAX_LENGTH) {
            try {
                int unexpected = (int) atom.invokeExact(length);
                throw new AssertionError("accepted length " + length + ": " + unexpected);
            } catch (OutOfMemoryError expected) {
                if (!"M3 primitive hash capacity exceeded".equals(expected.getMessage())) {
                    throw new AssertionError("wrong capacity refusal", expected);
                }
            }
            return;
        }

        long required = 2L * length;
        int expected = 2;
        while (expected < required) {
            expected *= 2;
        }
        int actual = (int) atom.invokeExact(length);
        if (expected != actual) {
            throw new AssertionError(length + " expected capacity " + expected + " but got " + actual);
        }
    }
}

