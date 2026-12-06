/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary IndexMaskCompactor JAVA backend agrees with a direct loop model for state-mask selection (rows, positions,
 *          paged positions, counts, long rows, independent-offset windows, required/excluded masks), the key/value
 *          lane kernel (select, selectInto, paged scans, count, first), firstEqualBits, argument validation and the
 *          NATIVE_REQUIRED refusal when the JNI library is absent (MOP lane 10 mutation-kill candidate).
 * @modules jdk.m3.collections
 * @run main/othervm IndexMaskCompactorModelTest
 */

import java.util.Arrays;
import java.util.Objects;
import java.util.Random;
import java.util.function.Supplier;
import jdk.m3.collections.IndexMaskCompactor;
import jdk.m3.collections.IndexMaskCompactor.Backend;
import jdk.m3.collections.PrimitiveKind;

public class IndexMaskCompactorModelTest {
    private static final Backend J = Backend.JAVA;
    private static long checks;

    public static void main(String[] args) {
        Random r = new Random(20261206L);
        for (int round = 0; round < 3000; round++) {
            masks(r, "round=" + round);
            lanes(r, "round=" + round);
        }
        firstEqualBits(r);
        validation();
        System.out.println("INDEX_MASK_COMPACTOR_MODEL_PASS checks=" + checks);
    }

    private static boolean match(byte s, int req, int exc) {
        int b = s & 0xff;
        return (b & req) == req && (b & exc) == 0;
    }

    private static void masks(Random r, String at) {
        int n = r.nextInt(40);
        byte[] st = new byte[n];
        int[] rows = new int[n];
        long[] lrows = new long[n];
        for (int i = 0; i < n; i++) {
            st[i] = (byte) (r.nextInt(4) == 0 ? 0x80 | r.nextInt(128) : r.nextInt(16));
            rows[i] = r.nextInt(7) - 3 + (r.nextBoolean() ? Integer.MIN_VALUE / 2 : 0);
            lrows[i] = r.nextInt(5) == 0 ? (r.nextBoolean() ? Long.MIN_VALUE : Long.MAX_VALUE) : r.nextLong() % 100;
        }
        int req = r.nextInt(4) == 0 ? 0 : (r.nextBoolean() ? 0x80 : 0) | r.nextInt(8);
        int exc = r.nextInt(3) == 0 ? 0 : r.nextInt(16) | (r.nextInt(4) == 0 ? 0x80 : 0);
        int[] eRows = new int[n];
        int[] ePos = new int[n];
        long[] eLong = new long[n];
        int k = 0;
        int k2 = 0;
        long[] eLong2 = new long[n];
        int[] ePos2 = new int[n];
        for (int i = 0; i < n; i++) {
            if (match(st[i], req, 0)) {
                eRows[k] = rows[i];
                ePos[k] = i;
                eLong[k++] = lrows[i];
            }
            if (match(st[i], req, exc)) {
                ePos2[k2] = i;
                eLong2[k2++] = lrows[i];
            }
        }
        String rq = at + " req=" + req + " exc=" + exc + " st=" + Arrays.toString(st);
        eq(Arrays.toString(Arrays.copyOf(eRows, k)), Arrays.toString(IndexMaskCompactor.select(rows, st, req, J)), rq + " select");
        eq(Arrays.toString(Arrays.copyOf(ePos, k)), Arrays.toString(IndexMaskCompactor.selectPositions(st, req, J)), rq + " positions");
        eq(Arrays.toString(Arrays.copyOf(ePos2, k2)), Arrays.toString(IndexMaskCompactor.selectPositions(st, req, exc, J)),
                rq + " positions(exc)");
        eq(k, IndexMaskCompactor.selectedCount(st, req), rq + " selectedCount");
        eq(k, IndexMaskCompactor.selectedCount(st, req, J), rq + " selectedCount(J)");
        eq(k, IndexMaskCompactor.count(st, req, J), rq + " count");
        eq(k2, IndexMaskCompactor.selectedCount(st, req, exc), rq + " selectedCount(exc)");
        eq(Arrays.toString(Arrays.copyOf(eLong, k)), Arrays.toString(IndexMaskCompactor.selectLong(lrows, st, req)), rq + " selectLong");
        eq(Arrays.toString(Arrays.copyOf(eLong2, k2)), Arrays.toString(IndexMaskCompactor.selectLong(lrows, st, req, exc)),
                rq + " selectLong(exc)");
        long[] lr = IndexMaskCompactor.selectLong(lrows, st, req, exc);
        if (lr.length > 0) {
            lr[0] ^= 1;
            eq(true, lrows[ePos2[0]] != lr[0], rq + " selectLong detached");
        }
        // paged positions
        int cap = 1 + r.nextInt(5);
        int[] out = new int[cap + 3];
        StringBuilder paged = new StringBuilder();
        int first = 0;
        int guard = 0;
        while (first < n && guard++ < 100) {
            Arrays.fill(out, -5);
            long res = IndexMaskCompactor.selectPositionsPage(st, first, n - first, req, exc, out, 2, cap, J);
            int written = (int) res;
            int next = (int) (res >>> 32);
            eq(true, written <= cap && next > first || written == 0 && next == n, rq + " page progress");
            for (int i = 0; i < written; i++) {
                paged.append(out[2 + i]).append(',');
            }
            eq(-5, out[0], rq + " page prefix untouched");
            first = next;
        }
        StringBuilder exp = new StringBuilder();
        for (int i = 0; i < k2; i++) {
            exp.append(ePos2[i]).append(',');
        }
        eq((req & exc) != 0 ? "" : exp.toString(), paged.toString(), rq + " paged positions");
        // windows with independent offsets
        int len = n == 0 ? 0 : r.nextInt(n + 1);
        int so = n - len == 0 ? 0 : r.nextInt(n - len + 1);
        int ro = r.nextInt(3);
        int[] wrows = new int[ro + len + 2];
        long[] wlrows = new long[ro + len + 2];
        for (int i = 0; i < wrows.length; i++) {
            wrows[i] = r.nextInt(1000) - 500;
            wlrows[i] = r.nextLong();
        }
        StringBuilder w1 = new StringBuilder("[");
        StringBuilder w2 = new StringBuilder("[");
        StringBuilder w3 = new StringBuilder("[");
        StringBuilder w4 = new StringBuilder("[");
        for (int i = 0; i < len; i++) {
            if (match(st[so + i], req, 0)) {
                w1.append(w1.length() > 1 ? ", " : "").append(wrows[ro + i]);
                w3.append(w3.length() > 1 ? ", " : "").append(wlrows[ro + i]);
            }
            if (match(st[so + i], req, exc)) {
                w2.append(w2.length() > 1 ? ", " : "").append(wrows[ro + i]);
                w4.append(w4.length() > 1 ? ", " : "").append(wlrows[ro + i]);
            }
        }
        boolean conflict = (req & exc) != 0;
        eq(w1 + "]", Arrays.toString(IndexMaskCompactor.selectWindow(wrows, ro, st, so, len, req, J)), rq + " window");
        eq(conflict ? "[]" : w2 + "]", Arrays.toString(IndexMaskCompactor.selectWindow(wrows, ro, st, so, len, req, exc, J)),
                rq + " window(exc)");
        eq(w3 + "]", Arrays.toString(IndexMaskCompactor.selectLongWindow(wlrows, ro, st, so, len, req, J)), rq + " long window");
        eq(conflict ? "[]" : w4 + "]",
                Arrays.toString(IndexMaskCompactor.selectLongWindow(wlrows, ro, st, so, len, req, exc, J)),
                rq + " long window(exc)");
    }

    private static void lanes(Random r, String at) {
        int len = r.nextInt(30);
        long[] keys = new long[len + 2];
        long[] vals = new long[len + 3];
        byte[] st = new byte[len + 1];
        for (int i = 0; i < keys.length; i++) {
            keys[i] = r.nextInt(5) == 0 ? (r.nextBoolean() ? Long.MIN_VALUE : Long.MAX_VALUE) : r.nextInt(21) - 10;
        }
        for (int i = 0; i < vals.length; i++) {
            vals[i] = r.nextInt(21) - 10;
        }
        for (int i = 0; i < st.length; i++) {
            st[i] = (byte) r.nextInt(4);
        }
        int start = r.nextInt(len + 1);
        int count = r.nextInt(len - start + 1);
        long kmin = r.nextInt(5) == 0 ? Long.MIN_VALUE : r.nextInt(21) - 10;
        long kmax = r.nextInt(5) == 0 ? Long.MAX_VALUE : kmin + r.nextInt(12);
        long vmin = r.nextInt(21) - 10;
        long vmax = vmin + r.nextInt(12);
        StringBuilder e = new StringBuilder("[");
        int ec = 0;
        int ef = -1;
        for (int i = start; i < start + count; i++) {
            if ((st[i] & 1) != 0 && keys[i] >= kmin && keys[i] <= kmax && vals[i] >= vmin && vals[i] <= vmax) {
                e.append(ec > 0 ? ", " : "").append(i);
                ef = ef < 0 ? i : ef;
                ec++;
            }
        }
        String exp = e + "]";
        String rq = at + " window=" + start + "+" + count + " k=[" + kmin + "," + kmax + "] v=[" + vmin + "," + vmax + "]";
        eq(exp, Arrays.toString(IndexMaskCompactor.select(keys, vals, st, start, count, kmin, kmax, vmin, vmax)), rq + " select");
        eq(exp, Arrays.toString(IndexMaskCompactor.selectJava(keys, vals, st, start, count, kmin, kmax, vmin, vmax)),
                rq + " selectJava");
        eq(ec, IndexMaskCompactor.countMatching(keys, vals, st, start, count, kmin, kmax, vmin, vmax), rq + " count");
        eq(ef, IndexMaskCompactor.firstMatching(keys, vals, st, start, count, kmin, kmax, vmin, vmax), rq + " first");
        int[] out = new int[ec + 2];
        Arrays.fill(out, -3);
        eq(ec, IndexMaskCompactor.selectInto(keys, vals, st, start, count, kmin, kmax, vmin, vmax, out, 1), rq + " selectInto");
        eq(exp, Arrays.toString(Arrays.copyOfRange(out, 1, 1 + ec)), rq + " selectInto contents");
        eq(-3, out[0], rq + " selectInto prefix");
        eq(-3, out[ec + 1], rq + " selectInto suffix");
        Arrays.fill(out, -3);
        eq(ec, IndexMaskCompactor.selectIntoJava(keys, vals, st, start, count, kmin, kmax, vmin, vmax, out, 2 - 1),
                rq + " selectIntoJava");
        if (ec > 0) {
            int[] small = new int[ec];
            Arrays.fill(small, -4);
            eq("IndexOutOfBoundsException", outcome(() -> IndexMaskCompactor.selectInto(keys, vals, st, start, count,
                    kmin, kmax, vmin, vmax, small, 1)), rq + " insufficient capacity");
            eq(-4, small[ec - 1], rq + " no write before capacity failure");
        }
        int cap = 1 + r.nextInt(4);
        int[] page = new int[cap + 1];
        StringBuilder got = new StringBuilder("[");
        int pos = start;
        int remaining = count;
        int written = 0;
        boolean javaOnly = r.nextBoolean();
        int guard = 0;
        do {
            long res = javaOnly
                    ? IndexMaskCompactor.scanPageIntoJava(keys, vals, st, pos, remaining, kmin, kmax, vmin, vmax, page, 1)
                    : IndexMaskCompactor.scanPageInto(keys, vals, st, pos, remaining, kmin, kmax, vmin, vmax, page, 1);
            int w = IndexMaskCompactor.pageWritten(res);
            int next = IndexMaskCompactor.pageNext(res);
            eq(true, w <= cap && next >= pos && next <= start + count, rq + " page bounds");
            for (int i = 0; i < w; i++) {
                got.append(written++ > 0 ? ", " : "").append(page[1 + i]);
            }
            remaining -= next - pos;
            pos = next;
        } while (remaining > 0 && guard++ < 200);
        eq(start + count, pos, rq + " page exhausted at window end");
        eq(exp, got + "]", rq + " paged scan");
    }

    private static void firstEqualBits(Random r) {
        for (int round = 0; round < 500; round++) {
            int n = r.nextInt(12);
            int[] ints = new int[n];
            long[] longs = new long[n];
            double[] ds = new double[n];
            double[] pool = {0.0, -0.0, Double.NaN, Double.longBitsToDouble(0x7ff8000000000001L), 1.5, -1.5};
            for (int i = 0; i < n; i++) {
                ints[i] = r.nextInt(5) - 2;
                longs[i] = r.nextInt(5) - 2 + (r.nextBoolean() ? Long.MIN_VALUE : 0);
                ds[i] = pool[r.nextInt(pool.length)];
            }
            int from = r.nextInt(n + 1);
            int cnt = r.nextInt(n - from + 1);
            int wantI = r.nextInt(5) - 2;
            long wantL = longs.length > 0 && r.nextBoolean() ? longs[r.nextInt(n)] : r.nextInt(5) - 2;
            double wantD = pool[r.nextInt(pool.length)];
            int ei = -1;
            int el = -1;
            int ed = -1;
            for (int i = from + cnt - 1; i >= from; i--) {
                ei = ints[i] == wantI ? i : ei;
                el = longs[i] == wantL ? i : el;
                ed = Double.doubleToLongBits(ds[i]) == Double.doubleToLongBits(wantD) ? i : ed;
            }
            String at = "firstEqualBits round=" + round;
            eq(ei, IndexMaskCompactor.firstEqualBits(PrimitiveKind.INT, ints, from, cnt, wantI, J), at + " int");
            eq(el, IndexMaskCompactor.firstEqualBits(PrimitiveKind.LONG, longs, from, cnt, wantL, J), at + " long");
            eq(ed, IndexMaskCompactor.firstEqualBits(PrimitiveKind.DOUBLE, ds, from, cnt,
                    Double.doubleToRawLongBits(wantD), J), at + " double");
        }
    }

    private static void validation() {
        byte[] st = {1, 2, 3};
        int[] rows = {7, 8, 9};
        eq("IllegalArgumentException", outcome(() -> IndexMaskCompactor.select(rows, st, 0x100, J)), "mask > 0xff");
        eq("IllegalArgumentException", outcome(() -> IndexMaskCompactor.select(rows, new byte[2], 1, J)), "length mismatch");
        eq("IllegalArgumentException", outcome(() -> IndexMaskCompactor.selectPositions(st, -1, J)), "negative mask");
        eq("IllegalArgumentException", outcome(() -> IndexMaskCompactor.selectPositions(st, 1, 0x1ff, J)), "excluded mask");
        eq("IllegalArgumentException", outcome(() -> IndexMaskCompactor.selectedCount(st, 0x100)), "count mask");
        eq("IllegalArgumentException", outcome(() -> IndexMaskCompactor.selectLong(new long[3], st, 0x100)), "long mask");
        eq("NullPointerException", outcome(() -> IndexMaskCompactor.select(null, st, 1, J)), "null rows");
        eq("NullPointerException", outcome(() -> IndexMaskCompactor.selectPositions(st, 1, null)), "null backend");
        eq("IndexOutOfBoundsException", outcome(() -> IndexMaskCompactor.selectWindow(rows, 2, st, 0, 2, 1, J)), "window rows");
        eq("IndexOutOfBoundsException", outcome(() -> IndexMaskCompactor.selectWindow(rows, 0, st, 2, 2, 1, J)), "window states");
        eq("IllegalArgumentException", outcome(() -> IndexMaskCompactor.selectPositionsPage(st, 0, 3, 1, 0, new int[1], 0, 0, J)),
                "page capacity");
        eq("R:12884901888", outcome(() -> IndexMaskCompactor.selectPositionsPage(st, 3, 0, 1, 0, new int[1], 1, 0, J)),
                "empty page");
        eq("R:" + ((3L << 32)), outcome(() -> IndexMaskCompactor.selectPositionsPage(st, 0, 3, 3, 1, new int[2], 0, 2, J)),
                "conflicting page masks");
        long[] k = {1, 2};
        long[] v = {1, 2};
        byte[] s = {1, 1};
        eq("IllegalArgumentException", outcome(() -> IndexMaskCompactor.select(k, v, s, 0, 2, 3, 2, 0, 5)), "inverted keys");
        eq("IllegalArgumentException", outcome(() -> IndexMaskCompactor.select(k, v, s, 0, 2, 0, 5, 3, 2)), "inverted values");
        eq("IndexOutOfBoundsException", outcome(() -> IndexMaskCompactor.select(k, v, s, 1, 2, 0, 5, 0, 5)), "lane window");
        eq("IndexOutOfBoundsException", outcome(() -> IndexMaskCompactor.select(k, v, s, -1, 1, 0, 5, 0, 5)), "lane start");
        eq("IndexOutOfBoundsException", outcome(() -> IndexMaskCompactor.scanPageInto(k, v, s, 0, 2, 0, 5, 0, 5,
                new int[2], 2)), "page output");
        eq("IndexOutOfBoundsException", outcome(() -> IndexMaskCompactor.selectInto(k, v, s, 0, 2, 0, 5, 0, 5,
                new int[2], 3)), "output start");
        eq("R:0", outcome(() -> IndexMaskCompactor.selectInto(k, v, s, 0, 0, 0, 5, 0, 5, new int[0], 0)), "empty into");
        eq("[]", Arrays.toString(IndexMaskCompactor.select(k, v, s, 2, 0, 0, 5, 0, 5)), "empty lane window");
        if (!IndexMaskCompactor.nativeAvailable()) {
            eq("UnsatisfiedLinkError", outcomeError(() -> IndexMaskCompactor.select(rows, st, 1, Backend.NATIVE_REQUIRED)),
                    "native refusal select");
            eq("UnsatisfiedLinkError", outcomeError(() -> IndexMaskCompactor.selectPositions(st, 1, Backend.NATIVE_REQUIRED)),
                    "native refusal positions");
            eq("UnsatisfiedLinkError", outcomeError(() -> IndexMaskCompactor.selectedCount(st, 1, Backend.NATIVE_REQUIRED)),
                    "native refusal count");
            eq("UnsatisfiedLinkError", outcomeError(() -> IndexMaskCompactor.selectWindow(rows, 0, st, 0, 3, 1,
                    Backend.NATIVE_REQUIRED)), "native refusal window");
            eq("UnsatisfiedLinkError", outcomeError(() -> IndexMaskCompactor.firstEqualBits(PrimitiveKind.INT, rows, 0, 3,
                    7, Backend.NATIVE_REQUIRED)), "native refusal firstEqualBits");
        }
    }

    private static String outcome(Supplier<?> s) {
        try {
            Object o = s.get();
            return "R:" + (o instanceof int[] a ? Arrays.toString(a) : o);
        } catch (RuntimeException e) {
            return e.getClass().getSimpleName();
        }
    }

    private static String outcomeError(Supplier<?> s) {
        try {
            return "R:" + s.get();
        } catch (RuntimeException | LinkageError e) {
            return e.getClass().getSimpleName();
        }
    }

    private static void eq(Object expected, Object actual, String what) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }
}
