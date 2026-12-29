/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The timing wheel loses no callback and keeps its due times and Java API
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongTimingWheelSafeAdvanceSelfTest.java LongTimingWheelSafeAdvanceTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.LongTimingWheelSafeAdvanceTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Modifier;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** Original-source scheduling parity plus fail-closed recovery and last tick. */
class LongTimingWheelSafeAdvanceTest {
    @Test
    void independentDueTimeOracleAndNoLostCallbacks() {
        LongTimingWheelSafeAdvanceSelfTest.main(new String[0]);
    }

    @Test
    void existingJavaApiUnchanged() {
        var methods = Arrays.stream(LongTimingWheel.class.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers())
                        || Modifier.isProtected(m.getModifiers()))
                .map(m -> m.getName() + "/" + m.getParameterCount())
                .sorted().toList();
        assertEquals(java.util.List.of("advanceTo/2", "clear/0", "currentTick/0",
                "payloadBytes/0", "schedule/2", "size/0", "tickNanos/0",
                "wheelSize/0"), methods);
        assertEquals(1, LongTimingWheel.class.getDeclaredConstructors().length);
        assertTrue(Modifier.isPublic(LongTimingWheel.class.getDeclaredConstructors()[0]
                .getModifiers()));
    }
}
