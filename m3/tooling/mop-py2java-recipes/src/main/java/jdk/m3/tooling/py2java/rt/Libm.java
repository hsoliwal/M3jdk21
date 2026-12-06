// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

/**
 * The C math library CPython's {@code math.log/exp/sin/cos} and float {@code **} delegate to. CPython
 * calls the platform libm (Windows UCRT, glibc), whose last bit differs from {@link StrictMath} for
 * some inputs. {@link #platform()} binds it through FFM ({@code NativeLibm}, JDK 21 preview: run with
 * {@code --enable-preview}); otherwise {@link StrictMath}. Property {@code jdk.m3.tooling.py2java.libm}
 * = {@code auto} (default), {@code native} (fail if unavailable) or {@code java}.
 *
 * <p>Adapted from {@code jdk.m3.tooling.summary.Libm} (mop/cpu-summary-java-20261206, Apache-2.0).
 */
public interface Libm {
    /** @return C {@code log(x)} */
    double log(double x);

    /** @return C {@code exp(x)} */
    double exp(double x);

    /** @return C {@code sin(x)} */
    double sin(double x);

    /** @return C {@code cos(x)} */
    double cos(double x);

    /** @return C {@code pow(x, y)} */
    double pow(double x, double y);

    /** @return C {@code log2(x)} (CPython's {@code math.log2}) */
    double log2(double x);

    /** @return C {@code log10(x)} (CPython's {@code math.log10}) */
    double log10(double x);

    /** @return profile name, e.g. {@code native:ucrtbase} or {@code java:StrictMath} */
    String profile();

    /** @return the process-wide libm */
    static Libm platform() {
        return LibmHolder.INSTANCE;
    }

    /** {@link StrictMath} fallback: deterministic, not bit-identical to CPython. */
    final class JavaLibm implements Libm {
        @Override public double log(double x) { return StrictMath.log(x); }
        @Override public double exp(double x) { return StrictMath.exp(x); }
        @Override public double sin(double x) { return StrictMath.sin(x); }
        @Override public double cos(double x) { return StrictMath.cos(x); }
        @Override public double pow(double x, double y) { return StrictMath.pow(x, y); }
        @Override public double log2(double x) { return StrictMath.log(x) / StrictMath.log(2.0); }
        @Override public double log10(double x) { return StrictMath.log10(x); }
        @Override public String profile() { return "java:StrictMath"; }
    }
}

/** Lazy holder for {@link Libm#platform()}. */
final class LibmHolder {
    static final Libm INSTANCE = load();

    private LibmHolder() { }

    private static Libm load() {
        String mode = System.getProperty("jdk.m3.tooling.py2java.libm", "auto");
        if (!"java".equals(mode)) {
            try {
                Class<?> type = Class.forName("jdk.m3.tooling.py2java.rt.NativeLibm");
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
