/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Block-packed long arrays keep widths, copies, counts and bounds, and agree with an
 *          oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections.packed:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          BlockPackedLongArrayContract.java BlockPackedLongArrayTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.packed.BlockPackedLongArrayTest
 */

package jdk.internal.m3.collections.packed;

import org.junit.jupiter.api.Test;

final class BlockPackedLongArrayTest {
    @Test void representationAndWidths() { BlockPackedLongArrayContract.representationAndWidths(); }
    @Test void copyRangesAndAtomicity() { BlockPackedLongArrayContract.copyRangesAndAtomicity(); }
    @Test void exactCountsAndBounds() { BlockPackedLongArrayContract.exactCountsAndBounds(); }
    @Test void randomizedOracle() { BlockPackedLongArrayContract.randomizedOracle(); }
}
