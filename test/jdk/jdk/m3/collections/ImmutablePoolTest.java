/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Strong and weak canonical pools keep live entries pooled
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/ImmutablePoolSelfTest.java ImmutablePoolTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.ImmutablePoolTest
 */

package jdk.m3.collections;
import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.ImmutablePoolSelfTest;
/** Owning-module JUnit test of the relocated strong/weak canonical pools (recipe immutable-pools-20261106). */
final class ImmutablePoolTest {
    @Test void strongAndWeakLivePooling() throws Exception {
        ImmutablePoolSelfTest.main(new String[0]);
    }
}
