/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary State mask histograms and their algebra agree with their oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/sketch/StateMaskHistogramSelfTest.java
 *          StateMaskHistogramTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.StateMaskHistogramTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.sketch.StateMaskHistogramSelfTest;

/** Owning module JUnit hook for the standalone deterministic Java/JNI contract. */
public final class StateMaskHistogramTest {
    @Test public void differentialAndMaskAlgebra() {
        StateMaskHistogramSelfTest.main(new String[0]);
    }
}
