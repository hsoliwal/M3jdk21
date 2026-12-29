/* Copyright 2026 Hitesh Soliwal and contributors.
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Pairwise and optional map-while stream operators work on the host Java 21
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ObjectStreamHostJdk21SelfTest.java ObjectStreamHostJdk21Test.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.ObjectStreamHostJdk21Test
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Exact class-backed JUnit qualification for host Java21 stream operators. */
public final class ObjectStreamHostJdk21Test {
    @Test
    void pairwiseAndOptionalMapWhileOnHostJdk21() {
        ObjectStreamHostJdk21SelfTest.main(new String[0]);
    }
}
