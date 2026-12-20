/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Item lanes and an item residency of Integer.MAX_VALUE items refuse one more item with
 *          OutOfMemoryError and keep their count and patterns; the size of overlapping hot runs
 *          and the bytes of more than 2 GB of lanes stop at Integer.MAX_VALUE instead of wrapping
 * @modules java.desktop/jdk.m3.swing.viewport.engine.residency:+open
 * @run main/othervm -Xmx256m -Djava.awt.headless=true ItemCountLimitTest
 */

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;

import jdk.m3.swing.viewport.engine.residency.ItemBitSet;
import jdk.m3.swing.viewport.engine.residency.ItemLanes;
import jdk.m3.swing.viewport.engine.residency.ItemResidency;

/** Every check runs; the failures are reported together at the end. */
public class ItemCountLimitTest {
    private static final int MAX = Integer.MAX_VALUE;
    private static final int LANE = ItemResidency.LANE_SELECTED;

    private static int checks;
    private static int failed;

    public static void main(String[] args) throws ReflectiveOperationException {
        lanesAtLargestCount();
        residencyAtLargestCount();
        smallInsertsUnchanged();
        overlappingHotRuns();
        laneBytes();
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("ItemCountLimitTest PASS checks=" + checks);
    }

    /** One more item wrapped the count and the end of a pattern to Integer.MIN_VALUE. */
    private static void lanesAtLargestCount() {
        for (int index : new int[] {0, 5, MAX}) {
            ItemLanes lanes = new ItemLanes(2);
            lanes.setCount(MAX);
            lanes.setPattern(0, 0, MAX, 1, 1);
            String outcome = outcome(() -> lanes.insert(index));
            check(outcome.equals("OutOfMemoryError"), "lanes insert(" + index + "): " + outcome);
            check(lanes.nextSet(0, MAX - 1) == MAX - 1 && lanes.get(0, MAX - 1)
                    && lanes.get(0, 0) && lanes.pattern(0, MAX - 1) == 0,
                    "lanes after insert(" + index + "): nextSet " + lanes.nextSet(0, MAX - 1));
        }
    }

    private static void residencyAtLargestCount() {
        for (int index : new int[] {0, 5, MAX}) {
            ItemResidency r = new ItemResidency(0, 1, 16, null, null, null);
            r.setCount(MAX);
            r.setPattern(LANE, 0, MAX, 2, 1);
            String outcome = outcome(() -> r.insert(index));
            check(outcome.equals("OutOfMemoryError"), "insert(" + index + "): " + outcome);
            check(r.count() == MAX, "count after insert(" + index + "): " + r.count());
            if (r.count() == MAX) {
                check(r.bit(LANE, 0) && !r.bit(LANE, 1) && r.bit(LANE, MAX - 1)
                        && !r.bit(LANE, MAX - 2), "pattern after insert(" + index + ")");
            }
        }
    }

    /** Below the largest count an insert moves the items above it, as before. */
    private static void smallInsertsUnchanged() {
        ItemResidency r = new ItemResidency(0, 1, 16, null, null, null);
        r.setCount(10);
        r.setPattern(LANE, 0, 10, 2, 1);
        r.insert(3);
        boolean[] expected = {true, false, true, false, false, true, false, true, false, true,
                false};
        boolean[] actual = new boolean[r.count()];
        for (int i = 0; i < actual.length; i++) {
            actual[i] = r.bit(LANE, i);
        }
        check(r.count() == 11 && Arrays.equals(actual, expected),
                "small insert: " + Arrays.toString(actual));
    }

    /** Two runs over every item: the size of the hot window wrapped to -2. */
    private static void overlappingHotRuns() throws ReflectiveOperationException {
        Method setHotRuns = ItemResidency.class.getDeclaredMethod("setHotRuns", int[].class,
                int.class);
        setHotRuns.setAccessible(true);
        Method updateBudget = ItemResidency.class.getDeclaredMethod("updateBudget");
        updateBudget.setAccessible(true);
        Field hotSize = ItemResidency.class.getDeclaredField("hotSize");
        hotSize.setAccessible(true);

        ItemResidency r = new ItemResidency(0, 1, 16, null, null, null);
        r.setCount(MAX);
        setHotRuns.invoke(r, new int[] {0, 10, 5, 20}, 2);
        check(hotSize.getInt(r) == 25, "hot size of two small runs: " + hotSize.getInt(r));
        setHotRuns.invoke(r, new int[] {0, MAX, 0, MAX}, 2);
        updateBudget.invoke(r);
        check(hotSize.getInt(r) == MAX, "hot size of two whole runs: " + hotSize.getInt(r));
        // The budget keeps the hot window; with a wrapped size it fell back to the 16 hard slots
        int budget = r.stat(ItemResidency.STAT_BUDGET);
        check(budget == MAX, "budget of two whole runs: " + budget);
    }

    /**
     * Two lanes whose bit sets report 1,311,768,592 bytes each (65,536 containers that share one
     * array of 5,000 ints, so little memory is used): their int sum wrapped negative.
     */
    private static void laneBytes() throws ReflectiveOperationException {
        ItemResidency r = new ItemResidency(0, 1, 16, null, null, null);
        int small = r.stat(ItemResidency.STAT_LANE_BYTES);
        check(small > 0 && small < 100_000, "lane bytes of an empty residency: " + small);

        Field lanesField = ItemResidency.class.getDeclaredField("lanes");
        lanesField.setAccessible(true);
        Field valueField = ItemLanes.class.getDeclaredField("value");
        valueField.setAccessible(true);
        ItemBitSet[] value = (ItemBitSet[]) valueField.get(lanesField.get(r));
        Field data = ItemBitSet.class.getDeclaredField("data");
        data.setAccessible(true);
        Field n = ItemBitSet.class.getDeclaredField("n");
        n.setAccessible(true);
        int[][] containers = new int[1 << 16][];
        Arrays.fill(containers, new int[5000]);
        for (int lane = 0; lane < 2; lane++) {
            ItemBitSet fake = new ItemBitSet();
            data.set(fake, containers);
            n.setInt(fake, containers.length);
            value[lane] = fake;
        }
        check(value[0].bytes() == 1_311_768_592, "bytes of one lane: " + value[0].bytes());
        int bytes = r.stat(ItemResidency.STAT_LANE_BYTES);
        check(bytes == MAX, "lane bytes of two such lanes: " + bytes);
    }

    /** The simple name of what the action threw, or "returned". */
    private static String outcome(Runnable action) {
        try {
            action.run();
            return "returned";
        } catch (Throwable t) {
            return t.getClass().getSimpleName();
        }
    }

    private static void check(boolean condition, String what) {
        checks++;
        if (!condition) {
            failed++;
            System.out.println("failed: " + what);
        }
    }
}
