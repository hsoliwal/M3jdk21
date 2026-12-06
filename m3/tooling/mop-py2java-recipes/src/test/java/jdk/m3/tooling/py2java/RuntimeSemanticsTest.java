// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jdk.m3.tooling.py2java.rt.PyColl;
import jdk.m3.tooling.py2java.rt.PyError;
import jdk.m3.tooling.py2java.rt.PyFloat;
import jdk.m3.tooling.py2java.rt.PyFormat;
import jdk.m3.tooling.py2java.rt.PyJson;
import jdk.m3.tooling.py2java.rt.PyLib;
import jdk.m3.tooling.py2java.rt.PyMath;
import jdk.m3.tooling.py2java.rt.PyRandom;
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
        assertEquals("'a\\x85b\\u200bc" + cp(0x1f600) + "\\ud800'", PyStr.repr("a" + cp(0x85) + "b" + cp(0x200b) + "c"
                + cp(0x1f600) + "\ud800"));
        assertEquals("o", PyStr.slice("hello", -1L, Long.MAX_VALUE));
        assertEquals("olleh", PyStr.slice("hello", Long.MIN_VALUE, Long.MAX_VALUE, -1L));
    }

    @Test
    void regexDialect() {
        String cafe = "caf" + cp(0xe9);
        assertEquals(List.of(cafe, "1999"), PyRe.findall(PyRe.compile("\\w+"), cafe + ", 1999!"));
        assertEquals(List.of(cp(0x661, 0x662)), PyRe.findall(PyRe.compile("\\d+"), "x" + cp(0x661, 0x662) + "y"));
        assertEquals(List.of("ab", "cd"), PyRe.findall(PyRe.compile("[\"']([^\"']{2,})[\"']"), "'ab' \"cd\""));
        assertEquals(List.of("a.", "b"), PyRe.split(PyRe.compile("(?<=[.!?])\\s+"), "a." + cp(0xa0) + "b"));
        assertEquals("a{1}\\{x", PyRe.translate("a{1}{x", false, new HashMap<>()));
        assertEquals("b-a", PyRe.sub(PyRe.compile("(?P<x>a)-(b)"), "\\2-\\g<x>", "a-b"));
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

    @Test
    void mersenneTwisterMatchesCpython() {
        PyRandom r = new PyRandom(20261206L);
        assertEquals(0.5946561979865989, r.random());
        List<Long> xs = new ArrayList<>(List.of(0L, 1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L));
        r.shuffle(xs);
        assertEquals(List.of(7L, 6L, 0L, 9L, 3L, 2L, 8L, 5L, 4L, 1L), xs);
        assertEquals(82L, r.randint(1, 100));
        assertEquals(0.8444218515250481, new PyRandom(0L).random());
        assertEquals(0.6137037779936511, new PyRandom((1L << 40) + 7).random());
    }

    @Test
    void formatSpecMatchesCpython() {
        assertEquals("1,234.57", PyFormat.format(1234.5678, ",.2f"));
        assertEquals("0.000123", PyFormat.format(0.000123, "g"));
        assertEquals("1e+20", PyFormat.format(1e20, ".3g"));
        assertEquals("-000.500", PyFormat.format(-0.5, "+08.3f"));
        assertEquals("0xff", PyFormat.format(255L, "#x"));
        assertEquals("  ab  ", PyFormat.format("ab", "^6"));
        assertEquals("3.0", PyFormat.format(3.0, ""));
        assertEquals("1.0", PyFormat.format(1.0, ".3"));
        assertEquals("1.2346e+04", PyFormat.format(12345.678, "10.4e"));
        assertEquals("25.0%", PyFormat.format(0.25, ".1%"));
    }

    @Test
    void unicodeTablesAreCpythons() {
        assertEquals(cp(0x53, 0x53), PyStr.upper(cp(0xdf)));
        assertEquals("fi", PyLib.normalize("NFKC", cp(0xfb01)));
        assertEquals(true, PyStr.isdigit(cp(0xb2)));
        assertEquals(false, PyStr.isdecimal(cp(0xb2)));
    }

    @Test
    void regexClassesEqualCpythonTablesOnEveryCodePoint() {
        java.util.regex.Pattern w = PyRe.compile("\\w").pattern();
        java.util.regex.Pattern nw = PyRe.compile("[^\\W_]").pattern();
        java.util.regex.Pattern d = PyRe.compile("\\d").pattern();
        java.util.regex.Pattern s = PyRe.compile("\\S").pattern();
        int bad = 0;
        for (int c = 0; c < 0x110000; c++) {
            String one = new String(Character.toChars(c));
            bad += w.matcher(one).matches() != jdk.m3.tooling.py2java.rt.PyUnicode.isWord(c) ? 1 : 0;
            bad += nw.matcher(one).matches() != (jdk.m3.tooling.py2java.rt.PyUnicode.isWord(c) && c != '_') ? 1 : 0;
            bad += d.matcher(one).matches() != jdk.m3.tooling.py2java.rt.PyUnicode.isDecimal(c) ? 1 : 0;
            bad += s.matcher(one).matches() == jdk.m3.tooling.py2java.rt.PyUnicode.isSpace(c) ? 1 : 0;
        }
        assertEquals(0, bad, "code points where the Java class disagrees with CPython's table");
    }
}
