// SPDX-License-Identifier: Apache-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next; log2 added.
package jdk.m3.tooling.cpullm.next.summary;

/**
 * The C math library functions CPython's {@code math.log/sin/cos} and float {@code **} delegate to.
 *
 * <p>CPython calls the platform libm (the Windows UCRT, glibc on Linux). Its results differ from
 * {@link StrictMath} and {@link Math} in the last bit for some inputs, so bit-identical scores need
 * the same functions. {@link #platform()} binds them through the FFM API ({@code NativeLibm}, a JDK 21
 * preview class: run with {@code --enable-preview}); without it, {@link StrictMath} is used and
 * {@link #exact()} is {@code false}. System property {@code jdk.m3.tooling.cpullm.next.libm} =
 * {@code auto} (default), {@code native} (fail if unavailable) or {@code java}.
 */
public interface Libm {
    /** @return C {@code log(x)} */
    double log(double x);

    /** @return C {@code sin(x)} */
    double sin(double x);

    /** @return C {@code cos(x)} */
    double cos(double x);

    /** @return C {@code pow(x, y)} */
    double pow(double x, double y);

    /** @return C {@code log2(x)} (added by mop-cpullm-next for {@code math.log2}) */
    double log2(double x);

    /** @return short profile name, e.g. {@code native:ucrtbase} or {@code java:StrictMath} */
    String profile();

    /** @return whether results are those of the platform C libm CPython uses */
    boolean exact();

    /** @return the process-wide libm */
    static Libm platform() {
        return LibmHolder.INSTANCE;
    }

    /**
     * CPython {@code math.log(x)} for a float argument.
     *
     * @throws ArithmeticException for {@code x <= 0} ("math domain error")
     */
    default double pyLog(double x) {
        if (Double.isNaN(x) || x == Double.POSITIVE_INFINITY) {
            return x;
        }
        if (x <= 0.0) {
            throw new ArithmeticException("math domain error");
        }
        return log(x);
    }

    /** CPython {@code x ** 2.0} for a finite float ({@code float_pow} special cases, then C pow). */
    default double pySquare(double x) {
        if (x == 0.0) {
            return 0.0;
        }
        double magnitude = Math.abs(x);
        return magnitude == 1.0 ? 1.0 : pow(magnitude, 2.0);
    }

    /** {@link StrictMath} fallback: deterministic, not bit-identical to CPython. */
    final class JavaLibm implements Libm {
        @Override public double log(double x) { return StrictMath.log(x); }
        @Override public double sin(double x) { return StrictMath.sin(x); }
        @Override public double cos(double x) { return StrictMath.cos(x); }
        @Override public double pow(double x, double y) { return StrictMath.pow(x, y); }
        @Override public double log2(double x) { return StrictMath.log(x) / StrictMath.log(2.0); }
        @Override public String profile() { return "java:StrictMath"; }
        @Override public boolean exact() { return false; }
    }
}

/** Lazy holder for {@link Libm#platform()}. */
final class LibmHolder {
    static final Libm INSTANCE = load();

    private LibmHolder() { }

    private static Libm load() {
        String mode = System.getProperty("jdk.m3.tooling.cpullm.next.libm", "auto");
        if (!"java".equals(mode)) {
            try {
                Class<?> type = Class.forName("jdk.m3.tooling.cpullm.next.summary.NativeLibm");
                return (Libm) type.getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                if ("native".equals(mode)) {
                    throw new IllegalStateException("native libm unavailable: " + e, e);
                }
            }
        }
        return new Libm.JavaLibm();
    }
}
