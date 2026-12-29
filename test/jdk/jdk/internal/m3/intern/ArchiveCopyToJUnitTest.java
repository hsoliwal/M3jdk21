// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Copying an intern archive keeps parity with the source and checks its bounds
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.internal.m3.intern:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          ArchiveCopyToSelfTest.java ArchiveFreezeParitySelfTest.java ArchiveCopyToJUnitTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.internal.m3.intern.ArchiveCopyToJUnitTest
 */

package jdk.internal.m3.intern;

import org.junit.jupiter.api.Test;

/** Maven-addressable original owner regression without replacing Synexia's test owners. */
//FLLDCIM: RELOCATE - donor https://github.com/hsoliwal/com.synexia/blob/d5ad5090d87ef8477a56317e60ac0d29c65029f7/synexia-openrewrite-recipes/recipe-crates/m3-classspace-archive-copyto-20261030/src/test/java/com/synexia/m3/classspace/M3ArchiveCopyToJUnitTest.java blob dc684c7402d9; recipe m3/intern/recipe/class-space-20261107/relocate.py v1
final class ArchiveCopyToJUnitTest {
    @Test
    void archiveParityAndBounds() throws Exception {
        ArchiveCopyToSelfTest.main(new String[0]);
        ArchiveFreezeParitySelfTest.main(new String[0]);
    }
}
