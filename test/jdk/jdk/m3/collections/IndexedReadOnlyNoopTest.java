/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Indexed read-only snapshots refuse every mutation
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexedReadOnlyNoopProof.java IndexedReadOnlyNoopTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IndexedReadOnlyNoopTest
 */

package jdk.m3.collections;
import org.junit.jupiter.api.Test;

/** JUnit delegates to the exact Java21 standalone immutable indexed-view oracle. */
final class IndexedReadOnlyNoopTest {
    @Test void strictlyReadOnlySnapshots() {
        IndexedReadOnlyNoopProof.main(new String[0]);
    }
}
