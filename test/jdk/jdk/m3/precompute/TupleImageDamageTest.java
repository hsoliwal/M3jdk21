/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary A damaged tuple index image is refused when it is mapped
 * @modules java.base/jdk.m3.precompute
 * @comment Windows cannot delete mapped files before the VM ends
 * @run main/othervm TupleImageDamageTest
 */

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Random;
import java.util.Set;
import jdk.m3.precompute.FrozenLongTupleIndex;
import jdk.m3.precompute.IndexPrecomputeCapability;
import jdk.m3.precompute.LongTupleIndexImage;
import jdk.m3.precompute.LongTupleIndexView;

public final class TupleImageDamageTest {
    private static final int HEADER = 64;
    private static final int MISSING = -1;

    private TupleImageDamageTest() { }

    public static void main(String[] args) throws Exception {
        for (int arity = 1; arity <= 4; arity++) {
            for (int rows : new int[] {0, 1, 7}) {
                long[] keys = new Random(31L * arity + rows).longs((long) arity * rows).toArray();
                int[] values = new Random(rows).ints(rows, 0, 1000).toArray();
                Path file = Path.of("tuples-" + arity + "-" + rows);
                LongTupleIndexImage.write(FrozenLongTupleIndex.freeze(
                        IndexPrecomputeCapability.TUPLE_ID, arity, keys, values), file);
                answers(LongTupleIndexImage.map(file), keys, values);
                bitChanges(file, Files.readAllBytes(file));
                slotChanges(file, Files.readAllBytes(file), arity, rows);
                wrongLengths(file);
            }
        }
    }

    private static void answers(LongTupleIndexView view, long[] keys, int[] values) {
        int arity = view.arity();
        if (view.size() != values.length) throw new AssertionError("size " + view.size());
        for (int row = 0; row < values.length; row++) {
            long[] key = Arrays.copyOfRange(keys, row * arity, (row + 1) * arity);
            if (get(view, key) != values[row]) throw new AssertionError("row " + row);
            key[arity - 1]++;
            if (get(view, key) != MISSING) throw new AssertionError("no such row " + row);
        }
        if (get(view, new long[arity]) != MISSING) throw new AssertionError("zero key");
    }

    private static int get(LongTupleIndexView view, long[] key) {
        return switch (key.length) {
            case 1 -> view.get(key[0], MISSING);
            case 2 -> view.get(key[0], key[1], MISSING);
            case 3 -> view.get(key[0], key[1], key[2], MISSING);
            default -> view.get(key[0], key[1], key[2], key[3], MISSING);
        };
    }

    private static void bitChanges(Path file, byte[] image) throws IOException {
        for (int bit = 0; bit < image.length * Byte.SIZE; bit++) {
            byte changed = (byte) (image[bit >> 3] ^ 1 << (bit & 7));
            patch(file, bit >> 3, changed);
            refused(file, "bit " + bit);
            patch(file, bit >> 3, image[bit >> 3]);
        }
        LongTupleIndexImage.map(file);
    }

    /** The slots are not part of the root hash: no change of them may hide or exchange a row. */
    private static void slotChanges(Path file, byte[] image, int arity, int rows)
            throws IOException {
        int slots = HEADER + rows * (arity * Long.BYTES + Integer.BYTES);
        for (int slot = slots; slot < image.length; slot += Integer.BYTES) {
            int stored = ByteBuffer.wrap(image).getInt(slot);
            for (int changed : new int[] {0, 1, rows, rows + 1, -1, Integer.MIN_VALUE,
                    Integer.MAX_VALUE}) {
                if (changed == stored) continue;
                patch(file, slot, ByteBuffer.allocate(Integer.BYTES).putInt(changed).array());
                refused(file, "slot at " + slot + " is " + changed);
            }
            patch(file, slot, Arrays.copyOfRange(image, slot, slot + Integer.BYTES));
        }
    }

    private static void wrongLengths(Path file) throws IOException {
        byte[] image = Files.readAllBytes(file);
        for (int length : new int[] {0, 1, HEADER - 1, HEADER, image.length - 1,
                image.length + 1, image.length * 2}) {
            if (length == image.length) continue;
            Path other = Path.of(file + "-length-" + length);
            Files.write(other, Arrays.copyOf(image, length));
            refused(other, "length " + length);
        }
    }

    /** Writes in place: a mapped file cannot be truncated on every system. */
    private static void patch(Path file, int offset, byte... bytes) throws IOException {
        try (var channel = Files.newByteChannel(file, Set.of(StandardOpenOption.WRITE))) {
            channel.position(offset).write(ByteBuffer.wrap(bytes));
        }
    }

    private static void refused(Path file, String what) {
        try {
            LongTupleIndexImage.map(file);
        } catch (IllegalArgumentException | IOException expected) {
            return;
        }
        throw new AssertionError("accepted " + file + ", " + what);
    }
}
