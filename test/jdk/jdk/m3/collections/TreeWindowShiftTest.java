/* SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Tree coordinate shifts keep the index preflight and resident handles
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/TreeWindowShiftContract.java TreeWindowShiftTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.TreeWindowShiftTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.TreeWindowShiftContract;

/** Maven/JUnit discovery of the original M3 tree coordinate-shift oracle. */
public final class TreeWindowShiftTest {
    @Test
    void primitiveIndexPreflightAndResidentHandleParity() {
        TreeWindowShiftContract.main(new String[0]);
    }
}
