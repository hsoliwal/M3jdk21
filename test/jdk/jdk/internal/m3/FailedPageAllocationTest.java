/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary An entry that finds no memory for its page leaves the stores as they were
 * @requires vm.gc.G1
 * @modules java.base/jdk.internal.m3
 *          java.base/jdk.internal.m3.intern
 * @run main/othervm -XX:+UseG1GC -Xmx64m FailedPageAllocationTest
 */

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import jdk.internal.m3.ByteSlices;
import jdk.internal.m3.intern.InternSpace;

public final class FailedPageAllocationTest {
    private static final int MEGABYTE = 1 << 20;

    private FailedPageAllocationTest() { }

    public static void main(String[] args) throws IOException {
        byteSlices();
        internedBytes();
        internedTuple();
    }

    private static void byteSlices() {
        var pool = new ByteSlices();
        long first = pool.intern(new byte[] {1});
        byte[] large = new byte[40 * MEGABYTE];
        expectNoMemory(() -> pool.intern(large));
        byte[] next = {2, 3};
        check(Arrays.equals(next, pool.copyBytes(pool.intern(next))), "second entry");
        check(pool.intern(new byte[] {1}) == first, "first entry");
        check(pool.atomCount() == 2, "number of entries " + pool.atomCount());
    }

    private static void internedBytes() throws IOException {
        var space = new InternSpace();
        space.atoms().intern(new byte[0]);
        noMemoryForBytes(space);
        check(space.atoms().size() == 1, "entries " + space.atoms().size());
        check(space.atoms().storedBytes() == 0, "bytes " + space.atoms().storedBytes());
        long next = space.atoms().intern(new byte[] {4, 5});
        check(Arrays.equals(new byte[] {4, 5}, copy(space).atoms().copy(next)), "bytes of a copy");
    }

    private static void internedTuple() throws IOException {
        var space = new InternSpace();
        space.shapes().intern(0);
        noMemoryForTuple(space);
        check(space.shapes().size() == 1, "tuples " + space.shapes().size());
        long next = space.shapes().intern(7, 8, 9);
        check(Arrays.equals(new long[] {8, 9}, copy(space).shapes().members(next)), "copied tuple");
    }

    private static void noMemoryForBytes(InternSpace space) {
        byte[] large = new byte[24 * MEGABYTE];
        expectNoMemory(() -> space.atoms().intern(large));
    }

    private static void noMemoryForTuple(InternSpace space) {
        long[] large = new long[24 * MEGABYTE / Long.BYTES];
        expectNoMemory(() -> space.shapes().intern(7, large));
    }

    private static void expectNoMemory(Runnable action) {
        try {
            action.run();
        } catch (OutOfMemoryError expected) {
            return;
        }
        throw new AssertionError("the heap is too large for this test");
    }

    private static InternSpace copy(InternSpace space) throws IOException {
        space.freeze();
        var bytes = new ByteArrayOutputStream();
        space.writeTo(new DataOutputStream(bytes));
        return InternSpace.readFrom(
                new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}
