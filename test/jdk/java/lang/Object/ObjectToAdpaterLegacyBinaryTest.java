/*
 * Copyright (c) 2026 Hitesh Soliwal and Contributors to the Synexia Project.
 * SPDX-License-Identifier: GPL-2.0-only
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
 * @summary Object has no toAdpater: a precompiled Java 21 class keeps its own toAdpater, and a
 *          class compiled while Object had the alias gets NoSuchMethodError when it calls it
 * @run main/othervm ObjectToAdpaterLegacyBinaryTest
 * @run main/othervm -Xint ObjectToAdpaterLegacyBinaryTest
 */

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;

public final class ObjectToAdpaterLegacyBinaryTest {
    // Compiled with stock OpenJDK21 before java.lang.Object declared toAdpater.
    // Source: public class LegacyPreAliasSubclass {
    //   public <T> T toAdpater(Class<T> clazz) {
    //     if (clazz == String.class) return clazz.cast("LEGACY_ALIAS_CHILD");
    //     return null;
    //   }
    // }
    // The frozen classfile has JVM major version 65.
    private static final String LEGACY_B64 =
            "yv66vgAAAEEAHAoAAgADBwAEDAAFAAYBABBqYXZhL2xhbmcvT2JqZWN0AQAGPGluaXQ+AQADKClWBwAIAQAQamF2YS9s" +
            "YW5nL1N0cmluZwgACgEAEkxFR0FDWV9BTElBU19DSElMRAoADAANBwAODAAPABABAA9qYXZhL2xhbmcvQ2xhc3MBAARj" +
            "YXN0AQAmKExqYXZhL2xhbmcvT2JqZWN0OylMamF2YS9sYW5nL09iamVjdDsHABIBABZMZWdhY3lQcmVBbGlhc1N1YmNs" +
            "YXNzAQAEQ29kZQEAD0xpbmVOdW1iZXJUYWJsZQEACXRvQWRwYXRlcgEAJShMamF2YS9sYW5nL0NsYXNzOylMamF2YS9s" +
            "YW5nL09iamVjdDsBAA1TdGFja01hcFRhYmxlAQAJU2lnbmF0dXJlAQAxPFQ6TGphdmEvbGFuZy9PYmplY3Q7PihMamF2" +
            "YS9sYW5nL0NsYXNzPFRUOz47KVRUOwEAClNvdXJjZUZpbGUBABtMZWdhY3lQcmVBbGlhc1N1YmNsYXNzLmphdmEAIQAR" +
            "AAIAAAAAAAIAAQAFAAYAAQATAAAAHQABAAEAAAAFKrcAAbEAAAABABQAAAAGAAEAAAADAAEAFQAWAAIAEwAAADgAAgAC" +
            "AAAADysSB6YACisSCbYAC7ABsAAAAAIAFAAAAA4AAwAAAAUABgAGAA0ACAAXAAAAAwABDQAYAAAAAgAZAAEAGgAAAAIA" +
            "Gw==";
    private static final String CLASS_SHA256 =
            "4eff8d88c8154820bee15152e0f2cb4791b305cc67b5675b34276310aa568e36";
    // Compiled with javac -proc:none of an M3JDK 21 build whose Object still had toAdpater.
    // Source: public class LegacyAliasCaller {
    //   public static Object call(Object receiver) {
    //     return receiver.toAdpater(String.class);
    //   }
    // }
    // Its call site is invokevirtual
    // java/lang/Object.toAdpater:(Ljava/lang/Class;)Ljava/lang/Object;
    private static final String CALLER_B64 =
            "yv66vgAAAEEAFQoAAgADBwAEDAAFAAYBABBqYXZhL2xhbmcvT2JqZWN0AQAGPGluaXQ+AQADKClW" +
            "BwAIAQAQamF2YS9sYW5nL1N0cmluZwoAAgAKDAALAAwBAAl0b0FkcGF0ZXIBACUoTGphdmEvbGFu" +
            "Zy9DbGFzczspTGphdmEvbGFuZy9PYmplY3Q7BwAOAQARTGVnYWN5QWxpYXNDYWxsZXIBAARDb2Rl" +
            "AQAPTGluZU51bWJlclRhYmxlAQAEY2FsbAEAJihMamF2YS9sYW5nL09iamVjdDspTGphdmEvbGFu" +
            "Zy9PYmplY3Q7AQAKU291cmNlRmlsZQEAFkxlZ2FjeUFsaWFzQ2FsbGVyLmphdmEAIQANAAIAAAAA" +
            "AAIAAQAFAAYAAQAPAAAAHQABAAEAAAAFKrcAAbEAAAABABAAAAAGAAEAAAABAAkAEQASAAEADwAA" +
            "AB8AAgABAAAAByoSB7YACbAAAAABABAAAAAGAAEAAAADAAEAEwAAAAIAFA==";
    private static final String CALLER_SHA256 =
            "9c826cbfda23d94d422db172e2fea39114ef64bf5713ffc4456ad91129a1d219";
    private static int checks;

    private static final class FixtureLoader extends ClassLoader {
        private FixtureLoader() { super(null); }

        private Class<?> define(String name, byte[] bytes) {
            return defineClass(name, bytes, 0, bytes.length);
        }
    }

    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }

    private static void same(Object left, Object right, String label) {
        check(left == right, label);
    }

    private static byte[] frozen(String base64, String sha256, String label) throws Exception {
        byte[] bytes = Base64.getDecoder().decode(base64);
        String actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        check(sha256.equals(actual), "the historical binary hash changed: " + label);
        check(bytes.length > 8 && bytes[0] == (byte) 0xca && bytes[1] == (byte) 0xfe
                && bytes[2] == (byte) 0xba && bytes[3] == (byte) 0xbe,
                "not a classfile: " + label);
        check(((bytes[6] & 0xff) << 8 | (bytes[7] & 0xff)) == 65,
                "not a Java 21 classfile: " + label);
        return bytes;
    }

    public static void main(String[] args) throws Throwable {
        // Object no longer declares or inherits the alias.
        for (boolean declared : new boolean[] {true, false}) {
            try {
                Method alias = declared
                        ? Object.class.getDeclaredMethod("toAdpater", Class.class)
                        : Object.class.getMethod("toAdpater", Class.class);
                throw new AssertionError("Object still has " + alias);
            } catch (NoSuchMethodException expected) {
                checks++;
            }
        }
        MethodType adapterType = MethodType.methodType(Object.class, Class.class);
        try {
            MethodHandles.publicLookup().findVirtual(Object.class, "toAdpater", adapterType);
            throw new AssertionError("a method handle found Object.toAdpater");
        } catch (NoSuchMethodException expected) {
            checks++;
        }

        // A class compiled before the alias keeps its own method.
        byte[] bytes = frozen(LEGACY_B64, CLASS_SHA256, "LegacyPreAliasSubclass");
        Class<?> legacyClass = new FixtureLoader().define("LegacyPreAliasSubclass", bytes);
        same(Object.class, legacyClass.getSuperclass(), "original java.lang.Object superclass");
        Method own = legacyClass.getDeclaredMethod("toAdpater", Class.class);
        check(Modifier.isPublic(own.getModifiers()), "historical method not public");
        same(Object.class, own.getReturnType(), "historical erased return");
        check(own.equals(legacyClass.getMethod("toAdpater", Class.class)),
                "own method is the public one");
        Object oldInstance = legacyClass.getConstructor().newInstance();
        check("LEGACY_ALIAS_CHILD".equals(own.invoke(oldInstance, String.class)),
                "own method changed its result");
        check(own.invoke(oldInstance, Runnable.class) == null,
                "own method unsupported return changed");
        same(null, oldInstance.toAdapter(String.class),
                "toAdapter of Object must not call the own toAdpater");
        MethodHandle virtual = MethodHandles.publicLookup().findVirtual(legacyClass,
                "toAdpater", adapterType);
        check("LEGACY_ALIAS_CHILD".equals(virtual.invokeWithArguments(oldInstance, String.class)),
                "MethodHandle of the own method changed its result");

        // A class compiled while Object had the alias fails to link its call site.
        byte[] callerBytes = frozen(CALLER_B64, CALLER_SHA256, "LegacyAliasCaller");
        check(new String(callerBytes, StandardCharsets.ISO_8859_1).contains("toAdpater"),
                "the caller does not name toAdpater");
        Class<?> caller = new FixtureLoader().define("LegacyAliasCaller", callerBytes);
        Method call = caller.getMethod("call", Object.class);
        // Resolution looks in Object, so a receiver with its own toAdpater fails as well.
        for (Object receiver : new Object[] {new Object(), "text", new int[1], oldInstance}) {
            try {
                Object result = call.invoke(null, receiver);
                throw new AssertionError("Object.toAdpater was linked for "
                        + receiver.getClass().getName() + ": " + result);
            } catch (InvocationTargetException failure) {
                Throwable cause = failure.getCause();
                check(cause instanceof NoSuchMethodError, "expected NoSuchMethodError: " + cause);
                check(String.valueOf(cause.getMessage()).contains("toAdpater"),
                        "the error does not name toAdpater: " + cause);
            }
        }
        System.out.println("ObjectToAdpaterLegacyBinaryTest PASS checks=" + checks);
    }
}
