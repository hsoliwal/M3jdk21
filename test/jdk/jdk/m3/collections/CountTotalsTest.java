/* SPDX-License-Identifier: Apache-2.0
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors */

/*
 * @test
 * @summary Bag totals agree with materialized algebra and a frequency oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          CountTotalsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.CountTotalsTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.*;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.CountLanes;
import jdk.internal.m3.collections.CountTotals;

//FLLDCIM: MRL - fold-close audit leaf L0107: ADD from PR #1084 head 6b16a20dcedf blob 67d23af6cc9c, ancestry-only landing b42ab7605b86 (tree == first parent); recipe m3/collections/qualification/foldaudit-collections-20261107/apply.py v1
//FLLDCIM: MRL - MAPPED: the origin counts/ module has no pom on master; the file joins the real module tree
final class CountTotalsTest {
    //FLLDCIM: MRL - the origin refused to run without the count library; on master the Java path runs always, the native path when the property names the library, and -Dm3.test.native.required=true restores the refusal
    private static boolean nativeLoaded;
    @BeforeAll static void loadRealNativeLibrary() {
        String library = System.getProperty("m3.totals.native");
        if (library == null && Boolean.getBoolean("m3.test.native.required")) fail("native verification is required, never skipped");
        nativeLoaded = library != null;
        if (nativeLoaded) {
            String countedLibrary = System.getProperty("m3.counted.native");
            assertNotNull(countedLibrary, "CountTotalsTest requires the real m3.counted.native library");
            System.load(countedLibrary);
            System.load(library);
        }
    }
    @Test void bagTotalsMatchMaterializedAlgebraAndIndependentFrequencyOracle() {
        for (int seed = 0; seed < 32; seed++) {
            Random r = new Random(seed);
            LongBag a = new LongBag(), b = new LongBag();
            Map<Long, Long> x = new HashMap<>(), y = new HashMap<>();
            for (int i = 0; i < 300; i++) {
                long key = i % 31 == 0 ? Long.MIN_VALUE : i % 37 == 0 ? Long.MAX_VALUE : r.nextInt(64);
                long n = r.nextInt(1000);
                LongBag bag = (i & 1) == 0 ? a : b;
                Map<Long, Long> ref = (i & 1) == 0 ? x : y;
                bag.setCount(key, n);
                if (n == 0) ref.remove(key); else ref.put(key, n);
                if (i % 10 == 0) checkBags(a, b, x, y);
            }
            checkBags(a, b, x, y);
        }
    }
    private static void checkBags(LongBag a, LongBag b, Map<Long, Long> x, Map<Long, Long> y) {
        long overlap = 0;
        for (var e : x.entrySet()) overlap += Math.min(e.getValue(), y.getOrDefault(e.getKey(), 0L));
        long ax = x.values().stream().mapToLong(Long::longValue).sum();
        long by = y.values().stream().mapToLong(Long::longValue).sum();
        assertEquals(overlap, CountTotals.intersection(a, b));
        assertEquals(ax - overlap + by, CountTotals.union(a, b));
        assertEquals(ax + by, CountTotals.sum(a, b));
        assertEquals(ax - overlap, CountTotals.difference(a, b));
        assertEquals(a.intersection(b).totalCount(), CountTotals.intersection(a, b));
        assertEquals(a.union(b).totalCount(), CountTotals.union(a, b));
        assertEquals(a.sum(b).totalCount(), CountTotals.sum(a, b));
        assertEquals(a.difference(b).totalCount(), CountTotals.difference(a, b));
        assertEquals(ax, a.totalCount()); assertEquals(by, b.totalCount());
        x.forEach((k, n) -> assertEquals(n.longValue(), a.count(k)));
        y.forEach((k, n) -> assertEquals(n.longValue(), b.count(k)));
    }
    @Test void bagSelfEmptyAndSparseCapacityCases() {
        LongBag sparse = new LongBag(100_000), small = new LongBag();
        sparse.add(7, 10); small.add(7, 4); small.add(9, 2);
        assertEquals(4, CountTotals.intersection(sparse, small));
        assertEquals(4, CountTotals.intersection(small, sparse));
        assertEquals(12, CountTotals.union(sparse, small));
        assertEquals(6, CountTotals.difference(sparse, small));
        assertEquals(2, CountTotals.difference(small, sparse));
        assertEquals(10, CountTotals.intersection(sparse, sparse));
        assertEquals(0, CountTotals.difference(sparse, sparse));
        small.clear(); assertEquals(10, CountTotals.union(sparse, small));
        assertEquals(0, CountTotals.intersection(sparse, small));
        sparse.trimToSize(); assertEquals(10, CountTotals.sum(sparse, small));
    }
    @Test void overlapIsSubtractedBeforeUnionOverflowCheck() {
        LongBag a = new LongBag(), b = new LongBag();
        a.add(Long.MIN_VALUE, Long.MAX_VALUE); b.add(Long.MIN_VALUE, Long.MAX_VALUE);
        assertEquals(Long.MAX_VALUE, CountTotals.union(a, b));
        assertEquals(Long.MAX_VALUE, CountTotals.intersection(a, b));
        assertEquals(0, CountTotals.difference(a, b));
        assertThrows(ArithmeticException.class, () -> CountTotals.sum(a, b));
        b.clear(); b.add(Long.MAX_VALUE, 1L);
        assertThrows(ArithmeticException.class, () -> CountTotals.union(a, b));
        assertEquals(0, CountTotals.intersection(a, b));
        assertEquals(Long.MAX_VALUE, CountTotals.difference(a, b));
        assertEquals(Long.MAX_VALUE, a.totalCount()); assertEquals(1, b.totalCount());
    }
    @Test void bagNullsRejectedEvenWhenOtherInputIsEmpty() {
        LongBag empty = new LongBag();
        assertThrows(NullPointerException.class, () -> CountTotals.sum(null, empty));
        assertThrows(NullPointerException.class, () -> CountTotals.sum(empty, null));
        assertThrows(NullPointerException.class, () -> CountTotals.intersection(null, empty));
        assertThrows(NullPointerException.class, () -> CountTotals.intersection(empty, null));
        assertThrows(NullPointerException.class, () -> CountTotals.union(null, empty));
        assertThrows(NullPointerException.class, () -> CountTotals.union(empty, null));
        assertThrows(NullPointerException.class, () -> CountTotals.difference(null, empty));
        assertThrows(NullPointerException.class, () -> CountTotals.difference(empty, null));
    }
    @Test void alignedLanesMatchBigIntegerAndExistingJavaAndJni() {
        Random r = new Random(0x4d33544f54414cL);
        for (int length : new int[]{0, 1, 2, 31, 1023, 1024, 1025, 2049, 4097}) {
            for (int seed = 0; seed < 12; seed++) {
                long[] a = new long[length + 7], b = new long[length + 9];
                for (int i = 0; i < a.length; i++) a[i] = r.nextInt(100_000);
                for (int i = 0; i < b.length; i++) b[i] = r.nextInt(100_000);
                for (int op = 0; op <= 3; op++) checkLanes(a, 3, b, 4, length, op);
            }
        }
    }
    private static void checkLanes(long[] a, int ao, long[] b, int bo, int length, int op) {
        long[] beforeA = a.clone(), beforeB = b.clone();
        BigInteger total = BigInteger.ZERO;
        for (int i = 0; i < length; i++) {
            BigInteger x = BigInteger.valueOf(a[ao + i]), y = BigInteger.valueOf(b[bo + i]);
            total = total.add(switch (op) {
                case 0 -> x.add(y); case 1 -> x.max(y); case 2 -> x.min(y);
                default -> x.subtract(y).max(BigInteger.ZERO);
            });
        }
        long expected = total.longValueExact();
        assertEquals(expected, CountTotals.combine(a, ao, b, bo, length, op));
        if (nativeLoaded) assertEquals(expected, CountTotals.combineNative(a, ao, b, bo, length, op));
        assertEquals(expected, Arrays.stream(CountLanes.combine(a, ao, b, bo, length, op)).sum());
        if (nativeLoaded) assertEquals(expected, Arrays.stream(CountLanes.combineNative(a, ao, b, bo, length, op)).sum());
        assertArrayEquals(beforeA, a); assertArrayEquals(beforeB, b);
    }
    @Test void aliasesEmptySlicesAndValuesOutsideSlices() {
        long[] a = {-1, 1, 3, 2, 6, -1};
        for (int op = 0; op < 4; op++) {
            checkLanes(a, 1, a, 2, 3, op);
            checkLanes(a, a.length, a, a.length, 0, op);
            checkLanes(a, 0, a, 0, 0, op);
        }
    }
    @Test void laneBoundsNullsAndOperationsHaveExistingExceptionParity() {
        long[] a = {1, 2};
        fails(NullPointerException.class, null, -1, a, 0, 99, -1);
        fails(NullPointerException.class, a, -1, null, 0, 99, -1);
        for (int[] bounds : new int[][]{{-1,0,1},{0,-1,1},{0,0,-1},{1,0,2},{0,1,2},
                {Integer.MAX_VALUE,0,1},{0,Integer.MAX_VALUE,1},{0,0,Integer.MAX_VALUE},
                {Integer.MIN_VALUE,0,1},{3,0,0}}) {
            fails(IndexOutOfBoundsException.class, a, bounds[0], a, bounds[1], bounds[2], -1);
        }
        fails(IllegalArgumentException.class, a, 0, a, 0, 0, -1);
        fails(IllegalArgumentException.class, a, 0, a, 0, 0, 4);
    }
    @Test void laneIndividualAndAggregateOverflow() {
        fails(ArithmeticException.class, new long[]{Long.MAX_VALUE},0,new long[]{1},0,1,0);
        fails(ArithmeticException.class, new long[]{Long.MAX_VALUE,1},0,new long[]{0,0},0,2,0);
        for (int op=1; op<4; op++) {
            long[] right = op==2 ? new long[]{Long.MAX_VALUE,1} : new long[]{0,0};
            fails(ArithmeticException.class,new long[]{Long.MAX_VALUE,1},0,right,0,2,op);
        }
        for (int op=0; op<4; op++) checkLanes(new long[]{Long.MAX_VALUE},0,new long[]{0},0,1,op);
    }
    @Test void lateChunkFailuresNeverModifyInputs() {
        for (int op=0; op<4; op++) {
            long[] a = new long[2051], b = new long[2051];
            a[2048] = -1;
            fails(IllegalArgumentException.class,a,0,b,0,a.length,op);
            a[2048] = Long.MAX_VALUE; a[2049] = 1;
            if (op==2) { b[2048]=Long.MAX_VALUE; b[2049]=1; }
            fails(ArithmeticException.class,a,0,b,0,a.length,op);
        }
    }
    @Test void perLaneValidationOrderIsNotReorderedByReduction() {
        fails(ArithmeticException.class,new long[]{Long.MAX_VALUE,-1},0,new long[]{1,0},0,2,0);
        fails(IllegalArgumentException.class,new long[]{-1,Long.MAX_VALUE},0,new long[]{0,1},0,2,0);
        fails(IllegalArgumentException.class,new long[]{Long.MAX_VALUE},0,new long[]{-1},0,1,0);
    }
    private static void fails(Class<? extends Throwable> type,long[] a,int ao,long[] b,int bo,int len,int op) {
        long[] ac=a==null?null:a.clone(), bc=b==null?null:b.clone();
        assertThrows(type, () -> CountLanes.combine(a,ao,b,bo,len,op));
        if (nativeLoaded) assertThrows(type, () -> CountLanes.combineNative(a,ao,b,bo,len,op));
        assertThrows(type, () -> CountTotals.combine(a,ao,b,bo,len,op));
        if (nativeLoaded) assertThrows(type, () -> CountTotals.combineNative(a,ao,b,bo,len,op));
        assertArrayEquals(ac,a); assertArrayEquals(bc,b);
    }
}
