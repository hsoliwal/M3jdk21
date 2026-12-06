// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

/**
 * The C math library functions CPython's {@code math.log} and {@code math.log2} delegate to.
 *
 * <p>CPython calls the platform libm (the Windows UCRT, glibc on Linux), whose results differ from
 * {@link StrictMath} in the last bit for some inputs. {@link #platform()} binds them through the FFM
 * API ({@code NativeLibm}, a JDK 21 preview class: run with {@code --enable-preview}); without it,
 * {@link StrictMath} is used and {@link #exact()} is {@code false}. System property
 * {@code jdk.m3.tooling.cpullm.qa.libm} = {@code auto} (default), {@code native} (fail if
 * unavailable) or {@code java}.
 *
 * <p>Adapted from {@code jdk.m3.tooling.summary.Libm} (same owner; branch
 * {@code mop/cpu-summary-java-20261206}, commit {@code edbbd81d}): {@code log2} added,
 * {@code sin/cos/pow} dropped.
 */
public interface Libm {
    /**
     * {@return C {@code log(x)}}
     *
     * @param x the value
     */
    double log(double x);

    /**
     * {@return C {@code log2(x)}}
     *
     * @param x the value
     */
    double log2(double x);

    /** {@return short profile name, e.g. {@code native:ucrtbase} or {@code java:StrictMath}} */
    String profile();

    /** {@return whether results are those of the platform C libm CPython uses} */
    boolean exact();

    /** {@return the process-wide libm} */
    static Libm platform() {
        return LibmHolder.INSTANCE;
    }

    /**
     * CPython {@code math.log(x)} for a float argument.
     *
     * @param x the value
     * @return the natural logarithm, as CPython computes it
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

    /**
     * CPython {@code math.log2(n)} for a positive {@code int} below 2**53 ({@code loghelper}: the int
     * is converted to a double, then {@code m_log2} calls C {@code log2}).
     *
     * @param n a positive integer
     * @return the base-2 logarithm, as CPython computes it
     * @throws ArithmeticException for {@code n <= 0} ("math domain error")
     */
    default double pyLog2(long n) {
        if (n <= 0) {
            throw new ArithmeticException("math domain error");
        }
        return log2((double) n);
    }

    /** {@link StrictMath} fallback: deterministic, not bit-identical to CPython. */
    final class JavaLibm implements Libm {
        /** Creates the fallback. */
        public JavaLibm() { }

        @Override public double log(double x) { return StrictMath.log(x); }
        @Override public double log2(double x) {
            int e = Math.getExponent(x);
            return x == Math.scalb(1.0, e) ? e : StrictMath.log(x) / StrictMath.log(2.0);
        }
        @Override public String profile() { return "java:StrictMath"; }
        @Override public boolean exact() { return false; }
    }
}

/** Lazy holder for {@link Libm#platform()}. */
final class LibmHolder {
    static final Libm INSTANCE = load();

    private LibmHolder() { }

    private static Libm load() {
        String mode = System.getProperty("jdk.m3.tooling.cpullm.qa.libm", "auto");
        if (!"java".equals(mode)) {
            try {
                Class<?> type = Class.forName("jdk.m3.tooling.cpullm.qa.NativeLibm");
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
