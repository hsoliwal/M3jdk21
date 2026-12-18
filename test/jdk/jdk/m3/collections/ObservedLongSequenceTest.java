// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Observed long sequences pass their proof program
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ObservedLongSequenceProof.java PolicyAssertions.java PolicyProbe.java
 *          ObservedLongSequenceTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.ObservedLongSequenceTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

//FLLDCIM: TMOP - JUnit 5 wrapper template of ObservedLongSequenceProof.main; recipe m3/collections/qualification/census2-t2-20261106/relocate.py v6
class ObservedLongSequenceTest {
    @Test void proofMainPasses() throws Exception {
        ObservedLongSequenceProof.main(new String[] {});
    }
}
