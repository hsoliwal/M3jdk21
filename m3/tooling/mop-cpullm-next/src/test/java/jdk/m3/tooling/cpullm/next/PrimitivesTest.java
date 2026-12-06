// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.next;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import jdk.m3.tooling.cpullm.next.ask.Fts5Index;
import jdk.m3.tooling.cpullm.next.core.JsonOut;
import jdk.m3.tooling.cpullm.next.core.PyStrSet;
import jdk.m3.tooling.cpullm.next.summary.Libm;
import org.junit.jupiter.api.Test;

/** CPython / SQLite primitive semantics, pinned to values observed on the oracle host. */
class PrimitivesTest {
    @Test
    void strHashAndSetOrderUnderSeedZero() {
        assertEquals(4644417185603328019L, PyStrSet.hash("a"));
        assertEquals(6047309291227476195L, PyStrSet.hash("é"));
        assertEquals(501833946989431548L, PyStrSet.hash("中文"));
        assertEquals(-8926728262118538918L, PyStrSet.hash("😀x"));
        assertEquals(-2093763854759752755L, PyStrSet.hash("Exception"));
        assertEquals(List.of("Error", "MUST", "ERROR", "error", "must"),
                PyStrSet.order(List.of("MUST", "must", "ERROR", "Error", "error")));
    }

    @Test
    void canonicalJsonMatchesPython() {
        Map<String, Object> v = new java.util.LinkedHashMap<>();
        v.put("b", List.of(1, 0.28, true));
        v.put("a", "café\n\u0001\"");
        v.put("😀", null);
        assertEquals("{\"a\":\"café\\n\\u0001\\\"\",\"b\":[1,0.28,true],\"😀\":null}",
                JsonOut.canonical(v));
        assertEquals("{\"a\": \"caf\\u00e9\\n\\u0001\\\"\", \"b\": [1, 0.28, true], \"\\ud83d\\ude00\": null}",
                JsonOut.spacedAscii(v));
    }

    @Test
    void unicode61TokenizerMatchesSqlite() {
        assertEquals(List.of("foo", "bar", "foo", "bar", "cafe", "naive", "ecole", "straße", "istanbul",
                "ﬁne", "x²"), Fts5Index.tokenize(
                "foo_bar Foo.Bar café naïve ÉCOLE straße İstanbul ﬁne x²"));
        assertEquals(List.of("a", "b", "xy", "ecole"), Fts5Index.tokenize("a ́ b x́́y école"));
    }

    @Test
    void bm25MatchesSqliteWhenNativeLibmIsBound() {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Fts5Index index = new Fts5Index(List.of("alpha beta beta", "beta gamma a a a",
                    "foo_bar Foo.Bar café naïve ÉCOLE straße İstanbul ﬁne x²", "a a a a",
                    "unit_id path kind"), pool);
            Libm libm = Libm.platform();
            List<Fts5Index.Scored> beta = index.match(List.of("beta", "--"), libm);
            List<Fts5Index.Scored> aa = index.match(List.of("a a"), libm);
            if (libm.exact()) {
                assertEquals(-0.5287420861190489, beta.get(0).rank());
                assertEquals(-0.34698699401562577, beta.get(1).rank());
                assertEquals(-0.4724929280212777, aa.get(0).rank());
                assertEquals(-0.5598445617731106, aa.get(1).rank());
            }
            assertEquals(2, beta.size());
            assertEquals(List.of(1, 3), aa.stream().map(Fts5Index.Scored::row).toList());
        } finally {
            pool.shutdownNow();
        }
    }
}
