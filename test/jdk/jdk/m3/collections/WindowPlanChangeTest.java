/* SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Window plan changes agree with the model-to-viewport delta oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/WindowPlanChangeContract.java WindowPlanChangeTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.WindowPlanChangeTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.WindowPlanChangeContract;

/** Discovery hook: run the complete strict Java21 model-to-viewport delta oracle. */
public final class WindowPlanChangeTest {
    @Test
    public void windowChangeProjectionParity() {
        WindowPlanChangeContract.main(new String[0]);
    }
}
