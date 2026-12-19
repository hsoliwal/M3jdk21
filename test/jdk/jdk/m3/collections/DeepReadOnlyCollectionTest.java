/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Deep read-only collections keep iteration, membership and failures of the original
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          DeepReadOnlyCollectionSelfTest.java DeepReadOnlyCollectionTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.DeepReadOnlyCollectionTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

final class DeepReadOnlyCollectionTest {
    @Test void deepKnownReadOnlyIteratorsAndMembershipStayOnHeap() {
        DeepReadOnlyCollectionSelfTest.deepTraversal(65536);
    }

    @Test void originalRepeatedMembershipDemandAndFailuresArePreserved() {
        DeepReadOnlyCollectionSelfTest.membershipDemand();
    }
}
