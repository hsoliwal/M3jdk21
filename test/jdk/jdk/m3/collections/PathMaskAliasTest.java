/* SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Mask inputs of index paths stay borrowed and their windows stable
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          PathMaskAliasContract.java PathMaskAliasTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.PathMaskAliasTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

class PathMaskAliasTest {
    @Test void maskInputsRemainBorrowedAndWindowsRemainStable() {
        PathMaskAliasContract.run(IndexPathMasks.Backend.JAVA);
    }
}
