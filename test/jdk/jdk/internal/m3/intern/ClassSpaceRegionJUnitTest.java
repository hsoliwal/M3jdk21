// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Class space regions keep their contracts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.internal.m3.intern:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          ClassSpaceRegionSelfTest.java ClassSpaceRegionJUnitTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.internal.m3.intern.ClassSpaceRegionJUnitTest
 */

package jdk.internal.m3.intern;

import org.junit.jupiter.api.Test;

/** JUnit 5 wrapper over the standalone deterministic proof. */
//FLLDCIM: RELOCATE - donor https://github.com/hsoliwal/com.synexia/blob/d5ad5090d87ef8477a56317e60ac0d29c65029f7/synexia-openrewrite-recipes/recipe-crates/m3-classspace-region-intern-20261030/src/test/java/com/synexia/m3/classspace/M3ClassSpaceRegionJUnitTest.java blob 413efb10d9e2; recipe m3/intern/recipe/class-space-20261107/relocate.py v1
final class ClassSpaceRegionJUnitTest {
    @Test void allContracts() throws Exception {
        ClassSpaceRegionSelfTest.main(new String[0]);
    }
}
