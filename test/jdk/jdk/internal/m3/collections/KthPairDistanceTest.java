// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The k-th smallest pair distance agrees in Java and natively, also through the immutable
 *          index
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          KthPairDistanceContract.java KthPairDistanceTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.KthPairDistanceTest
 */

package jdk.internal.m3.collections;

import org.junit.jupiter.api.Test;

//FLLDCIM: RELOCATE - donor blob df65643e3e90 at d5ad5090d87e; recipe m3/collections/qualification/census2-c4-20261106/relocate.py v1
final class KthPairDistanceTest {
    @Test void javaAndOptionalJniKthPairDistance() {
        KthPairDistanceContract.main(new String[0]);
    }

    @Test void originalImmutableIndexPublicRoute() {
        LongRankIndex index = LongRankIndex.copyOf(new long[] {1, 3, 1});
        if (index.kthPairDistance(1) != 0 || index.kthPairDistance(3) != 2) {
            throw new AssertionError("public immutable index pair distance");
        }
        long[] queries = {1, 2, 3};
        long[] actual = index.kthPairDistances(queries);
        if (!java.util.Arrays.equals(actual, new long[] {0, 2, 2})) {
            throw new AssertionError("index vector pair distance");
        }
    }
}
