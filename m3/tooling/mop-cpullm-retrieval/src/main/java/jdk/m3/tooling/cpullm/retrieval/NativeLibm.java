// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.Locale;

/**
 * The platform C {@code log} bound through the FFM API (JDK 21 preview): {@code ucrtbase} on Windows, the
 * default C library lookup elsewhere, i.e. the function CPython's {@code math.log} calls. Loaded
 * reflectively by {@link Libm#platform()}; the only class of this project compiled as preview.
 */
public final class NativeLibm implements Libm {
    private final MethodHandle log;
    private final String library;

    /** Binds {@code log}. */
    public NativeLibm() {
        Linker linker = Linker.nativeLinker();
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
        library = windows ? "ucrtbase" : "default";
        SymbolLookup lookup = windows ? SymbolLookup.libraryLookup("ucrtbase", Arena.global()) : linker.defaultLookup();
        log = linker.downcallHandle(lookup.find("log").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_DOUBLE, ValueLayout.JAVA_DOUBLE));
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
    public String profile() {
        return "native:" + library;
    }

    @Override
    public boolean exact() {
        return true;
    }
}
