// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A build state survives a store, and its plan rebuilds what changed
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.db:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          BuildStateContract.java BuildStateTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.db.BuildStateTest
 */

package jdk.m3.db;

import org.junit.jupiter.api.Test;

final class BuildStateTest {
    @Test void buildPlanAndDurabilityContract() throws Exception {
        BuildStateContract.main(new String[0]);
    }
}
