/* SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Filtered tree slot scans agree with the public entry oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredTreeSlotScanProof.java FilteredTreeSlotScanTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.FilteredTreeSlotScanTest
 */

package jdk.m3.collections;
import org.junit.jupiter.api.Test;
/** Runs the independent Java-21 differential oracle in the receiving product. */
final class FilteredTreeSlotScanTest {
    @Test void exactPublicEntryOracle() {
        FilteredTreeSlotScanProof.main(new String[0]);
    }
}
