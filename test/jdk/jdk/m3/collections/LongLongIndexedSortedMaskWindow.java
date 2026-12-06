/*
 * @test
 * @summary Sorted long-map mask selection preserves physical row identity across slices and JNI range dispatch
 * @modules jdk.m3.collections/jdk.m3.collections
 * @run main/othervm -Xcheck:jni LongLongIndexedSortedMaskWindow
 */
/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */
import java.util.Arrays;
import java.util.NoSuchElementException;
import java.util.Random;
import java.util.TreeMap;
import jdk.m3.collections.IndexMaskCompactor;
import jdk.m3.collections.LongLongIndexedSortedView;

public final class LongLongIndexedSortedMaskWindow {
    private static final IndexMaskCompactor.Backend JAVA = IndexMaskCompactor.Backend.JAVA;
    private static final IndexMaskCompactor.Backend NATIVE = IndexMaskCompactor.Backend.NATIVE_REQUIRED;
    private static long checks;
    private static long windows;

    public static void main(String[] args) {
        boolean available = IndexMaskCompactor.nativeAvailable();
        if (args.length == 1 && args[0].equals("require-native")) {
            check(available, "required native selector unavailable");
        }
        if (args.length == 1 && args[0].equals("require-absent")) {
            check(!available, "unexpected native library");
        }
        Random random = new Random(0x4d334a444b32314cL);
        for (int size : new int[] {0, 1, 2, 31, 63, 64, 65, 127, 128, 255, 256, 257, 511, 512, 513, 1025}) {
            long[] keys = new long[size];
            long[] values = new long[size];
            for (int i = 0; i < size; i++) {
                keys[i] = (long) (size - i) * 3 - size;
                values[i] = random.nextLong();
            }
            if (size > 1) {
                keys[0] = Long.MAX_VALUE;
                keys[size - 1] = Long.MIN_VALUE;
            }
            var root = LongLongIndexedSortedView.snapshot(keys, values);
            var oracle = new TreeMap<Long, Integer>();
            for (int i = 0; i < size; i++) oracle.put(keys[i], i);
            int[] physical = oracle.values().stream().mapToInt(Integer::intValue).toArray();
            check(Arrays.equals(physical, root.physicalIndices()), "sorted physical directory");
            for (int trial = 0; trial < 48; trial++) {
                int first = random.nextInt(size + 1);
                int length = random.nextInt(size - first + 1);
                if (trial == 0) { first = 0; length = size; }
                if (trial == 1 && size > 2) { first = 1; length = size - 2; }
                if (trial == 2) { first = size; length = 0; }
                var slice = root.slice(first, length);
                int[] inputOrder = Arrays.copyOfRange(physical, first, first + length);
                byte[] state = new byte[length];
                random.nextBytes(state);
                if (trial % 8 == 0) Arrays.fill(state, (byte) 0xff);
                if (trial % 8 == 1) Arrays.fill(state, (byte) 0);
                for (int mask : new int[] {0, 1, 3, 0x80, 0xff, random.nextInt(256)}) {
                    var selected = verify(slice, inputOrder, state, mask, keys, values, available);
                    int[] selectedOrder = selected.physicalIndices();
                    int off = selected.size() / 3;
                    var nested = selected.slice(off, selected.size() - off);
                    byte[] nestedState = new byte[nested.size()];
                    random.nextBytes(nestedState);
                    verify(nested, Arrays.copyOfRange(selectedOrder, off, selectedOrder.length),
                            nestedState, 1, keys, values, available);
                }
            }
            check(Arrays.equals(physical, root.physicalIndices()), "root directory unchanged");
            expect(NullPointerException.class, () -> root.filtered(null, 1, JAVA));
            expect(NullPointerException.class, () -> root.filtered(new byte[size], 1, null));
            expect(IllegalArgumentException.class, () -> root.filtered(new byte[size + 1], 1, NATIVE));
            expect(IllegalArgumentException.class, () -> root.filtered(new byte[size], -1, NATIVE));
            expect(IllegalArgumentException.class, () -> root.filtered(new byte[size], 256, JAVA));
        }
        System.out.println("PASS windows=" + windows + " checks=" + checks + " native=" + available);
    }

    private static LongLongIndexedSortedView verify(LongLongIndexedSortedView view, int[] order,
            byte[] states, int mask, long[] keys, long[] values, boolean nativeAvailable) {
        windows++;
        byte[] stateBefore = states.clone();
        int[] expected = new int[order.length];
        int count = 0;
        for (int i = 0; i < order.length; i++) {
            if (((states[i] & 0xff) & mask) == mask) expected[count++] = order[i];
        }
        expected = Arrays.copyOf(expected, count);
        var javaResult = view.filtered(states, mask, JAVA);
        verifyResult(javaResult, expected, keys, values);
        check((javaResult == view) == (count == view.size()), "Java all-selected identity");
        if (nativeAvailable) {
            var nativeResult = view.filtered(states, mask, NATIVE);
            verifyResult(nativeResult, expected, keys, values);
            check(nativeResult != view, "native detached view identity");
            check(nativeResult.retainedPrimitiveBytes() == (long) keys.length * 2 * Long.BYTES
                    + (long) count * Integer.BYTES, "native exact-sized directory");
        } else {
            expect(UnsatisfiedLinkError.class, () -> view.filtered(states, mask, NATIVE));
        }
        check(Arrays.equals(stateBefore, states), "state lane unchanged");
        check(Arrays.equals(order, view.physicalIndices()), "source directory unchanged");
        return javaResult;
    }

    private static void verifyResult(LongLongIndexedSortedView view, int[] expected,
            long[] keys, long[] values) {
        check(view.size() == expected.length, "cardinality");
        check(Arrays.equals(expected, view.physicalIndices()), "physical order");
        for (int i = 0; i < expected.length; i++) {
            int row = expected[i];
            check(view.keyAt(i) == keys[row], "key identity");
            check(view.valueAt(i) == values[row], "value identity");
            check(view.rank(keys[row]) == i, "rank");
            check(view.indexOfKey(keys[row]) == i, "exact lookup");
        }
        if (expected.length == 0) {
            expect(NoSuchElementException.class, view::firstKey);
        } else {
            check(view.firstKey() == keys[expected[0]], "first key");
            check(view.lastKey() == keys[expected[expected.length - 1]], "last key");
            int[] detached = view.physicalIndices();
            detached[0] = -1;
            check(view.physicalIndex(0) == expected[0], "detached returned directory");
        }
    }

    private static void check(boolean value, String reason) {
        checks++;
        if (!value) throw new AssertionError(reason);
    }

    private static void expect(Class<? extends Throwable> type, Runnable action) {
        checks++;
        try { action.run(); }
        catch (Throwable failure) {
            if (type.isInstance(failure)) return;
            throw new AssertionError("unexpected failure", failure);
        }
        throw new AssertionError("expected " + type.getName());
    }
}
