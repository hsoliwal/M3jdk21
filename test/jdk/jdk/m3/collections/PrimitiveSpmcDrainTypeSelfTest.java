/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections;

/** Exact regression oracle for preflight validation of SPMC drain destinations. */
public final class PrimitiveSpmcDrainTypeSelfTest {
    private static int checks;

    private PrimitiveSpmcDrainTypeSelfTest() {
    }

    public static void main(String[] args) {
        int total = run();
        System.out.println("M3_SPMC_DRAIN_TYPE_PASS checks=" + total);
    }

    static int run() {
        checks = 0;
        for (PrimitiveKind kind : PrimitiveKind.values()) {
            verifyNoTransferAndPrecedence(kind);
            verifyWrongArrayIsNonDestructive(kind);
            verifyFullRingAfterRejectedDestination(kind);
        }
        return checks;
    }

    private static void verifyWrongArrayIsNonDestructive(PrimitiveKind kind) {
        PrimitiveSpmcRingBuffer ring = new PrimitiveSpmcRingBuffer(kind, 2);
        long bits = 0x89ABCDEFFEDCBA98L;
        long expected = kind.storageBits(bits);
        check(ring.offerBits(bits), kind + " initial offer");

        expect(NullPointerException.class,
                () -> ring.drainToBits(null, 0, 1), kind + " null target");
        check(ring.size() == 1, kind + " null target preserves size");

        Object wrong = kind == PrimitiveKind.LONG ? new int[1] : new long[1];
        expect(IllegalArgumentException.class,
                () -> ring.drainToBits(wrong, 0, 1), kind + " wrong primitive target");
        check(ring.size() == 1, kind + " wrong target preserves size");
        check(!ring.isEmpty(), kind + " wrong target preserves visibility");

        Object tooSmall = kind.newArray(0);
        expect(IndexOutOfBoundsException.class,
                () -> ring.drainToBits(tooSmall, 0, 1), kind + " invalid range");
        check(ring.size() == 1, kind + " invalid range preserves size");

        Object destination = kind.newArray(3);
        check(ring.drainToBits(destination, 1, 1) == 1,
                kind + " valid drain after rejected target");
        check(kind.readBits(destination, 1) == expected,
                kind + " exact carrier preserved after rejected target");
        check(ring.size() == 0, kind + " valid drain empties ring");
        check(ring.isEmpty(), kind + " valid drain publishes empty state");

        long nextBits = bits ^ 0x0102030405060708L;
        check(ring.offerBits(nextBits), kind + " slot reusable after valid drain");
        check(ring.pollOrDefaultBits(~nextBits) == kind.storageBits(nextBits),
                kind + " subsequent poll returns next value");
    }

    /** No transfer must retain the original exception order and no-op behavior. */
    private static void verifyNoTransferAndPrecedence(PrimitiveKind kind) {
        PrimitiveSpmcRingBuffer ring = new PrimitiveSpmcRingBuffer(kind, 2);
        Object wrong = kind == PrimitiveKind.LONG ? new int[2] : new long[2];
        Object reference = new Object[2];
        check(ring.drainToBits(wrong, 0, 1) == 0, kind + " empty wrong primitive");
        check(ring.drainToBits(reference, 0, 1) == 0, kind + " empty reference array");
        check(ring.drainToBits(wrong, 2, 0) == 0, kind + " empty zero limit");
        long bits = 0x1234567889ABCDEFL;
        check(ring.offerBits(bits), kind + " no-op setup");
        check(ring.drainToBits(wrong, 2, 0) == 0, kind + " nonempty zero limit");
        check(ring.drainToBits(reference, 0, 0) == 0, kind + " reference zero limit");
        expect(NullPointerException.class,
                () -> ring.drainToBits(null, 0, 0), kind + " null precedence");
        expect(IllegalArgumentException.class,
                () -> ring.drainToBits("not an array", 0, 0), kind + " array precedence");
        expect(IndexOutOfBoundsException.class,
                () -> ring.drainToBits(wrong, -1, 1), kind + " negative offset precedence");
        expect(IndexOutOfBoundsException.class,
                () -> ring.drainToBits(wrong, 0, -1), kind + " negative limit precedence");
        expect(IndexOutOfBoundsException.class,
                () -> ring.drainToBits(wrong, 2, 1), kind + " bounds precedence");
        check(ring.size() == 1, kind + " no-transfer size");
        check(ring.relaxedPollOrDefaultBits(0) == kind.storageBits(bits),
                kind + " no-transfer carrier");
        check(ring.isEmpty(), kind + " no-transfer final empty");
    }

    /** Reject before claim on a full ring; drain FIFO and recycle both slots. */
    private static void verifyFullRingAfterRejectedDestination(PrimitiveKind kind) {
        PrimitiveSpmcRingBuffer ring = new PrimitiveSpmcRingBuffer(kind, 2);
        long bits = 0x1234567889ABCDEFL;
        Object reference = new Object[2];
        check(ring.offerBits(bits), kind + " full ring first");
        check(ring.offerBits(0), kind + " full ring second");
        expect(IllegalArgumentException.class,
                () -> ring.drainToBits(reference, 0, 2), kind + " reference refusal");
        check(ring.isFull(), kind + " reference refusal preserves full ring");
        check(ring.size() == 2, kind + " reference refusal preserves size");
        Object destination = kind.newArray(4);
        kind.fillBits(destination, 0, 4, 1L);
        check(ring.drainToBits(destination, 1, 2) == 2, kind + " full ring drain");
        check(kind.readBits(destination, 0) == 1L, kind + " prefix untouched");
        check(kind.readBits(destination, 1) == kind.storageBits(bits), kind + " first FIFO value");
        check(kind.readBits(destination, 2) == 0L, kind + " second FIFO value");
        check(kind.readBits(destination, 3) == 1L, kind + " suffix untouched");
        check(ring.isEmpty(), kind + " full ring drained");
        check(ring.relaxedOfferBits(0L), kind + " first slot reused");
        check(ring.relaxedOfferBits(bits), kind + " second slot reused");
        check(ring.relaxedPollOrDefaultBits(-1L) == 0L, kind + " reuse first value");
        check(ring.relaxedPollOrDefaultBits(-1L) == kind.storageBits(bits),
                kind + " reuse second value");
        check(ring.isEmpty(), kind + " reuse final empty");
    }

    private static void expect(
            Class<? extends Throwable> expected, Runnable action, String label) {
        try {
            action.run();
        } catch (Throwable failure) {
            if (expected.isInstance(failure)) {
                checks++;
                return;
            }
            throw new AssertionError(label + ": expected " + expected.getSimpleName()
                    + " but received " + failure, failure);
        }
        throw new AssertionError(label + ": expected " + expected.getSimpleName());
    }

    private static void check(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError(label);
        }
        checks++;
    }
}
