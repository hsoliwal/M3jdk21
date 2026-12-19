// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Live primitive sorted set algebra and filters agree with the JDK
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongSortedAlgebraSelfTest.java LongSortedAlgebraTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LongSortedAlgebraTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** JUnit entrypoint for no-entry live primitive set algebra and JDK oracles. */
final class LongSortedAlgebraTest {
    @Test
    void seededSortedSetAlgebraAndFilterComposition() throws Exception {
        LongSortedAlgebraSelfTest.main(new String[0]);
    }
}
