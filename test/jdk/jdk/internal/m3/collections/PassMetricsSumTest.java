/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The event count and the energy of pass metrics are right also when the three counts
 *          add up past the int range: the count stops at the limit, the energy stays exact
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @run main PassMetricsSumTest
 */

import java.util.Objects;

import jdk.internal.m3.collections.PassMetrics;

public class PassMetricsSumTest {
    private static int checks;
    private static int failed;

    public static void main(String[] args) {
        PassMetrics small = new PassMetrics(1, 2, 3, 4, -0.5, 7);
        same(9, small.eventCount(), "eventCount of 2 + 3 + 4");
        same(9.5, small.energy(), "energy of 2 + 3 + 4 + |-0.5|");
        PassMetrics built = new PassMetrics.Builder(3).add().drop().consolidate().consolidate()
                .build();
        same(4, built.eventCount(), "eventCount of a built pass");
        same(0, PassMetrics.empty(2, 5).eventCount(), "eventCount of an empty pass");
        same(0.0, PassMetrics.empty(2, 5).energy(), "energy of an empty pass");

        // the int limits themselves are sums that fit
        PassMetrics top = new PassMetrics(1, Integer.MAX_VALUE - 2, 1, 1, 0.0, 0);
        same(Integer.MAX_VALUE, top.eventCount(), "eventCount equal to Integer.MAX_VALUE");
        same((double) Integer.MAX_VALUE, top.energy(), "energy equal to Integer.MAX_VALUE");
        PassMetrics bottom = new PassMetrics(1, Integer.MIN_VALUE + 2, -1, -1, 0.0, 0);
        same(Integer.MIN_VALUE, bottom.eventCount(), "eventCount equal to Integer.MIN_VALUE");

        // past them: wrapped to Integer.MIN_VALUE and a negative energy before
        PassMetrics over = new PassMetrics(1, Integer.MAX_VALUE, 1, 0, 0.0, 0);
        same(Integer.MAX_VALUE, over.eventCount(), "eventCount of Integer.MAX_VALUE + 1");
        same(2147483648.0, over.energy(), "energy of Integer.MAX_VALUE + 1");
        int max = Integer.MAX_VALUE;
        PassMetrics most = new PassMetrics(1, max, max, max, 0.25, 0);
        same(Integer.MAX_VALUE, most.eventCount(), "eventCount of 3 * Integer.MAX_VALUE");
        same(3.0 * Integer.MAX_VALUE + 0.25, most.energy(), "energy of 3 * Integer.MAX_VALUE");
        PassMetrics under = new PassMetrics(1, Integer.MIN_VALUE, -1, 0, 0.0, 0);
        same(Integer.MIN_VALUE, under.eventCount(), "eventCount of Integer.MIN_VALUE - 1");
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("PassMetricsSumTest PASS checks=" + checks);
    }

    private static void same(Object expected, Object actual, String what) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            failed++;
            System.out.println("failed: " + what + ": expected " + expected + " but was " + actual);
        }
    }
}
