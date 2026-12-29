/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A RopeArena refuses a measure too wide for its summary lanes with ArithmeticException,
 *          as its node growth does, before any lane exists, instead of a wrapped lane length
 * @modules java.base/jdk.m3.precompute
 * @run main/othervm -Xmx64m RopeArenaWideMeasureTest
 */

import jdk.m3.precompute.MeasuredRope;
import jdk.m3.precompute.RopeArena;
import jdk.m3.precompute.RopeMeasure;

public class RopeArenaWideMeasureTest {
    private static int checks;
    private static int failed;

    /** A measure of {@code width} slots that writes nothing. */
    private record Wide(int width) implements RopeMeasure {
        @Override
        public void identity(long[] out, int at) { }

        @Override
        public void leaf(CharSequence text, int from, int to, long[] out, int at) { }

        @Override
        public void combine(long[] left, int leftAt, long[] right, int rightAt, long[] out,
                int at) { }
    }

    public static void main(String[] args) {
        // 16 * width wrapped from 2^27 (negative here), and widest * 196 from 10,956,550
        for (int width : new int[] {1 << 27, 3 << 26, Integer.MAX_VALUE, 10_956_550}) {
            refused(new Wide(width));
            refused(new Wide(1), new Wide(width));
        }

        // Narrow measures keep their lanes
        try {
            String text = "a rope of more than sixteen nodes, in leaves of four units";
            RopeArena arena = new RopeArena(4, new Wide(1), new Wide(3));
            MeasuredRope rope = arena.of(text);
            check(rope.length() == text.length() && arena.nodeCount() > 16,
                    "widths 1 and 3: " + arena.nodeCount() + " nodes");
        } catch (RuntimeException | Error e) {
            check(false, "widths 1 and 3: " + e);
        }

        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("RopeArenaWideMeasureTest PASS checks=" + checks);
    }

    private static void refused(RopeMeasure... measures) {
        String what = "measures of width " + measures[0].width()
                + (measures.length > 1 ? " and " + measures[1].width() : "");
        try {
            RopeArena arena = new RopeArena(8, measures);
            check(false, what + ": an arena of " + arena.nodeCount() + " nodes");
        } catch (ArithmeticException expected) {
            check(true, what + ": " + expected);
        } catch (RuntimeException | Error other) {
            check(false, what + ": expected ArithmeticException, got " + other);
        }
    }

    private static void check(boolean result, String what) {
        checks++;
        if (!result) {
            failed++;
            System.out.println("failed: " + what);
        } else {
            System.out.println("ok: " + what);
        }
    }
}
