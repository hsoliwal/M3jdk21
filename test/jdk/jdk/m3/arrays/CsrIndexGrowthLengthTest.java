// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The CSR builder grows its lanes by half again, clamped to Integer.MAX_VALUE - 8,
 *          also past 1,431,655,759 references, where the int sum refused a length that fits or
 *          wrapped to exact-fit growth
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @run main CsrIndexGrowthLengthTest
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import jdk.m3.arrays.CsrIndex;

public class CsrIndexGrowthLengthTest {
    private static final long LIMIT = Integer.MAX_VALUE - 8L;

    private static int checks;
    private static int failed;

    public static void main(String[] args) throws ReflectiveOperationException {
        Method grow = Class.forName("jdk.m3.arrays.CsrIndex$Builder")
                .getDeclaredMethod("grow", int.class, int.class);
        grow.setAccessible(true);
        for (int current = 0; current <= 1 << 16; current++) {
            length(grow, current, current + 1);
            length(grow, current, 3);
        }
        int[][] large = {{1_000_000_000, 1_000_000_001}, {1_431_655_758, 1_431_655_759},
                {1_431_655_759, 1_431_655_760}, {1_431_655_760, 1_431_655_761},
                {1_431_655_765, 1_431_655_766}, {1_431_655_766, 1_431_655_767},
                {1_500_000_000, 1_500_000_001}, {2_000_000_000, 2_000_000_001},
                {Integer.MAX_VALUE - 9, Integer.MAX_VALUE - 8}, {5, Integer.MAX_VALUE - 8},
                {5, Integer.MAX_VALUE - 7}, {5, Integer.MAX_VALUE}};
        for (int[] pair : large) {
            length(grow, pair[0], pair[1]);
        }
        index();
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("CsrIndexGrowthLengthTest PASS checks=" + checks);
    }

    /**
     * The required length when it is larger, else current + current / 2 + 1 (at least 2, at
     * most Integer.MAX_VALUE - 8); IllegalStateException for a required length past that.
     */
    private static void length(Method grow, int current, int required)
            throws ReflectiveOperationException {
        String call = "grow(" + current + ", " + required + ")";
        Object actual;
        try {
            actual = grow.invoke(null, current, required);
        } catch (InvocationTargetException e) {
            actual = e.getCause();
        }
        if (required > LIMIT) {
            check(actual instanceof IllegalStateException
                    && "CSR capacity".equals(((Throwable) actual).getMessage()),
                    call + ": expected IllegalStateException but was " + actual);
            return;
        }
        long expected = Math.max(required,
                Math.min(LIMIT, Math.max(2L, (long) current + (current >>> 1) + 1)));
        check(Integer.valueOf((int) expected).equals(actual),
                call + ": expected " + expected + " but was " + actual);
    }

    /** A builder that grows many times keeps every reference in its row, and the footprint. */
    private static void index() {
        int rows = 100;
        int references = 100_000;
        CsrIndex.Builder builder = CsrIndex.builder(rows);
        for (int i = 0; i < references; i++) {
            builder.add(i % rows, i);
        }
        CsrIndex index = builder.build();
        boolean same = index.rowCount() == rows && index.size() == references;
        for (int row = 0; row < rows && same; row++) {
            same = index.degree(row) == references / rows;
            for (int j = 0; j < references / rows && same; j++) {
                same = index.referenceAt(row, j) == row + j * rows;
            }
        }
        check(same, "the CSR index lost or moved references");
        check(index.payloadBytes() == 4L * (rows + 1 + references),
                "payloadBytes " + index.payloadBytes());
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            failed++;
            System.out.println("failed: " + message);
        }
    }
}
