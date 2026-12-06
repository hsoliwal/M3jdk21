// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.Locale;

/**
 * The platform C libm through FFM (JDK 21 preview): {@code ucrtbase} on Windows, the default C library
 * elsewhere, i.e. the functions CPython's {@code math} module calls. Loaded reflectively by
 * {@link Libm#platform()}; the only preview class of this project. Adapted from
 * {@code jdk.m3.tooling.summary.NativeLibm} (mop/cpu-summary-java-20261206, Apache-2.0).
 */
@SuppressWarnings("preview")
public final class NativeLibm implements Libm {
    private final MethodHandle log;
    private final MethodHandle exp;
    private final MethodHandle sin;
    private final MethodHandle cos;
    private final MethodHandle pow;
    private final MethodHandle log2;
    private final MethodHandle log10;
    private final String library;

    /** Binds {@code log}, {@code exp}, {@code sin}, {@code cos}, {@code pow}, {@code log2} and {@code log10}. */
    public NativeLibm() {
        Linker linker = Linker.nativeLinker();
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
        library = windows ? "ucrtbase" : "default";
        SymbolLookup lookup = windows ? SymbolLookup.libraryLookup("ucrtbase", Arena.global()) : linker.defaultLookup();
        FunctionDescriptor unary = FunctionDescriptor.of(ValueLayout.JAVA_DOUBLE, ValueLayout.JAVA_DOUBLE);
        FunctionDescriptor binary = FunctionDescriptor.of(ValueLayout.JAVA_DOUBLE, ValueLayout.JAVA_DOUBLE,
                ValueLayout.JAVA_DOUBLE);
        log = linker.downcallHandle(lookup.find("log").orElseThrow(), unary);
        exp = linker.downcallHandle(lookup.find("exp").orElseThrow(), unary);
        sin = linker.downcallHandle(lookup.find("sin").orElseThrow(), unary);
        cos = linker.downcallHandle(lookup.find("cos").orElseThrow(), unary);
        pow = linker.downcallHandle(lookup.find("pow").orElseThrow(), binary);
        log2 = linker.downcallHandle(lookup.find("log2").orElseThrow(), unary);
        log10 = linker.downcallHandle(lookup.find("log10").orElseThrow(), unary);
    }

    private static double call1(MethodHandle h, double x) {
        try {
            return (double) h.invokeExact(x);
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    @Override public double log(double x) { return call1(log, x); }
    @Override public double exp(double x) { return call1(exp, x); }
    @Override public double sin(double x) { return call1(sin, x); }
    @Override public double cos(double x) { return call1(cos, x); }
    @Override public double log2(double x) { return call1(log2, x); }
    @Override public double log10(double x) { return call1(log10, x); }

    @Override
    public double pow(double x, double y) {
        try {
            return (double) pow.invokeExact(x, y);
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    @Override public String profile() { return "native:" + library; }
}
