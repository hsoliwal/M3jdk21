// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.db;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Every refusal of the build-state columns, and the plan rules for rows that change kind, certainty or edges. */
final class BuildStateBoundaryTest {
    private static final byte S = BuildState.SOURCE;
    private static final byte C = BuildState.CLASS;
    private static final byte I = BuildState.INPUT;
    private static final int[] NONE = {};

    private static byte[] hashes(int... values) {
        byte[] result = new byte[values.length * 32];
        for (int i = 0; i < values.length; i++) Arrays.fill(result, i * 32, i * 32 + 32, (byte) values[i]);
        return result;
    }

    /** Rows a, b, c, ... with the given kinds; an ABI value of 0 means the ABI is unknown. */
    private static BuildState state(byte[] kinds, int[] content, int[] abi, int[] consumers, int[] providers) {
        String[] names = new String[kinds.length];
        byte[] known = new byte[kinds.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = String.valueOf((char) ('a' + i));
            known[i] = (byte) (abi[i] == 0 ? 0 : 1);
        }
        return BuildState.of(new byte[32], names, kinds, hashes(content), hashes(abi), known, consumers, providers);
    }

    private static void refused(String[] names, byte[] kinds, byte[] content, byte[] abi, byte[] known,
            int[] consumers, int[] providers) {
        assertThrows(IllegalArgumentException.class,
                () -> BuildState.of(new byte[32], names, kinds, content, abi, known, consumers, providers));
    }

    private static void refusedEdge(int consumer, int provider) {
        refused(new String[] {"a", "b"}, new byte[] {S, S}, hashes(1, 2), hashes(3, 4), new byte[] {1, 1},
                new int[] {consumer}, new int[] {provider});
    }

    private static void refusedRow(String name, byte kind, byte known) {
        refused(new String[] {name}, new byte[] {kind}, hashes(1), hashes(2), new byte[] {known}, NONE, NONE);
    }

    @Test
    void columnsMustHaveOneGeometry() {
        String[] one = {"a"};
        byte[] kind = {S};
        byte[] known = {1};
        refused(new String[250_001], kind, hashes(1), hashes(1), known, NONE, NONE);
        refused(one, kind, hashes(1), hashes(1), known, new int[2_000_001], NONE);
        refused(one, new byte[2], hashes(1), hashes(1), known, NONE, NONE);
        refused(one, kind, hashes(1), hashes(1), new byte[2], NONE, NONE);
        refused(one, kind, hashes(1, 2), hashes(1), known, NONE, NONE);
        refused(one, kind, hashes(1), hashes(1, 2), known, NONE, NONE);
        refused(one, kind, hashes(1), hashes(1), known, new int[] {0}, NONE);
    }

    @Test
    void rowsMustBeCanonical() {
        refusedRow(" ", S, (byte) 1);
        refusedRow("x".repeat(2049), S, (byte) 1);
        refusedRow("a", (byte) 0, (byte) 1);
        refusedRow("a", (byte) 4, (byte) 1);
        refusedRow("a", S, (byte) 2);
        assertEquals(1, BuildState.of(new byte[32], new String[] {"x".repeat(2048)}, new byte[] {S}, hashes(1),
                hashes(2), new byte[] {1}, NONE, NONE).rows());
    }

    @Test
    void namesMustFitTheEncodedByteBudget() {
        int rows = 16_400; // 2,048 characters each: more than 96 MiB at three encoded bytes a character
        String[] names = new String[rows];
        String tail = "x".repeat(2_040);
        for (int i = 0; i < rows; i++) names[i] = (10_000_000 + i) + tail;
        byte[] kinds = new byte[rows];
        Arrays.fill(kinds, S);
        refused(names, kinds, new byte[rows * 32], new byte[rows * 32], new byte[rows], NONE, NONE);
    }

    @Test
    void edgesMustNameRowsInOrder() {
        refusedEdge(-1, 0);
        refusedEdge(2, 0);
        refusedEdge(0, -1);
        refusedEdge(0, 2);
        refused(new String[] {"a", "b"}, new byte[] {S, S}, hashes(1, 2), hashes(3, 4), new byte[] {1, 1},
                new int[] {1, 0}, new int[] {0, 1});
        refused(new String[] {"a", "b"}, new byte[] {S, S}, hashes(1, 2), hashes(3, 4), new byte[] {1, 1},
                new int[] {0, 0}, new int[] {1, 0});
    }

    @Test
    void aRowThatChangesKindIsADelta() {
        // a depends on b; b was a class file and is now a source with the same bytes
        BuildState old = state(new byte[] {S, C}, new int[] {1, 2}, new int[] {3, 4}, new int[] {0}, new int[] {1});
        BuildState now = state(new byte[] {S, S}, new int[] {1, 2}, new int[] {3, 4}, new int[] {0}, new int[] {1});
        BuildState.Plan plan = now.planAfter(old);
        assertArrayEquals(new int[] {0, 1}, plan.recompileRows());
        assertEquals(BuildState.DEPENDENT, plan.reasonAt(0));
        assertEquals(BuildState.DIRECT, plan.reasonAt(1));
    }

    @Test
    void anAbiThatStaysUnknownDoesNotSpreadWithoutAContentChange() {
        BuildState unknown = state(new byte[] {S, C}, new int[] {1, 2}, new int[] {3, 0}, new int[] {0}, new int[] {1});
        assertArrayEquals(NONE, unknown.planAfter(unknown).recompileRows());
        BuildState known = state(new byte[] {S, C}, new int[] {1, 2}, new int[] {3, 4}, new int[] {0}, new int[] {1});
        assertArrayEquals(NONE, known.planAfter(unknown).recompileRows());
        assertArrayEquals(NONE, unknown.planAfter(known).recompileRows());
        BuildState edited = state(new byte[] {S, C}, new int[] {1, 9}, new int[] {3, 0}, new int[] {0}, new int[] {1});
        assertArrayEquals(new int[] {0}, edited.planAfter(unknown).recompileRows());
    }

    @Test
    void aClassWhoseEdgesChangeReachesItsConsumersOnly() {
        // a -> b; b is a class file that gains an edge to c, then swaps it for an edge to d
        byte[] kinds = {S, C, C, C};
        int[] content = {1, 2, 3, 4};
        int[] abi = {5, 6, 7, 8};
        BuildState none = state(kinds, content, abi, new int[] {0}, new int[] {1});
        BuildState toC = state(kinds, content, abi, new int[] {0, 1}, new int[] {1, 2});
        BuildState toD = state(kinds, content, abi, new int[] {0, 1}, new int[] {1, 3});
        for (BuildState.Plan plan : new BuildState.Plan[] {toC.planAfter(none), toD.planAfter(toC)}) {
            assertArrayEquals(new int[] {0}, plan.recompileRows());
            assertEquals(BuildState.DEPENDENT, plan.reasonAt(0));
            assertEquals(0, plan.reasonAt(1));
        }
    }

    @Test
    void aSourceReachedThroughAClassIsDependent() {
        // a (source) -> b (class) -> c (class whose ABI changes)
        byte[] kinds = {S, C, C};
        BuildState old = state(kinds, new int[] {1, 2, 3}, new int[] {4, 5, 6}, new int[] {0, 1}, new int[] {1, 2});
        BuildState now = state(kinds, new int[] {1, 2, 3}, new int[] {4, 5, 9}, new int[] {0, 1}, new int[] {1, 2});
        BuildState.Plan plan = now.planAfter(old);
        assertArrayEquals(new int[] {0}, plan.recompileRows());
        assertEquals(BuildState.DEPENDENT, plan.reasonAt(0));
        assertEquals(0, plan.reasonAt(1));
    }

    @Test
    void anInputWhoseEdgesChangeHasNoAbiToSpread() {
        // a -> b; b is an input that gains an edge to c, then swaps it for an edge to d
        byte[] kinds = {S, I, C, C};
        int[] content = {1, 2, 3, 4};
        int[] abi = {5, 0, 7, 8};
        BuildState none = state(kinds, content, abi, new int[] {0}, new int[] {1});
        BuildState toC = state(kinds, content, abi, new int[] {0, 1}, new int[] {1, 2});
        BuildState toD = state(kinds, content, abi, new int[] {0, 1}, new int[] {1, 3});
        assertArrayEquals(NONE, toC.planAfter(none).recompileRows());
        assertArrayEquals(NONE, toD.planAfter(toC).recompileRows());
    }

    private static byte[] header(int contextBytes, int rows, int edges) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(0x4d334253);
            out.writeInt(BuildState.VERSION);
            out.write(new byte[contextBytes]);
            if (contextBytes == 32) {
                out.writeInt(rows);
                out.writeInt(edges);
            }
        }
        return bytes.toByteArray();
    }

    @Test
    void decodingRefusesEveryImpossibleHeader() throws IOException {
        assertEquals(0, BuildState.decode(header(32, 0, 0)).rows());
        for (byte[] invalid : new byte[][] {header(31, 0, 0), header(32, -1, 0), header(32, 250_001, 0),
                header(32, 0, -1), header(32, 0, 2_000_001), header(32, 1, 0), header(32, 0, 1)}) {
            assertThrows(IOException.class, () -> BuildState.decode(invalid));
        }
    }

    @Test
    void loadingRefusesAnotherFormatVersion(@TempDir Path directory) throws IOException {
        BuildState state = state(new byte[] {S}, new int[] {1}, new int[] {2}, NONE, NONE);
        try (M3DB database = M3DB.open(directory)) {
            database.putArtifact("next", BuildState.ARTIFACT_KIND, BuildState.VERSION + 1, state.encode());
            assertThrows(IOException.class, () -> BuildState.load(database, "next"));
            state.store(database, "next");
            assertArrayEquals(state.encode(), BuildState.load(database, "next").encode());
        }
    }
}
