// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntUnaryOperator;
import java.util.function.LongUnaryOperator;

/**
 * Observable outcomes of one evaluation encoded in a {@code long}, so two implementations are compared without
 * allocation: a returned {@code int} is its own value; a thrown exception is a code above the {@code int} range, one
 * per exception class; a computation known not to terminate is {@link #NON_TERMINATING}. Two outcomes are equal
 * exactly when both returned the same value, both threw the same class, or both do not terminate.
 */
public final class Outcomes {
    /** The outcome of a computation that does not terminate for the input (for example a shift loop at zero). */
    public static final long NON_TERMINATING = Long.MIN_VALUE;

    private static final long THROWN_BASE = 1L << 40;
    private static final AtomicLong NEXT_CLASS = new AtomicLong();
    private static final ClassValue<Long> CLASS_CODES = new ClassValue<>() {
        @Override
        protected Long computeValue(Class<?> type) {
            return THROWN_BASE + NEXT_CLASS.getAndIncrement();
        }
    };

    private Outcomes() {
    }

    /**
     * The outcome code of a thrown exception: equal for equal classes.
     *
     * @param thrown the exception
     * @return the code
     */
    public static long thrown(Throwable thrown) {
        return CLASS_CODES.get(thrown.getClass());
    }

    /**
     * Wraps an {@code int} function so that its returned value or thrown {@link RuntimeException} or
     * {@link OutOfMemoryError} becomes an outcome; the input is narrowed to {@code int}.
     *
     * @param function the function
     * @return the outcome function
     */
    public static LongUnaryOperator of(IntUnaryOperator function) {
        return input -> {
            try {
                return function.applyAsInt((int) input);
            } catch (RuntimeException | OutOfMemoryError e) {
                return thrown(e);
            }
        };
    }

    /**
     * Wraps an {@code int} predicate result as outcome 1 (true) or 0 (false).
     *
     * @param value the predicate result
     * @return 1 or 0
     */
    public static long bool(boolean value) {
        return value ? 1 : 0;
    }
}
