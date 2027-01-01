// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Runtime access to the JDK's own array growth policy, {@code jdk.internal.util.ArraysSupport.newLength(int, int,
 * int)}, the canonical candidate for hand-rolled doubling growth. The class is internal, so it is looked up
 * reflectively and is available only when the JVM runs with
 * {@code --add-exports java.base/jdk.internal.util=ALL-UNNAMED}; nothing is exported at compile time.
 */
public final class JdkGrowthPolicy {
    private static final MethodType SIGNATURE = MethodType.methodType(int.class, int.class, int.class, int.class);
    private static final MethodHandle UNAVAILABLE = MethodHandles.dropArguments(MethodHandles.throwException(int.class,
            UnsupportedOperationException.class).bindTo(new UnsupportedOperationException("jdk.internal.util")), 0,
            int.class, int.class, int.class);
    private static final MethodHandle NEW_LENGTH = lookup();

    private JdkGrowthPolicy() {
    }

    /**
     * Tells whether the JDK policy is accessible in this JVM.
     *
     * @return true when the internal package is exported to this code
     */
    public static boolean available() {
        return NEW_LENGTH != UNAVAILABLE;
    }

    /**
     * The outcome of {@code ArraysSupport.newLength(length, 1, length)}: the policy's growth for a full array asked
     * to grow by at least one element, preferring to double.
     *
     * @param length the current length
     * @return the {@link Outcomes outcome} code
     */
    public static long doublingOutcome(long length) {
        int old = (int) length;
        try {
            return (int) NEW_LENGTH.invokeExact(old, 1, old);
        } catch (RuntimeException | OutOfMemoryError e) {
            return Outcomes.thrown(e);
        } catch (Throwable unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }

    private static MethodHandle lookup() {
        try {
            Class<?> owner = Class.forName("jdk.internal.util.ArraysSupport");
            return MethodHandles.lookup().findStatic(owner, "newLength", SIGNATURE);
        } catch (ReflectiveOperationException | IllegalAccessError e) {
            return UNAVAILABLE;
        }
    }
}
