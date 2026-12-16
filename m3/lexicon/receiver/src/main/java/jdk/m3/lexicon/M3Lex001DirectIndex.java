// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors
package jdk.m3.lexicon;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Objects;

/**
 * Cold-path builder/verifier for the M3LEX001 version-3 direct-address trailer ({@code M3LXIDX2}).
 *
 * <p>The VM owns the hot-path reader in {@code java.lang.M3FrozenLexiconIndex.mapped}; this class holds
 * only image-build mechanics. Complete UTF-16 spellings are hashed with a selected seed and placed in the
 * same two-level displacement geometry that {@code M3FrozenLexiconIndex.buildExact} computes in heap, so a
 * mapped trailer and a heap rebuild of the same payload select identical rows. Slots hold {@code row + 1};
 * M3LEX001 is duplicate-free, so no ambiguity marker exists.</p>
 *
 * <p>Trailer layout, big-endian, starting at the end of the UTF-16 payload ({@code textEnd}):
 * {@code +0} magic, {@code +8} seed, {@code +16} displacement count, {@code +20} row slot count, {@code +24}
 * indexed rows (equal to the directory row count), {@code +28} flags (0), {@code +32} SHA-256 over the
 * header payload digest, trailer bytes {@code [0,32)} and both lanes, then at {@code +64} the displacement
 * lane followed by the row lane. The image must end exactly after the row lane.</p>
 *
 * <p>Restored from the unmerged M3JDK 21 commits 64a2c10bbe0d and c9e74d1110a2 (blob da081c42c0d3),
 * with a new magic because the trailer header and payload binding differ from that unpublished
 * M3LXIDX1 form.</p>
 */
final class M3Lex001DirectIndex {
    /** {@code M3LXIDX2}. */
    static final long MAGIC = 0x4d334c5849445832L;
    /** Trailer header bytes before the displacement lane. */
    static final int HEADER = 64;
    /** Offset of the binding SHA-256 inside the trailer header. */
    static final int DIGEST = 32;
    /** Row slot capacity shared with {@code java.lang.M3FrozenLexiconIndex}. */
    static final int MAX_SLOTS = 1 << 22;

    private static final int TARGET_BUCKET_SIZE = 4;
    private static final int MAX_SEEDS = 64;
    private static final int MAX_DISPLACEMENT_ATTEMPTS = 1 << 20;
    private static final long SEED_BASE = 0x243f6a8885a308d3L;
    private static final long SEED_STEP = 0x9e3779b97f4a7c15L;
    private static final long EXACT_OFFSET = 0xcbf29ce484222325L;
    private static final long EXACT_PRIME = 0x100000001b3L;
    private static final long EXACT_DOMAIN = 0x4d33455841435431L; // M3EXACT1

    /** One frozen geometry; arrays are defensively copied. */
    record Geometry(long seed, int[] displacements, int[] rows) {
        Geometry {
            displacements = Objects.requireNonNull(displacements, "displacements").clone();
            rows = Objects.requireNonNull(rows, "rows").clone();
            if (displacements.length == 0 || Integer.bitCount(displacements.length) != 1) {
                throw new IllegalArgumentException("direct-index displacement count");
            }
            if (rows.length < 2 || Integer.bitCount(rows.length) != 1 || rows.length > MAX_SLOTS) {
                throw new IllegalArgumentException("direct-index row slot count");
            }
        }

        @Override
        public int[] displacements() {
            return displacements.clone();
        }

        @Override
        public int[] rows() {
            return rows.clone();
        }

        /** Encoded candidate ({@code row + 1}, or 0) for one complete spelling. */
        int candidate(CharSequence spelling) {
            return select(mix64(exactHash(spelling, seed)), displacements, rows);
        }
    }

    private M3Lex001DirectIndex() {
    }

    /**
     * Builds the geometry for a strictly ascending, duplicate-free word list, trying the same seed sequence
     * as {@code M3FrozenLexiconIndex.buildExact}. The empty list has the minimal valid geometry.
     *
     * @throws IllegalArgumentException if the list exceeds the shared slot capacity
     * @throws IllegalStateException if no seed yields an injective placement
     */
    static Geometry build(List<? extends CharSequence> words) {
        Objects.requireNonNull(words, "words");
        int count = words.size();
        if (count == 0) {
            return new Geometry(seed(0), new int[] {0}, new int[] {0, 0});
        }
        if (count > MAX_SLOTS / 2) {
            throw new IllegalArgumentException("M3LEX001 direct index exceeds slot capacity");
        }
        int slotCount = nextPowerOfTwo(Math.max(2, Math.multiplyExact(count, 2)));
        int bucketCount = nextPowerOfTwo(Math.max(1, (count + TARGET_BUCKET_SIZE - 1) / TARGET_BUCKET_SIZE));
        long[] keys = new long[count];
        for (int seedIndex = 0; seedIndex < MAX_SEEDS; seedIndex++) {
            long selectedSeed = seed(seedIndex);
            for (int row = 0; row < count; row++) {
                keys[row] = exactHash(words.get(row), selectedSeed);
            }
            Geometry result = place(keys, selectedSeed, bucketCount, slotCount);
            if (result != null) {
                return result;
            }
        }
        throw new IllegalStateException("cannot construct M3LEX001 direct index");
    }

    /** Seeded full-content key: identical to the VM's exactHashStart/Unit/Finish sequence. */
    static long exactHash(CharSequence spelling, long seed) {
        Objects.requireNonNull(spelling, "spelling");
        long hash = EXACT_OFFSET ^ seed ^ EXACT_DOMAIN;
        hash = (hash ^ Integer.toUnsignedLong(spelling.length())) * EXACT_PRIME;
        for (int index = 0; index < spelling.length(); index++) {
            hash = (hash ^ spelling.charAt(index)) * EXACT_PRIME;
        }
        return hash;
    }

    /** The same key read in place from a UTF-16LE image row. */
    static long exactHash(ByteBuffer image, int payload, int offset, int length, long seed) {
        long hash = EXACT_OFFSET ^ seed ^ EXACT_DOMAIN;
        hash = (hash ^ Integer.toUnsignedLong(length)) * EXACT_PRIME;
        for (int index = 0; index < length; index++) {
            hash = (hash ^ M3Lex001Image.unit(image, payload, offset + index)) * EXACT_PRIME;
        }
        return hash;
    }

    /**
     * Binding SHA-256 over the payload digest, trailer bytes {@code [0,32)} and both lanes, ending at the
     * image limit. It ties the derived trailer to exactly one canonical payload generation.
     */
    static byte[] bindingDigest(ByteBuffer image, int indexStart, byte[] payloadDigest) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(payloadDigest);
            sha.update(image.duplicate().limit(indexStart + DIGEST).position(indexStart));
            sha.update(image.duplicate().position(indexStart + HEADER));
            return sha.digest();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    /**
     * Strict cold-build gate for a version-3 trailer at {@code indexStart}: header shape, exact size,
     * binding digest, every slot value in {@code [0,count]}, exactly {@code count} occupied slots and every
     * row selecting itself through its own exact key.
     */
    static void verify(ByteBuffer map, int count, int payload, int indexStart, byte[] payloadDigest)
            throws M3LexiconFormatException {
        long size = map.limit();
        M3LexiconFormatException.require(size - indexStart >= HEADER && map.getLong(indexStart) == MAGIC,
                "missing direct-index trailer");
        long seed = map.getLong(indexStart + 8);
        int displacementCount = map.getInt(indexStart + 16);
        int rowSlotCount = map.getInt(indexStart + 20);
        M3LexiconFormatException.require(displacementCount > 0 && Integer.bitCount(displacementCount) == 1
                && rowSlotCount >= 2 && Integer.bitCount(rowSlotCount) == 1 && rowSlotCount <= MAX_SLOTS
                && map.getInt(indexStart + 24) == count && map.getInt(indexStart + 28) == 0,
                "invalid direct-index header");
        long displacementOffset = (long) indexStart + HEADER;
        long rowOffset = displacementOffset + 4L * displacementCount;
        M3LexiconFormatException.require(rowOffset + 4L * rowSlotCount == size, "invalid direct-index size");
        byte[] expected = new byte[32];
        map.get(indexStart + DIGEST, expected);
        M3LexiconFormatException.require(
                MessageDigest.isEqual(expected, bindingDigest(map, indexStart, payloadDigest)),
                "direct-index binding mismatch");
        int[] displacements = new int[displacementCount];
        for (int bucket = 0; bucket < displacementCount; bucket++) {
            displacements[bucket] = map.getInt((int) displacementOffset + 4 * bucket);
        }
        int[] rows = new int[rowSlotCount];
        int occupied = 0;
        for (int slot = 0; slot < rowSlotCount; slot++) {
            int encoded = map.getInt((int) rowOffset + 4 * slot);
            M3LexiconFormatException.require(encoded >= 0 && encoded <= count, "direct-index row out of range");
            if (encoded != 0) {
                occupied++;
            }
            rows[slot] = encoded;
        }
        M3LexiconFormatException.require(occupied == count, "direct-index occupancy mismatch");
        for (int row = 0; row < count; row++) {
            int entry = M3Lex001Image.HEADER + row * 12;
            long key = exactHash(map, payload, map.getInt(entry), map.getInt(entry + 4), seed);
            M3LexiconFormatException.require(select(mix64(key), displacements, rows) == row + 1,
                    "direct-index row does not select itself");
        }
    }

    static long mix64(long value) {
        long z = value;
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    private static int select(long mixed, int[] displacements, int[] rows) {
        int bucket = ((int) mixed) & (displacements.length - 1);
        int slot = (((int) (mixed >>> Integer.SIZE)) + displacements[bucket]) & (rows.length - 1);
        return rows[slot];
    }

    /**
     * Mirrors {@code M3FrozenLexiconIndex.placePrepared}: equal keys or equal base slots inside one bucket
     * reject the seed; buckets are placed largest first with the first collision-free displacement. The
     * resulting geometry does not depend on the order of rows inside a bucket.
     */
    private static Geometry place(long[] keys, long selectedSeed, int bucketCount, int slotCount) {
        int count = keys.length;
        int[] bucketCounts = new int[bucketCount];
        int[] bucketByRow = new int[count];
        int[] baseSlotByRow = new int[count];
        int bucketMask = bucketCount - 1;
        int slotMask = slotCount - 1;
        int maxBucket = 0;
        int nonEmptyBuckets = 0;
        for (int row = 0; row < count; row++) {
            long mixed = mix64(keys[row]);
            int bucket = ((int) mixed) & bucketMask;
            int cardinality = ++bucketCounts[bucket];
            if (cardinality == 1) {
                nonEmptyBuckets++;
            }
            if (cardinality > maxBucket) {
                maxBucket = cardinality;
            }
            bucketByRow[row] = bucket;
            baseSlotByRow[row] = ((int) (mixed >>> Integer.SIZE)) & slotMask;
        }
        int[] offsets = new int[bucketCount + 1];
        for (int bucket = 0; bucket < bucketCount; bucket++) {
            offsets[bucket + 1] = offsets[bucket] + bucketCounts[bucket];
        }
        int[] cursors = offsets.clone();
        int[] bucketRows = new int[count];
        for (int row = 0; row < count; row++) {
            bucketRows[cursors[bucketByRow[row]]++] = row;
        }
        // Equal 64-bit keys share bucket and base slot, so this also rejects key collisions.
        if (hasAliasedBaseSlots(offsets, bucketRows, baseSlotByRow)) {
            return null;
        }
        int[] cardinalities = new int[maxBucket + 1];
        for (int cardinality : bucketCounts) {
            if (cardinality != 0) {
                cardinalities[cardinality]++;
            }
        }
        int[] starts = new int[maxBucket + 1];
        int cursor = 0;
        for (int cardinality = maxBucket; cardinality >= 1; cardinality--) {
            starts[cardinality] = cursor;
            cursor += cardinalities[cardinality];
        }
        int[] next = starts.clone();
        int[] order = new int[nonEmptyBuckets];
        for (int bucket = 0; bucket < bucketCount; bucket++) {
            int cardinality = bucketCounts[bucket];
            if (cardinality != 0) {
                order[next[cardinality]++] = bucket;
            }
        }
        int[] displacements = new int[bucketCount];
        int[] rows = new int[slotCount];
        int[] candidates = new int[maxBucket];
        int attempts = Math.min(slotCount, MAX_DISPLACEMENT_ATTEMPTS);
        for (int bucket : order) {
            int cardinality = bucketCounts[bucket];
            int from = offsets[bucket];
            boolean placed = false;
            for (int displacement = 0; displacement < attempts; displacement++) {
                boolean collision = false;
                for (int ordinal = 0; ordinal < cardinality; ordinal++) {
                    int slot = (baseSlotByRow[bucketRows[from + ordinal]] + displacement) & slotMask;
                    if (rows[slot] != 0) {
                        collision = true;
                        break;
                    }
                    candidates[ordinal] = slot;
                }
                if (collision) {
                    continue;
                }
                displacements[bucket] = displacement;
                for (int ordinal = 0; ordinal < cardinality; ordinal++) {
                    rows[candidates[ordinal]] = bucketRows[from + ordinal] + 1;
                }
                placed = true;
                break;
            }
            if (!placed) {
                return null;
            }
        }
        return new Geometry(selectedSeed, displacements, rows);
    }

    private static boolean hasAliasedBaseSlots(int[] offsets, int[] bucketRows, int[] baseSlotByRow) {
        for (int bucket = 0; bucket < offsets.length - 1; bucket++) {
            int from = offsets[bucket];
            int to = offsets[bucket + 1];
            for (int ordinal = from + 1; ordinal < to; ordinal++) {
                int slot = baseSlotByRow[bucketRows[ordinal]];
                for (int prior = from; prior < ordinal; prior++) {
                    if (baseSlotByRow[bucketRows[prior]] == slot) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static long seed(int seedIndex) {
        return mix64(SEED_BASE + Integer.toUnsignedLong(seedIndex) * SEED_STEP);
    }

    private static int nextPowerOfTwo(int value) {
        if (value <= 1) {
            return 1;
        }
        if (value > (1 << 30)) {
            throw new ArithmeticException("M3LEX001 direct-index capacity");
        }
        return 1 << (Integer.SIZE - Integer.numberOfLeadingZeros(value - 1));
    }
}
