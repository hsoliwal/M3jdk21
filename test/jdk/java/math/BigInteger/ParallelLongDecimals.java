/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

/*
 * @test
 * @summary Threads that read the first very long decimals of a VM at the same time
 *          share one set of multiplication tables and all get the right value
 * @run main/othervm ParallelLongDecimals
 */

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class ParallelLongDecimals {
    private static final int THREADS = 4;
    // Products of these lengths use transforms of 2^n and of 3 * 2^n points.
    private static final int[] DIGITS = {25_000, 40_000, 60_000, 90_000, 130_000};

    public static void main(String[] args) throws Exception {
        CyclicBarrier start = new CyclicBarrier(THREADS);
        ExecutorService threads = Executors.newFixedThreadPool(THREADS);
        try {
            for (int digits : DIGITS) {
                String nines = "9".repeat(digits);
                BigInteger expected = BigInteger.TEN.pow(digits).subtract(BigInteger.ONE);
                List<Future<Boolean>> results = new ArrayList<>();
                for (int i = 0; i < THREADS; i++) {
                    boolean whole = i % 2 == 0;
                    results.add(threads.submit(() -> {
                        start.await();
                        BigInteger value = whole ? new BigInteger(nines)
                                : new BigDecimal(nines).unscaledValue();
                        return value.equals(expected);
                    }));
                }
                for (Future<Boolean> result : results) {
                    if (!result.get()) throw new AssertionError(digits + " digits");
                }
            }
        } finally {
            threads.shutdownNow();
        }
    }
}
