// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Dense and sparse bit matrix tile transposes agree natively and in Java
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections.mat:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          BitMatrixTileContract.java BitMatrixTileJUnitTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.mat.BitMatrixTileJUnitTest
 */

package jdk.internal.m3.collections.mat;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.Test;

/** Explicit native test gate; -Dm3.bitmatrix.requireNative=true forbids assumption skips. */
final class BitMatrixTileJUnitTest {
    @Test
    void denseAndSparseTransposeParity() throws Exception {
        boolean required = Boolean.getBoolean("m3.bitmatrix.requireNative");
        if (required) {
            assertTrue(BitMatrix.nativeAvailable(),
                    "native matrix test was requested but cannot be skipped");
        } else {
            assumeTrue(BitMatrix.nativeAvailable(),
                    "optional source-built matrix JNI library not loaded");
        }
        BitMatrixTileContract.runAll();
    }
}
