/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary Text that a store cannot give back is refused when it is written,
 *          and the largest chunk size does not overflow
 * @modules java.base/jdk.m3.db
 * @run main StoredTextRoundTripTest
 */

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import jdk.m3.db.ChunkCdc;
import jdk.m3.db.M3DB;
import jdk.m3.db.SemanticFingerprint;
import jdk.m3.db.SemanticIndex;
import jdk.m3.db.SemanticKind;
import jdk.m3.db.SemanticNode;

public final class StoredTextRoundTripTest {
    private StoredTextRoundTripTest() { }

    public static void main(String[] args) throws Exception {
        artifacts();
        semanticIndex();
        chunks();
    }

    private static void artifacts() throws Exception {
        Path home = Files.createTempDirectory(Path.of("."), "store");
        byte[] payload = {1, 2, 3};
        try (M3DB db = M3DB.open(home)) {
            for (String text : List.of("a b", "\u0085", "a\u2028b", "\u00e9", "\ud83d\ude00")) {
                db.putArtifact(text, text, 1, payload);
                if (!Arrays.equals(payload, db.requireArtifact(text).payload())
                        || !text.equals(db.requireArtifact(text).kind())) {
                    throw new AssertionError("round trip of " + escape(text));
                }
            }
            for (String text : List.of("a\nb", "a\rb", "a\r\n", "\ud83d", "a\ude00b")) {
                refused("name " + escape(text), () -> db.putArtifact(text, "kind", 1, payload));
                refused("kind " + escape(text), () -> db.putArtifact("other", text, 1, payload));
                if (db.containsArtifact(text) || db.containsArtifact("other")) {
                    throw new AssertionError("refused artifact was stored");
                }
            }
        }
    }

    private static void semanticIndex() {
        for (String text : List.of("k", "\u00e9", "\ud83d\ude00", "a\nb")) {
            SemanticIndex index = index(text, text);
            SemanticNode node = SemanticIndex.decode(index.encode()).nodes().get(0);
            if (!node.equals(index.nodes().get(0))) {
                throw new AssertionError("round trip of " + escape(text));
            }
        }
        for (String text : List.of("k\ud83d", "\ude00k")) {
            refused("key " + escape(text), () -> index(text, "path").encode());
            refused("path " + escape(text), () -> index("key", text).encode());
        }
        // One byte more than the reader accepts.
        String large = "x".repeat(16 * 1024 * 1024 + 1);
        refused("large path", () -> index("key", large).encode());
    }

    private static SemanticIndex index(String key, String path) {
        SemanticKind kind = SemanticKind.ATOM;
        return SemanticIndex.of(List.of(new SemanticNode(SemanticIndex.nodeId(kind, key), kind,
                key, path, "symbol",
                SemanticFingerprint.leaf("ATOM", List.of("node"), List.of("logic"), "x"))),
                List.of());
    }

    private static void chunks() {
        byte[] bytes = new byte[100_000];
        new Random(1).nextBytes(bytes);
        ChunkCdc.Chunks limited =
                ChunkCdc.chunk(bytes, new ChunkCdc.Parameters(16, 64, bytes.length));
        ChunkCdc.Chunks largest =
                ChunkCdc.chunk(bytes, new ChunkCdc.Parameters(16, 64, Integer.MAX_VALUE));
        if (limited.count() != largest.count()
                || !Arrays.equals(limited.offsets(), largest.offsets())
                || !Arrays.equals(limited.lengths(), largest.lengths())) {
            throw new AssertionError("chunks depend on an unreached maximum");
        }
    }

    private interface Action {
        Object run() throws Exception;
    }

    private static void refused(String what, Action action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        } catch (Exception other) {
            throw new AssertionError(what, other);
        }
        throw new AssertionError(what + " was accepted");
    }

    private static String escape(String text) {
        StringBuilder result = new StringBuilder();
        text.chars().forEach(unit -> result.append(String.format("\\u%04x", unit)));
        return result.toString();
    }
}
