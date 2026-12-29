/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The readers of a unicode or hex escape refuse one that starts near 2^31 units with
 *          their own error: they bound it by the units left, as a sum would wrap there
 * @modules java.base/jdk.internal.mindex:+open java.base/jdk.m3.text:+open
 *          jdk.m3.paradigm/jdk.internal.m3.paradigm.context:+open
 * @run main EscapeBoundNearIntMaxTest
 */

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

public class EscapeBoundNearIntMaxTest {
    private static final String REGEX = "jdk.internal.mindex.M3RegExpCompiler";

    /**
     * Each reader reads its escape at a position whose sum with the length of the escape passes
     * Integer.MAX_VALUE. An input that long does not fit the test heap, so the position is put
     * past the end of a short input; at that position no escape fits either.
     */
    public static void main(String[] args) throws Exception {
        List<String> failures = new ArrayList<>();
        for (int at : new int[] {Integer.MAX_VALUE - 3, Integer.MAX_VALUE - 1}) {
            expect(failures, "M3RegExpCompiler \\u at " + at, REGEX + "$Unsupported",
                    "BAD_UNICODE", regex("0000", at, "unicodeEscape"));
            expect(failures, "M3RegExpCompiler \\x at " + at, REGEX + "$Unsupported",
                    "BAD_HEX", regex("00", at, "hexEscape"));
            expect(failures, "M3PrecomputePayload \\u at " + at,
                    "java.lang.IllegalArgumentException", "short unicode escape at " + at,
                    parser("jdk.m3.text.M3PrecomputePayload$Parser", "0000", "at", at, "hex4"));
            expect(failures, "Chrome2ApiJson \\u at " + at, "java.lang.IllegalArgumentException",
                    "Truncated unicode escape at index " + at,
                    parser("jdk.internal.m3.paradigm.context.Chrome2ApiJson$Parser", "0000",
                            "index", at, "unicode"));
        }
        if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
    }

    private static Throwable regex(String pattern, int at, String method) throws Exception {
        Constructor<?> constructor = Class.forName(REGEX)
                .getDeclaredConstructor(String.class, int.class);
        constructor.setAccessible(true);
        Object compiler = constructor.newInstance(pattern, 1_000);
        return call(compiler, "pos", at, method);
    }

    private static Throwable parser(String name, String input, String field, int at, String method)
            throws Exception {
        Constructor<?> constructor = Class.forName(name).getDeclaredConstructor(String.class);
        constructor.setAccessible(true);
        return call(constructor.newInstance(input), field, at, method);
    }

    /** Sets the position and reads the escape; returns what it threw, or null. */
    private static Throwable call(Object reader, String field, int at, String method)
            throws Exception {
        Field position = reader.getClass().getDeclaredField(field);
        position.setAccessible(true);
        position.setInt(reader, at);
        Method read = reader.getClass().getDeclaredMethod(method);
        read.setAccessible(true);
        try {
            read.invoke(reader);
            return null;
        } catch (InvocationTargetException e) {
            return e.getCause();
        }
    }

    private static void expect(List<String> failures, String what, String type, String message,
            Throwable thrown) {
        if (thrown == null) {
            failures.add(what + ": read an escape");
        } else if (!thrown.getClass().getName().equals(type)
                || !message.equals(thrown.getMessage())) {
            failures.add(what + ": " + thrown + " instead of " + type + ": " + message);
        }
    }
}
