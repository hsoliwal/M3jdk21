/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */
//FLLDCIM: MRL - mergeloss2 leaf 27: origin test of origin 01952e935de (PR #1619), dropped by retain merge 1633da209622; recipe qualification/mergeloss2-fv-handoff-20261107

/*
 * @test
 * @summary Mask compactor spans agree with a checked scalar oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          MaskCompactorSpanContract.java MaskCompactorSpanTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.MaskCompactorSpanTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

final class MaskCompactorSpanTest {
    @Test void checkedOffsetScalarOracle() {
        MaskCompactorSpanContract.main(new String[0]);
    }
}
