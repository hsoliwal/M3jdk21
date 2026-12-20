/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Item slots whose ints or texts per slot, times the slots, have no int array length
 *          are refused with an OutOfMemoryError before a lane is allocated, instead of wrapping
 *          the lane lengths; small slots keep their lane lengths as they grow
 * @modules java.desktop/jdk.m3.swing.viewport.engine.residency:+open
 * @run main/othervm -Djava.awt.headless=true ItemSlotsStrideTest
 */

import java.lang.reflect.Field;

import jdk.m3.swing.viewport.engine.residency.ItemSlots;

public class ItemSlotsStrideTest {
    private static final String REFUSAL = "required array size too large";

    private static int checks;
    private static int failed;

    public static void main(String[] args) throws Exception {
        // columns, itemInts, cellInts: each has 16 slots whose lanes have no int length
        int[][] refusedShapes = {
            {1 << 29, 10, 4},           // ints a slot wrap; 16 * columns texts wrap to 0
            {1 << 27, 10, 4},           // 16 * ints a slot wraps to 160; 16 * columns is 2^31
            {1 << 25, 10, 4},           // 16 * ints a slot wraps negative
            {Integer.MAX_VALUE, 1, 1},  // ints a slot wrap to Integer.MIN_VALUE
            {1, Integer.MAX_VALUE, 1},  // ints a slot wrap to Integer.MIN_VALUE
            {1 << 27, 0, 0},            // no ints; 16 * columns texts is 2^31
        };
        for (int[] shape : refusedShapes) {
            refused(shape[0], shape[1], shape[2]);
        }
        grows(3, 10, 4);
        grows(1, 1, 0);
        grows(5, 2, 3);
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("ItemSlotsStrideTest PASS checks=" + checks);
    }

    private static void refused(int columns, int itemInts, int cellInts) {
        String what = "new ItemSlots(" + columns + ", " + itemInts + ", " + cellInts + ")";
        checks++;
        try {
            ItemSlots slots = new ItemSlots(columns, itemInts, cellInts);
            failed++;
            System.out.println("failed: " + what + ": expected OutOfMemoryError(\"" + REFUSAL
                    + "\") but it made lanes of " + lanes(slots));
        } catch (Throwable t) {
            if (!(t instanceof OutOfMemoryError) || !REFUSAL.equals(t.getMessage())) {
                failed++;
                System.out.println("failed: " + what + ": expected OutOfMemoryError(\"" + REFUSAL
                        + "\") but was " + t);
            }
        }
    }

    /** Lanes of capacity * (itemInts + columns * cellInts) ints and capacity * columns texts. */
    private static void grows(int columns, int itemInts, int cellInts) {
        String what = "ItemSlots(" + columns + ", " + itemInts + ", " + cellInts + ")";
        try {
            ItemSlots slots = new ItemSlots(columns, itemInts, cellInts);
            int stride = itemInts + columns * cellInts;
            check(what + " ints a slot", stride == (int) field(slots, "intStride"),
                    field(slots, "intStride"));
            lanesFit(what + " made", slots, stride, columns);
            for (int item = 0; item < 100; item++) {
                slots.allocate(item);
            }
            lanesFit(what + " after 100 slots", slots, stride, columns);
        } catch (Throwable t) {
            checks++;
            failed++;
            System.out.println("failed: " + what + ": " + t);
        }
    }

    private static void lanesFit(String what, ItemSlots slots, int stride, int columns)
            throws ReflectiveOperationException {
        int capacity = (int) field(slots, "capacity");
        int ints = ((int[]) field(slots, "slotInts")).length;
        int texts = ((String[]) field(slots, "slotText")).length;
        check(what + ": " + capacity + " slots of " + stride + " ints", ints == capacity * stride,
                ints);
        check(what + ": " + capacity + " slots of " + columns + " texts",
                texts == capacity * columns, texts);
    }

    private static String lanes(ItemSlots slots) {
        try {
            return ((int[]) field(slots, "slotInts")).length + " ints and "
                    + ((String[]) field(slots, "slotText")).length + " texts for "
                    + field(slots, "capacity") + " slots";
        } catch (ReflectiveOperationException e) {
            return e.toString();
        }
    }

    private static Object field(ItemSlots slots, String name) throws ReflectiveOperationException {
        Field f = ItemSlots.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(slots);
    }

    private static void check(String what, boolean ok, Object actual) {
        checks++;
        if (!ok) {
            failed++;
            System.out.println("failed: " + what + ": was " + actual);
        }
    }
}
