// SPDX-License-Identifier: Apache-2.0
// Translated from cpullm_common.py (atomic_bytes, atomic_json, jsonl_bytes); Copyright (c) 2026 Synexia,
// Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.core;

import java.io.BufferedOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Atomic, streamed artifact writers returning {@code {"path", "bytes", "sha256"}} as {@code atomic_bytes} does;
 * bytes are produced, counted and hashed in one pass, never materialized whole.
 */
public final class Artifacts {
    private Artifacts() { }

    /** Body writer. */
    @FunctionalInterface
    interface Body {
        void write(OutputStream out) throws IOException;
    }

    /** {@code atomic_json(path, value, pretty=...)}: JSON plus a final newline. */
    public static Map<String, Object> writeJson(Path path, Object value, JsonOut.Style style) throws IOException {
        return write(path, out -> {
            JsonOut.write(value, style, false, out);
            out.write('\n');
        });
    }

    /** {@code atomic_bytes(path, jsonl_bytes(rows))}. */
    public static Map<String, Object> writeJsonl(Path path, List<? extends Object> rows) throws IOException {
        return write(path, out -> {
            for (Object row : rows) {
                JsonOut.write(row, JsonOut.Style.CANONICAL, false, out);
                out.write('\n');
            }
        });
    }

    /** One canonical JSON array per index row. */
    public static Map<String, Object> writeRows(Path path, List<Object[]> rows) throws IOException {
        return write(path, out -> {
            for (Object[] row : rows) {
                JsonOut.write(row, JsonOut.Style.CANONICAL, false, out);
                out.write('\n');
            }
        });
    }

    static Map<String, Object> write(Path path, Body body) throws IOException {
        Path target = path.toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), "." + target.getFileName() + ".", ".tmp");
        MessageDigest digest = Sha.newDigest();
        long[] count = new long[1];
        try {
            try (OutputStream file = Files.newOutputStream(temp);
                    OutputStream out = new BufferedOutputStream(new FilterOutputStream(new DigestOutputStream(file,
                            digest)) {
                        @Override
                        public void write(byte[] b, int off, int len) throws IOException {
                            count[0] += len;
                            out.write(b, off, len);
                        }

                        @Override
                        public void write(int b) throws IOException {
                            count[0]++;
                            out.write(b);
                        }
                    }, 1 << 20)) {
                body.write(out);
            }
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
        Map<String, Object> artifact = new LinkedHashMap<>();
        artifact.put("path", target.toRealPath().toString());
        artifact.put("bytes", count[0]);
        artifact.put("sha256", Sha.hex(digest.digest()));
        return artifact;
    }
}
