// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import jdk.m3.tooling.py2java.rt.PyColl;
import jdk.m3.tooling.py2java.rt.PyError;
import jdk.m3.tooling.py2java.rt.PyFloat;
import jdk.m3.tooling.py2java.rt.PyJson;
import jdk.m3.tooling.py2java.rt.PyMath;
import jdk.m3.tooling.py2java.rt.PyRe;
import jdk.m3.tooling.py2java.rt.PyStr;
import org.junit.jupiter.api.Test;

/** Runtime helpers against values printed by CPython 3.15.2 (expected values copied from the oracle). */
class RuntimeSemanticsTest {
    private static String cp(int... cps) {
        return new String(cps, 0, cps.length);
    }

    @Test
    void floatRepr() {
        assertEquals("1e-06", PyFloat.reprPython(1e-06));
        assertEquals("0.30000000000000004", PyFloat.reprPython(0.1 + 0.2));
        assertEquals("1e+16", PyFloat.reprPython(1e16));
        assertEquals("123456789.0", PyFloat.reprPython(123456789.0));
        assertEquals(0.333333, PyFloat.round(1.0 / 3.0, 6));
        assertEquals(2L, PyMath.round(2.5));
        assertEquals(4L, PyMath.round(3.5));
    }

    @Test
    void strSemantics() {
        assertEquals("strasse", PyStr.casefold("Stra" + cp(0xdf) + "e"));
        assertEquals(cp(0x13a0), PyStr.casefold(cp(0xab70)));
        assertEquals(List.of("a", "b"), PyStr.split(" a" + cp(0x3000) + "b" + cp(0x85)));
        assertEquals(2L, PyStr.len(cp(0x1f600) + "x"));
        assertEquals(-1, Integer.signum(PyStr.compare(cp(0xffff), cp(0x1f600))));
    }

    @Test
    void regexDialect() {
        String cafe = "caf" + cp(0xe9);
        assertEquals(List.of(cafe, "1999"), PyRe.findall(PyRe.compile("\\w+"), cafe + ", 1999!"));
        assertEquals(List.of(cp(0x661, 0x662)), PyRe.findall(PyRe.compile("\\d+"), "x" + cp(0x661, 0x662) + "y"));
        assertEquals(List.of("ab", "cd"), PyRe.findall(PyRe.compile("[\"']([^\"']{2,})[\"']"), "'ab' \"cd\""));
        assertEquals(List.of("a.", "b"), PyRe.split("(?<=[.!?])\\s+", "a." + cp(0xa0) + "b"));
        assertEquals("a{1}\\{x", PyRe.translate("a{1}{x", false));
    }

    @Test
    void jsonRoundTrip() {
        PyJson dumps = new PyJson(true, false, -1, ", ", ": ", true);
        Object v = PyJson.loads("{\"b\": [1, 2.5, \"x\"], \"a\": null, \"b\": true}");
        assertEquals("{\"a\": null, \"b\": true}", dumps.dumps(v));
        assertEquals("{\"k\": 1e-06}", dumps.dumps(Map.of("k", 1e-06)));
        assertThrows(PyError.class, () -> PyJson.loads("[1] x"));
        assertEquals(List.of("A", "a", cp(0xe9)), PyColl.sorted(List.of(cp(0xe9), "a", "A")));
    }
}
