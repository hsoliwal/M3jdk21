// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A cancelled context operation can be caught as both exception families
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context:+open
 * @compile --patch-module jdk.m3.paradigm=${test.src} --add-reads jdk.m3.paradigm=ALL-UNNAMED
 *          ContextCancellationCompatibilityTest.java
 * @run junit/othervm --patch-module jdk.m3.paradigm=${test.classes}
 *          --add-reads jdk.m3.paradigm=ALL-UNNAMED
 *          jdk.internal.m3.paradigm.context.ContextCancellationCompatibilityTest
 */

package jdk.internal.m3.paradigm.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CancellationException;
import org.junit.jupiter.api.Test;

class ContextCancellationCompatibilityTest {

    @Test
    void monitorCancellationSupportsBothExistingCatchFamilies() {
        AtomicProgressMonitor monitor = new AtomicProgressMonitor();
        monitor.cancel();

        CancellationException failure = assertThrows(
                CancellationException.class, monitor::checkCancelled);
        assertInstanceOf(CancelledException.class, failure);
        assertEquals("Context operation cancelled", failure.getMessage());
        assertTrue(monitor.isCancelled());
    }

    @Test
    void threadInterruptionRetainsItsFlagAndLegacyContextSignal() {
        Thread.currentThread().interrupt();
        try {
            CancellationException failure = assertThrows(
                    CancellationException.class, ContextProgressMonitor.NONE::checkCancelled);
            assertInstanceOf(CancelledException.class, failure);
            assertEquals("Context operation cancelled", failure.getMessage());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void explicitlyConstructedContextSignalKeepsItsMessageAndRuntimeCatchCompatibility() {
        CancelledException failure = new CancelledException();
        assertEquals("context execution cancelled", failure.getMessage());
        assertInstanceOf(RuntimeException.class, failure);
        assertInstanceOf(CancellationException.class, failure);
    }
}
