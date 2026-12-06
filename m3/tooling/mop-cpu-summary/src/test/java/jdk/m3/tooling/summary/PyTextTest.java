// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.summary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** CPython {@code str}/{@code re}/{@code json} semantics (expected values printed by Python 3.15.2). */
class PyTextTest {
    @Test
    void splitlinesUsesPythonLineBoundaries() {
        assertEquals(List.of("a\u000b", "b\u001c", "c\u2028", "d\u0085", "e"),
                PyText.splitlines("a\u000bb\u001cc\u2028d\u0085e", true));
        assertEquals(List.of("x", "", "y"), PyText.splitlines("x\r\n\ny", false));
    }

    @Test
    void wordClassIsUnicode() {
        assertTrue(PyRegex.search(PyRegex.compile("^" + PyRegex.W), "\u00b3"));
        assertTrue(!PyRegex.search(PyRegex.compile("^" + PyRegex.W), "\u0301"));
        assertTrue(PyRegex.search(PyRegex.compile("^" + PyRegex.S), "\u001c"));
    }

    @Test
    void reSplitKeepsEmptyItems() {
        assertEquals(List.of("a.", "b", "c"), PyRegex.split(FractalChunker.SENTENCE_SPLIT, "a. b\n\nc"));
    }

    @Test
    void jsonEscapesLikeCPython() {
        assertEquals("{\"a\":\"\u00e9\u007f\u2028\\u0001\\n\"}",
                PyJson.CANONICAL.dumps(java.util.Map.of("a", "\u00e9\u007f\u2028\u0001\n")));
        assertEquals("{\"a\": \"\\u00e9\\u007f\\ud83d\\ude00\"}",
                PyJson.DEFAULT_SORTED.dumps(java.util.Map.of("a", "\u00e9\u007f\ud83d\ude00")));
    }

    @Test
    void codePointOffsetsCountSupplementaryCharactersOnce() {
        List<Unit> units = UnitParser.parse("\ud83d\ude00 One. Two.");
        assertEquals(0, units.get(0).start());
        assertEquals(6, units.get(0).end());
        assertEquals(7, units.get(1).start());
    }

    @Test
    void utf8DecodingMatchesCPythonErrorHandlers() throws Exception {
        byte[] data = {'a', (byte) 0xff, (byte) 0xfe, 'b', (byte) 0xe2, (byte) 0x82, 'c', (byte) 0xf0, (byte) 0x9f,
            (byte) 0x98, 'd', (byte) 0xc0, (byte) 0xaf, 'e', (byte) 0xed, (byte) 0xa0, (byte) 0x80, 'f', (byte) 0xf4,
            (byte) 0x90, (byte) 0x80, (byte) 0x80, 'g', (byte) 0xe2, (byte) 0x82};
        // data.decode("utf-8", "replace") / "ignore" printed by Python 3.15.2
        assertEquals("aRRbRcRdRReRRRfRRRRgR".replace("R", String.valueOf((char) 0xfffd)),
                PyIO.decode(data, PyIO.Errors.REPLACE));
        assertEquals("abcdefg", PyIO.decode(data, PyIO.Errors.IGNORE));
    }
}
