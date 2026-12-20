/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A lazy value is never null, even when the value of the winning thread is evicted before
 *          the losing thread reads it
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @enablePreview
 * @run main LazyValueEvictionTest
 */

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.List;

import jdk.internal.m3.paradigm.context.LazyInitializationUtils;
import jdk.internal.m3.paradigm.context.VarHandleUtils;

public class LazyValueEvictionTest {
    volatile Object value;
    int access;

    /** The other thread: it sets the value before the second access, evicts it before the third. */
    LazyValueEvictionTest interfere() {
        access++;
        if (access == 2) value = "other";
        if (access == 3) value = null;
        return this;
    }

    public static void main(String[] args) throws Exception {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        MethodHandle interfere = lookup.findVirtual(LazyValueEvictionTest.class, "interfere",
                MethodType.methodType(LazyValueEvictionTest.class));
        VarHandle handle = MethodHandles.filterCoordinates(lookup.findVarHandle(
                LazyValueEvictionTest.class, "value", Object.class), 0, interfere);
        List<Object> told = new ArrayList<>();

        LazyValueEvictionTest owner = new LazyValueEvictionTest();
        same("mine", LazyInitializationUtils.ensureInitialized(handle, owner, () -> "mine"));
        same("mine", owner.value);
        owner = new LazyValueEvictionTest();
        same("mine", LazyInitializationUtils.ensureInitializedWithCallback(handle, owner,
                () -> "mine", told::add));
        same(List.of("mine"), told);
        owner = new LazyValueEvictionTest();
        same("mine", VarHandleUtils.ensureInitialized(handle, owner, () -> "mine"));

        // Without the eviction the value of the other thread wins.
        owner = new LazyValueEvictionTest();
        owner.access = 3;
        LazyValueEvictionTest other = owner;
        same("theirs", LazyInitializationUtils.ensureInitializedWithCallback(handle, owner, () -> {
            other.value = "theirs";
            return "mine";
        }, told::add));
        same(1, told.size());
    }

    private static void same(Object wanted, Object got) {
        if (!wanted.equals(got)) throw new AssertionError("wanted " + wanted + ", got " + got);
    }
}
