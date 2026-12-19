/*
 * Copyright 2026 Hitesh Soliwal and contributors.
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Call every default and static method of the added functional interfaces and check the
 *          order of the calls, the arguments, the results, the failures and the null checks
 * @modules java.base
 *          jdk.m3.function
 * @run main FunctionDefaultMethods
 */

import java.lang.invoke.MethodType;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class FunctionDefaultMethods {
    private static final int ROUNDS = 4;
    private static final List<String> FAILURES = new ArrayList<>();
    private static final List<Call> CALLS = new ArrayList<>();
    private static int checks;
    private static String subject;

    /** One call of a recording callback. */
    private record Call(String callee, Object... arguments) {
        boolean matches(Call other) {
            return callee.equals(other.callee) && arguments.length == other.arguments.length
                    && allIdentical(arguments, other.arguments);
        }

        @Override
        public String toString() {
            return callee + Arrays.toString(arguments);
        }
    }

    public static void main(String[] args) throws Throwable {
        checkPackage("java.base", "java.util.function.ext");
        checkPackage("java.base", "java.util.function.checked");
        checkPackage("jdk.m3.function", "jdk.m3.function");
        System.out.println("FunctionDefaultMethods: " + checks + " checks, "
                + FAILURES.size() + " failures");
        if (!FAILURES.isEmpty()) {
            FAILURES.stream().limit(50).forEach(System.out::println);
            throw new AssertionError(FAILURES.size() + " failures, first: " + FAILURES.get(0));
        }
    }

    private static void checkPackage(String module, String name) throws Throwable {
        int types = 0;
        int methods = 0;
        Path directory = Path.of(URI.create("jrt:/" + module + "/" + name.replace('.', '/')));
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*.class")) {
            for (Path file : files) {
                String simpleName = file.getFileName().toString().replace(".class", "");
                if (simpleName.equals("package-info")) {
                    continue;
                }
                Class<?> type = Class.forName(name + "." + simpleName);
                types++;
                for (Method method : type.getMethods()) {
                    if (!Modifier.isAbstract(method.getModifiers())) {
                        subject = type.getName() + "." + method.getName();
                        for (int round = 0; round < ROUNDS; round++) {
                            checkMethod(type, functionalMethod(type), method, round);
                        }
                        methods++;
                    }
                }
            }
        }
        System.out.println(name + ": " + types + " interfaces, " + methods + " methods");
        check(methods > 0, "nothing to check in " + name);
    }

    private static void checkMethod(Class<?> type, Method main, Method method, int round)
            throws Throwable {
        Object[] arguments = values(main.getParameterTypes(), round);
        switch (method.getName()) {
            case "andThen" -> checkAndThen(type, main, method, arguments, round);
            case "compose" -> checkCompose(type, main, method, round);
            case "and" -> checkShortCircuit(type, main, method, arguments, true);
            case "or" -> checkShortCircuit(type, main, method, arguments, false);
            case "negate" -> {
                for (boolean result : new boolean[] {true, false}) {
                    Object negated = method.invoke(callback(type, "this", result));
                    expect(main, negated, arguments, !result, new Call("this", arguments));
                }
            }
            case "reversed" -> {
                for (int result : new int[] {Integer.MIN_VALUE, 0, 7}) {
                    Object reversed = method.invoke(callback(type, "this", result));
                    expect(main, reversed, arguments, result,
                            new Call("this", arguments[1], arguments[0]));
                }
            }
            case "thenComparing" -> {
                for (int result : new int[] {Integer.MIN_VALUE, 7}) {
                    expect(main, compose(method, callback(type, "this", result),
                            callback(type, "other", 99)), arguments, result,
                            new Call("this", arguments));
                }
                expect(main, compose(method, callback(type, "this", 0),
                        callback(type, "other", 99)), arguments, 99,
                        new Call("this", arguments), new Call("other", arguments));
            }
            case "identity" -> expect(main, method.invoke(null), arguments, arguments[0]);
            case "naturalOrder" -> {
                Class<?> primitive = main.getParameterTypes()[0];
                Method compare = MethodType.methodType(primitive).wrap().returnType()
                        .getMethod("compare", primitive, primitive);
                for (int i = 0; i < ROUNDS; i++) {
                    Object[] pair = {value(primitive, round), value(primitive, i)};
                    expect(main, method.invoke(null), pair, compare.invoke(null, pair));
                }
            }
            default -> check(false, "no rule for this method");
        }
    }

    private static void checkAndThen(Class<?> type, Method main, Method method,
            Object[] arguments, int round) throws Throwable {
        Class<?> other = method.getParameterTypes()[0];
        Method otherMain = functionalMethod(other);
        Method composedMain = functionalMethod(method.getReturnType());
        Object result = value(main.getReturnType(), round);
        Object otherResult = value(otherMain.getReturnType(), round + 1);
        Object[] passed = main.getReturnType() == void.class ? arguments : new Object[] {result};
        Call first = new Call("this", arguments);
        Call second = new Call("other", passed);
        expect(composedMain, compose(method, callback(type, "this", result),
                callback(other, "other", otherResult)), arguments, otherResult, first, second);
        Throwable failure = failure(main);
        expect(composedMain, compose(method, callback(type, "this", failure),
                callback(other, "other", otherResult)), arguments, failure, first);
        Throwable otherFailure = failure(otherMain);
        expect(composedMain, compose(method, callback(type, "this", result),
                callback(other, "other", otherFailure)), arguments, otherFailure, first, second);
    }

    private static void checkCompose(Class<?> type, Method main, Method method, int round)
            throws Throwable {
        Class<?> other = method.getParameterTypes()[0];
        Method otherMain = functionalMethod(other);
        Method composedMain = functionalMethod(method.getReturnType());
        Object[] arguments = values(composedMain.getParameterTypes(), round);
        Object result = value(main.getReturnType(), round);
        Object otherResult = value(otherMain.getReturnType(), round + 1);
        Call first = new Call("other", arguments);
        expect(composedMain, compose(method, callback(type, "this", result),
                callback(other, "other", otherResult)), arguments, result,
                first, new Call("this", otherResult));
        Throwable failure = failure(otherMain);
        expect(composedMain, compose(method, callback(type, "this", result),
                callback(other, "other", failure)), arguments, failure, first);
    }

    private static void checkShortCircuit(Class<?> type, Method main, Method method,
            Object[] arguments, boolean continuesOn) throws Throwable {
        Call first = new Call("this", arguments);
        Call second = new Call("other", arguments);
        for (boolean otherResult : new boolean[] {true, false}) {
            Object other = callback(type, "other", otherResult);
            expect(main, compose(method, callback(type, "this", continuesOn), other),
                    arguments, otherResult, first, second);
            expect(main, compose(method, callback(type, "this", !continuesOn), other),
                    arguments, !continuesOn, first);
        }
        Throwable failure = failure(main);
        expect(main, compose(method, callback(type, "this", failure),
                callback(type, "other", true)), arguments, failure, first);
    }

    /** Combines two callbacks; that must call neither and must refuse null at once. */
    private static Object compose(Method method, Object target, Object other) throws Throwable {
        CALLS.clear();
        Object composed = method.invoke(target, other);
        check(composed != null, "no composed function");
        try {
            method.invoke(target, (Object) null);
            check(false, "null was accepted");
        } catch (InvocationTargetException e) {
            check(e.getCause() instanceof NullPointerException, "null gave " + e.getCause());
        }
        check(CALLS.isEmpty(), "called during composition: " + CALLS);
        return composed;
    }

    /** Calls a function and compares its result or failure and the recorded calls. */
    private static void expect(Method main, Object function, Object[] arguments, Object expected,
            Call... calls) throws Throwable {
        CALLS.clear();
        Object actual;
        try {
            actual = main.invoke(function, arguments);
        } catch (InvocationTargetException e) {
            actual = e.getCause();
        }
        check(identical(expected, actual), "gave " + actual + " instead of " + expected);
        boolean same = CALLS.size() == calls.length;
        for (int i = 0; same && i < calls.length; i++) {
            same = calls[i].matches(CALLS.get(i));
        }
        check(same, "made the calls " + CALLS + " instead of " + Arrays.toString(calls));
    }

    /** Records each call, then returns the result or throws it if it is a throwable. */
    private static Object callback(Class<?> type, String callee, Object result) {
        return Proxy.newProxyInstance(FunctionDefaultMethods.class.getClassLoader(),
                new Class<?>[] {type}, (proxy, method, arguments) -> {
                    if (method.isDefault()) {
                        return InvocationHandler.invokeDefault(proxy, method, arguments);
                    }
                    CALLS.add(new Call(callee, arguments == null ? new Object[0] : arguments));
                    if (result instanceof Throwable failure) {
                        throw failure;
                    }
                    return result;
                });
    }

    private static Method functionalMethod(Class<?> type) {
        List<Method> methods = Arrays.stream(type.getMethods())
                .filter(method -> Modifier.isAbstract(method.getModifiers())).toList();
        if (methods.size() != 1) {
            throw new AssertionError(type + " has the abstract methods " + methods);
        }
        return methods.get(0);
    }

    private static Throwable failure(Method main) throws Exception {
        Class<?>[] declared = main.getExceptionTypes();
        return declared.length == 0 ? new IllegalStateException("expected")
                : (Throwable) declared[0].getConstructor(String.class).newInstance("expected");
    }

    private static Object[] values(Class<?>[] types, int round) {
        Object[] values = new Object[types.length];
        for (int i = 0; i < values.length; i++) {
            values[i] = value(types[i], round + i);
        }
        return values;
    }

    /** Values that a narrowing or a detour through another primitive type would change. */
    private static Object value(Class<?> type, int round) {
        int i = round & 3;
        return switch (type.getName()) {
            case "void" -> null;
            case "boolean" -> i % 2 == 0;
            case "byte" -> new byte[] {Byte.MIN_VALUE, Byte.MAX_VALUE, -1, 85}[i];
            case "char" -> new char[] {'￿', '\ud800', 'Ā', 'a'}[i];
            case "short" -> new short[] {Short.MIN_VALUE, Short.MAX_VALUE, 0x1234, -2}[i];
            case "int" -> new int[] {Integer.MIN_VALUE, Integer.MAX_VALUE, 0x1000001, 70000}[i];
            case "long" -> new long[] {Long.MIN_VALUE, Long.MAX_VALUE, (1L << 53) + 1, -2}[i];
            case "float" -> new float[] {Float.NaN, -0.0f, 0.1f, Float.MAX_VALUE}[i];
            case "double" -> new double[] {Double.NaN, -0.0, 0.1, Double.MIN_VALUE}[i];
            default -> round == 2 ? null : new Object();
        };
    }

    private static boolean allIdentical(Object[] expected, Object[] actual) {
        for (int i = 0; i < expected.length; i++) {
            if (!identical(expected[i], actual[i])) {
                return false;
            }
        }
        return true;
    }

    /** Boxed primitives must have the same type and bits, references must be the same object. */
    private static boolean identical(Object expected, Object actual) {
        return expected instanceof Number || expected instanceof Character
                || expected instanceof Boolean ? expected.equals(actual) : expected == actual;
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            FAILURES.add(subject + ": " + message);
        }
    }
}
