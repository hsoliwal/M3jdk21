// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.summary;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

/** CPython float text and arithmetic semantics (expected values printed by Python 3.15.2). */
class PyFloatTest {
    @Test
    void reprMatchesCPython() {
        assertEquals("1e+16", PyFloat.repr(1e16));
        assertEquals("1000000000000000.0", PyFloat.repr(1e15));
        assertEquals("1e-05", PyFloat.repr(1e-5));
        assertEquals("0.0001", PyFloat.repr(1e-4));
        assertEquals("0.1", PyFloat.repr(0.1));
        assertEquals("1.0", PyFloat.repr(1.0));
        assertEquals("-0.0", PyFloat.repr(-0.0));
        assertEquals("1.2345678901234568e+17", PyFloat.repr(123456789012345678.0));
        assertEquals("5e-324", PyFloat.repr(Double.MIN_VALUE));
        assertEquals("1e-323", PyFloat.repr(1e-323));
        assertEquals("2.5e-323", PyFloat.repr(2.5e-323));
        assertEquals("3.5e-323", PyFloat.repr(4.9406564584124654e-324 * 7));
        assertEquals("2.2250738585072014e-308", PyFloat.repr(2.2250738585072014e-308));
        assertEquals("0.30000000000000004", PyFloat.repr(0.1 + 0.2));
    }

    @Test
    void roundIsExactHalfEvenWithSignedZero() {
        assertEquals("-0.0", PyFloat.repr(PyFloat.round(-1e-14, 12)));
        assertEquals("0.0", PyFloat.repr(PyFloat.round(0.5e-12, 12)));
        assertEquals(0.123456789012, PyFloat.round(0.1234567890123456, 12));
    }

    @Test
    void fixedUsesExactBinaryValue() {
        assertEquals("0.123", PyFloat.fixed(0.1235, 3));
        assertEquals("0.001", PyFloat.fixed(0.0005, 3));
    }

    @Test
    void integerDivisionIsCorrectlyRounded() {
        assertEquals(1.0 / 3.0, PyFloat.divide(BigInteger.ONE, BigInteger.valueOf(3)));
        assertEquals(2.0 / 3.0, PyFloat.divide(BigInteger.TWO, BigInteger.valueOf(3)));
        assertEquals("0.03252247488101533", PyFloat.repr(Rational.of(1, 61).add(Rational.of(1, 62)).toDouble()));
    }

    @Test
    void neumaierSumMatchesCPythonBuiltinSum() {
        assertEquals(1.0, PyFloat.sum(new double[] {0.1, 0.2, 0.3, 0.4}));
        assertEquals(1e100, PyFloat.sum(new double[] {1e100, 1.0, -1.0}));
        assertEquals(2.0, PyFloat.sum(new double[] {1.0, 1e100, 1.0, -1e100}));
    }
}
