// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The read-only long queue refuses every mutation and tracks its owner
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ReadOnlyLongQueueTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.ReadOnlyLongQueueTest
 */

package jdk.internal.m3.collections;

import jdk.m3.collections.LongQueue;

import static org.junit.jupiter.api.Assertions.*;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Set;
import java.util.Spliterator;
import java.util.function.LongPredicate;
import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.packed.PackedLongRingBuffer;

final class ReadOnlyLongQueueTest {
    private static final Set<String> WRITES = Set.of(
            "offer", "poll", "tryPoll", "pollReserved", "offerBatch", "drainTo", "clear");

    private static Object[] attempts(Method method, boolean empty) {
        Object[] arguments = new Object[method.getParameterCount()];
        Class<?>[] types = method.getParameterTypes();
        for (int index = 0; index < types.length; index++) {
            if (types[index] == int.class) arguments[index] = empty ? -1 : 0;
            else if (types[index] == long.class) arguments[index] = Long.MIN_VALUE;
            else if (types[index] == long[].class) arguments[index] = empty ? new long[0] : null;
            else if (types[index] == LongPredicate.class) arguments[index] = (LongPredicate) value -> {
                throw new AssertionError("read-only must refuse before callback");
            };
            else throw new AssertionError("unbound mutator: " + method);
        }
        return arguments;
    }

    @Test void refusesEveryMutationEvenNoopsAndInvalidArgumentsBeforeDispatch() throws Exception {
        for (boolean empty : new boolean[] {true, false}) {
            LongQueue owner = new PackedLongRingBuffer(8);
            if (!empty) for (long value : new long[] {7, 0, -1}) owner.offer(value);
            LongQueue sentinel = (LongQueue) Proxy.newProxyInstance(
                    LongQueue.class.getClassLoader(), new Class<?>[] {LongQueue.class},
                    (proxy, target, arguments) -> { throw new AssertionError("unexpected owner dispatch: " + target); });
            var readOnly = new ReadOnlyLongQueue(sentinel);
            int refused = 0;
            for (Method method : LongQueue.class.getMethods()) {
                if (!WRITES.contains(method.getName())) continue;
                refused++;
                var failure = assertThrows(InvocationTargetException.class,
                        () -> method.invoke(readOnly, attempts(method, empty)));
                assertInstanceOf(UnsupportedOperationException.class, failure.getCause(), method.toString());
                var real = new ReadOnlyLongQueue(owner);
                long[] before = owner.toArray();
                assertThrows(InvocationTargetException.class, () -> method.invoke(real, attempts(method, empty)));
                assertArrayEquals(before, owner.toArray());
            }
            assertEquals(7, refused);
        }
    }

    @Test void liveFacadeTracksOwnerAndArrayResultsKeepNativeOwnership() {
        LongQueue owner = new PackedLongRingBuffer(8);
        owner.offer(Long.MIN_VALUE); owner.offer(0); owner.offer(Long.MAX_VALUE);
        var readOnly = new ReadOnlyLongQueue(owner);
        assertArrayEquals(owner.toArray(), readOnly.toArray());
        long[] copy = readOnly.toArray(); copy[0] = 7;
        assertEquals(Long.MIN_VALUE, owner.peek());
        assertEquals(Long.MIN_VALUE, owner.poll()); owner.offer(-9);
        assertArrayEquals(owner.toArray(), readOnly.parallelLongStream().toArray());
        owner.clear(); assertTrue(readOnly.isEmpty());
        assertThrows(NullPointerException.class, () -> new ReadOnlyLongQueue(null));
    }
}
