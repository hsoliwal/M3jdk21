// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package com.m3.indexdb;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Pin the public limits of version 1 and refuse malformed input before loading its rows. */
final class M3BuildStateBoundaryTest {
    private static final int HEADER = 48;
    private static final int DIGEST = 32;
    private static final int MAX_NAME = 2048;
    private static final int MAX_ROWS = 250_000;
    private static final int MAX_EDGES = 2_000_000;
    private static final int[] NONE = new int[0];

    private static M3BuildState single(String name, byte kind, int content, int abi, int known) {
        return M3BuildState.of(new byte[DIGEST], new String[] {name}, new byte[] {kind},
                new byte[content], new byte[abi], new byte[known], NONE, NONE);
    }

    @Test
    void identityAndColumnLimitsAreIndependent() throws IOException {
        String limit = "x".repeat(MAX_NAME);
        M3BuildState valid = single(limit, M3BuildState.SOURCE, DIGEST, DIGEST, 1);
        assertEquals(limit, M3BuildState.decode(valid.encode()).identityAt(0));
        reject(limit + "x", M3BuildState.SOURCE, DIGEST, DIGEST, 1);
        reject(limit, (byte) 0, DIGEST, DIGEST, 1);
        reject(limit, M3BuildState.CLASS, DIGEST, DIGEST, 2);
        reject(limit, M3BuildState.CLASS, DIGEST - 1, DIGEST, 1);
        reject(limit, M3BuildState.CLASS, DIGEST, DIGEST + 1, 1);
    }

    private static void reject(String name, byte kind, int content, int abi, int known) {
        assertThrows(IllegalArgumentException.class, () -> single(name, kind, content, abi, known));
    }

    @Test
    void oversizedColumnsAreRejectedBeforeInspectingNullIdentities() {
        int count = MAX_ROWS + 1;
        byte[] values = new byte[count * DIGEST];
        assertThrows(IllegalArgumentException.class, () -> M3BuildState.of(new byte[DIGEST],
                new String[count], new byte[count], values, values, new byte[count], NONE, NONE));
        int[] edges = new int[MAX_EDGES + 1];
        assertThrows(IllegalArgumentException.class, () -> M3BuildState.of(new byte[DIGEST],
                new String[1], new byte[1], new byte[DIGEST], new byte[DIGEST],
                new byte[1], edges, edges));
    }

    @Test
    void worstCaseEncodedNameBudgetIsCheckedAcrossRows() {
        int count = (96 * 1024 * 1024 - HEADER) / (68 + 3 * MAX_NAME) + 1;
        String prefix = "a".repeat(MAX_NAME - 6);
        String[] names = new String[count];
        for (int i = 0; i < count; i++) {
            names[i] = prefix + (100_000 + i);
        }
        byte[] kinds = new byte[count];
        Arrays.fill(kinds, M3BuildState.SOURCE);
        byte[] values = new byte[count * DIGEST];
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> M3BuildState.of(new byte[DIGEST], names, kinds, values, values,
                        new byte[count], NONE, NONE));
        assertEquals("build index byte budget", failure.getMessage());
    }

    @Test
    void rejectIncompleteContextAndImpossibleCounts() throws IOException {
        byte[] header = M3BuildState.of(new byte[DIGEST], new String[0], new byte[0],
                new byte[0], new byte[0], new byte[0], NONE, NONE).encode();
        assertEquals(HEADER, header.length);
        assertThrows(IOException.class, () -> M3BuildState.decode(Arrays.copyOf(header, 39)));
        rejectHeader(header, -1, 0);
        rejectHeader(header, MAX_ROWS + 1, 0);
        rejectHeader(header, 0, -1);
        rejectHeader(header, 0, MAX_EDGES + 1);
        assertArrayEquals(header, M3BuildState.decode(header).encode());
    }

    private static void rejectHeader(byte[] header, int rows, int edges) {
        byte[] data = header.clone();
        ByteBuffer.wrap(data).position(HEADER - 8).putInt(rows).putInt(edges);
        assertThrows(IOException.class, () -> M3BuildState.decode(data));
    }

    @Test
    void correctPayloadWithFutureFormatVersionIsNotLoaded(@TempDir Path directory)
            throws IOException {
        M3BuildState valid = single("A", M3BuildState.CLASS, DIGEST, DIGEST, 1);
        try (M3IndexDB db = M3IndexDB.open(directory)) {
            db.putArtifact("future", M3BuildState.ARTIFACT_KIND,
                    M3BuildState.VERSION + 1, valid.encode());
            assertThrows(IOException.class, () -> M3BuildState.load(db, "future"));
        }
    }
}
