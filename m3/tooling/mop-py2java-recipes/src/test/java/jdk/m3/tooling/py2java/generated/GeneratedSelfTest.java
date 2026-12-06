// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.generated;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The generated class's own translated {@code _self_test} plus one oracle-checked gate() result. */
class GeneratedSelfTest {
    @Test
    void translatedSelfTestPasses() {
        CpuAnswerabilityGate._self_test();
    }

    @Test
    void gateMatchesOracleValues() {
        Map<String, Object> r = CpuAnswerabilityGate.gate("Population in 1999?", "", "The sky is blue and calm.");
        assertEquals("ABSTAIN", r.get("decision"));
        assertEquals(List.of("answer_only_stopwords", "missing_constraint:1999"), r.get("reasons"));
        assertEquals(1e-06, r.get("proximity"));
        assertEquals("29148b448d3abf560e94ada5c855aa02de92f061605602175509d45d97d64e8c", r.get("evidence_sha256"));
    }
}
