// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary MPMC and SPSC boolean queues round-trip their values
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          PrimitiveConcurrentBooleanQueueTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.PrimitiveConcurrentBooleanQueueTest
 */

package jdk.internal.m3.collections;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
final class PrimitiveConcurrentBooleanQueueTest {
 @Test void mpmcBooleanRoundTrip(){var q=new PrimitiveConcurrentQueues.BooleanQueue(8,PrimitiveConcurrentQueues.Topology.MPMC);assertTrue(q.offer(true));assertTrue(q.offer(false));assertTrue(q.remove());assertFalse(q.remove());}
 @Test void spscBooleanRoundTrip(){var q=new PrimitiveConcurrentQueues.BooleanQueue(8,PrimitiveConcurrentQueues.Topology.SPSC);assertTrue(q.offer(false));assertTrue(q.offer(true));assertFalse(q.remove());assertTrue(q.remove());}
}
