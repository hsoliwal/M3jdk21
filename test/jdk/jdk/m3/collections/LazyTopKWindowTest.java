/* Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Lazy top k windows keep exact prefixes, secondary signals and stable ties
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LazyTopKWindowContract.java LazyTopKWindowTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LazyTopKWindowTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

final class LazyTopKWindowTest {
    @Test void exactPrefix() { LazyTopKWindowContract.exactPrefix(); }
    @Test void secondarySignalAndTies() { LazyTopKWindowContract.secondarySignalAndTies(); }
    @Test void descendingStableTies() { LazyTopKWindowContract.descendingStableTies(); }
    @Test void allPrimitiveKinds() { LazyTopKWindowContract.allPrimitiveKinds(); }
    @Test void doubleOrdering() { LazyTopKWindowContract.doubleOrdering(); }
    @Test void sourceRevision() { LazyTopKWindowContract.sourceRevision(); }
    @Test void memoryPressure() { LazyTopKWindowContract.memoryPressure(); }
    @Test void zeroAndInvalidInputs() { LazyTopKWindowContract.zeroAndInvalidInputs(); }
    @Test void cancellationAtomicity() { LazyTopKWindowContract.cancellationAtomicity(); }
    @Test void randomizedLargeCollection() { LazyTopKWindowContract.randomizedLargeCollection(); }
}
