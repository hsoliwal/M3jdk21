// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** CPython {@code str}, {@code unicodedata}, {@code json} and {@code sum} semantics (expected values printed by CPython 3.15.2). */
class PySemanticsTest {
    @Test
    void tablesComeFromCPython315() {
        assertTrue(PyUnicode.provenance().contains("unicodedata 17.0.0"), PyUnicode.provenance());
    }

    @Test
    void casefoldAndLowerFollowCPython() {
        assertEquals("fi ss i\u0307 \u03c3", PyUnicode.casefold("\ufb01 \u00df \u0130 \u03a3"));
        assertEquals("\u03bf\u03b4\u03bf\u03c2 \u03c3\u03b1 \u03b1\u03c2.", PyUnicode.lower("\u039f\u0394\u039f\u03a3 \u03a3\u0391 \u0391\u03a3."));
    }

    @Test
    void normalizationFollowsCPython() {
        assertEquals("\u30ac fi 1 2", PyNormalizer.nfkc("\uff76\uff9e \ufb01 \u2460 \u00b2"));
        assertEquals("\u00e9\uac01", PyNormalizer.nfc("e\u0301\u1100\u1161\u11a8"));
        assertEquals("", PyNormalizer.nfkc(""));
    }

    @Test
    void characterClassesFollowCPython() {
        assertTrue(PyUnicode.isAlnum(0xb2));
        assertTrue(PyUnicode.isDigit(0xb2));
        assertFalse(PyUnicode.isDecimal(0xb2));
        assertTrue(PyUnicode.isSpace(0x1c));
        assertFalse(PyUnicode.isSpace(0x200b));
        assertFalse(PyUnicode.isWord(0x301));
    }

    @Test
    void regexScannersMatchPythonFindall() {
        assertEquals(List.of("don't", "stop-gap", "3", "5", "x", "y", "\u00b2"), PyRegexScan.ledgerTokens("don't stop-gap 3.5 x_y \u00b2"));
        assertEquals(List.of("+5.5%", "-3%", "7"), PyRegexScan.signedNumbers("is +5.5% or -3%? - 7."));
        assertEquals(List.of("2024-03-15"), PyRegexScan.isoDates("x2024-03-16 on 2024-03-15."));
        assertEquals(List.of("bc", "red door"), PyRegexScan.quoted("'a'bc' and \"red door\""));
        assertEquals(List.of("a.", "b!", "c"), PyRegexScan.splitSentences("a. b!  c"));
        assertTrue(PyRegexScan.isNumber("12.5"));
        assertTrue(PyRegexScan.isNumber("12\n"));
        assertFalse(PyRegexScan.isNumber("12."));
    }

    @Test
    void jsonLoadsFollowsCPython() {
        List<?> v = (List<?>) PyJsonDecoder.loads("[1E400, -0, 0.5e-3, \"\\ud83d\\ude00\", \"\\ud83d\", 12345678901234567890]");
        assertEquals(Arrays.asList(Double.POSITIVE_INFINITY, BigInteger.ZERO, 0.0005, "\ud83d\ude00", "\ud83d",
                new BigInteger("12345678901234567890")), v);
        assertThrows(PyObjects.PyError.class, () -> PyJsonDecoder.loads("\ufeff[]"));
        assertThrows(PyObjects.PyError.class, () -> PyJsonDecoder.loads("[\"a\tb\"]"));
        assertThrows(PyObjects.PyError.class, () -> PyJsonDecoder.loads("01"));
    }

    @Test
    void jsonDumpsFollowsCPython() {
        List<Object> v = new ArrayList<>(Arrays.asList("\u00e9\u007f\ud83d\ude00\n", 1e-06, 1.0, null, true, new BigInteger("-5")));
        assertEquals("[\"\\u00e9\\u007f\\ud83d\\ude00\\n\", 1e-06, 1.0, null, true, -5]", PyJson.DEFAULT_SORTED.dumps(v));
        assertEquals("[\"\u00e9\u007f\ud83d\ude00\\n\", 1e-06, 1.0, null, true, -5]", PyJson.SORTED_UNICODE.dumps(v));
    }

    @Test
    void builtinSumFollowsCPython() {
        assertEquals(1.0000000000000002e16, PyObjects.sum(List.of(1e16, BigInteger.ONE, BigInteger.ONE)));
        List<Object> tenths = new ArrayList<>(List.of(BigInteger.ONE));
        tenths.addAll(java.util.Collections.nCopies(10, 0.1));
        assertEquals(2.0, PyObjects.sum(tenths));
        tenths.set(0, BigInteger.valueOf(-1));
        assertEquals(2.7755575615628914e-17, PyObjects.sum(tenths));
        assertEquals(BigInteger.ZERO, PyObjects.sum(List.of()));
    }

    @Test
    void comparisonsAreExactAcrossIntAndFloat() {
        assertTrue(PyObjects.lt(new BigInteger("9007199254740993"), 9007199254740994.0));
        assertFalse(PyObjects.lt(new BigInteger("9007199254740993"), 9007199254740992.0));
        assertTrue(PyObjects.eq(BigInteger.ONE, 1.0));
        assertFalse(PyObjects.lt(Double.NaN, 1.0));
        assertThrows(PyObjects.PyError.class, () -> PyObjects.lt("a", BigInteger.ONE));
        assertEquals("3.0", PyObjects.str(3.0));
        assertEquals("True", PyObjects.str(Boolean.TRUE));
    }

    @Test
    void stdinDecodingUsesSurrogateEscape() {
        assertEquals("a\udcff\n", PyIO.stdinText(new byte[] {'a', (byte) 0xff, '\r', '\n'}));
    }

    @Test
    void libmMatchesCPythonOnWindows() {
        Libm libm = Libm.platform();
        if (libm.exact()) {
            assertEquals(1.0, libm.pyLog2(2));
            assertEquals(0.0, libm.pyLog(1.0));
        }
        assertThrows(ArithmeticException.class, () -> libm.pyLog(0.0));
    }
}
