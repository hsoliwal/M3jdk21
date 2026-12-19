/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 *
 * @test
 * @summary A failed JNI array copy leaves the answer of a token regex to the Java matcher
 * @modules java.base/java.lang:+open
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      -XX:+UnlockDiagnosticVMOptions -XX:NativeMemoryTracking=summary
 *      -XX:MallocLimit=internal:1m:oom TokenRegexAllocationFailure
 */

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * The VM option makes the copy of the token fingerprints (1 MiB) return NULL, and the VM does not
 * throw for it. The native matcher only rejects early, so the Java matcher has to answer.
 */
public class TokenRegexAllocationFailure {
    private static final int DOUBLINGS = 17;

    private static Field backing;

    public static void main(String[] args) throws Exception {
        backing = String.class.getDeclaredField("m3");
        backing.setAccessible(true);
        Class<?> text = Class.forName("java.lang.M3String");
        Class<?> regex = Class.forName("java.lang.M3StringTokenRegex");
        Class<?> builder = Class.forName("java.lang.M3StringTokenRegex$Builder");
        Class<?> quantifier = Class.forName("java.lang.M3StringTokenRegex$Quantifier");
        Object many = open(quantifier, "valueOf", String.class).invoke(null, "ZERO_OR_MORE");

        String token = fresh("token");
        String end = fresh("end");
        String source = token;
        for (int i = 0; i < DOUBLINGS; i++) source = source.concat(source);

        Object plan = open(regex, "builder").invoke(null);
        open(builder, "any", quantifier).invoke(plan, many);
        open(builder, "exact", text).invoke(plan, storage(end));
        Object pattern = open(builder, "build").invoke(plan);

        Method matches = open(regex, "matches", text);
        check(true, matches.invoke(pattern, storage(source.concat(end))));
        check(false, matches.invoke(pattern, storage(source.concat(token))));

        Method kernel = open(regex, "matches0", long[].class, long[].class, byte[].class,
                byte[].class);
        Object direct = kernel.invoke(null, new long[1 << DOUBLINGS], new long[1], new byte[1],
                new byte[1]);
        System.out.println("native result for " + (1 << DOUBLINGS) + " tokens: " + direct);
        if ((int) direct != -1) throw new AssertionError("the copy did not fail");
    }

    private static Method open(Class<?> owner, String name, Class<?>... parameters)
            throws ReflectiveOperationException {
        Method method = owner.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    private static Object storage(String value) throws IllegalAccessException {
        value.length();
        return backing.get(value);
    }

    private static String fresh(String value) {
        return new String(value.toCharArray());
    }

    private static void check(boolean expected, Object actual) {
        if (!actual.equals(expected)) {
            throw new AssertionError("expected " + expected + " but got " + actual);
        }
    }
}
