// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The copy-on-write set passes its differential proof program
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/CowSetDifferential.java CowSetDifferentialTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.CowSetDifferentialTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.CowSetDifferential;

//FLLDCIM: TMOP - JUnit 5 wrapper template of CowSetDifferential.main; recipe m3/collections/qualification/census-g2-20261106/relocate.py v4
class CowSetDifferentialTest {
    @Test void proofMainPasses() throws Exception {
        CowSetDifferential.main(new String[] {});
    }
}
