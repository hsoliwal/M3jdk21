// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Native allocation of occurrence arrays gives detached, zeroed arrays of every type
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexedOccurrenceArrayNativeTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.IndexedOccurrenceArrayNativeTest
 */

package jdk.m3.collections;

import jdk.m3.arrays.ArrayNative;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Each test exercises an independently owned, required-native array allocator.
 * The library is never mocked and missing native configuration fails closed.
 */
final class IndexedOccurrenceArrayNativeTest {
    private static void requireConfiguredNativeProvider() {
        String configured = System.getProperty("m3.arrays.native.path");
        if (configured == null && imageLibraryLoads()) {
            return; // the real library of the JDK image (lib/libm3_arrays.so) is loaded
        }
        assertNotNull(configured, "real m3-arrays JNI library path required");
        assertTrue(!configured.isBlank(), "blank JNI provider");
        assertTrue(Files.isRegularFile(Path.of(configured)), "native binary must exist");
    }

    /** Whether ArrayNative.loadRequired() loads the library of the JDK image without a path. */
    private static boolean imageLibraryLoads() {
        try {
            ArrayNative.loadRequired();
            return true;
        } catch (UnsatisfiedLinkError absent) {
            return false;
        }
    }

    @Test
    void objectAllocationIsNativeAndDetached() {
        requireConfiguredNativeProvider();
        Object[] first = ArrayNative.allocateObjectsRequired(7);
        assertArrayEquals(new Object[7], first);
        assertNotSame(first, ArrayNative.allocateObjectsRequired(7));
        assertTrue(ArrayNative.isLoaded(), "required JNI owner was not loaded");
        assertThrows(NegativeArraySizeException.class,
                () -> ArrayNative.allocateObjectsRequired(-1));
    }

    @Test
    void byteAllocationIsNativeAndZeroInitialized() {
        requireConfiguredNativeProvider();
        byte[] first = ArrayNative.allocateBytesRequired(9);
        assertArrayEquals(new byte[9], first);
        assertNotSame(first, ArrayNative.allocateBytesRequired(9));
        assertTrue(ArrayNative.isLoaded(), "required JNI owner was not loaded");
    }

    @Test
    void intAllocationIsNativeAndZeroInitialized() {
        requireConfiguredNativeProvider();
        int[] first = ArrayNative.allocateIntsRequired(11);
        assertArrayEquals(new int[11], first);
        assertNotSame(first, ArrayNative.allocateIntsRequired(11));
        assertTrue(ArrayNative.isLoaded(), "required JNI owner was not loaded");
    }

    @Test
    void longAllocationIsNativeAndZeroInitialized() {
        requireConfiguredNativeProvider();
        long[] first = ArrayNative.allocateLongsRequired(13);
        assertArrayEquals(new long[13], first);
        assertNotSame(first, ArrayNative.allocateLongsRequired(13));
        assertTrue(ArrayNative.isLoaded(), "required JNI owner was not loaded");
    }
}
