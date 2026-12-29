/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test id=gather
 * @summary The masked gather checks the physical addresses it uses, not an earlier read of them
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @compile --patch-module jdk.m3.collections=${test.src} NativeSecondReadRace.java
 * @run main/othervm --patch-module jdk.m3.collections=${test.classes}
 *      jdk.internal.m3.collections.NativeSecondReadRace gather
 */

/*
 * @test id=select
 * @summary The merged selection checks the ranks it uses, not an earlier read of them
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @compile --patch-module jdk.m3.collections=${test.src} NativeSecondReadRace.java
 * @run main/othervm --patch-module jdk.m3.collections=${test.classes}
 *      -Dm3.collections.rank.native=true jdk.internal.m3.collections.NativeSecondReadRace select
 */

/*
 * @test id=marker
 * @summary The marker selection checks the IDs it uses, not an earlier read of them
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @compile --patch-module jdk.m3.collections=${test.src} NativeSecondReadRace.java
 * @run main/othervm --patch-module jdk.m3.collections=${test.classes}
 *      jdk.internal.m3.collections.NativeSecondReadRace marker
 */

/*
 * @test id=closed
 * @summary The marker selection refuses buffers of a closed arena
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @compile --patch-module jdk.m3.collections=${test.src} NativeSecondReadRace.java
 * @run main/othervm --patch-module jdk.m3.collections=${test.classes}
 *      jdk.internal.m3.collections.NativeSecondReadRace closed
 */

/*
 * @test id=closing
 * @summary An arena cannot be closed while the marker selection reads its buffers
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @compile --patch-module jdk.m3.collections=${test.src} NativeSecondReadRace.java
 * @run main/othervm --patch-module jdk.m3.collections=${test.classes}
 *      jdk.internal.m3.collections.NativeSecondReadRace closing
 */
package jdk.internal.m3.collections;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import jdk.internal.m3.collections.sketch.MarkerTopKNative;
import jdk.m3.collections.IndexMaskCompactor;
import jdk.m3.collections.LongAddressKernel;

/**
 * Three kernels read their index lane twice: first to refuse a bad request before any output is
 * written, then to compute. Another thread may change the lane between the two reads. That is a
 * mistake of the caller, but the answer has to be exact or an exception, as it is in Java code;
 * an unchecked second read ends the VM. The libraries are optional: without them the test only
 * says so, unless m3.test.native.required is set.
 */
public final class NativeSecondReadRace {
    private static final int ROWS = 1024;
    private static final int RACED = 1000;
    private static final long NANOS = 5_000_000_000L;
    private static final VarHandle INTS = MethodHandles.arrayElementVarHandle(int[].class);
    private static final VarHandle LONGS = MethodHandles.arrayElementVarHandle(long[].class);
    private static final VarHandle IDS = MethodHandles.byteBufferViewVarHandle(
            int[].class, ByteOrder.nativeOrder());

    private static volatile boolean done;

    private NativeSecondReadRace() { }

    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "gather" -> gather();
            case "select" -> select();
            case "marker" -> marker();
            case "closed" -> closed();
            case "closing" -> closing();
            default -> throw new IllegalArgumentException(args[0]);
        }
    }

    private static void gather() {
        if (!LongAddressKernel.nativeAvailable()) {
            absent("m3_collections_address");
            return;
        }
        long[] payload = ascending(ROWS);
        int[] addresses = new int[ROWS];
        for (int row = 0; row < ROWS; row++) addresses[row] = row == RACED ? 0 : row;
        byte[] states = new byte[ROWS];
        long[] expected = ascending(ROWS);
        expected[RACED] = 0;
        race(valid -> INTS.setOpaque(addresses, RACED, valid ? 0 : 1 << 28), () -> {
            long[] gathered = new long[ROWS];
            int count = LongAddressKernel.gatherSelectedInto(payload, addresses, states, 0, ROWS,
                    gathered, 0, 0, 0, IndexMaskCompactor.Backend.NATIVE_REQUIRED);
            if (count != ROWS || !Arrays.equals(expected, gathered)) {
                throw new AssertionError("gathered " + count + ", raced row "
                        + gathered[RACED]);
            }
        });
    }

    private static void select() {
        if (!LongRankBatchNative.nativeAvailable()) {
            absent("m3rankbatch");
            return;
        }
        long[] even = new long[ROWS];
        long[] odd = new long[ROWS];
        for (int row = 0; row < ROWS; row++) {
            even[row] = 2L * row;
            odd[row] = 2L * row + 1;
        }
        long[] ranks = ascending(ROWS);
        ranks[RACED] = 0;
        long[] expected = ranks.clone();
        race(valid -> LONGS.setOpaque(ranks, RACED, valid ? 0L : 1L << 30), () -> {
            long[] selected = new long[ROWS];
            LongRankBatchNative.selectMergedInto(even, odd, ranks, 0, ROWS, selected, 0, true);
            if (!Arrays.equals(expected, selected)) {
                throw new AssertionError("selected " + selected[RACED] + " for rank 0");
            }
        });
    }

    private static void marker() {
        ByteBuffer ids = direct(Integer.BYTES * ROWS);
        ByteBuffer keys = direct(Long.BYTES * ROWS);
        fill(ids, keys);
        ids.putInt(Integer.BYTES * RACED, 0);
        if (smallest(ids, keys) == null) return;
        int raced = Integer.BYTES * RACED;
        race(valid -> IDS.setOpaque(ids, raced, valid ? 0 : 1 << 28), () -> {
            int[] found = smallest(ids, keys);
            if (!Arrays.equals(new int[] {0, 0, 1, 2}, found)) {
                throw new AssertionError("smallest " + Arrays.toString(found));
            }
        });
    }

    /** The memory is unmapped already; the buffers still know their size and order. */
    private static void closed() throws Exception {
        for (boolean idsClosed : new boolean[] {true, false}) {
            AutoCloseable arena = sharedArena();
            ByteBuffer ids = idsClosed ? allocate(arena, 1 << 22) : direct(1 << 22);
            ByteBuffer keys = idsClosed ? direct(1 << 23) : allocate(arena, 1 << 23);
            fill(ids, keys);
            int[] found = smallest(ids, keys);
            if (found == null) return;
            if (!Arrays.equals(new int[] {0, 1, 2, 3}, found)) {
                throw new AssertionError("smallest " + Arrays.toString(found));
            }
            arena.close();
            try {
                found = smallest(ids, keys);
                throw new AssertionError("read a closed arena: " + Arrays.toString(found));
            } catch (IllegalStateException expected) {
                System.out.println("PASS refused: " + expected.getMessage());
            }
        }
    }

    private static void closing() throws Exception {
        int refusedCloses = 0;
        for (int round = 0; round < 20; round++) {
            AutoCloseable arena = sharedArena();
            ByteBuffer ids = allocate(arena, 1 << 22);
            ByteBuffer keys = allocate(arena, 1 << 23);
            fill(ids, keys);
            if (smallest(ids, keys) == null) return;
            CountDownLatch reading = new CountDownLatch(1);
            Thread reader = new Thread(() -> {
                reading.countDown();
                try {
                    while (true) {
                        int[] found = smallest(ids, keys);
                        if (!Arrays.equals(new int[] {0, 1, 2, 3}, found)) return;
                    }
                } catch (IllegalStateException expected) {
                    done = true;
                }
            });
            done = false;
            reader.start();
            reading.await();
            while (true) {
                try {
                    arena.close();
                    break;
                } catch (IllegalStateException held) {
                    refusedCloses++;
                }
            }
            reader.join();
            if (!done) throw new AssertionError("wrong answer while the arena was closed");
        }
        System.out.println("PASS closes refused during a call: " + refusedCloses);
    }

    private interface Lane {
        void set(boolean valid);
    }

    /** Runs the kernel against a writer that makes one index invalid for short moments. */
    private static void race(Lane lane, Runnable kernel) {
        Thread writer = new Thread(() -> {
            while (!done) {
                for (int step = 0; step < 60; step++) lane.set(true);
                for (int step = 0; step < 3; step++) lane.set(false);
            }
        });
        writer.setDaemon(true);
        writer.start();
        long end = System.nanoTime() + NANOS;
        int exact = 0;
        int refused = 0;
        while (System.nanoTime() - end < 0) {
            try {
                kernel.run();
                exact++;
            } catch (IndexOutOfBoundsException | IllegalArgumentException expected) {
                refused++;
            }
        }
        done = true;
        System.out.println("PASS exact=" + exact + " refused=" + refused);
    }

    private static int[] smallest(ByteBuffer ids, ByteBuffer keys) {
        try {
            return MarkerTopKNative.smallestCertifiedNativeRequired(
                    ids, keys, ids.capacity() / Integer.BYTES, 4);
        } catch (UnsatisfiedLinkError missing) {
            absent("m3_marker_topk");
            return null;
        }
    }

    private static void fill(ByteBuffer ids, ByteBuffer keys) {
        for (int row = 0; row < ids.capacity() / Integer.BYTES; row++) {
            ids.putInt(Integer.BYTES * row, row);
            keys.putLong(Long.BYTES * row, row);
        }
    }

    private static long[] ascending(int size) {
        long[] values = new long[size];
        for (int row = 0; row < size; row++) values[row] = row;
        return values;
    }

    private static ByteBuffer direct(int bytes) {
        return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
    }

    /** java.lang.foreign is a preview API of this release, so it is used by reflection here. */
    private static AutoCloseable sharedArena() throws Exception {
        return (AutoCloseable) Class.forName("java.lang.foreign.Arena")
                .getMethod("ofShared").invoke(null);
    }

    private static ByteBuffer allocate(AutoCloseable arena, long bytes) throws Exception {
        Object segment = Class.forName("java.lang.foreign.Arena")
                .getMethod("allocate", long.class, long.class).invoke(arena, bytes, 8L);
        return ((ByteBuffer) Class.forName("java.lang.foreign.MemorySegment")
                .getMethod("asByteBuffer").invoke(segment)).order(ByteOrder.nativeOrder());
    }

    private static void absent(String library) {
        if (Boolean.getBoolean("m3.test.native.required")) {
            throw new AssertionError("native library not loaded: " + library);
        }
        System.out.println("SKIPPED, no native library " + library);
    }
}
