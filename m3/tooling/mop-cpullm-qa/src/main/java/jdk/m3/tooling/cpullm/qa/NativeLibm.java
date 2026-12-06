// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.Locale;

/**
 * The platform C libm bound through the FFM API (JDK 21 preview): {@code ucrtbase} on Windows,
 * the default C library lookup elsewhere, i.e. the same functions CPython's {@code math} module calls.
 * Loaded reflectively by {@link Libm#platform()}; the only class of this project compiled as preview.
 *
 * <p>Adapted from {@code jdk.m3.tooling.summary.NativeLibm} (same owner; branch
 * {@code mop/cpu-summary-java-20261206}, commit {@code edbbd81d}): binds {@code log} and {@code log2}.
 */
public final class NativeLibm implements Libm {
    private final MethodHandle log;
    private final MethodHandle log2;
    private final String library;

    /** Binds {@code log} and {@code log2}. */
    public NativeLibm() {
        Linker linker = Linker.nativeLinker();
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
        library = windows ? "ucrtbase" : "default";
        SymbolLookup lookup = windows ? SymbolLookup.libraryLookup("ucrtbase", Arena.global()) : linker.defaultLookup();
        FunctionDescriptor unary = FunctionDescriptor.of(ValueLayout.JAVA_DOUBLE, ValueLayout.JAVA_DOUBLE);
        log = linker.downcallHandle(lookup.find("log").orElseThrow(), unary);
        log2 = linker.downcallHandle(lookup.find("log2").orElseThrow(), unary);
    }

    @Override
    public double log(double x) {
        try {
            return (double) log.invokeExact(x);
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    @Override
    public double log2(double x) {
        try {
            return (double) log2.invokeExact(x);
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    @Override
    public String profile() {
        return "native:" + library;
    }

    @Override
    public boolean exact() {
        return true;
    }
}
