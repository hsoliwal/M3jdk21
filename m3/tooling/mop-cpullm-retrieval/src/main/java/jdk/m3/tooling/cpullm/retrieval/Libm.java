// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

/**
 * The C {@code log} CPython's {@code math.log} delegates to.
 *
 * <p>CPython calls the platform libm (the Windows UCRT, glibc on Linux). On the BM25 idf domain
 * ({@code N <= 3000}, {@code 0 <= df <= N}: 4,504,500 arguments) the UCRT result differs from
 * {@link StrictMath#log} in 333,843 cases, from {@link Math#log} in 8,150 and from the correctly rounded
 * value in 8,155, so bit-identical scores need the same C function. {@link #platform()} binds it through
 * the FFM API ({@code NativeLibm}, a JDK 21 preview class: run with {@code --enable-preview}); without it
 * {@link StrictMath} is used and {@link #exact()} is {@code false}. System property
 * {@code jdk.m3.tooling.cpullm.libm} = {@code auto} (default), {@code native} (fail if unavailable) or
 * {@code java}.
 */
public interface Libm {
    /**
     * @param x argument
     * @return C {@code log(x)}
     */
    double log(double x);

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
     * @param x argument
     * @return natural logarithm
     * @throws PyError {@code ValueError: math domain error} for {@code x <= 0}
     */
    default double pyLog(double x) {
        if (Double.isNaN(x) || x == Double.POSITIVE_INFINITY) {
            return x;
        }
        if (x <= 0.0) {
            throw new PyError("ValueError", "math domain error");
        }
        return log(x);
    }

    /** {@link StrictMath} fallback: deterministic, not bit-identical to CPython. */
    final class JavaLibm implements Libm {
        @Override
        public double log(double x) {
            return StrictMath.log(x);
        }

        @Override
        public String profile() {
            return "java:StrictMath";
        }

        @Override
        public boolean exact() {
            return false;
        }
    }
}

/** Lazy holder for {@link Libm#platform()}. */
final class LibmHolder {
    static final Libm INSTANCE = load();

    private LibmHolder() { }

    private static Libm load() {
        String mode = System.getProperty("jdk.m3.tooling.cpullm.libm", "auto");
        if (!"java".equals(mode)) {
            try {
                Class<?> type = Class.forName("jdk.m3.tooling.cpullm.retrieval.NativeLibm");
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
