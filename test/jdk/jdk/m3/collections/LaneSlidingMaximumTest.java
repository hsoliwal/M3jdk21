// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Sliding maxima of lanes agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/LaneSlidingMaximumContract.java
 *          LaneSlidingMaximumTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LaneSlidingMaximumTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.LaneSlidingMaximumContract;

/** JUnit admission for LC #239 original primitive index lane. */
//FLLDCIM: RELOCATE - donor blob 987dde85f026 at d5ad5090d87e; recipe m3/collections/qualification/census2-t1-20261106/relocate.py v5
final class LaneSlidingMaximumTest {
    @Test void sourceAndNativeSlidingMaximumParity() throws Exception {
        LaneSlidingMaximumContract.contracts();
    }
}
