/*
 * @test
 * @summary Verify caller-owned BitSet subclass cannot alias or spoof immutable M3 bitmap filter selection
 * @modules jdk.m3.collections/jdk.m3.collections
 * @run main/othervm -Xmx768m LongBitmapFilterPlanDefensiveBitsTest
 * @run main/othervm -Xint -Xmx768m LongBitmapFilterPlanDefensiveBitsTest
 */
// SPDX-License-Identifier: Apache-2.0

import java.util.Arrays;
import java.util.BitSet;
import java.util.Random;

import jdk.m3.collections.LongBitmapFilterPlan;
import jdk.m3.collections.LongIndexProjection;

/** Real original-owner Java 21 regression; no Mockito or substitute bitmap engine. */
public final class LongBitmapFilterPlanDefensiveBitsTest {
    private static final long SEED = 0x4d33424954534554L;
    private static long checks;

    private LongBitmapFilterPlanDefensiveBitsTest() {
    }

    /**
     * Simulates untrusted extension behavior. The original implementation
     * trusted virtual clone() and length(), losing immutable-owner isolation.
     */
    private static final class HostileBits extends BitSet {
        private static final long serialVersionUID = 1L;

        @Override
        public Object clone() {
            return this;
        }

        @Override
        public int length() {
            return 0;
        }

        @Override
        public int nextSetBit(int from) {
            return -1;
        }

        @Override
        public long[] toLongArray() {
            return new long[0];
        }
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            throw new AssertionError(label);
        }
    }

    private static void equals(long[] expected, long[] actual, String label) {
        checks++;
        if (!Arrays.equals(expected, actual)) {
            throw new AssertionError(label + " expected=" + Arrays.toString(expected)
                    + " actual=" + Arrays.toString(actual));
        }
    }

    private static void refuses(Class<? extends Throwable> type, Runnable task) {
        checks++;
        try {
            task.run();
        } catch (Throwable failure) {
            if (type.isInstance(failure)) {
                return;
            }
            throw new AssertionError("Expected " + type + " observed " + failure, failure);
        }
        throw new AssertionError("Expected refusal: " + type);
    }

    private static long[] selected(long[] values, BitSet expected) {
        long[] result = new long[expected.cardinality()];
        int cursor = 0;
        for (int ordinal = expected.nextSetBit(0);
                ordinal >= 0; ordinal = expected.nextSetBit(ordinal + 1)) {
            result[cursor++] = values[ordinal];
        }
        return result;
    }

    private static void strictCloneAndLengthAttack() {
        long[] values = {93, 13, -11, 71, 5, 89};
        var source = LongIndexProjection.snapshot(values);
        HostileBits outsider = new HostileBits();
        outsider.set(1);
        outsider.set(4);
        LongBitmapFilterPlan plan = LongBitmapFilterPlan.fromBits(source, outsider);
        check(plan.size() == 2, "hostile source cardinality");
        outsider.clear();
        outsider.set(2);
        equals(new long[]{13, 5}, plan.toArray(),
                "plan must not share caller's mutable bit words");
        check(plan.includesOrdinal(1) && plan.includesOrdinal(4)
                        && !plan.includesOrdinal(2),
                "owner ordinals cannot follow caller mutation");
        equals(new long[]{5, 13}, plan.sortedAscending().toArray(),
                "stable sorted projection of privately retained selection");
        var opposite = plan.not();
        equals(new long[]{93, -11, 71, 89}, opposite.toArray(),
                "complement must use original immutable selection");
        BitSet exported = plan.bitsCopy();
        exported.clear();
        check(plan.size() == 2 && plan.bitsCopy().cardinality() == 2,
                "defensive export cannot mutate owner");

        HostileBits outOfRange = new HostileBits();
        outOfRange.set(values.length);
        refuses(IndexOutOfBoundsException.class,
                () -> LongBitmapFilterPlan.fromBits(source, outOfRange));
        HostileBits onlyInRange = new HostileBits();
        onlyInRange.set(values.length - 1);
        check(LongBitmapFilterPlan.fromBits(source, onlyInRange).size() == 1,
                "last valid logical bit accepted");
        refuses(NullPointerException.class,
                () -> LongBitmapFilterPlan.fromBits(null, outsider));
        refuses(NullPointerException.class,
                () -> LongBitmapFilterPlan.fromBits(source, null));
    }

    private static void seededDifferential() {
        Random random = new Random(SEED);
        for (int round = 0; round < 600; round++) {
            int length = 1 + random.nextInt(130);
            long[] values = new long[length];
            BitSet expected = new BitSet(length);
            HostileBits input = new HostileBits();
            for (int i = 0; i < length; i++) {
                values[i] = random.nextInt(257) - 128L;
                if (random.nextBoolean()) {
                    expected.set(i);
                    input.set(i);
                }
            }
            var source = LongIndexProjection.snapshot(values);
            LongBitmapFilterPlan plan = LongBitmapFilterPlan.fromBits(source, input);
            input.flip(0, length);
            check(plan.size() == expected.cardinality(), "size round " + round);
            equals(selected(values, expected), plan.toArray(), "selection round " + round);
            check(plan.bitsCopy().equals(expected), "plain owned bits round " + round);
            for (int ordinal = 0; ordinal < length; ordinal++) {
                check(plan.includesOrdinal(ordinal) == expected.get(ordinal),
                        "occurrence bit round " + round + ":" + ordinal);
            }
            long[] sorted = selected(values, expected);
            Arrays.sort(sorted);
            equals(sorted, plan.sortedAscending().toArray(), "ascending round " + round);
        }
    }

    // A real plain BitSet can represent MAX_VALUE even though length() wraps.
    // Two word arrays need about 512 MiB, hence the explicit test heap.
    private static void maximumOrdinalRefusal() {
        var source = LongIndexProjection.snapshot(new long[]{7});
        BitSet edge = new BitSet();
        edge.set(Integer.MAX_VALUE);
        check(edge.get(Integer.MAX_VALUE), "maximum ordinal is actually set");
        refuses(IndexOutOfBoundsException.class,
                () -> LongBitmapFilterPlan.fromBits(source, edge));
        check(edge.get(Integer.MAX_VALUE), "refusal does not mutate the caller");
    }

    public static void main(String[] args) {
        strictCloneAndLengthAttack();
        seededDifferential();
        maximumOrdinalRefusal();
        System.out.println("PASS M3LongBitmapFilterPlanDefensiveBits checks=" + checks);
    }
}
