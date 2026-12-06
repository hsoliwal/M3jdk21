// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (Unit dataclass); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * One exact-span structural unit of canonical text ({@code cpu_summarizer_final.Unit}).
 *
 * @param ordinal position in source order
 * @param start code-point offset of the first character (Python index)
 * @param end code-point offset after the last character (Python index)
 * @param kind {@code heading|tag|code|table|bullet|prose}
 * @param sectionPath enclosing section titles, outermost first
 * @param text exact source text
 * @param marker heading/list/tag/fence marker or empty
 * @param flags sorted signal flags (normative, failure, exception, ...)
 * @param anchors exact anchors (URL, path, hash, date, time, identifier, number), first-seen order
 * @param tokens stemmed, stop-filtered tokens
 * @param unitId content-addressed id
 */
public record Unit(int ordinal, int start, int end, String kind, List<String> sectionPath, String text,
        String marker, Set<String> flags, List<String> anchors, List<String> tokens, String unitId) {

    /** Creates a unit and derives its id exactly as {@code Unit.__post_init__}. */
    static Unit of(int ordinal, int start, int end, String kind, List<String> sectionPath, String text,
            String marker, Set<String> flags, List<String> anchors, List<String> tokens) {
        Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("ordinal", ordinal);
        identity.put("start", start);
        identity.put("end", end);
        identity.put("kind", kind);
        identity.put("section_path", sectionPath);
        identity.put("text_sha256", PyJson.sha256Hex(text));
        String id = PyJson.CANONICAL.sha256(identity);
        return new Unit(ordinal, start, end, kind, List.copyOf(sectionPath), text, marker,
                new TreeSet<>(flags), List.copyOf(anchors), List.copyOf(tokens), id);
    }

    /** @return {@code len(text.encode("utf-8"))} */
    public int bytes() {
        return PyText.utf8Len(text);
    }

    /** @return the first section title or {@code __preamble__} */
    public String topSection() {
        return sectionPath.isEmpty() ? "__preamble__" : sectionPath.get(0);
    }

    /** @return whether the unit carries {@code flag} */
    public boolean has(String flag) {
        return flags.contains(flag);
    }
}
