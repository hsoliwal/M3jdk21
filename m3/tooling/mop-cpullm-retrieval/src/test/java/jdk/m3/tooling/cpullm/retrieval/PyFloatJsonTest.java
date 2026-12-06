// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Expected values are CPython 3.15.2 outputs. */
class PyFloatJsonTest {
    @Test
    void reprMatchesCPython() {
        assertEquals("0.1", PyFloat.repr(0.1));
        assertEquals("1e+16", PyFloat.repr(1e16));
        assertEquals("1234567890123456.8", PyFloat.repr(1234567890123456.8));
        assertEquals("1e-05", PyFloat.repr(1e-5));
        assertEquals("0.0001", PyFloat.repr(1e-4));
        assertEquals("5e-324", PyFloat.repr(Double.MIN_VALUE));
        assertEquals("0.5", PyFloat.repr(0.50));
    }

    @Test
    void roundIsHalfEvenOnTheExactBinaryValue() {
        assertEquals(0.333333333333, PyFloat.round(1.0 / 3.0, 12));
        assertEquals(2.67, PyFloat.round(2.675, 2));
        assertEquals(0.0, PyFloat.round(4e-13, 12));
    }

    @Test
    void canonicalJsonSortsByCodePointAndKeepsIntTypes() {
        Object v = PyJson.loads("{\"b\":1,\"a\":[1.0,2,99999999999999999999999,true,null,\"\\u00e9\\n\"]}");
        assertEquals("{\"a\":[1.0,2,99999999999999999999999,true,null,\"\u00e9\\n\"],\"b\":1}", PyJson.canonical(v));
        assertEquals(new BigInteger("99999999999999999999999"), ((List<?>) ((Map<?, ?>) v).get("a")).get(2));
        assertThrows(PyError.class, () -> PyJson.canonical(Double.NaN));
    }
}
