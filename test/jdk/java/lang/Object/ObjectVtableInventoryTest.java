/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Seal the seven-entry Object vtable reserved by HotSpot (the five Java 21
 *          virtual methods plus toAdapter and toAdpater) and its virtual dispatch
 *          through instance, override and array receivers
 * @run main/othervm ObjectVtableInventoryTest
 * @run main/othervm -Xint ObjectVtableInventoryTest
 */

import java.io.Serializable;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;

/**
 * HotSpot's {@code ClassLoader::compute_Object_vtable} hard-codes the number of
 * java.lang.Object vtable entries before any array klass is created. If Object's
 * overridable methods and that reservation drift apart, array receivers dispatch
 * through the wrong slot. This test seals the exact inventory by name, descriptor and
 * modifiers and drives every entry through megamorphic Object-typed call sites.
 */
public class ObjectVtableInventoryTest {
    private static final List<String> OBJECT_VTABLE = List.of(
            "clone()Ljava/lang/Object;",
            "equals(Ljava/lang/Object;)Z",
            "finalize()V",
            "hashCode()I",
            "toAdapter(Ljava/lang/Class;)Ljava/lang/Object;",
            "toAdpater(Ljava/lang/Class;)Ljava/lang/Object;",
            "toString()Ljava/lang/String;");
    private static final int ITERATIONS = 20_000;
    private static int checks;

    static final class OverridesAlias {
        int aliasCalls;
        @Override
        public <T> T toAdpater(Class<T> type) {
            aliasCalls++;
            return super.toAdpater(type);
        }
    }

    static final class OverridesAdapter {
        int adapterCalls;
        @Override
        public <T> T toAdapter(Class<T> type) {
            adapterCalls++;
            return super.toAdapter(type);
        }
    }

    public static void main(String[] args) throws Exception {
        inventory();
        Object[] receivers = {
            new Object(), new int[1], new long[1][1], new String[1], new Object[0],
            new Runnable[0], new OverridesAlias(), new OverridesAdapter(), "text"
        };
        for (int i = 0; i < ITERATIONS; i++) {
            for (Object receiver : receivers) {
                dispatch(receiver);
            }
        }
        for (Object receiver : receivers) {
            expectNullPointer(receiver, true);
            expectNullPointer(receiver, false);
        }
        overrides();
        System.out.println("PASS: " + checks + " Object vtable checks");
    }

    private static void inventory() throws Exception {
        List<String> virtual = Arrays.stream(Object.class.getDeclaredMethods())
                .filter(method -> !Modifier.isStatic(method.getModifiers())
                        && !Modifier.isPrivate(method.getModifiers())
                        && !Modifier.isFinal(method.getModifiers()))
                .map(method -> method.getName() + MethodType.methodType(
                        method.getReturnType(), method.getParameterTypes()).toMethodDescriptorString())
                .sorted().toList();
        check(virtual.equals(OBJECT_VTABLE), "Object vtable inventory drifted: " + virtual);
        // The five Java 21 virtual methods keep their Java 21 modifiers.
        modifiers("clone", Modifier.PROTECTED | Modifier.NATIVE);
        modifiers("equals", Modifier.PUBLIC, Object.class);
        modifiers("finalize", Modifier.PROTECTED);
        modifiers("hashCode", Modifier.PUBLIC | Modifier.NATIVE);
        modifiers("toString", Modifier.PUBLIC);
        Deprecated deprecated = Object.class.getDeclaredMethod("finalize").getAnnotation(Deprecated.class);
        check(deprecated != null && deprecated.forRemoval() && "9".equals(deprecated.since()),
                "finalize lost its Java 21 deprecation");
        // The M3 entries are public, overridable and not native.
        modifiers("toAdapter", Modifier.PUBLIC, Class.class);
        modifiers("toAdpater", Modifier.PUBLIC, Class.class);
    }

    private static void modifiers(String name, int expected, Class<?>... parameters) throws Exception {
        Method method = Object.class.getDeclaredMethod(name, parameters);
        int actual = method.getModifiers() & (Modifier.PUBLIC | Modifier.PROTECTED | Modifier.PRIVATE
                | Modifier.STATIC | Modifier.FINAL | Modifier.NATIVE | Modifier.SYNCHRONIZED);
        check(actual == expected, name + " modifiers " + Modifier.toString(actual)
                + " != " + Modifier.toString(expected));
    }

    private static void dispatch(Object receiver) {
        Class<?> type = receiver.getClass();
        check(receiver.toAdapter(Object.class) == receiver, "toAdapter self", type);
        check(receiver.toAdpater(Object.class) == receiver, "toAdpater self", type);
        check(receiver.toAdapter(type) == receiver, "toAdapter exact", type);
        check(receiver.toAdpater(type) == receiver, "toAdpater exact", type);
        if (type.isArray()) {
            check(receiver.toAdapter(Cloneable.class) == receiver, "array Cloneable", type);
            check(receiver.toAdpater(Serializable.class) == receiver, "array Serializable", type);
            check(receiver.toAdapter(String.class) == null, "array toAdapter String", type);
            check(receiver.toAdpater(String.class) == null, "array toAdpater String", type);
            check(receiver.toAdpater(int.class) == null, "array primitive", type);
        }
        check(receiver.equals(receiver), "equals", type);
        check(receiver.hashCode() == receiver.hashCode(), "hashCode", type);
        check(receiver.toString() != null, "toString", type);
    }

    private static void expectNullPointer(Object receiver, boolean alias) {
        try {
            Object ignored = alias ? receiver.toAdpater(null) : receiver.toAdapter(null);
            throw new AssertionError("null Class accepted by " + receiver.getClass()
                    + (alias ? " toAdpater " : " toAdapter ") + ignored);
        } catch (NullPointerException expected) {
            checks++;
        }
    }

    private static void overrides() {
        OverridesAlias alias = new OverridesAlias();
        Object aliasView = alias;
        int before = alias.aliasCalls;
        check(aliasView.toAdpater(Object.class) == alias, "alias override result");
        check(alias.aliasCalls == before + 1, "alias override was not dispatched");
        check(aliasView.toAdapter(Object.class) == alias, "adapter beside alias override");
        check(alias.aliasCalls == before + 1, "toAdapter must not route through the alias");

        OverridesAdapter adapter = new OverridesAdapter();
        Object adapterView = adapter;
        before = adapter.adapterCalls;
        check(adapterView.toAdapter(String.class) == null, "adapter override result");
        check(adapter.adapterCalls == before + 1, "adapter override was not dispatched");
        check(adapterView.toAdpater(Object.class) == adapter, "alias delegating to adapter override");
        check(adapter.adapterCalls == before + 2, "alias must delegate virtually to toAdapter");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void check(boolean condition, String label, Class<?> receiverType) {
        checks++;
        if (!condition) {
            throw new AssertionError(label + " " + receiverType.getName());
        }
    }
}
