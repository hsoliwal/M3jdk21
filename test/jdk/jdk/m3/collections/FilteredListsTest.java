// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Filtered lists agree with their oracle histories and edge cases, and traverse in linear
 *          time
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/FilteredListsContract.java
 *          ../../internal/m3/collections/FilteredListsEdges.java
 *          ../../internal/m3/collections/FilteredListsWorkProof.java FilteredListsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.FilteredListsTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.FilteredListsContract;
import jdk.internal.m3.collections.FilteredListsEdges;
import jdk.internal.m3.collections.FilteredListsWorkProof;

/** Maven/JUnit receiver, authored but not represented as an executed SDK/JUnit run. */
class FilteredListsTest {
    @Test void oracleHistories() { FilteredListsContract.main(new String[0]); }
    @Test void mutationAndNullEdges() { FilteredListsEdges.main(new String[0]); }
    @Test void linearTraversalEvidence() { FilteredListsWorkProof.main(new String[0]); }
}
