/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary FILE-backend PmemRegion (PmemMapping) agrees with a byte[] model: offset regions, read / write / persist /
 *          close / read-only contracts, PmemTransfer copy (memmove within one mapping) / equalRange /
 *          copyIfDifferent across the 64 KiB scratch window, overlapping distinct mappings rejected, PmemSearch
 *          indexOf for 1-, 2- and KMP-length patterns straddling 64 KiB windows, little-endian long lower / upper
 *          bounds at unaligned offsets, and PmemFloatRows read / gather with rows wider than the window
 *          (MOP lane 10 mutation-kill candidate).
 * @modules jdk.m3.io
 * @run main/othervm PmemFileBackendModelTest
 */

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Objects;
import java.util.Random;
import java.util.function.Supplier;
import jdk.m3.optane.PmemAccess;
import jdk.m3.optane.PmemBackend;
import jdk.m3.optane.PmemFloatRows;
import jdk.m3.optane.PmemGranularity;
import jdk.m3.optane.PmemRegion;
import jdk.m3.optane.PmemSdk;
import jdk.m3.optane.PmemSearch;
import jdk.m3.optane.PmemTransfer;

public class PmemFileBackendModelTest {
    private static final int WINDOW = 65_536;
    private static long checks;

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory(Path.of("."), "pmem-model");
        Random r = new Random(20261206L);
        regions(dir, r);
        transfers(dir, r);
        search(dir, r);
        bounds(dir, r);
        floatRows(dir, r);
        System.out.println("PMEM_FILE_BACKEND_MODEL_PASS checks=" + checks);
    }

    private static byte[] randomBytes(Random r, int n, int alphabet) {
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) {
            b[i] = (byte) r.nextInt(alphabet);
        }
        return b;
    }

    private static PmemRegion open(Path p, long off, long len, PmemAccess a) throws IOException {
        return PmemSdk.open(p, off, len, a, PmemBackend.FILE);
    }

    private static void regions(Path dir, Random r) throws Exception {
        Path f = dir.resolve("regions.bin");
        byte[] file = randomBytes(r, 3 * WINDOW + 777, 256);
        Files.write(f, file);
        long off = 1234;
        long len = file.length - off - 99;
        try (PmemRegion reg = open(f, off, len, PmemAccess.READ_WRITE)) {
            eq(len, reg.length(), "length");
            eq(off, reg.fileOffset(), "fileOffset");
            eq(PmemAccess.READ_WRITE, reg.access(), "access");
            eq(PmemBackend.FILE, reg.backend(), "backend");
            eq(PmemGranularity.PAGE, reg.persistenceGranularity(), "granularity");
            eq(true, reg.isOpen(), "isOpen");
            for (int t = 0; t < 200; t++) {
                int at = r.nextInt((int) len);
                int n = r.nextInt((int) Math.min(len - at, 3000) + 1);
                byte[] got = new byte[n + 4];
                reg.read(at, got, 2, n);
                eq(Arrays.toString(Arrays.copyOfRange(file, (int) off + at, (int) off + at + n)),
                        Arrays.toString(Arrays.copyOfRange(got, 2, 2 + n)), "read " + at + "+" + n);
                byte[] src = randomBytes(r, n, 256);
                reg.write(at, src, 0, n);
                System.arraycopy(src, 0, file, (int) off + at, n);
            }
            reg.persist(0, len);
            reg.persist(5, 0);
            eq("IndexOutOfBoundsException", outcome(() -> { reg.read(len - 1, new byte[2], 0, 2); return null; }), "read past end");
            eq("IndexOutOfBoundsException", outcome(() -> { reg.read(-1, new byte[1], 0, 1); return null; }), "read negative");
            eq("IndexOutOfBoundsException", outcome(() -> { reg.write(len, new byte[1], 0, 1); return null; }), "write past end");
            eq("IndexOutOfBoundsException", outcome(() -> { reg.read(0, new byte[1], 0, 2); return null; }), "array bounds");
            eq("R:null", outcome(() -> { reg.read(len, new byte[0], 0, 0); return null; }), "empty read at end");
        }
        eq(Arrays.toString(file), Arrays.toString(Files.readAllBytes(f)), "writes reached the file at the region offset");
        PmemRegion closed = open(f, 0, 10, PmemAccess.READ_WRITE);
        closed.close();
        eq(false, closed.isOpen(), "closed");
        eq("IllegalStateException", outcome(() -> { closed.read(0, new byte[1], 0, 1); return null; }), "read closed");
        try (PmemRegion ro = open(f, 0, 100, PmemAccess.READ_ONLY)) {
            eq("IllegalStateException", outcome(() -> { ro.write(0, new byte[1], 0, 1); return null; }), "read-only write");
            eq(PmemAccess.READ_ONLY, ro.access(), "read-only access");
        }
        eq("IllegalArgumentException", outcomeIo(() -> open(f, -1, 10, PmemAccess.READ_ONLY)), "negative offset");
        eq("IllegalArgumentException", outcomeIo(() -> open(f, 0, 0, PmemAccess.READ_ONLY)), "zero length");
        eq("IOException", outcomeIo(() -> open(f, file.length - 5, 6, PmemAccess.READ_ONLY)), "span exceeds file");
        eq("R:ok", outcomeIo(() -> { open(f, file.length - 5, 5, PmemAccess.READ_ONLY).close(); return "ok"; }), "exact tail span");
    }

    private static void transfers(Path dir, Random r) throws Exception {
        Path a = dir.resolve("a.bin");
        Path b = dir.resolve("b.bin");
        int n = 2 * WINDOW + 500;
        byte[] ma = randomBytes(r, n, 4);
        byte[] mb = randomBytes(r, n, 4);
        Files.write(a, ma);
        byte[] padded = new byte[2 * n];
        System.arraycopy(mb, 0, padded, n, n);
        Files.write(b, padded);
        // Region b starts at file offset n, so cross-file copies never look like overlapping file spans (file keys
        // may be unavailable on this platform, which makes potentially overlapping distinct mappings fail closed).
        try (PmemRegion ra = open(a, 0, n, PmemAccess.READ_WRITE); PmemRegion rb = open(b, n, n, PmemAccess.READ_WRITE)) {
            for (int t = 0; t < 60; t++) {
                int len = r.nextInt(4) == 0 ? WINDOW + r.nextInt(WINDOW) : r.nextInt(5000);
                int sa = r.nextInt(n - len + 1);
                int sb = r.nextInt(n - len + 1);
                boolean same = Arrays.equals(ma, sa, sa + len, mb, sb, sb + len);
                eq(same, PmemTransfer.equalRange(ra, sa, rb, sb, len), "equalRange " + sa + "," + sb + "+" + len);
                switch (t % 4) {
                    case 0 -> {
                        PmemTransfer.copy(ra, sa, rb, sb, len);
                        System.arraycopy(ma, sa, mb, sb, len);
                    }
                    case 1 -> {
                        eq(!same, PmemTransfer.copyIfDifferent(ra, sa, rb, sb, len), "copyIfDifferent result");
                        System.arraycopy(ma, sa, mb, sb, len);
                        eq(false, PmemTransfer.copyIfDifferent(ra, sa, rb, sb, len), "copyIfDifferent idempotent");
                    }
                    case 2 -> {
                        int to = r.nextInt(n - len + 1);
                        PmemTransfer.copy(ra, sa, ra, to, len);
                        System.arraycopy(ma, sa, ma, to, len);
                    }
                    default -> {
                        if (len > 0) {
                            mb[sb + len - 1] ^= 1;
                            rb.write(sb + len - 1, mb, sb + len - 1, 1);
                            eq(Arrays.equals(ma, sa, sa + len, mb, sb, sb + len), PmemTransfer.equalRange(ra, sa, rb, sb, len),
                                    "last byte difference detected");
                        }
                    }
                }
                byte[] ca = new byte[n];
                byte[] cb = new byte[n];
                ra.read(0, ca, 0, n);
                rb.read(0, cb, 0, n);
                eq(true, Arrays.equals(ma, ca), "region a model after op " + t);
                eq(true, Arrays.equals(mb, cb), "region b model after op " + t);
            }
            eq("IndexOutOfBoundsException", outcome(() -> PmemTransfer.equalRange(ra, n - 1, rb, 0, 2)), "transfer span");
            eq("R:true", outcome(() -> PmemTransfer.equalRange(ra, 5, rb, 9, 0)), "empty ranges equal");
            try (PmemRegion alias = open(a, 100, 1000, PmemAccess.READ_WRITE)) {
                String rejected = outcome(() -> { PmemTransfer.copy(ra, 0, alias, 0, 200); return null; });
                eq(true, rejected.equals("IllegalArgumentException") || rejected.equals("IllegalStateException"),
                        "overlapping distinct mappings rejected: " + rejected);
                eq("R:null", outcome(() -> { PmemTransfer.copy(alias, 0, ra, 5000, 200); return null; }),
                        "non-overlapping aliases allowed");
                System.arraycopy(ma, 100, ma, 5000, 200);
            }
            try (PmemRegion ro = open(b, 0, n, PmemAccess.READ_ONLY)) {
                eq("IllegalStateException", outcome(() -> { PmemTransfer.copy(ra, 0, ro, 0, 1); return null; }),
                        "copy into read-only");
            }
        }
    }

    private static void search(Path dir, Random r) throws Exception {
        Path f = dir.resolve("search.bin");
        int n = 3 * WINDOW + 4321;
        byte[] data = randomBytes(r, n, 3);
        int[] plant = {WINDOW - 2, WINDOW - 1, 2 * WINDOW - 3, 2 * WINDOW + 17, n - 7};
        byte[] needle = {7, 8, 7, 7, 8, 9, 7};
        for (int p : plant) {
            for (int i = 0; i < needle.length && p + i < n; i++) {
                data[p + i] = needle[i];
            }
        }
        Files.write(f, data);
        try (PmemRegion reg = open(f, 0, n, PmemAccess.READ_ONLY)) {
            for (int t = 0; t < 300; t++) {
                int start = r.nextInt(n + 1);
                int count = r.nextInt(n - start + 1);
                byte[] pat;
                int kind = t % 5;
                if (kind == 0) {
                    pat = new byte[] {(byte) (7 + r.nextInt(3))};
                } else if (kind == 1) {
                    pat = new byte[] {needle[r.nextInt(3)], needle[1 + r.nextInt(3)]};
                } else if (kind == 2) {
                    int from = r.nextInt(needle.length - 2);
                    pat = Arrays.copyOfRange(needle, from, from + 3 + r.nextInt(needle.length - from - 2));
                } else if (kind == 3) {
                    int at = r.nextInt(n - 40);
                    pat = Arrays.copyOfRange(data, at, at + 3 + r.nextInt(30));
                } else {
                    pat = r.nextInt(5) == 0 ? new byte[0] : randomBytes(r, 1 + r.nextInt(4), 3);
                }
                eq(naive(data, start, count, pat), PmemSearch.indexOf(reg, start, count, pat),
                        "indexOf start=" + start + " count=" + count + " pat=" + Arrays.toString(pat));
            }
            for (int p : plant) {
                int s = Math.max(0, p - 5);
                eq(naive(data, s, n - s, needle), PmemSearch.indexOf(reg, s, n - s, needle), "planted " + p);
            }
            eq("IndexOutOfBoundsException", outcome(() -> PmemSearch.indexOf(reg, n, 1, new byte[1])), "search span");
            eq("IllegalArgumentException", outcome(() -> PmemSearch.indexOf(reg, 0, n,
                    new byte[PmemSearch.MAX_PATTERN_BYTES + 1])), "pattern too long");
            eq("R:" + n, outcome(() -> PmemSearch.indexOf(reg, n, 0, new byte[0])), "empty pattern at end");
        }
    }

    private static long naive(byte[] d, int start, int count, byte[] p) {
        if (p.length == 0) {
            return start;
        }
        for (int i = start; i + p.length <= start + count; i++) {
            if (Arrays.equals(d, i, i + p.length, p, 0, p.length)) {
                return i;
            }
        }
        return -1;
    }

    private static void bounds(Path dir, Random r) throws Exception {
        Path f = dir.resolve("longs.bin");
        int elements = 3000;
        long[] v = new long[elements];
        for (int i = 0; i < elements; i++) {
            v[i] = r.nextInt(2000) - 1000 + (i < 3 ? Long.MIN_VALUE + i : 0);
        }
        v[elements - 1] = Long.MAX_VALUE;
        Arrays.sort(v);
        int pad = 3;
        ByteBuffer bb = ByteBuffer.allocate(pad + elements * 8 + 5).order(ByteOrder.LITTLE_ENDIAN);
        bb.position(pad);
        for (long x : v) {
            bb.putLong(x);
        }
        Files.write(f, bb.array());
        try (PmemRegion reg = open(f, 1, bb.capacity() - 1, PmemAccess.READ_ONLY)) {
            long base = pad - 1;
            for (int t = 0; t < 400; t++) {
                long key = t % 50 == 0 ? (t % 100 == 0 ? Long.MIN_VALUE : Long.MAX_VALUE) : r.nextInt(2200) - 1100;
                int from = r.nextInt(elements);
                int cnt = r.nextInt(elements - from + 1);
                long lo = 0;
                while (lo < cnt && v[from + (int) lo] < key) {
                    lo++;
                }
                long hi = 0;
                while (hi < cnt && v[from + (int) hi] <= key) {
                    hi++;
                }
                eq(lo, PmemSearch.lowerBoundLongLE(reg, base + from * 8L, cnt, key), "lowerBound key=" + key);
                eq(hi, PmemSearch.upperBoundLongLE(reg, base + from * 8L, cnt, key), "upperBound key=" + key);
            }
            eq("IndexOutOfBoundsException", outcome(() -> PmemSearch.lowerBoundLongLE(reg, base, -1, 0)), "negative count");
            eq("IndexOutOfBoundsException", outcome(() -> PmemSearch.lowerBoundLongLE(reg, base + 8, elements, 0)),
                    "bound span");
        }
    }

    private static void floatRows(Path dir, Random r) throws Exception {
        Path f = dir.resolve("floats.bin");
        int rows = 7;
        int cols = 20_000;
        int off = 12;
        float[][] m = new float[rows][cols];
        ByteBuffer bb = ByteBuffer.allocate(off + rows * cols * 4 + 8).order(ByteOrder.LITTLE_ENDIAN);
        bb.position(off);
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                m[i][j] = r.nextInt(1000) / 7f - (i * 3 + j % 5);
                bb.putFloat(m[i][j]);
            }
        }
        Files.write(f, bb.array());
        try (PmemRegion reg = open(f, 0, bb.capacity(), PmemAccess.READ_ONLY)) {
            PmemFloatRows t = new PmemFloatRows(reg, off, rows, cols);
            eq((long) rows, t.rowCount(), "rowCount");
            eq(cols, t.columns(), "columns");
            for (int i = 0; i < rows; i++) {
                float[] got = new float[cols + 3];
                t.read(i, got, 3);
                eq(true, Arrays.equals(m[i], 0, cols, got, 3, cols + 3), "read row " + i);
            }
            long[] ids = {6, 0, 3, 3, 5};
            float[] g = new float[ids.length * cols + 1];
            t.gather(ids, 1, 3, g, 1);
            for (int k = 0; k < 3; k++) {
                eq(true, Arrays.equals(m[(int) ids[1 + k]], 0, cols, g, 1 + k * cols, 1 + (k + 1) * cols), "gather " + k);
            }
            eq(0f, g[0], "gather prefix untouched");
            eq("IndexOutOfBoundsException", outcome(() -> { t.read(rows, new float[cols], 0); return null; }), "row oob");
            eq("IndexOutOfBoundsException", outcome(() -> { t.read(0, new float[cols], 1); return null; }), "target oob");
            float[] untouched = new float[cols];
            eq("IndexOutOfBoundsException", outcome(() -> { t.gather(new long[] {0, 9}, 0, 2, new float[2 * cols], 0); return null; }),
                    "gather bad id");
            eq("IllegalArgumentException", outcome(() -> new PmemFloatRows(reg, off, rows, 0)), "zero columns");
            eq("IndexOutOfBoundsException", outcome(() -> new PmemFloatRows(reg, off, rows + 1, cols)), "table too big");
            eq("R:0", outcome(() -> new PmemFloatRows(reg, off, 0, cols).rowCount()), "zero rows");
            eq(0f, untouched[0], "untouched");
        }
    }

    interface IoSupplier<T> {
        T get() throws IOException;
    }

    private static String outcomeIo(IoSupplier<?> s) {
        try {
            Object o = s.get();
            if (o instanceof PmemRegion reg) {
                reg.close();
                return "R:region";
            }
            return "R:" + o;
        } catch (IOException e) {
            return "IOException";
        } catch (RuntimeException e) {
            return e.getClass().getSimpleName();
        }
    }

    private static String outcome(Supplier<?> s) {
        try {
            return "R:" + s.get();
        } catch (RuntimeException e) {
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
