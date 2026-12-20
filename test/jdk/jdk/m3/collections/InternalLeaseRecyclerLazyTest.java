// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The lazy lease recycler keeps its lifecycle contracts and its public API
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          InternalLeaseRecyclerLazySelfTest.java InternalLeaseRecyclerLazyTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.InternalLeaseRecyclerLazyTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Modifier;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.InternalLeaseRecycler;

/** Contract-and-lifecycle JUnit bridge; self-test has no external test dependency. */
class InternalLeaseRecyclerLazyTest {
    @Test
    void lazyIdleBackingAndAllLifecycleContracts() throws Exception {
        InternalLeaseRecyclerLazySelfTest.main(new String[0]);
    }

    @Test
    void publicAndProtectedApiIsUnchanged() {
        var publicNames = Arrays.stream(InternalLeaseRecycler.class.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()) || Modifier.isProtected(m.getModifiers()))
                .map(m -> m.getName() + "/" + m.getParameterCount()).sorted().toList();
        assertEquals(java.util.List.of("close/0", "onPressure/1", "stats/0",
                "trimIdle/1", "withBorrowed/2"), publicNames);
        assertEquals(1, InternalLeaseRecycler.class.getDeclaredConstructors().length);
        assertTrue(Modifier.isPublic(InternalLeaseRecycler.class.getDeclaredConstructors()[0].getModifiers()));
    }
}
