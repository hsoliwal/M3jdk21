/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A web widget model refuses a logical count whose rectangle lane of four ints per item
 *          has no int length, with OutOfMemoryError before it copies any lane, and keeps its items
 * @modules java.desktop/jdk.m3.swing.web.model
 * @run main/othervm -Xmx256m -Djava.awt.headless=true LogicalCountLimitTest
 */

import jdk.m3.swing.web.model.M3SearchModel;

/** Every check runs; the failures are reported together at the end. */
public class LogicalCountLimitTest {
    private static final String REFUSAL = "OutOfMemoryError: Required array length too large";

    private static int checks;
    private static int failed;

    public static void main(String[] args) {
        M3SearchModel model = new M3SearchModel();
        model.setLogicalCount(100);
        check(model.count() == 100 && model.logicalCount() == 100, "count " + model.count());
        // 536,870,909 items are the most whose rectangles fit an array: 4 * 536,870,910 is more
        // than Integer.MAX_VALUE - 8. Past 2^29 items the length wrapped negative
        // (NegativeArraySizeException after four lanes were grown), and from 2^30 items to a short
        // positive length, which left a truncated rectangle lane behind.
        for (int n : new int[] {536_870_910, 600_000_000, 1 << 30, 1_100_000_000,
                Integer.MAX_VALUE}) {
            String outcome;
            try {
                model.setLogicalCount(n);
                outcome = "returned";
            } catch (Throwable t) {
                outcome = t.getClass().getSimpleName() + ": " + t.getMessage();
            }
            check(outcome.equals(REFUSAL), "setLogicalCount(" + n + "): " + outcome);
            check(model.count() == 100 && model.logicalCount() == 100,
                    "count after setLogicalCount(" + n + "): " + model.count());
        }
        model.setLogicalCount(200);
        check(model.count() == 200 && model.itemRect(199, 2) >= 0, "count " + model.count());
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("LogicalCountLimitTest PASS checks=" + checks);
    }

    private static void check(boolean condition, String what) {
        checks++;
        if (!condition) {
            failed++;
            System.out.println("failed: " + what);
        }
    }
}
