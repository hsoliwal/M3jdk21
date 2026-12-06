// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@link HybridReranker} against the serialized bytes of CPython's {@code cpu_hybrid_rerank} (SHA-256). */
class HybridRerankerTest {
    private static final byte[] REGISTRY = "parity\tbyte exact\t1\nparity\tparity\t0.9\ntesting\ttest\t0.7\n"
            .getBytes(StandardCharsets.UTF_8);

    private static Map<String, Object> chunk(String id, String doc, String text, String locator) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("chunk_id", id);
        m.put("document_id", doc);
        m.put("text", text);
        if (locator != null) {
            m.put("source_locator", locator);
        }
        return m;
    }

    @Test
    void serializedResultsMatchPython(@TempDir Path dir) throws Exception {
        Path reg = Files.write(dir.resolve("reg.tsv"), REGISTRY);
        String sha = "5f656268d02db22728503f2634b8f721ff77c97f54ce7e396c615a79ee25127c";
        HybridReranker r = new HybridReranker(reg, sha, 60, new BigDecimal("1.5"), new BigDecimal("0.75"));
        byte[] out = HybridReranker.serialize(r.rerank("byte exact parity test", List.of(
                chunk("a", "d", "Byte exact parity of the test suite.", null),
                chunk("b", "d", "Unrelated words only here.", null),
                chunk("c", "e", "Byte exact parity of the test suite.", "e:1"),
                chunk("f", "d", "A test without the concept, but parity again and again.", null)), 5));
        assertEquals(1580, out.length);
        assertEquals("8f825523141def10268109a431aa9bc4c2c362870bb226714f95cb8a10a0f963", PyStrings.sha256(out));
    }

    @Test
    void customRegistryRequiresSha(@TempDir Path dir) throws Exception {
        Path reg = Files.write(dir.resolve("reg.tsv"), REGISTRY);
        PyException e = assertThrows(PyException.class,
                () -> new HybridReranker(reg, null, 60, new BigDecimal("1.5"), new BigDecimal("0.75")));
        assertEquals("custom alias_path requires explicit alias_sha256", e.getMessage());
    }

    @Test
    void unicodeTablesFollowCpython() {
        assertEquals("strasse fi \u03c3\u03b1\u03c3 \u13a0\u13a0",
                PyUnicode.casefold("Stra\u00dfe \ufb01 \u03a3\u0391\u03a3 \u13a0\uab70"));
        assertEquals("AAVIII3", PyUnicode.nfkc(new String(Character.toChars(0x1ccd6)) + "\uff21\u2167\u00b3"));
    }
}
