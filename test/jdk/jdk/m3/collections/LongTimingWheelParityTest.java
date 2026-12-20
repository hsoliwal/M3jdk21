/* *****************************************************************************
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Apache License, Version 2.0, or (at your option) the Eclipse
 * Public License 2.0, which are available at
 * https://www.apache.org/licenses/LICENSE-2.0 and
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 *
 * Contributors:
 *     Hitesh Soliwal (Synexia) - initial API and implementation
 *******************************************************************************/

/*
 * @test
 * @summary The timing wheel agrees step by step with the master copy
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongTimingWheelParityProbe.java LongTimingWheelReference.java
 *          LongTimingWheelParityTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LongTimingWheelParityTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Runs the lockstep parity oracle LongTimingWheelParityProbe (1500 steps per scenario, no timing
 * run). */
//FLLDCIM: LEETCODIFY — JUnit entry of the LongTimingWheel parity oracle
class LongTimingWheelParityTest {
    @Test
    void lockstepParityWithMasterCopy() {
        LongTimingWheelParityProbe.main(new String[] {"1500", "noperf"});
    }
}
