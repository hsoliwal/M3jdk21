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
 */

/*
 * @test
 * @bug 8318306
 * @summary Arrays.sort sorts correctly while compiled code is deoptimized.
 *          Without TLABs the partition intrinsic allocates in a slow call,
 *          which is where a deoptimization is noticed.
 * @library /test/lib
 * @build jdk.test.whitebox.WhiteBox
 * @run driver jdk.test.lib.helpers.ClassFileInstaller jdk.test.whitebox.WhiteBox
 * @run main/othervm -Xbootclasspath/a:. -XX:+UnlockDiagnosticVMOptions -XX:+WhiteBoxAPI
 *                   -Xmx512m -XX:+UseSerialGC -XX:-UseTLAB
 *                   compiler.intrinsics.SortDuringDeoptimization
 */

package compiler.intrinsics;

import java.util.Arrays;
import java.util.Random;

import jdk.test.whitebox.WhiteBox;

public class SortDuringDeoptimization {
    private static final WhiteBox WB = WhiteBox.getWhiteBox();
    private static final long RUN_NANOS = 15_000_000_000L;

    public static void main(String[] args) throws Exception {
        int[] source = new Random(42).ints(20_000).toArray();
        int[] expected = Arrays.stream(source).boxed().sorted((a, b) -> Integer.compare(a, b))
                               .mapToInt(Integer::intValue).toArray();
        for (int i = 0; i < 3000; i++) {
            Arrays.sort(source.clone());
        }
        Thread deoptimizer = new Thread(SortDuringDeoptimization::deoptimize);
        deoptimizer.setDaemon(true);
        deoptimizer.start();
        long end = System.nanoTime() + RUN_NANOS;
        for (int run = 1; System.nanoTime() - end < 0; run++) {
            int[] copy = source.clone();
            Arrays.sort(copy);
            if (!Arrays.equals(copy, expected)) {
                throw new AssertionError("run " + run + " returned a wrong order");
            }
        }
    }

    private static void deoptimize() {
        try {
            while (true) {
                WB.deoptimizeAll();
                Thread.sleep(20);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
