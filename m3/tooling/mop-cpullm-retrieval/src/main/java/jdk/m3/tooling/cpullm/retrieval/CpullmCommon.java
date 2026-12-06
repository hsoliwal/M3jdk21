// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Port of the owner's {@code cpullm_common} primitives used by retrieval: canonical JSON, hashes, receipts. */
public final class CpullmCommon {
    private CpullmCommon() { }

    /**
     * {@code sha_json(value)}.
     *
     * @param value Python value
     * @return hex SHA-256 of the canonical JSON
     */
    public static String shaJson(Object value) {
        return PyJson.sha256Hex(PyJson.canonical(value));
    }

    /**
     * {@code sha_file(path)}.
     *
     * @param path file
     * @return hex SHA-256 of the bytes
     * @throws IOException on I/O failure
     */
    public static String shaFile(Path path) throws IOException {
        return PyJson.sha256Hex(Files.readAllBytes(path));
    }

    /**
     * {@code receipt(payload)}: a copy with {@code receipt_sha256} = {@code sha_json} of the copy.
     *
     * @param payload mapping
     * @return receipt mapping
     */
    public static Map<String, Object> receipt(Map<String, Object> payload) {
        Map<String, Object> result = new LinkedHashMap<>(payload);
        result.put("receipt_sha256", shaJson(result));
        return result;
    }
}
