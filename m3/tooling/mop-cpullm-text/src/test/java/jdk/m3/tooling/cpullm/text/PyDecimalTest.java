// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** {@link PyDecimal} against values printed by CPython 3.15.2 {@code decimal} (prec 50, ROUND_HALF_EVEN). */
class PyDecimalTest {
    private static void ln(String arg, String expected) {
        assertEquals(0, new BigDecimal(expected).compareTo(PyDecimal.ln(new BigDecimal(arg), HybridReranker.MC)),
                arg);
    }

    @Test
    void lnIsCorrectlyRounded() {
        ln("1.0000001", "9.9999995000000333333308333335333333166666680952380E-8");
        ln("2", "0.69314718055994530941723212145817656807550013436026");
        ln("10", "2.3025850929940456840179914546843642076011014886288");
        ln("0.001", "-6.9077552789821370520539743640530926228033044658863");
        ln("1.5", "0.40546510810816438197801311546434913657199042346249");
        ln("123456789.987654321", "18.631401774168018074093933598819872590504360988130");
        ln("1.3333333333333333333333333333333333333333333333333", "0.28768207245178092743921900599382743150350971089774");
        ln("7.25", "1.9810014688665834083488077894455584693435126452022");
    }

    @Test
    void parsesPythonDecimalText() {
        assertEquals(0, new BigDecimal("0.85").compareTo(PyDecimal.parseFinite("0.8_5")));
        assertEquals(0, new BigDecimal("0.5").compareTo(PyDecimal.parseFinite(" +.5 ")));
        assertEquals(0, new BigDecimal("1.5").compareTo(PyDecimal.parseFinite("\u0661.5")));
        assertThrows(NumberFormatException.class, () -> PyDecimal.parseFinite("NaN"));
        assertThrows(NumberFormatException.class, () -> PyDecimal.parseFinite("1e"));
    }

    @Test
    void fixedKeepsNegativeZeroSign() {
        assertEquals("-0.000000000000000000", PyDecimal.fixed(new BigDecimal("-1e-30"), 18));
        assertEquals("0.250000000000000000", PyDecimal.fixed(new BigDecimal("0.25"), 18));
    }
}
