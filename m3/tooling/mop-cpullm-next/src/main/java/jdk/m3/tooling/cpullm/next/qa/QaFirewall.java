// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.next.qa;

import java.util.List;
import java.util.Map;

/**
 * Seam for lane P1 (QA firewall): claim extraction, multi-document reconciliation and the answerability gate
 * that {@code cpullm_synthesis.synthesize_evidence} calls. {@link #reference()} is this lane's interim port of
 * {@code cpu_claim_ledger}, {@code cpu_rag_multidoc_synthesize} and {@code cpu_answerability_gate}, parity-tested
 * through {@code ask}; P1's implementation can replace it without touching the synthesis code.
 */
public interface QaFirewall {
    /** {@code cpu_claim_ledger.extract_claims(chunks)}. */
    List<Map<String, Object>> extractClaims(List<Map<String, Object>> chunks);

    /** {@code cpu_rag_multidoc_synthesize.synthesize(spans)}. */
    Map<String, Object> synthesize(List<Map<String, Object>> spans);

    /** {@code cpu_answerability_gate.gate(query, answer, evidence, threshold, min_coverage)}. */
    Map<String, Object> gate(String query, String answer, String evidence, double threshold, double minCoverage);

    /** @return the interim reference port */
    static QaFirewall reference() {
        return ReferenceQa.INSTANCE;
    }
}
