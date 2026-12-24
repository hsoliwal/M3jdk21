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
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License
 * version 2 for more details.
 */

/*
 * @test
 * @summary M3 String.indent initial capacity stays bounded at large line counts
 * @modules java.base/java.lang:+open
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3StringIndentCapacityTest
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

public final class M3StringIndentCapacityTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        Method capacity = Class.forName("java.lang.M3String")
                .getDeclaredMethod("indentInitialCapacity", int.class);
        capacity.setAccessible(true);

        expect(capacity, 0, 2);
        expect(capacity, 1, 3);
        expect(capacity, 100, 300);
        expect(capacity, 715_827_882, 1 << 20);
        expect(capacity, 715_827_883, 1 << 20);
        expect(capacity, Integer.MAX_VALUE, 1 << 20);
        rejectNegative(capacity);
        System.out.println("M3_STRING_INDENT_CAPACITY_PASS checks=" + checks);
    }

    private static void expect(Method method, int lines, int expected) throws Exception {
        int actual = (Integer) method.invoke(null, lines);
        checks++;
        if (actual != expected) {
            throw new AssertionError("lines=" + lines + ": " + actual + " != " + expected);
        }
    }

    private static void rejectNegative(Method method) throws Exception {
        try {
            method.invoke(null, -1);
        } catch (InvocationTargetException expected) {
            if (expected.getCause() instanceof IllegalArgumentException) {
                checks++;
                return;
            }
            throw expected;
        }
        throw new AssertionError("negative line count accepted");
    }
}
