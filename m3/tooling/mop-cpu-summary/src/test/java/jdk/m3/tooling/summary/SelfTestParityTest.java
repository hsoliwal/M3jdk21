// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.summary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The Java self-tests reproduce the receipts printed by the Python reference self-tests. */
class SelfTestParityTest {
    /** {@code python cpu_summarizer_final.py --self-test}, Python 3.15.2 (Windows UCRT). */
    static final String FINAL_RECEIPT = "7f02688eed1a59912c516549b9fc4e50a2fc3651975e842a8eed6ec732c4dd4a";
    /** {@code python cpu_summary_mix.py --self-test}, Python 3.15.2 (Windows UCRT). */
    static final String MIX_RECEIPT = "bb75f8ff5a03ee6e1197fbd6df7291e3691e97d6c4c8b994edf4360b576fac3a";

    @Test
    void nativeLibmIsBoundUnderSurefire() {
        assertTrue(Libm.platform().exact(), Libm.platform().profile());
    }

    @Test
    void finalSelfTestReceipt() {
        Map<String, Object> result = CpuSummarizer.selfTest();
        assertEquals("{\"bounded_bytes\":176,\"bounded_status\":\"BUDGET_CONFLICT\",\"contradictions\":1,"
                + "\"receipt_sha256\":\"" + FINAL_RECEIPT + "\",\"selected\":8,\"status\":\"OK\"}",
                PyJson.CANONICAL.dumps(result));
    }

    @Test
    void mixSelfTestReceipt() {
        assertEquals("{\"receipt_sha256\": \"" + MIX_RECEIPT + "\", \"status\": \"PASS\"}",
                PyJson.DEFAULT_SORTED.dumps(RankFusionMix.selfTest()));
    }

    @Test
    void fractalSelfTest() {
        assertEquals("{\n  \"self_test\": \"ok\",\n  \"summary_chars\": 222\n}",
                PyJson.PRETTY_ASCII.dumps(SummaryTree.selfTest()));
    }

    @Test
    void boundariesSelfTest() {
        assertEquals("cpu_summary_boundaries SELF-TEST OK | adjacent/tag-only chains split atomically, records enabled",
                TextUnits.selfTest());
    }

    @Test
    void cliSelfTestPrintsPythonBytes() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int rc = CpuSummaryCli.run(new String[] {"mix", "--self-test"}, new PrintStream(out), System.err);
        assertEquals(0, rc);
        assertEquals("{\"receipt_sha256\": \"" + MIX_RECEIPT + "\", \"status\": \"PASS\"}" + System.lineSeparator(),
                out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void usageErrorExitsTwo() {
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        assertEquals(2, CpuSummaryCli.run(new String[] {"final", "--bogus"}, System.out, new PrintStream(err)));
    }
}
