/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Staged int and identity lanes keep the behaviour of their oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          StagedLaneBehaviorContract.java StagedLaneBehaviorTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.StagedLaneBehaviorTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Thin JUnit entry points for the independently frozen, standalone owner oracle. */
public final class StagedLaneBehaviorTest {
    @Test void intInt() { StagedLaneBehaviorContract.intInt(); }
    @Test void intLong() { StagedLaneBehaviorContract.intLong(); }
    @Test void identity() { StagedLaneBehaviorContract.identity(); }
    @Test void longHash() { StagedLaneBehaviorContract.longHash(); }
    @Test void sortedMap() throws Exception { StagedLaneBehaviorContract.sortedMap(); }
    @Test void patricia() { StagedLaneBehaviorContract.patricia(); }
    @Test void pagedSet() throws Exception { StagedLaneBehaviorContract.pagedSet(); }
}
