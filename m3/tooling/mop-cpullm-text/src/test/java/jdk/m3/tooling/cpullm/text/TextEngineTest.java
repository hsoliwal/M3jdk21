// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** {@link TextEngine} and {@link FacetSql} against CPython 3.15.2 / SQLite 3.53.4 outputs. */
class TextEngineTest {
    @Test
    void selfTestPasses() {
        TextEngineCli.selfTest();
    }

    @Test
    void cosineMatchesPython() {
        assertEquals(0.7071, TextEngine.textCosine("alpha beta beta gamma", "beta gamma delta"));
    }

    @Test
    void sqlOrderByTiesKeepInsertionOrder() {
        assertEquals("{\"columns\": [\"term\", \"count\"], \"rows\": [[\"zeta\", 2], [\"2026\", 2], [\"alpha\", 3]]}",
                new PyJson(false, false, -1, ", ", ": ", true).dumps(TextEngine.textSql(
                        "zeta zeta alpha alpha alpha mid beta 2026 2026",
                        "SELECT term, count FROM term WHERE count >= 2 ORDER BY count, term DESC")));
    }

    @Test
    void sqlErrorsUseSqliteText() {
        assertEquals("1st ORDER BY term out of range - should be between 1 and 1",
                TextEngine.textSql("x y", "SELECT term FROM term ORDER BY 2").get("error"));
        assertEquals("no such table: nope", TextEngine.textSql("x y", "SELECT * FROM nope").get("error"));
    }

    @Test
    void unsupportedSqlIsHeld() {
        assertThrows(FacetSql.UnsupportedSqlException.class,
                () -> TextEngine.textSql("x y", "SELECT DISTINCT term FROM term"));
    }
}
