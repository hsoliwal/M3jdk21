// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Closing the lease recycler reentrantly keeps reusable leases
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          InternalLeaseRecyclerCloseBoundarySelfTest.java
 *          InternalLeaseRecyclerCloseBoundaryTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.InternalLeaseRecyclerCloseBoundaryTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** JUnit bridge for the source-sealed independent Java21 lifecycle oracle. */
//FLLDCIM: RELOCATE - donor blob 734504ab2201 at fd9a233680b4; recipe m3/collections/recipe/transient-facade-20261106/relocate.py v4
class InternalLeaseRecyclerCloseBoundaryTest {
    @Test
    void correctReentrantOwnerCloseAndPreserveReusableLeases() throws Exception {
        InternalLeaseRecyclerCloseBoundarySelfTest.main(new String[0]);
    }
}
