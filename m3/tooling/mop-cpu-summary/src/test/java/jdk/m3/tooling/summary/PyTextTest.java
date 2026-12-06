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
        assertEquals(List.of("a\u000b", "b\u001c", "c ", "d\u0085", "e"),
                PyText.splitlines("a\u000bb\u001cc d\u0085e", true));
        assertEquals(List.of("x", "", "y"), PyText.splitlines("x\r\n\ny", false));
    }

    @Test
    void wordClassIsUnicode() {
        assertTrue(PyRegex.search(PyRegex.compile("^" + PyRegex.W), "³"));
        assertTrue(!PyRegex.search(PyRegex.compile("^" + PyRegex.W), "́"));
        assertTrue(PyRegex.search(PyRegex.compile("^" + PyRegex.S), "\u001c"));
    }

    @Test
    void reSplitKeepsEmptyItems() {
        assertEquals(List.of("a.", "b", "c"), PyRegex.split(FractalChunker.SENTENCE_SPLIT, "a. b\n\nc"));
    }

    @Test
    void jsonEscapesLikeCPython() {
        assertEquals("{\"a\":\"é\u007f \\u0001\\n\"}",
                PyJson.CANONICAL.dumps(java.util.Map.of("a", "é\u007f \u0001\n")));
        assertEquals("{\"a\": \"\\u00e9\\u007f\\ud83d\\ude00\"}",
                PyJson.DEFAULT_SORTED.dumps(java.util.Map.of("a", "é\u007f😀")));
    }

    @Test
    void codePointOffsetsCountSupplementaryCharactersOnce() {
        List<Unit> units = UnitParser.parse("😀 One. Two.");
        assertEquals(0, units.get(0).start());
        assertEquals(6, units.get(0).end());
        assertEquals(7, units.get(1).start());
    }
}
