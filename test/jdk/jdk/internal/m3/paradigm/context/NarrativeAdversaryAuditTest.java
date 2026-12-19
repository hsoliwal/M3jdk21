// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The audit of a narrative reports its structural faults without a verdict
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context:+open
 * @compile --patch-module jdk.m3.paradigm=${test.src} --add-reads jdk.m3.paradigm=ALL-UNNAMED
 *          NarrativeAdversaryAuditTest.java
 * @run junit/othervm --patch-module jdk.m3.paradigm=${test.classes}
 *          --add-reads jdk.m3.paradigm=ALL-UNNAMED
 *          jdk.internal.m3.paradigm.context.NarrativeAdversaryAuditTest
 */

package jdk.internal.m3.paradigm.context;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class NarrativeAdversaryAuditTest {
    @Test
    void diagnosesStructuralFailureModesWithoutNarrativeVerdict() {
        NarrativeAdversaryAudit.Receipt receipt = NarrativeAdversaryAudit.audit(
                new NarrativeAdversaryAudit.Input(
                        true,
                        true,
                        true,
                        true,
                        true,
                        true,
                        true,
                        true));

        assertEquals(8, receipt.candidates().size());
        assertTrue(receipt.negativeTestRequired());
        assertTrue(receipt.noSpecialTreatmentRequired());
        assertFalse(receipt.relationshipVerdict());
        assertFalse(receipt.psychologicalVerdict());
        assertFalse(receipt.semanticVerdict());
    }
}
