// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary MinHash estimates the similarity of sets within its bounds
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.db:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          MinHashContract.java MinHashContractTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.db.MinHashContractTest
 */

package jdk.m3.db;

import org.junit.jupiter.api.Test;

//FLLDCIM: CONTRACT - JUnit 5 wrapper of the relocated M3MinHashContract (recipe m3/indexdb/recipe/hash-family-20261106)
final class MinHashContractTest {
    @Test void jaccardEstimateBoundAndLshRecall() {
        MinHashContract.main(new String[0]);
    }
}
