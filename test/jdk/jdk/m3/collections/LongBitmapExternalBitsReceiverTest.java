/*
 * Copyright 2026 M3 contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections;

import java.util.Arrays;
import java.util.BitSet;

/** Standalone regressions for the current BitSet-ownership successor. */
public final class LongBitmapExternalBitsReceiverTest {
    private LongBitmapExternalBitsReceiverTest() { }

    private static final class ForeignBits extends BitSet {
        private static final long serialVersionUID = 1L;

        @Override public Object clone() { return this; }
        @Override public int length() { return 0; }
        @Override public int nextSetBit(int fromIndex) {
            throw new AssertionError("caller virtual iteration must not be used");
        }
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }

    private static void reject(LongIndexProjection source, BitSet bits, String label) {
        try {
            LongBitmapFilterPlan.fromBits(source, bits);
        } catch (IndexOutOfBoundsException expected) {
            return;
        }
        throw new AssertionError(label);
    }

    public static void main(String[] args) {
        check(args.length == 1 && ("java".equals(args[0]) || "native".equals(args[0])), "mode");
        boolean nativeRequired = "native".equals(args[0]);
        check(IndexMaskCompactor.nativeAvailable() == nativeRequired, "backend must match mode");

        LongIndexProjection source = LongIndexProjection.snapshot(new long[] {7, 11, 7, 23});
        ForeignBits caller = new ForeignBits();
        caller.set(0);
        caller.set(2);
        LongBitmapFilterPlan plan = LongBitmapFilterPlan.fromBits(source, caller);
        caller.clear();
        caller.set(1);
        check(plan.size() == 2 && Arrays.equals(plan.toArray(), new long[] {7, 7}),
                "caller mutation changed privately captured words");
        check(plan.includesOrdinal(0) && plan.includesOrdinal(2) && !plan.includesOrdinal(1),
                "logical occurrence identity");
        BitSet leakedCopy = plan.bitsCopy();
        leakedCopy.clear();
        check(plan.includesOrdinal(0), "exported bits are not private words");
        if (nativeRequired) {
            check(Arrays.equals(
                    plan.projection(IndexMaskCompactor.Backend.NATIVE_REQUIRED).toArray(),
                    new long[] {7, 7}), "explicit JNI projection");
        }

        ForeignBits outOfRange = new ForeignBits();
        outOfRange.set(source.size());
        reject(source, outOfRange, "virtual length bypassed ordinal bound");
        if (!nativeRequired) {
            // BitSet.length() wraps at MAX_VALUE+1; this allocates a real boundary word,
            // rather than mocking the private storage or the overflow.
            BitSet maximum = new BitSet();
            maximum.set(Integer.MAX_VALUE);
            reject(source, maximum, "MAX_VALUE ordinal admitted beyond source");
        }
        System.out.println("PASS LongBitmapExternalBitsReceiverTest " + args[0]);
    }
}
