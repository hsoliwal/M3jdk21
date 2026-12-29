// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A CSR index built from owner arrays matches the staged builder and a row oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          CsrIndexContract.java CsrIndexContractTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.arrays.CsrIndexContractTest
 */

package jdk.m3.arrays;

import org.junit.jupiter.api.Test;

/**
 * JUnit 5 wrapper of the relocated CSR oracle main
 * {@link CsrIndexContract}, so the module's test phase runs its
 * 7,329,532 assertions (direct owner-array construction against the staged Builder and an independent row oracle).
 * Direct run: {@code java -cp target/classes;target/test-classes jdk.m3.arrays.CsrIndexContract}.
 */
//FLLDCIM: TFG - wrapper from the module template M3SparseLongIntArrayTest -> M3SparseLongIntArraySelfTest.run(); recipe m3/arrays/recipe/csr-index-20261106
final class CsrIndexContractTest {
    @Test
    void directOwnerArrayConstructionMatchesStagedBuilderAndRowOracle() throws Exception {
        CsrIndexContract.main(new String[0]);
    }
}
