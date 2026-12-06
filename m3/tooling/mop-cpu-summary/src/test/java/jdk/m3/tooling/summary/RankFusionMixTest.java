// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Translated from test_cpu_summary_mix.py; Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others.
package jdk.m3.tooling.summary;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Contract tests of {@code test_cpu_summary_mix.py}, case for case. */
class RankFusionMixTest {
    private static final String TEXT = SelfTestFixtures.MIX_TEST_TEXT;

    private static List<Map<?, ?>> selected(Map<String, Object> result) {
        List<Map<?, ?>> rows = new ArrayList<>();
        ((List<?>) result.get("selected")).forEach(r -> rows.add((Map<?, ?>) r));
        return rows;
    }

    @Test
    void rrfIsExact() {
        Map<String, int[]> ranks = new LinkedHashMap<>();
        ranks.put("a", new int[] {1, 2, 3});
        ranks.put("b", new int[] {3, 1, 2});
        assertEquals(List.of(Rational.of(1, 61).add(Rational.of(1, 63)), Rational.of(1, 62).add(Rational.of(1, 61)),
                Rational.of(1, 63).add(Rational.of(1, 62))), RankFusionMix.rrf(ranks, 60));
    }

    @Test
    void rrfRefusesBadInput() {
        assertThrows(IllegalArgumentException.class, () -> RankFusionMix.rrf(Map.of("a", new int[] {1}), 0));
        Map<String, int[]> uneven = new LinkedHashMap<>();
        uneven.put("a", new int[] {1, 2});
        uneven.put("b", new int[] {1});
        assertThrows(IllegalArgumentException.class, () -> RankFusionMix.rrf(uneven, 60));
    }

    @Test
    void rankingIsScaleInvariant() {
        double[] scores = {0.2, 0.9, 0.5, 0.9};
        assertArrayEquals(new int[] {4, 1, 3, 2}, RankFusionMix.ranking(scores));
        double[] scaled = {0.2 * 1000, 0.9 * 1000, 0.5 * 1000, 0.9 * 1000};
        assertArrayEquals(RankFusionMix.ranking(scores), RankFusionMix.ranking(scaled));
    }

    @Test
    void mixIsDeterministicAndSourceBound() {
        Map<String, Object> first = RankFusionMix.mix(TEXT, "rename Strng", 3, 60);
        assertEquals(PyJson.CANONICAL.dumps(first), PyJson.CANONICAL.dumps(RankFusionMix.mix(TEXT, "rename Strng", 3, 60)));
        String canonical = RankFusionMix.views(TEXT, "").canonical();
        assertEquals(3, selected(first).size());
        List<Integer> ordinals = new ArrayList<>();
        for (Map<?, ?> unit : selected(first)) {
            assertEquals(unit.get("text"), PyText.cpSlice(canonical, (Integer) unit.get("start"), (Integer) unit.get("end")));
            ordinals.add((Integer) unit.get("ordinal"));
        }
        assertEquals(ordinals.stream().sorted().toList(), ordinals);
        assertEquals(0, first.get("cpu_model_calls"));
    }

    @Test
    void everyViewRanksEverySelectedUnit() {
        Map<String, Object> result = RankFusionMix.mix(TEXT, "rename Strng", 2, 60);
        List<?> views = (List<?>) ((Map<?, ?>) result.get("config")).get("views");
        assertTrue(views.contains("fractal") && views.contains("textrank"));
        for (Map<?, ?> unit : selected(result)) {
            assertEquals(views, new ArrayList<>(((Map<?, ?>) unit.get("ranks")).keySet()));
        }
    }

    @Test
    void queryFocus() {
        Map<String, Object> focused = RankFusionMix.mix(TEXT, "rename Strng String", 2, 60);
        assertTrue(selected(focused).stream().anyMatch(u -> String.valueOf(u.get("text")).contains("Rename Strng")));
    }

    @Test
    void constantViewIsDropped() {
        Map<String, Object> result = RankFusionMix.mix(TEXT, "", 2, 60);
        assertTrue(((List<?>) result.get("dropped_views")).contains("query"));
        assertFalse(((List<?>) ((Map<?, ?>) result.get("config")).get("views")).contains("query"));
    }

    @Test
    void duplicatesOnceAndTargetBounds() {
        String doubled = TEXT + "Rename Strng to String and rebuild.\n";
        List<Object> texts = selected(RankFusionMix.mix(doubled, "rename Strng", 50, 60)).stream()
                .map(u -> u.get("text")).map(Object.class::cast).toList();
        assertEquals(texts.size(), new HashSet<>(texts).size());
        assertEquals(List.of(), RankFusionMix.mix(TEXT, "", 0, 60).get("selected"));
        assertThrows(IllegalArgumentException.class, () -> RankFusionMix.mix(TEXT, "", -1, 60));
    }

    @Test
    void emptyText() {
        Map<String, Object> result = RankFusionMix.mix("", "", 3, 60);
        assertEquals(List.of("EMPTY", List.of(), ""), List.of(result.get("status"), result.get("selected"),
                result.get("summary")));
    }

    @Test
    void compressHitsKeepsIdentityAndOffsets() {
        Map<String, Object> hit1 = new LinkedHashMap<>(Map.of("chunk_id", "c1", "document_id", "d1", "text", TEXT));
        Map<String, Object> hit2 = new LinkedHashMap<>(Map.of("chunk_id", "c2", "text", "Java 21 only."));
        List<Map<String, Object>> compressed = RankFusionMix.compressHits("rename Strng", List.of(hit1, hit2), 2, 60);
        assertEquals(List.of("c1", "c2"), compressed.stream().map(h -> h.get("chunk_id")).toList());
        assertEquals("d1", compressed.get(0).get("document_id"));
        assertEquals(TEXT, compressed.get(0).get("source_text"));
        String canonical = RankFusionMix.views(TEXT, "").canonical();
        for (Object span : (List<?>) ((Map<?, ?>) compressed.get(0).get("mix")).get("spans")) {
            List<?> s = (List<?>) span;
            assertTrue(String.valueOf(compressed.get(0).get("text"))
                    .contains(PyText.cpSlice(canonical, (Integer) s.get(0), (Integer) s.get(1))));
        }
        assertTrue(String.valueOf(compressed.get(0).get("text")).length() <= TEXT.length());
        assertEquals(TEXT, hit1.get("text"));
    }
}
