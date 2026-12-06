// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Byte parity with the CPython oracle (tools/bm25_oracle.py) on the committed fixtures. */
class Bm25ParityTest {
    private static String resource(String name) throws IOException {
        try (InputStream in = Bm25ParityTest.class.getResourceAsStream(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void nativeLibmIsBound() {
        assertTrue(Libm.platform().exact(), "math.log must be the C libm CPython uses: " + Libm.platform().profile());
    }

    @Test
    @SuppressWarnings("unchecked")
    void everyCaseIsByteIdenticalToTheOracle() throws IOException {
        List<Object> cases = (List<Object>) PyJson.loads(resource("bm25-cases.json"));
        List<String[]> expected = new ArrayList<>();
        for (String line : resource("bm25-expected.sha256.tsv").split("\n")) {
            if (!line.isEmpty() && !line.startsWith("#")) {
                expected.add(line.split("\t"));
            }
        }
        assertEquals(expected.size(), cases.size());
        int identical = 0;
        for (int i = 0; i < cases.size(); i++) {
            Map<String, Object> c = (Map<String, Object>) cases.get(i);
            byte[] line = PyJson.canonical(RetrievalCli.runCase(c)).getBytes(StandardCharsets.UTF_8);
            assertEquals(expected.get(i)[0], c.get("id"));
            assertEquals(expected.get(i)[1] + " " + expected.get(i)[2], PyJson.sha256Hex(line) + " " + line.length,
                "case " + c.get("id"));
            identical++;
        }
        assertTrue(identical >= 30);
    }

    @Test
    void selfTestPasses() {
        assertTrue(RetrievalCli.selfTest().startsWith("cpu_bm25_retrieve (java) --self-test OK"));
    }
}
