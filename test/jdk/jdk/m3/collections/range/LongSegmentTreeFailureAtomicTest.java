/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Refused compact segment-tree set must preserve every leaf and aggregate
 * @modules jdk.m3.collections/jdk.m3.collections.range
 * @run main LongSegmentTreeFailureAtomicTest
 */

import java.util.function.LongBinaryOperator;
import jdk.m3.collections.range.LongSegmentTree;

public class LongSegmentTreeFailureAtomicTest {
    private static int checks;
    private static int refused;

    private static final class Marker extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private static final class FaultOperator implements LongBinaryOperator {
        int calls;
        int failAt;

        @Override
        public long applyAsLong(long left, long right) {
            int call = ++calls;
            if (call == failAt) {
                throw new Marker();
            }
            return Math.addExact(left, right);
        }

        void arm(int at) { calls = 0; failAt = at; }
        void disarm() { calls = 0; failAt = 0; }
    }

    private static void check(long expected, long actual, String context) {
        checks++;
        if (expected != actual) {
            throw new AssertionError(context + ": expected " + expected + ", actual " + actual);
        }
    }

    private static long sum(long[] values, int start, int end) {
        long result = 0;
        for (int i = start; i < end; i++) {
            result += values[i];
        }
        return result;
    }

    private static void assertUnchanged(LongSegmentTree tree, long[] values, String label) {
        for (int i = 0; i < values.length; i++) {
            check(values[i], tree.get(i), label + " leaf index=" + i);
        }
        for (int i = 0; i <= values.length; i++) {
            for (int j = i; j <= values.length; j++) {
                check(sum(values, i, j), tree.query(i, j), label + " range " + i + ".." + j);
            }
        }
        check(sum(values, 0, values.length), tree.all(), label + " whole range");
    }

    private static void exerciseSize(int size) {
        long[] values = new long[size];
        for (int i = 0; i < size; i++) values[i] = i + 2L;
        for (int index = 0; index < size; index++) {
            int levels = 31 - Integer.numberOfLeadingZeros(size + index);
            for (int failure = 1; failure <= levels; failure++) {
                FaultOperator op = new FaultOperator();
                LongSegmentTree tree = new LongSegmentTree(values, 0L, op);
                op.arm(failure);
                try {
                    tree.set(index, 123L + index);
                    throw new AssertionError("expected a thrown combining operation at "
                            + size + ":" + index + ":" + failure);
                } catch (Marker expected) {
                    refused++;
                }
                check(failure, op.calls, "no unexpected callbacks before refusal");
                op.disarm();
                assertUnchanged(tree, values, "refused size=" + size
                        + " index=" + index + " failedLevel=" + failure);
                op.disarm();
                long replacement = 321L + index;
                tree.set(index, replacement);
                check(levels, op.calls, "successful update callback count");
                long[] expected = values.clone();
                expected[index] = replacement;
                op.disarm();
                assertUnchanged(tree, expected, "recover size=" + size + " index=" + index);
            }
        }
    }

    private static void testRealOverflowAndReadOnlyCallbackVisibility() {
        LongSegmentTree overflows = new LongSegmentTree(
                new long[] {Long.MAX_VALUE - 1, 1}, 0L, Math::addExact);
        try {
            overflows.set(1, 2);
            throw new AssertionError("expected overflow from original arithmetic operator");
        } catch (ArithmeticException expected) {
            check(Long.MAX_VALUE - 1, overflows.get(0), "overflow preserves first leaf");
            check(1, overflows.get(1), "overflow preserves second leaf");
            check(Long.MAX_VALUE, overflows.all(), "overflow preserves root");
        }

        final class Inspecting implements LongBinaryOperator {
            LongSegmentTree owner;
            int calls;
            @Override public long applyAsLong(long left, long right) {
                if (owner != null) {
                    check(99, owner.get(5), "successful set callback leaf visibility");
                    calls++;
                }
                return left + right;
            }
        }
        Inspecting operation = new Inspecting();
        LongSegmentTree observed = new LongSegmentTree(
                new long[] {2, 3, 4, 5, 6, 7, 8}, 0L, operation);
        operation.owner = observed;
        observed.set(5, 99);
        check(3, operation.calls, "read-only callback count unchanged");
        check(99, observed.get(5), "read-only callback set result");
    }

    public static void main(String[] args) {
        for (int size : new int[] {0, 1, 2, 3, 4, 5, 7, 8, 9, 16, 17, 31, 32, 33}) {
            exerciseSize(size);
        }
        LongSegmentTree singleton = new LongSegmentTree(new long[] {2L}, 0L, Long::sum);
        singleton.set(0, 55L);
        check(55L, singleton.all(), "singleton without callback");
        check(55L, singleton.get(0), "singleton leaf");
        testRealOverflowAndReadOnlyCallbackVisibility();
        System.out.println("LONG_SEGMENT_FAILURE_ATOMIC_PASS checks=" + checks + " refused=" + refused);
    }
}
