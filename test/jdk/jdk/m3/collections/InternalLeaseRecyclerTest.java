// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The lease recycler reuses leases in scope and stays safe under pressure
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          InternalLeaseRecyclerSelfTest.java InternalLeaseRecyclerTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.InternalLeaseRecyclerTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Real Surefire/JUnit entrypoint for the same bounded pure-Java oracle. */
//FLLDCIM: RELOCATE - donor blob ec0e3d9697a1 at fd9a233680b4; recipe m3/collections/recipe/transient-facade-20261106/relocate.py v4
class InternalLeaseRecyclerTest {
    @Test
    void scopedReuseAndPressureSafety() throws Exception {
        InternalLeaseRecyclerSelfTest.main(new String[0]);
    }
}
