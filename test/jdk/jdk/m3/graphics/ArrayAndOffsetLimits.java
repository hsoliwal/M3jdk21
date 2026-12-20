/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Hitesh Soliwal and contributors
 */

/*
 * @test
 * @summary Pixel offsets, row bytes and pixel buffer sizes past Integer.MAX_VALUE are computed in
 *          long, and arrays of four values a point whose length has no int value are refused
 *          with an OutOfMemoryError before the length wraps
 * @modules jdk.m3.graphics/jdk.m3.graphics:+open
 * @run main/othervm -Dm3.graphics.staticLoad=false ArrayAndOffsetLimits
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;

import jdk.m3.graphics.M3Color4f;
import jdk.m3.graphics.M3ColorAlphaType;
import jdk.m3.graphics.M3ColorType;
import jdk.m3.graphics.M3ImageInfo;

public class ArrayAndOffsetLimits {
    private static final String REFUSAL = "Required array length too large";
    private static final String[] QUAD_OWNERS = {
        "jdk.m3.graphics.M3Color4f",
        "jdk.m3.graphics.M3Region",
        "jdk.m3.graphics.M3TextBlob",
        "jdk.m3.graphics.M3TextBlobBuilder",
    };

    private static int checks;
    private static int failed;

    public static void main(String[] args) {
        run("offsets", ArrayAndOffsetLimits::offsets);
        run("row bytes", ArrayAndOffsetLimits::rowBytes);
        for (String owner : QUAD_OWNERS) {
            run(owner + ".checkQuads", () -> quads(owner));
        }
        run("flattenArray", ArrayAndOffsetLimits::flatten);
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("ArrayAndOffsetLimits PASS checks=" + checks);
    }

    private static void offsets() {
        same("RGBA_F32.computeOffset(200000000, 0, 0)",
                M3ColorType.RGBA_F32.computeOffset(200_000_000, 0, 0), 3_200_000_000L);
        same("RGBA_8888.computeOffset(MAX, 2, 1000)",
                M3ColorType.RGBA_8888.computeOffset(Integer.MAX_VALUE, 2, 1000),
                2000L + 4L * Integer.MAX_VALUE);
        same("RGB_565.computeOffset(1500000000, 1, 10)",
                M3ColorType.RGB_565.computeOffset(1_500_000_000, 1, 10), 3_000_000_010L);
        same("RGBA_8888.computeOffset(3, 2, 100)",
                M3ColorType.RGBA_8888.computeOffset(3, 2, 100), 212L);
        same("ALPHA_8.computeOffset(7, 3, 9)", M3ColorType.ALPHA_8.computeOffset(7, 3, 9), 34L);
        same("UNKNOWN.computeOffset(MAX, MAX, MAX)",
                M3ColorType.UNKNOWN.computeOffset(Integer.MAX_VALUE, Integer.MAX_VALUE,
                        Integer.MAX_VALUE), 0L);
        M3ImageInfo wide = new M3ImageInfo(600_000_000, 1, M3ColorType.RGBA_8888,
                M3ColorAlphaType.PREMUL);
        same("wide computeOffset(599999999, 0, 0)", wide.computeOffset(599_999_999, 0, 0),
                2_399_999_996L);
    }

    private static void rowBytes() {
        M3ImageInfo wide = new M3ImageInfo(600_000_000, 1, M3ColorType.RGBA_8888,
                M3ColorAlphaType.PREMUL);
        same("wide getMinRowBytes()", wide.getMinRowBytes(), 2_400_000_000L);
        same("wide computeMinByteSize()", wide.computeMinByteSize(), 2_400_000_000L);
        same("wide computeByteSize(2400000000)", wide.computeByteSize(2_400_000_000L),
                2_400_000_000L);
        same("wide isRowBytesValid(0)", wide.isRowBytesValid(0), false);
        same("wide isRowBytesValid(2399999996)", wide.isRowBytesValid(2_399_999_996L), false);
        same("wide isRowBytesValid(2400000000)", wide.isRowBytesValid(2_400_000_000L), true);
        M3ImageInfo tall = new M3ImageInfo(600_000_000, 3, M3ColorType.RGBA_F32,
                M3ColorAlphaType.UNPREMUL);
        same("tall getMinRowBytes()", tall.getMinRowBytes(), 9_600_000_000L);
        same("tall computeMinByteSize()", tall.computeMinByteSize(), 28_800_000_000L);
        M3ImageInfo small = new M3ImageInfo(10, 3, M3ColorType.RGBA_8888,
                M3ColorAlphaType.PREMUL);
        same("small getMinRowBytes()", small.getMinRowBytes(), 40L);
        same("small computeByteSize(48)", small.computeByteSize(48), 136L);
        same("small isRowBytesValid(44)", small.isRowBytesValid(44), true);
        same("small isRowBytesValid(42)", small.isRowBytesValid(42), false);
        M3ImageInfo empty = new M3ImageInfo(600_000_000, 0, M3ColorType.RGBA_8888,
                M3ColorAlphaType.PREMUL);
        same("no rows computeByteSize(2400000000)", empty.computeByteSize(2_400_000_000L), 0L);
    }

    /** checkQuads takes counts up to Integer.MAX_VALUE / 4 and refuses the rest. */
    private static void quads(String owner) throws Exception {
        Method check = Class.forName(owner).getDeclaredMethod("checkQuads", int.class);
        check.setAccessible(true);
        for (int count : new int[] {0, 1, 1 << 20, Integer.MAX_VALUE / 4}) {
            checks++;
            try {
                check.invoke(null, count);
            } catch (InvocationTargetException e) {
                failed++;
                System.out.println("failed: " + owner + ".checkQuads(" + count + "): "
                        + e.getCause());
            }
        }
        for (int count : new int[] {Integer.MAX_VALUE / 4 + 1, 1 << 29, 1 << 30,
                Integer.MAX_VALUE}) {
            checks++;
            try {
                check.invoke(null, count);
                failed++;
                System.out.println("failed: " + owner + ".checkQuads(" + count + ") returned");
            } catch (InvocationTargetException e) {
                Throwable t = e.getCause();
                if (!(t instanceof OutOfMemoryError) || !REFUSAL.equals(t.getMessage())) {
                    failed++;
                    System.out.println("failed: " + owner + ".checkQuads(" + count + "): " + t);
                }
            }
        }
    }

    private static void flatten() {
        M3Color4f[] colors = {new M3Color4f(0.1f, 0.2f, 0.3f, 0.4f),
                new M3Color4f(0.5f, 0.6f, 0.7f, 0.8f)};
        float[] flat = M3Color4f.flattenArray(colors);
        float[] want = {0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f};
        same("flattenArray of two colours", Arrays.toString(flat), Arrays.toString(want));
        same("flattenArray of none", M3Color4f.flattenArray(new M3Color4f[0]).length, 0);
    }

    private interface Group {
        void run() throws Exception;
    }

    private static void run(String group, Group action) {
        try {
            action.run();
        } catch (Throwable t) {
            checks++;
            failed++;
            System.out.println("failed: " + group + ": " + t);
        }
    }

    private static void same(String what, Object actual, Object expected) {
        checks++;
        if (!expected.equals(actual)) {
            failed++;
            System.out.println("failed: " + what + ": expected " + expected + " but was " + actual);
        }
    }
}
