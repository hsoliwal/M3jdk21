/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The JSON of the local model bridge takes only the numbers, digits and spaces of JSON,
 *          and writes an unpaired surrogate as an escape
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context:+open
 * @run main WireJsonTest
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

public class WireJsonTest {
    public static void main(String[] args) throws Exception {
        for (String wrong : new String[] {"01", "-01", "00", "1.", "1.e3", "\u0661", "1\u0661",
            "\"\\u\uff10041\"", "\u20031", "\u000b1", "1\u001c", "+1", "-", ".5", "1e", "1e999"}) {
            try {
                throw new AssertionError("accepted " + wrong + ": " + call("parse", wrong));
            } catch (IllegalArgumentException expected) {
                // not JSON
            }
        }
        equal(0L, call("parse", "0"));
        equal(-0.5, call("parse", " -0.5\t"));
        equal(10L, call("parse", "\r\n10 "));
        equal(0.0, call("parse", "0e0"));
        equal("A\u0661", call("parse", "\"\\u0041\u0661\""));

        equal("\"a\\ud800\"", call("stringify", "a\ud800"));
        equal("{\"\\udc00k\":[\"\\udc00\\ud800\"]}",
                call("stringify", Map.of("\udc00k", List.of("\udc00\ud800"))));
        equal("\"\ud83d\ude00\\u0001\\\\\"", call("stringify", "\ud83d\ude00\u0001\\"));
        for (String text : new String[] {"\ud800", "\udfff\ud83d\ude00\ud83d", "plain"}) {
            byte[] sent = ((String) call("stringify", text)).getBytes(StandardCharsets.UTF_8);
            equal(text, call("parse", new String(sent, StandardCharsets.UTF_8)));
        }
    }

    private static Object call(String name, Object argument) throws Exception {
        Class<?> codec = Class.forName("jdk.internal.m3.paradigm.context.Chrome2ApiJson", true,
                Class.forName("jdk.internal.m3.paradigm.context.IPointer").getClassLoader());
        Method method = codec.getDeclaredMethod(name,
                name.equals("parse") ? String.class : Object.class);
        method.setAccessible(true);
        try {
            return method.invoke(null, argument);
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof RuntimeException cause) throw cause;
            throw failure;
        }
    }

    private static void equal(Object wanted, Object got) {
        if (!wanted.equals(got)) throw new AssertionError("wanted " + wanted + ", got " + got);
    }
}
