/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The canonical JSON reader refuses what is not JSON with its own exception, and the
 *          writer keeps the values of keys that are not strings and unpaired surrogates
 * @modules jdk.m3.llm/jdk.m3.llm.internal
 * @run main CanonicalJsonTest
 */

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jdk.m3.llm.internal.CanonicalJson;
import jdk.m3.llm.internal.M3ContractException;

public class CanonicalJsonTest {
    public static void main(String[] args) {
        for (String wrong : new String[] {"01", "-01", "1.", "1.e3", ".5", "-", "+1", "1e", "1e+",
            "\u0661", "1\u0661", "1e999", "-1e999", "9223372036854775808", "\u20031", "\f1",
            "\"\\u+041\"", "\"\\u-041\"", "\"\\uZZZZ\"", "\"\\u004\"", "\"\\x\"", "\"", "nul",
            "[1", "[1,]", "{\"a\":1,}", "1 2", "",
            "[".repeat(100_000), "{\"a\":".repeat(100_000)}) {
            refused(() -> CanonicalJson.parse(wrong), wrong);
        }

        equal(0L, CanonicalJson.parse("0"));
        equal(0L, CanonicalJson.parse("-0"));
        equal(Long.MIN_VALUE, CanonicalJson.parse(" \t\r\n-9223372036854775808 "));
        equal(0.5, CanonicalJson.parse("0.5"));
        equal(-120.0, CanonicalJson.parse("-1.2E+2"));
        equal(0.0, CanonicalJson.parse("0e0"));
        equal("A\u00e9/\\\"\b\f\n\r\t",
                CanonicalJson.parse("\"\\u0041\\u00E9\\/\\\\\\\"\\b\\f\\n\\r\\t\""));
        equal(Map.of("a", List.of(1L, true, Map.of()), "b", "x"),
                CanonicalJson.parse("{ \"b\" : \"x\", \"a\" : [ 1 , true , { } ] }"));
        Object nested = CanonicalJson.parse("[".repeat(500) + "]".repeat(500));
        equal("[".repeat(500) + "]".repeat(500), CanonicalJson.string(nested));
        equal(List.of(List.of(), List.of()).toString(),
                CanonicalJson.parse("[[],[]]").toString());

        equal("{\"1\":\"one\",\"2\":null}", CanonicalJson.string(values(1, "one", 2, null)));
        equal("{\"a\":1,\"b\":[null,\"x\"]}", CanonicalJson.string(
                Map.of("b", java.util.Arrays.asList(null, "x"), "a", 1)));
        refused(() -> CanonicalJson.string(values(1, "one", "1", "other")), "two keys \"1\"");
        refused(() -> CanonicalJson.string(Double.NaN), "NaN");

        // UTF-8 cannot hold an unpaired surrogate: written as JSON.stringify of JavaScript does.
        equal("\"a\\ud800b\\udc00\ud83d\ude00\"",
                CanonicalJson.string("a\ud800b\udc00\ud83d\ude00"));
        for (String text : new String[] {"\ud800", "\udc00", "\udc00\ud800", "\ud83d\ude00",
            "\uffff", "\u007f\u0080\u2028", "\u0000\u001f\\\""}) {
            String json = CanonicalJson.string(text);
            byte[] utf8 = json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            json = new String(utf8, java.nio.charset.StandardCharsets.UTF_8);
            equal(text, CanonicalJson.parse(json));
        }
        equal("\"\\u0000\\u001f\u007f\u0080\u2028\\\\\"",
                CanonicalJson.string("\0\u001f\u007f\u0080\u2028\\"));
    }

    private static Map<Object, Object> values(Object k1, Object v1, Object k2, Object v2) {
        Map<Object, Object> map = new HashMap<>();
        map.put(k1, v1);
        map.put(k2, v2);
        return map;
    }

    private static void refused(Runnable action, String what) {
        try {
            action.run();
        } catch (M3ContractException expected) {
            return;
        }
        throw new AssertionError("accepted " + what);
    }

    private static void equal(Object wanted, Object got) {
        if (!wanted.equals(got)) throw new AssertionError("wanted " + wanted + ", got " + got);
    }
}
