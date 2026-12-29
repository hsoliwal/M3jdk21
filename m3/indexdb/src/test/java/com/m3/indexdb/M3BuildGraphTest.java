// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package com.m3.indexdb;

import static com.m3.indexdb.M3BuildState.CLASS;
import static com.m3.indexdb.M3BuildState.DEPENDENT;
import static com.m3.indexdb.M3BuildState.DIRECT;
import static com.m3.indexdb.M3BuildState.GRAPH_CHANGED;
import static com.m3.indexdb.M3BuildState.INPUT;
import static com.m3.indexdb.M3BuildState.SOURCE;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Exercise dependency changes separately from byte changes and output validation. */
final class M3BuildGraphTest {
    private static final byte KNOWN = 1;
    private static final byte UNKNOWN = 0;

    private static M3BuildState graph(byte middle, byte certainty, int abi,
            int[] consumers, int[] providers) {
        byte[] signatures = new byte[4 * 32];
        signatures[3 * 32 - 1] = (byte) abi;
        return M3BuildState.of(new byte[32], new String[] {"A", "B", "C", "D"},
                new byte[] {SOURCE, middle, CLASS, INPUT}, new byte[4 * 32], signatures,
                new byte[] {KNOWN, KNOWN, certainty, UNKNOWN}, consumers, providers);
    }

    private static M3BuildState chain(byte middle, byte certainty, int abi) {
        return graph(middle, certainty, abi, new int[] {0, 1}, new int[] {1, 2});
    }

    @Test
    void changedBinaryAbiPropagatesThroughBinaryIntermediate() throws IOException {
        M3BuildState before = chain(CLASS, KNOWN, 0);
        M3BuildState after = M3BuildState.decode(chain(CLASS, KNOWN, 1).encode());
        M3BuildState.Plan plan = after.planAfter(before);
        assertArrayEquals(new int[] {0}, plan.recompileRows());
        assertEquals(DEPENDENT, plan.reasonAt(0));
        assertEquals(0, plan.reasonAt(1));
    }

    @Test
    void changedKindInvalidatesTheSourceAndItsDependents() {
        M3BuildState before = chain(CLASS, KNOWN, 0);
        M3BuildState.Plan plan = chain(SOURCE, KNOWN, 0).planAfter(before);
        assertArrayEquals(new int[] {0, 1}, plan.recompileRows());
        assertEquals(DEPENDENT, plan.reasonAt(0));
        assertEquals(DIRECT, plan.reasonAt(1));
    }

    @Test
    void equalContentAndNoNewAbiDifferenceDoNotInvalidate() {
        M3BuildState unknown = chain(SOURCE, UNKNOWN, 0);
        M3BuildState known = chain(SOURCE, KNOWN, 0);
        assertArrayEquals(new int[0], known.planAfter(unknown).recompileRows());
        assertArrayEquals(new int[0], unknown.planAfter(known).recompileRows());
    }

    @Test
    void sourceProviderCountAndIdentityChangesAreBothDirect() {
        M3BuildState before = chain(SOURCE, KNOWN, 0);
        M3BuildState added = graph(SOURCE, KNOWN, 0, new int[] {0, 0, 1}, new int[] {1, 2, 2});
        M3BuildState moved = graph(SOURCE, KNOWN, 0, new int[] {0, 1}, new int[] {2, 2});
        assertEquals(DIRECT | GRAPH_CHANGED, added.planAfter(before).reasonAt(0));
        assertEquals(DIRECT | GRAPH_CHANGED, moved.planAfter(before).reasonAt(0));
    }

    @Test
    void nonSourceEdgesDoNotBecomeSourceRows() {
        M3BuildState before = chain(CLASS, KNOWN, 0);
        M3BuildState added = graph(CLASS, KNOWN, 0, new int[] {0, 1, 3}, new int[] {1, 2, 1});
        M3BuildState moved = graph(CLASS, KNOWN, 0, new int[] {0, 1, 3}, new int[] {1, 2, 2});
        assertArrayEquals(new int[0], added.planAfter(before).recompileRows());
        assertArrayEquals(new int[0], moved.planAfter(added).recompileRows());
        M3BuildState fewer = graph(CLASS, KNOWN, 0, new int[] {0}, new int[] {1});
        assertArrayEquals(new int[] {0}, fewer.planAfter(before).recompileRows());
    }

    @Test
    void edgeEndpointsAndLexicographicOrderingAreChecked() {
        refuse(new int[] {-1}, new int[] {0});
        refuse(new int[] {0}, new int[] {-1});
        refuse(new int[] {0}, new int[] {4});
        refuse(new int[] {2, 1}, new int[] {1, 2});
        refuse(new int[] {0, 0}, new int[] {2, 1});
        refuse(new int[] {0}, new int[0]);
    }

    private static void refuse(int[] consumers, int[] providers) {
        assertThrows(IllegalArgumentException.class,
                () -> graph(CLASS, KNOWN, 0, consumers, providers));
    }
}
