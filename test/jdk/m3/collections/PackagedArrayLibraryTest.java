// SPDX-License-Identifier: Apache-2.0
/*
 * @test
 * @summary The array library in the JDK image loads without a system property
 * @modules jdk.m3.collections
 * @run main/othervm -Xcheck:jni PackagedArrayLibraryTest
 */

import java.util.Arrays;
import jdk.m3.arrays.ArrayNative;
import jdk.m3.arrays.IntLaneAlgorithms;
import jdk.m3.arrays.LongCoordinateIndex;
import jdk.m3.arrays.SortedIntMultisets;
import jdk.m3.arrays.SparseLongIntArray;
import jdk.m3.arrays.packed.AdaptivePackedIntNative;
import jdk.m3.arrays.packed.IntCodebookNative;
import jdk.m3.collections.M3LinkedHashMap;

public class PackagedArrayLibraryTest {

    public static void main(String[] args) {
        check(System.getProperty("m3.arrays.native.path") == null, "path property is set");
        check(!ArrayNative.isLoaded(), "nothing has asked for the library yet");

        // The linked map allocates its lanes through the library.
        M3LinkedHashMap<String, Integer> map = new M3LinkedHashMap<>();
        for (int i = 0; i < 100; i++) map.put("k" + i, i);
        check(map.size() == 100 && map.get("k42") == 42, "linked map");
        check(ArrayNative.isLoaded(), "the map loaded the library");

        // One call into each class that binds to it.
        check(ArrayNative.allocateLongsRequired(3).length == 3, "allocation");
        check(ArrayNative.compareUtf16(new char[] {'a'}, 0, new char[] {'c'}, 0, 1) == -2,
                "compare");
        check(ArrayNative.decodeZigZag64Required(
                ArrayNative.encodeZigZag64Required(new long[] {-5}))[0] == -5, "codec");
        int[] lane = {1, 3, 3, 7};
        check(IntLaneAlgorithms.lowerBoundRequired(lane, 0, 4, 3) == 1, "lower bound");
        check(Arrays.equals(new int[] {1, 2, 3, 3, 7}, SortedIntMultisets.applyRequiredNative(
                lane, new int[] {2, 3}, SortedIntMultisets.Operation.UNION_MAX)), "multiset union");
        SparseLongIntArray sparse = new SparseLongIntArray(10_000);
        sparse.set(9_999, 4);
        check(sparse.verifyNonZeroCountRequiredNative() == 1, "sparse count");
        LongCoordinateIndex index = LongCoordinateIndex.fromSparse(sparse);
        check(index.lowerBoundsRequiredNative(new long[] {0})[0] == 0, "coordinate search");
        int[] values = {10, 11, 13};
        byte[] packed = AdaptivePackedIntNative.encodeRequired(values, 10, 2);
        check(Arrays.equals(values, AdaptivePackedIntNative.decodeRequired(packed, 3, 10, 2)),
                "adaptive packing");
        check(Arrays.equals(new int[] {6, 5}, IntCodebookNative.decodeRequired(
                new byte[] {1}, new int[] {5, 6}, 2, 1)), "codebook");
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
