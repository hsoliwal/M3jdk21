/* Copyright 2026 Hitesh Soliwal <hsoliwal@gmail.com>
 * Word-comparison portions copyright (C) 2009 The Guava Authors.
 * Adapted from Guava UnsignedBytes; Apache-2.0, see m3/LICENSE.
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.text;

import java.io.IOException;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/**
 * Explicitly opened, read-only, versioned lookup image. No network or constructor hook.
 * Multiple processes may map the same immutable file through the OS page cache.
 * Published pieces COPY record bytes into a local arena: read-only file mappings
 * do not prevent another process from altering the file. Direct mapped String
 * backing is deliberately not implemented by this foundation.
 * The channel closes after mapping; the image keeps the mapping alive until GC.
 */
public final class SharedLexiconImage {
    private static final long MAGIC = 0x4d334c4558303031L; // M3LEX001
    private static final int HEADER = 64;
    public static final int MAX_IMAGE_BYTES = 64 * 1024 * 1024;
    public static final int MAX_RECORDS = 65536;
    /** UTF-16 units a full v2 shard can still hold (export-m3-lexicon.py MAX_SHARD_UNITS). */
    static final int MAX_V2_UNITS = (MAX_IMAGE_BYTES - HEADER - 12 * MAX_RECORDS) / 2;
    private final MappedByteBuffer mapping;
    private final int version;
    private final int[] offsets, lengths;
    private final byte[] recordDigests;
    private final int payloadOffset;
    private final long utf16Units;
    private final String imageIdentity;

    private SharedLexiconImage(MappedByteBuffer data) throws IOException {
        mapping = data;
        data.order(ByteOrder.BIG_ENDIAN);
        if (data.limit() < HEADER || data.getLong(0) != MAGIC)
            throw new IOException("unsupported image header");
        version = data.getInt(8);
        if (version != 1 && version != 2) throw new IOException("unsupported image version");
        int count = data.getInt(12);
        long payload = data.getLong(16), units = data.getLong(24);
        int directoryBytes = version == 1 ? 8 : 12;
        if (count < 0 || count > MAX_RECORDS || units < 0
                || units > MAX_IMAGE_BYTES / 2 || payload != HEADER + (long) directoryBytes * count
                || payload + 2L * units != data.limit()) throw new IOException("invalid image dimensions");
        payloadOffset = (int)payload;
        utf16Units = units;
        byte[] expected = new byte[32];
        data.get(32, expected);
        if (!MessageDigest.isEqual(expected, digestImage(data))) throw new IOException("image checksum mismatch");
        imageIdentity = HexFormat.of().formatHex(expected);
        offsets = new int[count]; lengths = new int[count]; recordDigests = new byte[count * 32];
        // Reuse one engine only within this constructor's record batch.
        MessageDigest recordDigest = null;
        byte[] recordDigestBytes = null;
        ByteBuffer recordView = null;
        // Snapshot metadata and record checksums before publishing this image owner.
        for (int i = 0; i < count; i++) {
            int entry = HEADER + i * directoryBytes;
            int offset = data.getInt(entry), length = data.getInt(entry + 4);
            if (offset < 0 || length < 0 || (long)offset + length > units) throw new IOException("invalid record range");
            offsets[i] = offset; lengths[i] = length;
            int actualJavaHash = javaHash(i);
            if (version == 2 && data.getInt(entry + 8) != actualJavaHash)
                throw new IOException("record Java hash mismatch");
            if (i > 0 && compareRecords(i - 1, i) >= 0)
                throw new IOException("records must be UTF-16 sorted");
            if (recordDigest == null) {
                try { recordDigest = MessageDigest.getInstance("SHA-256"); }
                catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
                recordDigestBytes = new byte[32];
                recordView = mapping.asReadOnlyBuffer();
            }
            int recordBegin = payloadOffset + offset * Character.BYTES;
            recordView.rewind().limit(recordBegin + length * Character.BYTES)
                    .position(recordBegin);
            recordDigest.update(recordView);
            try { recordDigest.digest(recordDigestBytes, 0, 32); }
            catch (DigestException impossible) { throw new AssertionError(impossible); }
            System.arraycopy(recordDigestBytes, 0, recordDigests, i * 32, 32);
        }
        // Detect changes during initial metadata/hash capture. Source files must be
        // immutable after publication; this is corruption detection, not OS sealing.
        if (!MessageDigest.isEqual(expected, digestImage(data))) throw new IOException("image changed while opening");
    }

    public static SharedLexiconImage open(Path path) throws IOException {
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
            long size = channel.size();
            if (size < HEADER || size > MAX_IMAGE_BYTES) throw new IOException("image size out of bounds");
            return new SharedLexiconImage(channel.map(FileChannel.MapMode.READ_ONLY, 0, size));
        }
    }
    /** Explicit warming after bootstrap; opening additional shards is caller-driven. */
    public void warm() { mapping.load(); }
    public String imageIdentity() { return imageIdentity; }
    public int version() { return version; }
    public int size() { return offsets.length; }
    public int mappedBytes() { return mapping.limit(); }
    /** Number of UTF-16 code units in the image payload, without materializing it. */
    public long utf16Units() { return utf16Units; }

    /**
     * Portable *value* coordinate for one validated image row. Two JVMs opening
     * the same immutable M3LEX bytes derive the same value without sharing Java
     * objects or VM-local namespaces. This is not source/owner semantics and does
     * not authorize use of a mapped file modified after validation.
     */
    public AtomCoordinate atomCoordinate(int row) {
        Objects.checkIndex(row, offsets.length);
        return new AtomCoordinate(imageIdentity, version, row);
    }

    /**
     * Canonical image-digest/version/row value, independent of virtual addresses,
     * loader IDs and VM-local object identity. Consumers still have to verify
     * exact UTF-16 content and owner/generation when asserting semantic identity.
     */
    public record AtomCoordinate(String imageDigest, int imageVersion, int imageRow) {
        public AtomCoordinate {
            Objects.requireNonNull(imageDigest, "imageDigest");
            if (imageDigest.length() != 64) {
                throw new IllegalArgumentException("image SHA-256 requires 64 hex digits");
            }
            for (int i = 0; i < 64; i++) {
                char hex = imageDigest.charAt(i);
                if (!((hex >= '0' && hex <= '9') || (hex >= 'a' && hex <= 'f'))) {
                    throw new IllegalArgumentException("image identity must be lowercase hex");
                }
            }
            if (imageVersion != 1 && imageVersion != 2) {
                throw new IllegalArgumentException("unsupported M3LEX image version");
            }
            if (imageRow < 0 || imageRow >= MAX_RECORDS) {
                throw new IllegalArgumentException("image row outside M3LEX record limit");
            }
        }

        /** Deterministic, locale-independent wire value; no object identity. */
        public String externalForm() {
            return "m3lex:v" + imageVersion + ":" + imageDigest + ":" + imageRow;
        }

        /** Refuses alternate spellings so comparison across runtimes is unambiguous. */
        public static AtomCoordinate parse(String external) {
            Objects.requireNonNull(external, "external");
            if (external.length() > 96) {
                throw new IllegalArgumentException("M3LEX coordinate too long");
            }
            String[] parts = external.split(":", -1);
            if (parts.length != 4 || !"m3lex".equals(parts[0])
                    || parts[1].length() != 2 || parts[1].charAt(0) != 'v') {
                throw new IllegalArgumentException("invalid M3LEX coordinate");
            }
            AtomCoordinate result = new AtomCoordinate(parts[2],
                    Integer.parseInt(parts[1].substring(1)), Integer.parseInt(parts[3]));
            if (!result.externalForm().equals(external)) {
                throw new IllegalArgumentException("noncanonical M3LEX coordinate");
            }
            return result;
        }

        /** Metadata match only; does not revalidate the underlying mapped bytes. */
        public boolean matchesSnapshotMetadata(SharedLexiconImage image) {
            return image != null && imageVersion == image.version
                    && imageDigest.equals(image.imageIdentity)
                    && imageRow < image.offsets.length;
        }
    }

    private ByteBuffer recordBytes(int index) {
        Objects.checkIndex(index, offsets.length);
        int begin = payloadOffset + offsets[index] * 2;
        return mapping.slice(begin, lengths[index] * 2);
    }

    private int javaHash(int index) {
        Objects.checkIndex(index, offsets.length);
        int begin = payloadOffset + offsets[index] * 2;
        int hash = 0;
        for (int at = 0; at < lengths[index]; at++) {
            int offset = begin + at * 2;
            int unit = (mapping.get(offset) & 0xff) | ((mapping.get(offset + 1) & 0xff) << 8);
            hash = 31 * hash + unit;
        }
        return hash;
    }

    //FLLDCIM: MRL - merge-loss leaf 69 (origin dfc6800c0696 #2473, fold 1488b5577619): UTF-16 long lanes
    private int compareRecords(int leftIndex, int rightIndex) {
        Objects.checkIndex(leftIndex, offsets.length);
        Objects.checkIndex(rightIndex, offsets.length);
        int leftBegin = payloadOffset + offsets[leftIndex] * Character.BYTES;
        int rightBegin = payloadOffset + offsets[rightIndex] * Character.BYTES;
        int leftUnits = lengths[leftIndex], rightUnits = lengths[rightIndex];
        int units = Math.min(leftUnits, rightUnits);
        int stride = Long.BYTES / Character.BYTES;
        int strideLimit = units & -stride;
        int at = 0;
        for (; at < strideLimit; at += stride) {
            int leftOffset = leftBegin + at * Character.BYTES;
            int rightOffset = rightBegin + at * Character.BYTES;
            long leftWord = Long.reverseBytes(mapping.getLong(leftOffset));
            long rightWord = Long.reverseBytes(mapping.getLong(rightOffset));
            long difference = leftWord ^ rightWord;
            if (difference != 0) {
                int shift = Long.numberOfTrailingZeros(difference) & -Character.SIZE;
                return Integer.compare((int) (leftWord >>> shift) & Character.MAX_VALUE,
                        (int) (rightWord >>> shift) & Character.MAX_VALUE);
            }
        }
        for (; at < units; at++) {
            int leftOffset = leftBegin + at * Character.BYTES;
            int rightOffset = rightBegin + at * Character.BYTES;
            int leftUnit = Short.toUnsignedInt(Short.reverseBytes(mapping.getShort(leftOffset)));
            int rightUnit = Short.toUnsignedInt(Short.reverseBytes(mapping.getShort(rightOffset)));
            if (leftUnit != rightUnit) return Integer.compare(leftUnit, rightUnit);
        }
        return Integer.compare(leftUnits, rightUnits);
    }

    /**
     * Exact UTF-16 equality directly against mapped code units. No String, char[], byte[],
     * or retained view is created. The image must retain its normal corruption/lifetime rules.
     */
    public boolean recordEquals(int index, String expected) {
        return compareRecordTo(index, Objects.requireNonNull(expected)) == 0;
    }

    /** Validated UTF-16 code-unit length without decoding the mapped record. */
    public int recordUtf16Length(int index) {
        return lengths[Objects.checkIndex(index, lengths.length)];
    }

    /** Java String-compatible UTF-16 hash calculated from the mapped record. */
    public int recordJavaHash(int index) {
        return javaHash(index);
    }

    /** Exact UTF-16 text for a record; unpaired surrogates are preserved. */
    String recordText(int index) {
        ByteBuffer record = recordBytes(index);
        char[] text = new char[record.remaining() / 2];
        for (int at = 0; at < text.length; at++) {
            int offset = at * 2;
            text[at] = (char)((record.get(offset) & 0xff)
                    | ((record.get(offset + 1) & 0xff) << 8));
        }
        return new String(text);
    }

    /** Binary lookup using the image's UTF-16 ordering and Java String ordering. */
    int findRecord(String value) {
        Objects.requireNonNull(value);
        int low = 0, high = offsets.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            int comparison = compareRecordTo(middle, value);
            if (comparison < 0) low = middle + 1;
            else if (comparison > 0) high = middle;
            else return middle; // Opening validated that record values are unique.
        }
        return -1;
    }

    /** First record whose UTF-16 value is not less than {@code value}. */
    int lowerBound(String value) {
        Objects.requireNonNull(value);
        int low = 0, high = offsets.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (compareRecordTo(middle, value) < 0) low = middle + 1;
            else high = middle;
        }
        return low;
    }

    //FLLDCIM: MRL - merge-loss #2472 (origin 5a6209f8b2ca, fold 3fb1026f54f3): UTF-16 long lanes
    /** Exact UTF-16 prefix test directly against mapped bytes. */
    boolean startsWith(int index, String prefix) {
        Objects.requireNonNull(prefix);
        Objects.checkIndex(index, offsets.length);
        int units = prefix.length();
        if (units > lengths[index]) return false;
        int begin = payloadOffset + offsets[index] * Character.BYTES;
        int stride = Long.BYTES / Character.BYTES;
        int strideLimit = units & -stride;
        int at = 0;
        for (; at < strideLimit; at += stride) {
            int offset = begin + at * Character.BYTES;
            long word = Long.reverseBytes(mapping.getLong(offset));
            long query = prefix.charAt(at)
                    | ((long) prefix.charAt(at + 1) << Character.SIZE)
                    | ((long) prefix.charAt(at + 2) << (2 * Character.SIZE))
                    | ((long) prefix.charAt(at + 3) << (3 * Character.SIZE));
            if (word != query) return false;
        }
        for (; at < units; at++) {
            int offset = begin + at * Character.BYTES;
            int unit = Short.toUnsignedInt(Short.reverseBytes(mapping.getShort(offset)));
            if (unit != prefix.charAt(at)) return false;
        }
        return true;
    }

    //FLLDCIM: MRL - merge-loss leaf 67 (origin 56847a4ec9d0 #2471, fold 87cd0f5408dc): UTF-16 long lanes
    private int compareRecordTo(int index, String value) {
        Objects.checkIndex(index, offsets.length);
        int begin = payloadOffset + offsets[index] * 2;
        int recordUnits = lengths[index];
        int units = Math.min(recordUnits, value.length());
        int stride = Long.BYTES / Character.BYTES;
        int strideLimit = units & -stride;
        int at = 0;
        // Guava's first-differing-byte pattern, adapted to unsigned UTF-16 lanes.
        for (; at < strideLimit; at += stride) {
            int offset = begin + at * Character.BYTES;
            long word = Long.reverseBytes(mapping.getLong(offset));
            long query = value.charAt(at)
                    | ((long) value.charAt(at + 1) << Character.SIZE)
                    | ((long) value.charAt(at + 2) << (2 * Character.SIZE))
                    | ((long) value.charAt(at + 3) << (3 * Character.SIZE));
            long difference = word ^ query;
            if (difference != 0) {
                int shift = Long.numberOfTrailingZeros(difference) & -Character.SIZE;
                return Integer.compare((int) (word >>> shift) & Character.MAX_VALUE,
                        (int) (query >>> shift) & Character.MAX_VALUE);
            }
        }
        for (; at < units; at++) {
            int offset = begin + at * Character.BYTES;
            int recordUnit = Short.toUnsignedInt(Short.reverseBytes(mapping.getShort(offset)));
            char valueUnit = value.charAt(at);
            if (recordUnit != valueUnit) return Integer.compare(recordUnit, valueUnit);
        }
        return Integer.compare(recordUnits, value.length());
    }
    /**
     * Copies and checks a record before it can become immutable local backing.
     *
     * @throws IOException if the mapped record no longer matches its digest
     */
    public LocalM3StringPiece copyRecord(int index, LocalM3Arena arena) throws IOException {
        Objects.requireNonNull(arena);
        ByteBuffer record = recordBytes(index);
        byte[] owned = new byte[record.remaining()]; record.get(owned);
        byte[] actual = digest(ByteBuffer.wrap(owned));
        int difference = 0;
        for (int i = 0; i < 32; i++) difference |= recordDigests[index * 32 + i] ^ actual[i];
        if (difference != 0)
            throw new IOException("mapped record changed");
        return arena.owned(owned, LocalM3StringPiece.Encoding.UTF16_LE);
    }

    /**
     * Writes a new image only; never truncates or overwrites a mapped file.
     *
     * @throws IOException if the file exists already or cannot be written
     */
    public static void create(Path target, List<String> words) throws IOException {
        ByteBuffer bytes = encode(words, 1);
        // The target name appears only once the whole image is there: a partial image under it
        // would make every later create refuse the name. The part file is never mapped.
        Path part = target.resolveSibling(
                target.getFileName() + "." + UUID.randomUUID() + ".part");
        try {
            try (FileChannel out = FileChannel.open(part, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE)) {
                while (bytes.hasRemaining()) out.write(bytes);
                out.force(true);
            }
            Files.move(part, target);
        } finally {
            Files.deleteIfExists(part);
        }
    }

    //FLLDCIM: TFG - one encoder for v1 create and v2 shards (export-m3-lexicon.py image_bytes)
    /** Complete v2 image: each 12-byte directory row ends with the record's Java hash. */
    static byte[] encodeCatalogShard(List<String> words) throws IOException {
        return encode(words, 2).array();
    }

    private static ByteBuffer encode(List<String> words, int version) throws IOException {
        if (words.size() > MAX_RECORDS) throw new IOException("too many records");
        List<String> snapshot = List.copyOf(words);
        if (snapshot.size() > MAX_RECORDS) throw new IOException("too many records");
        for (int i = 1; i < snapshot.size(); i++)
            if (snapshot.get(i - 1).compareTo(snapshot.get(i)) >= 0)
                throw new IOException("records must be UTF-16 sorted");
        long units = 0;
        for (String word : snapshot) units = Math.addExact(units, word.length());
        int directoryBytes = version == 1 ? 8 : 12;
        long payload = HEADER + (long) directoryBytes * snapshot.size();
        long size = payload + 2L * units;
        if (size > MAX_IMAGE_BYTES) throw new IOException("image too large");
        ByteBuffer bytes = ByteBuffer.allocate((int)size).order(ByteOrder.BIG_ENDIAN);
        bytes.putLong(MAGIC).putInt(version).putInt(snapshot.size()).putLong(payload)
                .putLong(units);
        int offset = 0;
        for (int i = 0; i < snapshot.size(); i++) {
            String word = snapshot.get(i);
            int entry = HEADER + i * directoryBytes;
            bytes.putInt(entry, offset).putInt(entry + 4, word.length());
            if (version == 2) bytes.putInt(entry + 8, word.hashCode());
            for (int j = 0; j < word.length(); j++) {
                char c = word.charAt(j); int at = (int)payload + (offset + j) * 2;
                bytes.put(at, (byte)c).put(at + 1, (byte)(c >>> 8));
            }
            offset += word.length();
        }
        bytes.put(32, digestImage(bytes));bytes.position(0);
        return bytes;
    }
    // Identity includes dimensions/version, not just bytes whose interpretation depends on them.
    private static byte[] digestImage(ByteBuffer bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(bytes.asReadOnlyBuffer().slice(0, 32));
            digest.update(bytes.asReadOnlyBuffer().slice(HEADER, bytes.limit() - HEADER));
            return digest.digest();
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    private static byte[] digest(ByteBuffer bytes) {
        try { MessageDigest digest = MessageDigest.getInstance("SHA-256");digest.update(bytes);return digest.digest(); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
}
