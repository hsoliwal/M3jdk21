/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 *
 * @test
 * @summary LongBitmapFilterPlan retains occurrence indices under offset byte-mask windows
 * @modules jdk.m3.collections
 * @run main/othervm LongBitmapStateWindowTest
 */
import java.util.Arrays;
import java.util.BitSet;
import java.util.Objects;
import java.util.Random;
import jdk.m3.collections.LongBitmapFilterPlan;
import jdk.m3.collections.LongIndexProjection;

public final class LongBitmapStateWindowTest {
    private static long checks;
    private LongBitmapStateWindowTest() { }
    private static void eq(Object left, Object right) {
        checks++;
        if (!Objects.equals(left, right)) throw new AssertionError(left + " != " + right);
    }
    private static void check(boolean test) {
        checks++;
        if (!test) throw new AssertionError("failed mask projection");
    }
    private static void failure(Class<? extends Throwable> kind, Runnable task) {
        checks++;
        try { task.run(); }
        catch (Throwable error) {
            if (kind.isInstance(error)) return;
            throw new AssertionError("wrong failure", error);
        }
        throw new AssertionError("expected exception " + kind);
    }
    private static void differential() {
        Random random = new Random(0x54b1757164L);
        for (int trial = 0; trial < 2500; trial++) {
            int n = random.nextInt(200), offset = random.nextInt(15);
            long[] values = new long[n];
            byte[] states = new byte[offset + n + random.nextInt(7)];
            for (int i = 0; i < values.length; i++) values[i] = random.nextInt(13) - 6;
            random.nextBytes(states);
            int required = random.nextInt(256);
            int forbidden = random.nextInt(256) & ~required;
            LongIndexProjection source = LongIndexProjection.snapshot(values);
            LongBitmapFilterPlan original = LongBitmapFilterPlan.fromStates(
                    source, Arrays.copyOfRange(states, offset, offset + n),
                    required, forbidden);
            LongBitmapFilterPlan result = LongBitmapFilterPlan.fromStates(
                    source, states, offset, required, forbidden);
            eq(original.bitsCopy(), result.bitsCopy());
            check(Arrays.equals(original.toArray(), result.toArray()));
            eq(original.size(), result.size());
            for (int i = 0; i < n; i++) {
                boolean accepted = (((states[offset + i] & 0xff) & required) == required)
                        && ((states[offset + i] & 0xff) & forbidden) == 0;
                check(result.includesOrdinal(i) == accepted);
            }
        }
    }
    private static void boundaries() {
        LongIndexProjection source = LongIndexProjection.snapshot(new long[] {4, 4, 9});
        byte[] states = {0, 1, 3, 0, 9, 9, 9};
        BitSet expected = new BitSet();
        expected.set(0);
        eq(expected, LongBitmapFilterPlan.fromStates(source, states, 1, 1, 2).bitsCopy());
        check(Arrays.equals(new long[] {4},
                LongBitmapFilterPlan.fromStates(source, states, 1, 1, 2).toArray()));
        failure(IndexOutOfBoundsException.class,
                () -> LongBitmapFilterPlan.fromStates(source, states, -1, 1, 0));
        failure(IndexOutOfBoundsException.class,
                () -> LongBitmapFilterPlan.fromStates(source, states, 5, 1, 0));
        failure(IllegalArgumentException.class,
                () -> LongBitmapFilterPlan.fromStates(source, states, 1, 1));
        failure(IllegalArgumentException.class,
                () -> LongBitmapFilterPlan.fromStates(source, states, 1, 1, 1));
        failure(IllegalArgumentException.class,
                () -> LongBitmapFilterPlan.fromStates(source, states, 1, 0x100, 0));
        failure(NullPointerException.class,
                () -> LongBitmapFilterPlan.fromStates(source, null, 1, 0, 0));
    }
    public static void main(String[] args) {
        boundaries(); differential();
        System.out.println("LongBitmapStateWindowTest PASS checks=" + checks);
    }
}
