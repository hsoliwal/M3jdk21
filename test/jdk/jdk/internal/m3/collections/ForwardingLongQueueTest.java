// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The forwarding long queue dispatches each method once and keeps results and errors
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ForwardingLongQueueTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.ForwardingLongQueueTest
 */

package jdk.internal.m3.collections;

import jdk.m3.collections.LongIterator;
import jdk.m3.collections.LongQueue;

import static org.junit.jupiter.api.Assertions.*;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Spliterator;
import java.util.function.LongConsumer;
import java.util.function.LongPredicate;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.packed.PackedLongRingBuffer;

final class ForwardingLongQueueTest {
    private static LongQueue owner(long[] values) {
        LongQueue owner = new PackedLongRingBuffer(8);
        for (long value : values) if (!owner.offer(value)) throw new AssertionError("fixture capacity");
        return owner;
    }

    private static LongQueue wrap(LongQueue owner) {
        return new ForwardingLongQueue() {
            @Override protected LongQueue delegate() { return owner; }
        };
    }

    private static Object[] arguments(Method method) {
        Class<?>[] types = method.getParameterTypes();
        Object[] values = new Object[types.length];
        for (int index = 0; index < types.length; index++) {
            Class<?> type = types[index];
            if (type == int.class) values[index] = 0;
            else if (type == long.class) values[index] = Long.MIN_VALUE;
            else if (type == long[].class) values[index] = new long[] {0, Long.MAX_VALUE};
            else if (type == LongPredicate.class) values[index] = (LongPredicate) value -> value >= 0;
            else if (type == LongConsumer.class) values[index] = (LongConsumer) value -> { };
            else throw new AssertionError("unbound method input: " + method);
        }
        return values;
    }

    private static String result(Object value) {
        if (value instanceof long[] array) return Arrays.toString(array);
        if (value instanceof LongIterator iterator) {
            var elements = new ArrayList<Long>();
            iterator.forEachRemaining(elements::add);
            return elements.toString();
        }
        if (value instanceof Spliterator.OfLong iterator) {
            var elements = new ArrayList<Long>();
            iterator.forEachRemaining((long element) -> elements.add(element));
            return elements.toString();
        }
        if (value instanceof LongStream stream) {
            try (stream) { return Arrays.toString(stream.toArray()); }
        }
        return String.valueOf(value);
    }

    @Test void everyInterfaceMethodUsesExactlyOneNativeDispatch() throws Exception {
        Method[] methods = LongQueue.class.getMethods();
        assertEquals(18, methods.length);
        for (Method method : methods) {
            LongQueue owner = owner(new long[] {-1, 0, Long.MAX_VALUE});
            LongQueue reference = owner(owner.toArray());
            var calls = new ArrayList<String>();
            LongQueue traced = (LongQueue) Proxy.newProxyInstance(
                    LongQueue.class.getClassLoader(), new Class<?>[] {LongQueue.class},
                    (proxy, target, parameters) -> {
                        calls.add(target.getName());
                        try { return target.invoke(owner, parameters); }
                        catch (InvocationTargetException failure) { throw failure.getCause(); }
                    });
            String expected = result(method.invoke(reference, arguments(method)));
            String actual = result(method.invoke(wrap(traced), arguments(method)));
            assertEquals(expected, actual, method.toString());
            assertEquals(List.of(method.getName()), calls, method.toString());
            assertArrayEquals(reference.toArray(), owner.toArray(), method.toString());
        }
    }


    @Test void everyMethodPreservesRuntimeAndErrorIdentity() throws Exception {
        for (boolean error : new boolean[] {false, true}) for (Method method : LongQueue.class.getMethods()) {
            Throwable marker = error ? new AssertionError("native error") : new IllegalArgumentException("native runtime");
            int[] calls = {0};
            LongQueue owner = (LongQueue) Proxy.newProxyInstance(LongQueue.class.getClassLoader(),
                    new Class<?>[] {LongQueue.class}, (proxy, target, parameters) -> {
                assertEquals(method, target); calls[0]++; throw marker;
            });
            var thrown = assertThrows(InvocationTargetException.class,
                    () -> method.invoke(wrap(owner), arguments(method)));
            assertSame(marker, thrown.getCause()); assertEquals(1, calls[0]);
        }
    }
}
