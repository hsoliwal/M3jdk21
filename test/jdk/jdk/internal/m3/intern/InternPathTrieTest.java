// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The path trie shares scoped prefixes and replays from a frozen archive
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.internal.m3.intern:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          InternPathTrieProof.java InternPathTrieTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.internal.m3.intern.InternPathTrieTest
 */

package jdk.internal.m3.intern;

import org.junit.jupiter.api.Test;

/** Original-module JUnit bridge: the standalone proof remains source-owned. */
//FLLDCIM: RELOCATE - donor https://github.com/hsoliwal/com.synexia/blob/fd9a233680b43197eb8c5745a729c342ca56c4e2/synexia-common/src/test/java/com/synexia/common/intern/M3InternPathTrieTest.java blob baa7cc8735b7; recipe m3/intern/recipe/intern-space-20261106/relocate.py v4
final class InternPathTrieTest {
    @Test
    void scopedPrefixSharingAndFrozenArchiveReplay() throws Exception {
        InternPathTrieProof.run();
    }
}
