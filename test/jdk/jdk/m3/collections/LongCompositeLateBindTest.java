// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Composite long spliterators bind on first traversal
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongCompositeLateBindSelfTest.java LongCompositeLateBindTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LongCompositeLateBindTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Maven/JUnit receiving entrypoint for the executable primitive contract oracle. */
final class LongCompositeLateBindTest {
    @Test void compositeSpliteratorsBindOnFirstTraversal() {
        LongCompositeLateBindSelfTest.main(new String[0]);
    }
}
