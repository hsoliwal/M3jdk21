// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Class file atoms give canonical signals and exact interning
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.internal.m3.intern:+open java.compiler
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED,java.compiler
 *          ClassFileAtomsSelfTest.java ClassSpaceNative.java ClassFileAtomsJUnitTest.java
 * @run junit/othervm --patch-module java.base=${test.classes}
 *          --add-reads java.base=ALL-UNNAMED,java.compiler
 *          jdk.internal.m3.intern.ClassFileAtomsJUnitTest
 */

package jdk.internal.m3.intern;

import org.junit.jupiter.api.Test;

/** JUnit admission for the same compiled Java 21 deterministic self-test oracle. */
//FLLDCIM: RELOCATE - donor https://github.com/hsoliwal/com.synexia/blob/d5ad5090d87ef8477a56317e60ac0d29c65029f7/synexia-openrewrite-recipes/recipe-crates/m3-class-space-symbol-atoms-20261030/src/test/java/com/synexia/m3/classspace/M3ClassFileAtomsJUnitTest.java blob 7ff77c774a55; recipe m3/intern/recipe/class-space-20261107/relocate.py v1
final class ClassFileAtomsJUnitTest {
    @Test
    void canonicalSignalsAndExactInterning() throws Exception {
        ClassFileAtomsSelfTest.main(new String[0]);
    }
}
