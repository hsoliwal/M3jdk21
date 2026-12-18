// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The packed run-count lane and the exact run lane of the hybrid int set
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          HybridIntSetRunPackedMetadataContract.java
 *          HybridIntSetRunPackedMetadataContractTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.arrays.HybridIntSetRunPackedMetadataContractTest
 */

package jdk.m3.arrays;

import org.junit.jupiter.api.Test;

/**
 * JUnit 5 wrapper of the relocated oracle main
 * {@link HybridIntSetRunPackedMetadataContract}, so the module's test phase runs it
 * (packed RUNS count lane and exact run lane read by reflection, crate m3-mat-hybrid-run-binary-20261030). Direct run: {@code java -cp target/classes;target/test-classes jdk.m3.arrays.HybridIntSetRunPackedMetadataContract}.
 */
//FLLDCIM: TFG - wrapper from the module template M3CsrIndexContractTest; recipe m3/arrays/recipe/hybrid-int-set-20261106
final class HybridIntSetRunPackedMetadataContractTest {
    @Test
    void packedRunCountLaneAndExactRunLane() throws Exception {
        HybridIntSetRunPackedMetadataContract.main(new String[0]);
    }
}
