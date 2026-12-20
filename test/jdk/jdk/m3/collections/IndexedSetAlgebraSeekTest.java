// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Seek in indexed set algebra agrees with a signed long oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexedSetAlgebraSeekProof.java IndexedSetAlgebraSeekTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IndexedSetAlgebraSeekTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Test the same signed-long JDK21 oracle in the original Maven/JUnit module. */
final class IndexedSetAlgebraSeekTest {
    @Test void boundedNativeOwnerNavigation() {
        IndexedSetAlgebraSeekProof.main(new String[0]);
    }
}
