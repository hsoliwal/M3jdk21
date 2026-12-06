// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** CPython 3.15.2 builtins; every expected string was printed by CPython. */
class PyValueTest {
    @Test
    void reprOfStrings() {
        String s = new String(new int[] {0xa0, 0x200b, 0x2028, 0xe000, 0x7f, 0x80, 0xff, 0x100, 0x1f600, 0xe0001,
            0x10ffff, 0xd800, 0x20, 0x27, 0x22, 0x5c}, 0, 16);
        assertEquals("'\\xa0\\u200b\\u2028\\ue000\\x7f\\x80\u00ff\u0100\uD83D\uDE00\\U000e0001\\U0010ffff\\ud800 \\'\"\\\\'",
                PyValue.repr(s));
        assertEquals("\"it's\"", PyValue.repr("it's"));
        assertEquals("'say \"x\"'", PyValue.repr("say \"x\""));
        assertEquals("'both \\' and \"'", PyValue.repr("both ' and \""));
    }

    @Test
    void reprOfJsonValues() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("k", List.of(1L));
        assertEquals("[1, 'a', None, True, 2.5, {'k': [1]}]", PyValue.repr(Arrays.asList(1L, "a", null, true, 2.5, m)));
        assertEquals("1e+16 1e-05 0.1 -0.0 1000000000000000000000000000000", String.join(" ", PyValue.str(1e16),
                PyValue.str(1e-5), PyValue.str(0.1), PyValue.str(-0.0), PyValue.str(BigInteger.TEN.pow(30))));
        assertEquals("() ('a',) ('a', 'b')", String.join(" ", PyValue.reprList(List.of(), "(", ")"),
                PyValue.reprList(List.of("a"), "(", ")"), PyValue.reprList(List.of("a", "b"), "(", ")")));
        assertEquals("inf", PyValue.str(Double.POSITIVE_INFINITY));
    }

    @Test
    void cpythonExceptionMessages() {
        assertEquals("list indices must be integers or slices, not str",
                assertThrows(PyError.class, () -> PyValue.getItem(List.of(1L), "a")).getMessage());
        assertEquals("string indices must be integers, not 'str'",
                assertThrows(PyError.class, () -> PyValue.getItem("ab", "a")).getMessage());
        assertEquals("'NoneType' object is not subscriptable",
                assertThrows(PyError.class, () -> PyValue.getItem(null, "a")).getMessage());
        assertEquals("'float' object is not iterable",
                assertThrows(PyError.class, () -> PyValue.iterate(2.5)).getMessage());
        assertEquals("'bool' object has no attribute 'get'",
                assertThrows(PyError.class, () -> PyValue.get(true, "a", null)).getMessage());
        assertEquals("cannot use 'list' as a set element (unhashable type: 'list')",
                assertThrows(PyError.class, () -> PyValue.hashable(List.of(), "set element")).getMessage());
    }

    @Test
    void strictUtf8MatchesCPython() {
        assertEquals("'utf-8' codec can't encode character '\\ud800' in position 1: surrogates not allowed",
                assertThrows(PyError.class, () -> PyValue.utf8Strict("a\uD800b")).getMessage());
        assertEquals("'utf-8' codec can't encode characters in position 1-2: surrogates not allowed",
                assertThrows(PyError.class, () -> PyValue.utf8Strict("x\uDC00\uD800y")).getMessage());
        assertEquals("'utf-8' codec can't encode character '\\ud800' in position 1: surrogates not allowed",
                assertThrows(PyError.class, () -> PyValue.utf8Strict("\uD83D\uDE00\uD800")).getMessage());
    }
}
