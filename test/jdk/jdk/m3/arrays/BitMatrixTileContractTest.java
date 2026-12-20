// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The native tile transpose of a bit matrix matches the Java transpose
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          BitMatrixNativePath.java BitMatrixTileContract.java BitMatrixTileContractTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.arrays.BitMatrixTileContractTest
 */

package jdk.m3.arrays;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.Test;

/**
 * JUnit 5 wrapper of the relocated native-required tile
 * oracle main {@link BitMatrixTileContract} (dense and sparse
 * 64 x 64 tile transposes, raw JNI refusals, 8-thread concurrent native transposes against the Java result). It needs
 * the bit matrix kernel inside {@code libm3_arrays} ({@code m3.arrays.native.path}, native-linux profile) and is
 * skipped without a library, as the module's other native-required tests are; with a configured library that does not
 * load, the oracle fails instead of skipping.
 */
//FLLDCIM: TFG - wrapper from the module template (native-required tests skip without m3.arrays.native.path); recipe m3/arrays/recipe/bitmatrix-20261106
final class BitMatrixTileContractTest {
    @Test
    void nativeTileTransposeMatchesTheJavaTranspose() throws Exception {
        assumeTrue(BitMatrixNativePath.bridge(), "bit matrix JNI kernel not configured (m3.arrays.native.path)");
        BitMatrixTileContract.runAll();
    }
}
