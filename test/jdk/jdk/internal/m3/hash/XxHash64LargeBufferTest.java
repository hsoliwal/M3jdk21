/*
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others
 */

/*
 * @test
 * @summary The streaming xxHash64 takes a buffer of almost 2^31 bytes when it already holds some
 * @modules java.base/jdk.internal.m3.hash
 * @enablePreview
 * @run main XxHash64LargeBufferTest
 */

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import jdk.internal.m3.hash.XxHash64Streaming;

public final class XxHash64LargeBufferTest {
    private XxHash64LargeBufferTest() { }

    public static void main(String[] args) {
        for (int held : new int[] {0, 9, 16, 31}) {
            XxHash64Streaming hash = new XxHash64Streaming(0);
            hash.update(ByteBuffer.allocate(held));
            ByteBuffer input = closedBuffer();
            try {
                hash.update(input);
                throw new AssertionError("read from a closed arena");
            } catch (IllegalStateException expected) {
                // The first read of the input, which is after the arithmetic on the two lengths.
                // Reading all of it would need 2 GB.
            }
        }
    }

    /** The largest buffer that a segment gives; its memory cannot be read any more. */
    private static ByteBuffer closedBuffer() {
        try (Arena arena = Arena.ofConfined()) {
            return arena.allocate(8).reinterpret(Integer.MAX_VALUE - 8, arena, null).asByteBuffer();
        }
    }
}
