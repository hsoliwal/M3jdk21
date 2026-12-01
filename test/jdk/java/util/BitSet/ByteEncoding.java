/* SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Verify little-endian BitSet byte encoding and input buffer state
 * @run main ByteEncoding
 */

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Random;

public class ByteEncoding {
    public static void main(String[] args) {
        Random random = new Random(0x21b175e7L);
        for (int length = 0; length <= 32; length++) {
            byte[] value = new byte[length];
            random.nextBytes(value);
            for (int bit = 0; bit < Byte.SIZE; bit++) {
                if (length > 0) {
                    value[length - 1] = (byte) (1 << bit);
                }
                check(value);
                check(Arrays.copyOf(value, length + 1 + bit));
            }
        }

        check(new byte[4097]);
        byte[] sparse = new byte[8193];
        sparse[0] = 5;
        sparse[4096] = (byte) 0x81;
        check(sparse);
        byte[] dense = new byte[8193];
        Arrays.fill(dense, (byte) 0xff);
        check(dense);
        random.nextBytes(dense);
        check(dense);
    }

    private static void check(byte[] value) {
        BitSet expected = new BitSet();
        for (int i = 0; i < value.length; i++) {
            for (int bit = 0; bit < Byte.SIZE; bit++) {
                if ((value[i] & (1 << bit)) != 0) {
                    expected.set(i * Byte.SIZE + bit);
                }
            }
        }
        int length = value.length;
        while (length > 0 && value[length - 1] == 0) {
            length--;
        }
        byte[] canonical = Arrays.copyOf(value, length);
        byte[] first = expected.toByteArray();
        byte[] second = expected.toByteArray();
        if (!Arrays.equals(first, canonical) || !Arrays.equals(second, canonical)) {
            throw new AssertionError("Incorrect encoding for " + value.length + " input bytes");
        }
        if (first.length != 0) {
            first[0] ^= -1;
            if (!Arrays.equals(second, canonical) || !Arrays.equals(expected.toByteArray(), canonical)) {
                throw new AssertionError("Export exposed shared storage");
            }
        }

        byte[] input = value.clone();
        BitSet decoded = BitSet.valueOf(input);
        if (!Arrays.equals(input, value)) {
            throw new AssertionError("Modified input array");
        }
        if (input.length != 0) {
            input[0] ^= -1;
        }
        if (!decoded.equals(expected)) {
            throw new AssertionError("Incorrect or shared byte-array import");
        }

        for (boolean direct : new boolean[] { false, true }) {
            for (boolean sliced : new boolean[] { false, true }) {
                for (boolean readOnly : new boolean[] { false, true }) {
                    checkBuffer(value, expected, direct, sliced, readOnly, ByteOrder.BIG_ENDIAN);
                    checkBuffer(value, expected, direct, sliced, readOnly, ByteOrder.LITTLE_ENDIAN);
                }
            }
        }
    }

    private static void checkBuffer(byte[] value, BitSet expected, boolean direct,
                                    boolean sliced, boolean readOnly, ByteOrder order) {
        int offset = sliced ? 2 : 0;
        int position = 5;
        int limit = position + value.length;
        byte[] original = new byte[offset + limit + 4];
        Arrays.fill(original, (byte) 0xa5);
        System.arraycopy(value, 0, original, offset + position, value.length);
        ByteBuffer storage = direct ? ByteBuffer.allocateDirect(original.length)
                                    : ByteBuffer.allocate(original.length);
        storage.put(0, original);
        ByteBuffer view = sliced ? storage.slice(offset, storage.capacity() - offset)
                                 : storage.duplicate();
        if (readOnly) {
            view = view.asReadOnlyBuffer();
        }
        view.order(order).limit(limit).position(position - 1).mark().position(position);
        BitSet result = BitSet.valueOf(view);
        if (view.position() != position || view.limit() != limit || view.order() != order
                || view.reset().position() != position - 1) {
            throw new AssertionError("Modified input buffer state");
        }
        if (!storage.equals(ByteBuffer.wrap(original))) {
            throw new AssertionError("Modified input bytes or sentinels");
        }
        if (value.length > 0) {
            storage.put(offset + position, (byte) ~value[0]);
        }
        if (!result.equals(expected)) {
            throw new AssertionError("Incorrect buffer import: length=" + value.length
                    + ", direct=" + direct + ", sliced=" + sliced + ", readOnly=" + readOnly
                    + ", order=" + order);
        }
    }
}
