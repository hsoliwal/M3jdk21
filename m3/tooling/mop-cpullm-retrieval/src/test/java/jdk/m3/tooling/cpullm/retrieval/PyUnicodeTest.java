// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Expected values are CPython 3.15.2 (unicodedata 17.0.0) outputs. */
class PyUnicodeTest {
    @Test
    void casefoldIsFullFolding() {
        assertEquals("strasse", PyUnicode.casefold("Stra\u00dfe"));
        assertEquals("\u03c3\u03b1\u03c3", PyUnicode.casefold("\u03a3\u0391\u03a3"));
        assertEquals("\u03c3", PyUnicode.casefold("\u03c2"));
        assertEquals("i\u0307stanbul", PyUnicode.casefold("\u0130stanbul"));
    }

    @Test
    void nfkcIncludesUnicode16And17Mappings() {
        assertEquals("fi", PyUnicode.nfkc("\ufb01"));
        assertEquals("A", PyUnicode.nfkc(new String(Character.toChars(0x1ccd6))));
        assertEquals(new String(Character.toChars(0x113c5)), PyUnicode.nfkc(new String(new int[] {0x113c2, 0x113c2}, 0, 2)));
    }

    @Test
    void majorClassCoversCodePointsUnassignedInJdk21() {
        assertEquals('L', PyUnicode.majorClass(0x88f));
        assertEquals('M', PyUnicode.majorClass(0x897));
        assertEquals('x', PyUnicode.majorClass(0x1f600));
        assertEquals('N', PyUnicode.majorClass('7'));
    }

    @Test
    void tokenizerRules() {
        assertEquals(List.of("financial", "abc123", "xii", "x2", "strasse"),
            Bm25Tokenizer.tokenize("\ufb01nancial \uff21\uff22\uff23\uff11\uff12\uff13 \u216b x\u00b2 Stra\u00dfe"));
        assertEquals(List.of("7"), Bm25Tokenizer.tokenize("7 a b"));
        assertEquals(List.of("unicode"), Bm25Tokenizer.tokenize(
            new String(new int[] {0x1d518, 0x1d52b, 0x1d526, 0x1d520, 0x1d52c, 0x1d521, 0x1d522}, 0, 7)));
    }

    @Test
    void codePointOrder() {
        assertEquals(-1, Integer.signum(PyUnicode.compare("\uffff", new String(Character.toChars(0x10000)))));
        assertEquals(1, Integer.signum("\uffff".compareTo(new String(Character.toChars(0x10000)))));
    }
}
