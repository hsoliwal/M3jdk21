/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Ranked Boolean signal queries give the exact top k
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SignalRankedQuerySelfTest.java SignalRankedQueryTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.SignalRankedQueryTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Owning M3JDK 21 original-source JUnit adapter for exact Boolean-mask Top-K. */
final class SignalRankedQueryTest {
    @Test void originalPrimitiveRankedBooleanContract() {
        SignalRankedQuerySelfTest.main(new String[0]);
    }
}
