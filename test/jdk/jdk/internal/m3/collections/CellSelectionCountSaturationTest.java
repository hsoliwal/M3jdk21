/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary The per-cell count of the grid cell selection saturates at Integer.MAX_VALUE, where
 *          it wrapped and removeAll or retainAll of a collection repeating a point 2^31 times
 *          dropped that point from the counts they compare against
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @run main CellSelectionCountSaturationTest
 */

import java.lang.reflect.Method;
import java.util.List;
import jdk.internal.m3.collections.CellPoint;
import jdk.internal.m3.collections.CellSelectionCounts;

public class CellSelectionCountSaturationTest {
    private static int checks;
    private static int failed;

    public static void main(String[] args) throws ReflectiveOperationException {
        Method count = CellSelectionCounts.class.getDeclaredMethod("count", CellPoint.class,
                int.class);
        count.setAccessible(true);
        CellSelectionCounts counts = new CellSelectionCounts();
        CellPoint point = new CellPoint(3, 4);
        // As removeAll and retainAll count an argument holding the point 2^31 - 1 times ...
        count.invoke(counts, point, Integer.MAX_VALUE);
        check(counts.contains(new CellPoint(3, 4)), "the point is counted 2^31 - 1 times");
        // ... and then once more.
        count.invoke(counts, point, 1);
        check(counts.contains(new CellPoint(3, 4)), "the point is counted 2^31 times");
        count.invoke(counts, point, -1);
        check(counts.contains(new CellPoint(3, 4)), "one count less still holds the point");

        CellSelectionCounts list = new CellSelectionCounts();
        list.addAll(List.of(new CellPoint(1, 1), new CellPoint(2, 2), new CellPoint(1, 1)));
        list.remove(new CellPoint(1, 1));
        check(list.contains(new CellPoint(1, 1)) && list.size() == 2, "remove one of two");
        list.removeAll(List.of(new CellPoint(1, 1), new CellPoint(1, 1)));
        check(!list.contains(new CellPoint(1, 1)) && list.size() == 1, "removeAll");
        list.retainAll(List.of(new CellPoint(9, 9)));
        check(list.isEmpty() && !list.contains(new CellPoint(2, 2)), "retainAll");
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("CellSelectionCountSaturationTest PASS checks=" + checks);
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            failed++;
            System.out.println("failed: " + message);
        }
    }
}
