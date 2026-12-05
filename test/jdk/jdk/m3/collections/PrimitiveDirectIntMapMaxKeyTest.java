/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 *
 * @test
 * @summary Reject an unaddressable direct-map key before mutation or array arithmetic overflow
 * @modules jdk.m3.collections
 * @run main/othervm PrimitiveDirectIntMapMaxKeyTest
 */
import jdk.m3.collections.PrimitiveDirectIntMap;
import jdk.m3.collections.PrimitiveKind;
import java.util.Arrays;
import java.util.Random;

public class PrimitiveDirectIntMapMaxKeyTest {
    private static long checks;
    private static void require(boolean valid, String what) {
        checks++;
        if (!valid) throw new AssertionError(what);
    }
    private static void rejectWithoutMutation(PrimitiveDirectIntMap map) {
        int size = map.size(), capacity = map.keyCapacity();
        long bytes = map.payloadBytes();
        long[] existing = new long[Math.min(128, capacity)];
        for (int i=0; i<existing.length; i++) existing[i] = map.getOrDefaultBits(i, -7L);
        try {
            map.putBits(Integer.MAX_VALUE, 123L, -7L);
            throw new AssertionError("MAX_VALUE insertion should be refused");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
        require(map.size() == size, "size changed after rejected key");
        require(map.keyCapacity() == capacity, "backing array grew after rejected key");
        require(map.payloadBytes() == bytes, "payload changed after rejected key");
        require(!map.containsKey(Integer.MAX_VALUE), "impossible key present");
        for (int i=0; i<existing.length; i++)
            require(map.getOrDefaultBits(i, -7L) == existing[i], "existing key changed: " + i);
    }
    public static void main(String[] args) {
        for (PrimitiveKind kind : new PrimitiveKind[] {PrimitiveKind.LONG, PrimitiveKind.INT}) {
            PrimitiveDirectIntMap map = new PrimitiveDirectIntMap(kind, 1);
            rejectWithoutMutation(map);
            require(map.putBits(0, 7L, -7L) == -7L, "initial key 0");
            rejectWithoutMutation(map);
            require(map.putBits(1, 9L, -7L) == -7L, "insert after refusal");
            require(map.getOrDefaultBits(1, -7L) == 9L, "read after refusal");
            require(map.removeOrDefaultBits(0, -7L) == 7L, "remove after refusal");
            map.clear();
            rejectWithoutMutation(map);
        }
        PrimitiveDirectIntMap map = new PrimitiveDirectIntMap(PrimitiveKind.LONG, 1);
        long[] model = new long[256];
        boolean[] present = new boolean[256];
        Random random = new Random(0x4d33444952454354L);
        for (int step=0; step<12_000; step++) {
            int key = random.nextInt(model.length);
            switch (random.nextInt(4)) {
                case 0, 1 -> {
                    long value = random.nextLong();
                    long old = map.putBits(key, value, -7L);
                    require(old == (present[key] ? model[key] : -7L), "put previous " + step);
                    present[key] = true; model[key] = value;
                }
                case 2 -> {
                    long old = map.removeOrDefaultBits(key, -7L);
                    require(old == (present[key] ? model[key] : -7L), "remove previous " + step);
                    present[key] = false;
                }
                default -> require(map.getOrDefaultBits(key, -7L) == (present[key] ? model[key] : -7L), "get " + step);
            }
            if ((step & 255) == 0) {
                rejectWithoutMutation(map);
                int count = 0;
                for (int i=0; i<model.length; i++) {
                    require(map.containsKey(i) == present[i], "membership " + step + ":" + i);
                    if (present[i]) count++;
                }
                require(map.size() == count, "size differential " + step);
            }
        }
        System.out.println("PRIMITIVE_DIRECT_INT_MAX_KEY_PASS checks=" + checks);
    }
}
