// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary A resident projection stays resident for use() and retainProjection() while the
 *          callback of another eviction uses the arena
 * @modules jdk.m3.collections
 * @run main/othervm -Xmx128m ResidencyReentryTest
 */

import java.lang.ref.Reference;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import jdk.m3.collections.ObjectResidency;

public class ResidencyReentryTest {
    private static final int FLAGS = ObjectResidency.LAZY_CREATE | ObjectResidency.LRU
            | ObjectResidency.PRESSURE_AWARE | ObjectResidency.SWAP_SECONDARY;
    private static final long HEAP = Runtime.getRuntime().maxMemory();

    /** Its write uses another slot of the same arena. */
    private static final class Store
            implements ObjectResidency.SpillStore, ObjectResidency.Codec<String> {
        private final Map<Integer, byte[]> written = new HashMap<>();
        private ObjectResidency<String> arena;

        @Override
        public void write(int slot, byte[] bytes) {
            written.put(slot, bytes);
            if (slot == 1) {
                try {
                    arena.use(2, 1, Function.identity());
                } catch (ObjectResidency.BudgetExceededException full) {
                    System.out.println("nested use: " + full.getMessage());
                }
            }
        }

        @Override
        public byte[] read(int slot) {
            return written.get(slot);
        }

        @Override
        public void delete(int slot) {
            written.remove(slot);
        }

        @Override
        public byte[] encode(String value) {
            return value.getBytes(StandardCharsets.US_ASCII);
        }

        @Override
        public String decode(int slot, byte[] bytes) {
            return new String(bytes, StandardCharsets.US_ASCII);
        }
    }

    public static void main(String[] args) {
        ObjectResidency<String> used = arena();
        ObjectResidency<String> retained = arena();
        byte[] ballast = new byte[(int) (HEAP / 8 * 5)]; // now the budget is exceeded

        expect("projection 0", used.use(0, HEAP / 2, Function.identity()));
        expect(ObjectResidency.State.SWAPPED, used.state(1));

        long lease = retained.retainProjection(0, HEAP / 2);
        expect("projection 0", retained.useProjection(lease, Function.identity()));
        retained.releaseProjection(lease);
        Reference.reachabilityFence(ballast);
    }

    /** Slot 1 is the oldest one, slot 0 holds half of the heap by its estimate. */
    private static ObjectResidency<String> arena() {
        Store store = new Store();
        store.arena = new ObjectResidency<>(3, FLAGS, Long.MAX_VALUE, 0,
                slot -> "projection " + slot, store, store);
        expect("projection 1", store.arena.use(1, 1, Function.identity()));
        expect("projection 0", store.arena.use(0, HEAP / 2, Function.identity()));
        return store.arena;
    }

    private static void expect(Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError(actual + " instead of " + expected);
        }
    }
}
