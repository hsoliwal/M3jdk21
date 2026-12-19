/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary The span index agrees with a sparse span oracle, in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SpanIndexSelfTest.java SpanIndexTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.SpanIndexTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

/** One Maven/JUnit entrypoint for the independent Java/JNI differential corpus. */
public class SpanIndexTest {
    @Test public void compareAgainstSparseWidgetSpanOracle() {
        assertTrue(SpanIndexSelfTest.runAll() >= 128_000);
    }
}
