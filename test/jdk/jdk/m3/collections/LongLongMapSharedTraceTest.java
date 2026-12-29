// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Long-to-long maps pass their shared trace proof program
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongLongMapSharedTrace.java LongLongMapSharedTraceTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LongLongMapSharedTraceTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

//FLLDCIM: TMOP - JUnit 5 wrapper template of LongLongMapSharedTrace.main; recipe m3/collections/qualification/census-g6-20261106/relocate.py v4
class LongLongMapSharedTraceTest {
    @Test void proofMainPasses() throws Exception {
        LongLongMapSharedTrace.main(new String[] {});
    }
}
