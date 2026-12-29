// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Read-only wrappers keep iteration and failure contracts, also with comparator failures
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          WrapperConvergenceContract.java WrapperConvergenceTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.WrapperConvergenceTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Calls the same frozen standalone contract used by the target runtime gate. */
class WrapperConvergenceTest {
    @Test
    void strictReadOnlyListIterationAndRetainedFailureContracts() {
        WrapperConvergenceContract.run("readonly-policy");
    }

    //FLLDCIM: MRL - stale-contracts-20261106 W1: comparator-failure mode wired; check follows 79a8df95080/ef0beec8bfb
    @Test
    void comparatorOwnedFailurePropagatesThroughBoundedNavigation() {
        WrapperConvergenceContract.run("comparator-failure");
    }
}
