// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors
package jdk.m3.lexicon;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

/**
 * Java writer and verifier for the M3LEX001 image read by {@code java.lang.M3StringPool.Lexicon.open}
 * ({@code -Djdk.mindex.lexicon=<file>}). The verifier applies exactly the reader's admission rules
 * (M3StringPool.java blob 0905414556ad L991-1062), so an image it accepts is one the VM admits:
 * 64-byte big-endian header, v1 8-byte or v2 12-byte directory rows, UTF-16LE payload, strictly
 * ascending UTF-16 order, SHA-256 over {@code bytes[0,32) + bytes[64,end)} stored at 32..63, size at most
 * 1 GiB. Writing is a cold path; verification reads the mapping in place.
 *
 * <p>Version 3 ({@link #writeIndexed}) keeps the version-2 directory and payload and appends the
 * precomputed direct-address trailer that M3StringPool maps instead of building it in heap. Its header
 * SHA-256 covers {@code bytes[0,32) + bytes[64,textEnd)}, the canonical payload only, and the trailer
 * carries its own SHA-256 bound to that payload digest (see {@link M3Lex001DirectIndex}). The VM treats a
 * refused trailer as absent and rebuilds the geometry; this cold-build verifier refuses it outright.
 * Restored from the unmerged M3JDK 21 commits d082f01c1b8d and 82241831cded
 * (blob 6a161945edd5).</p>
 */
public final class M3Lex001Image {
    /** Header bytes. */
    public static final int HEADER = 64;
    /** Version-3 direct-index trailer header bytes. */
    public static final int DIRECT_INDEX_HEADER = M3Lex001DirectIndex.HEADER;
    /** Version-3 direct-index trailer magic ({@code M3LXIDX2}). */
    public static final long DIRECT_INDEX_MAGIC = M3Lex001DirectIndex.MAGIC;
    /** Upper size bound shared with M3StringPool. */
    public static final long MAX_BYTES = 1L << 30;

    /** Verified header facts. */
    public record Facts(int version, int count, long units, long generation64, byte[] sha256) {
    }

    private M3Lex001Image() {
    }

    /** Writes a version-2 image for a strictly ascending, duplicate-free word list. */
    public static byte[] write(List<? extends CharSequence> sortedWords) {
        long units = requireSortedUnits(sortedWords);
        int count = sortedWords.size();
        long payload = HEADER + 12L * count;
        long size = payload + 2L * units;
        if (size > MAX_BYTES) {
            throw new IllegalArgumentException("M3LEX001 image exceeds 1 GiB");
        }
        ByteBuffer out = ByteBuffer.allocate((int) size).order(ByteOrder.BIG_ENDIAN);
        out.putLong(0, M3LexiconFormat.M3LEX001.magic()).putInt(8, 2).putInt(12, count)
                .putLong(16, payload).putLong(24, units);
        writeRows(out, sortedWords, (int) payload);
        out.put(32, digest(out));
        return out.array();
    }

    /**
     * Writes a version-3 image: the version-2 rows plus the precomputed, payload-bound direct-address
     * trailer, for a strictly ascending, duplicate-free word list.
     */
    public static byte[] writeIndexed(List<? extends CharSequence> sortedWords) {
        long units = requireSortedUnits(sortedWords);
        int count = sortedWords.size();
        long payload = HEADER + 12L * count;
        long textEnd = Math.addExact(payload, Math.multiplyExact(2L, units));
        if (textEnd > MAX_BYTES) {
            throw new IllegalArgumentException("M3LEX001 image exceeds 1 GiB");
        }
        M3Lex001DirectIndex.Geometry geometry = M3Lex001DirectIndex.build(sortedWords);
        int[] displacements = geometry.displacements();
        int[] rows = geometry.rows();
        long size = Math.addExact(textEnd, DIRECT_INDEX_HEADER
                + Math.multiplyExact((long) displacements.length + rows.length, Integer.BYTES));
        if (size > MAX_BYTES) {
            throw new IllegalArgumentException("M3LEX001 image exceeds 1 GiB");
        }
        ByteBuffer out = ByteBuffer.allocate((int) size).order(ByteOrder.BIG_ENDIAN);
        out.putLong(0, M3LexiconFormat.M3LEX001.magic()).putInt(8, 3).putInt(12, count)
                .putLong(16, payload).putLong(24, units);
        writeRows(out, sortedWords, (int) payload);
        byte[] payloadDigest = payloadDigest(out, (int) textEnd);
        out.put(32, payloadDigest);
        int indexStart = (int) textEnd;
        out.putLong(indexStart, DIRECT_INDEX_MAGIC).putLong(indexStart + 8, geometry.seed())
                .putInt(indexStart + 16, displacements.length).putInt(indexStart + 20, rows.length)
                .putInt(indexStart + 24, count).putInt(indexStart + 28, 0);
        int cursor = indexStart + DIRECT_INDEX_HEADER;
        for (int displacement : displacements) {
            out.putInt(cursor, displacement);
            cursor += Integer.BYTES;
        }
        for (int row : rows) {
            out.putInt(cursor, row);
            cursor += Integer.BYTES;
        }
        out.put(indexStart + M3Lex001DirectIndex.DIGEST, M3Lex001DirectIndex.bindingDigest(out, indexStart,
                payloadDigest));
        return out.array();
    }

    /** Applies the M3StringPool admission rules; refuses on the first violation. */
    public static Facts verify(ByteBuffer image) throws M3LexiconFormatException {
        ByteBuffer map = image.duplicate().order(ByteOrder.BIG_ENDIAN);
        long size = map.limit();
        M3LexiconFormatException.require(size >= HEADER && size <= MAX_BYTES, "image size out of bounds");
        M3LexiconFormatException.require(map.getLong(0) == M3LexiconFormat.M3LEX001.magic(), "magic");
        int version = map.getInt(8);
        M3LexiconFormatException.require(version == 1 || version == 2 || version == 3, "unsupported version");
        int count = map.getInt(12);
        int directory = version == 1 ? 8 : 12;
        long payload = map.getLong(16);
        long units = map.getLong(24);
        if (version == 3) {
            return verifyIndexed(map, size, count, payload, units);
        }
        M3LexiconFormatException.require(count >= 0 && payload == HEADER + (long) directory * count
                && payload <= size && units >= 0 && units <= (size - payload) / 2
                && payload + 2L * units == size, "invalid dimensions");
        byte[] actual = digest(map);
        byte[] expected = new byte[32];
        map.get(32, expected);
        M3LexiconFormatException.require(MessageDigest.isEqual(expected, actual), "checksum mismatch");
        verifyRows(map, version, count, (int) payload, units);
        return new Facts(version, count, units, M3LexiconWordIds.generationOfDigest(actual), actual);
    }

    /** Version 3: payload checksum, version-2 rows, then the strict trailer gate. */
    private static Facts verifyIndexed(ByteBuffer map, long size, int count, long payload, long units)
            throws M3LexiconFormatException {
        long textEnd;
        try {
            textEnd = Math.addExact(payload, Math.multiplyExact(2L, units));
        } catch (ArithmeticException malformed) {
            throw new M3LexiconFormatException("invalid dimensions");
        }
        M3LexiconFormatException.require(count >= 0 && payload == HEADER + 12L * count && units >= 0
                && textEnd <= size - DIRECT_INDEX_HEADER, "invalid dimensions");
        byte[] actual = payloadDigest(map, (int) textEnd);
        byte[] expected = new byte[32];
        map.get(32, expected);
        M3LexiconFormatException.require(MessageDigest.isEqual(expected, actual), "checksum mismatch");
        verifyRows(map, 3, count, (int) payload, units);
        M3Lex001DirectIndex.verify(map, count, (int) payload, (int) textEnd, actual);
        return new Facts(3, count, units, M3LexiconWordIds.generationOfDigest(actual), actual);
    }

    /**
     * One {@code m3.shards.tsv} row as read by {@code m3/runtime-integration/verify-m3-lexicon.py}
     * (columns shard_id, file, first_lexeme, last_lexeme, image_records, utf16_units, sha256); lexemes use
     * that tool's UTF-16-preserving sidecar escaping ({@code \\} and {@code \\uXXXX}).
     */
    public static String shardRow(int shardId, String file, List<? extends CharSequence> sortedWords,
            byte[] imageBytes) throws M3LexiconFormatException {
        Facts facts = verify(ByteBuffer.wrap(imageBytes));
        M3LexiconFormatException.require(facts.count() == sortedWords.size() && facts.count() > 0,
                "shard row needs the non-empty word list of this image");
        byte[] fileDigest = sha256(imageBytes);
        return shardId + "\t" + file + "\t" + escape(sortedWords.get(0)) + "\t"
                + escape(sortedWords.get(sortedWords.size() - 1)) + "\t" + facts.count() + "\t"
                + facts.units() + "\t" + java.util.HexFormat.of().formatHex(fileDigest);
    }

    static String escape(CharSequence value) {
        StringBuilder out = new StringBuilder(value.length());
        value.chars().forEach(unit -> {
            if (unit == '\\') {
                out.append("\\\\");
            } else if (unit < 0x20 || unit == 0x7f || Character.isSurrogate((char) unit)) {
                out.append(String.format("\\u%04x", unit));
            } else {
                out.append((char) unit);
            }
        });
        return out.toString();
    }

    private static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    /** UTF-16 unit of row data at a payload unit index (UTF-16LE). */
    static char unit(ByteBuffer map, int payload, int unitIndex) {
        int at = payload + (unitIndex << 1);
        return (char) ((map.get(at) & 0xff) | ((map.get(at + 1) & 0xff) << 8));
    }

    private static long requireSortedUnits(List<? extends CharSequence> words) {
        long units = 0;
        for (int index = 0; index < words.size(); index++) {
            if (index > 0 && CharSequence.compare(words.get(index - 1), words.get(index)) >= 0) {
                throw new IllegalArgumentException("words must be strictly ascending in UTF-16 order");
            }
            units += words.get(index).length();
        }
        return units;
    }

    private static void writeRows(ByteBuffer out, List<? extends CharSequence> words, int payload) {
        int offset = 0;
        for (int row = 0; row < words.size(); row++) {
            CharSequence word = words.get(row);
            int hash = 0;
            for (int index = 0; index < word.length(); index++) {
                char c = word.charAt(index);
                hash = 31 * hash + c;
                int at = payload + ((offset + index) << 1);
                out.put(at, (byte) c).put(at + 1, (byte) (c >>> 8));
            }
            out.putInt(HEADER + row * 12, offset).putInt(HEADER + row * 12 + 4, word.length())
                    .putInt(HEADER + row * 12 + 8, hash);
            offset += word.length();
        }
    }

    private static void verifyRows(ByteBuffer map, int version, int count, int payload, long units)
            throws M3LexiconFormatException {
        int directory = version == 1 ? 8 : 12;
        int previousOffset = 0;
        int previousLength = -1;
        int consumedUnits = 0;
        for (int row = 0; row < count; row++) {
            int entry = HEADER + row * directory;
            int offset = map.getInt(entry);
            int length = map.getInt(entry + 4);
            M3LexiconFormatException.require(offset >= 0 && length >= 0 && (long) offset + length <= units,
                    "invalid record");
            // A checksum also covers otherwise unused payload bytes. Versions 2 and 3
            // admit only exact, gap-free UTF-16 rows; preserve legacy v1.
            if (version >= 2) {
                M3LexiconFormatException.require(offset == consumedUnits,
                        "noncontiguous UTF-16 record offsets");
            }
            consumedUnits = offset + length;
            int hash = javaHash(map, payload, offset, length);
            M3LexiconFormatException.require(version == 1 || map.getInt(entry + 8) == hash, "Java hash mismatch");
            M3LexiconFormatException.require(previousLength < 0
                    || compare(map, payload, previousOffset, previousLength, offset, length) < 0,
                    "records must be UTF-16 sorted");
            previousOffset = offset;
            previousLength = length;
        }
        if (version >= 2) {
            M3LexiconFormatException.require(consumedUnits == units,
                    "unreferenced trailing UTF-16 payload");
        }
    }

    private static int javaHash(ByteBuffer map, int payload, int offset, int length) {
        int hash = 0;
        for (int index = 0; index < length; index++) {
            hash = 31 * hash + unit(map, payload, offset + index);
        }
        return hash;
    }

    private static int compare(ByteBuffer map, int payload, int leftOffset, int leftLength,
            int rightOffset, int rightLength) {
        int common = Math.min(leftLength, rightLength);
        for (int index = 0; index < common; index++) {
            int order = unit(map, payload, leftOffset + index) - unit(map, payload, rightOffset + index);
            if (order != 0) {
                return order;
            }
        }
        return leftLength - rightLength;
    }

    static byte[] digest(ByteBuffer image) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(image.duplicate().position(0).limit(32));
            sha.update(image.duplicate().position(HEADER).limit(image.limit()));
            return sha.digest();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    /** Version-3 header checksum: {@code bytes[0,32) + bytes[64,textEnd)}, the canonical payload only. */
    static byte[] payloadDigest(ByteBuffer image, int textEnd) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(image.duplicate().position(0).limit(32));
            sha.update(image.duplicate().limit(textEnd).position(HEADER));
            return sha.digest();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
