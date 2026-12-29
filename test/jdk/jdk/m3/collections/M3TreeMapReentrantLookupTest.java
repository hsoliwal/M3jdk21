/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A comparator that mutates M3TreeMap during lookup fails fast or linearizes
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          M3TreeMapReentrantLookupSelfTest.java M3TreeMapReentrantLookupTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.M3TreeMapReentrantLookupTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Runs the re-entrant lookup (slot-reuse ABA) contract of M3TreeMap and M3TreeSet under the Maven suite. */
//FLLDCIM: MRL - recipe TREEMAP_ABA_GUARD v1, m3/collections/qualification/treemap-aba-guard-20261107 (review of #2641)
final class M3TreeMapReentrantLookupTest {
    @Test void comparatorMutationDuringLookupFailsFastOrLinearizes() {
        M3TreeMapReentrantLookupSelfTest.main(new String[0]);
    }
}
