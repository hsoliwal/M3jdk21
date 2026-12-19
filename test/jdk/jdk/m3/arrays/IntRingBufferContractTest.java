// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Operations at both ends of the int ring buffer match ArrayDeque at every capacity
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IntRingBufferContract.java IntRingBufferContractTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.arrays.IntRingBufferContractTest
 */

package jdk.m3.arrays;

import org.junit.jupiter.api.Test;

/**
 * JUnit 5 wrapper of the relocated oracle main
 * {@link IntRingBufferContract}, so the module's test phase runs it
 * (26 capacities, 10,000 seeded operations each against java.util.ArrayDeque, crate m3-mat-ring-20261030). Direct run:
 * {@code java -cp target/classes;target/test-classes jdk.m3.arrays.IntRingBufferContract}.
 */
//FLLDCIM: TFG - wrapper from the module template M3CsrIndexContractTest; recipe m3/arrays/recipe/int-ring-buffer-20261106
final class IntRingBufferContractTest {
    @Test
    void bothEndRingOperationsMatchArrayDequeAtEveryCapacity() throws Exception {
        IntRingBufferContract.main(new String[0]);
    }
}
