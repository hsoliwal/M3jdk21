/* SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Index mask cardinality agrees with the JDK-shaped selection
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexMaskNativeCountSelfTest.java IndexMaskNativeCountTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IndexMaskNativeCountTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Module-level Java21 contract check; JNI parity has its own explicit test mode. */
final class IndexMaskNativeCountTest {
    @Test void cardinalityParityWithExistingJdkShapedSelection() {
        IndexMaskNativeCountSelfTest.main(new String[0]);
    }
}
