/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 * GPLv2 with the Classpath exception.
 */
package java.lang;

import java.lang.ref.Reference;
import java.util.Objects;

import jdk.internal.misc.Unsafe;
import jdk.internal.util.ArraysSupport;

/**
 * Canonical scalar M3String owner.
 *
 * <p>The spelling is native/mapped storage addressed by {@code address}. No byte[] or char[]
 * payload is retained by this owner.</p>
 *
 * <p>A local factory owns its allocation until the Java owner is constructed successfully.
 * Failed construction releases the address before the pool returns its byte reservation.</p>
 */
final class M3StringAtom extends M3StringOwner {
    private static final Unsafe UNSAFE = Unsafe.getUnsafe();
    private static final int BULK_COPY_THRESHOLD = 16;
    /** Heap scratch of the copies between arrays and the payload; even, so no unit is split. */
    private static final int COPY_CHUNK_BYTES = 1 << 12;

    /** Retains mapped ownership. VM-local native blocks are lifetime-managed by M3StringPool. */
    final Object payloadOwner;
    final long address;
    final byte storageWidth;
    final boolean bigEndian;
    final long canonicalId;

    M3StringAtom(
            Object payloadOwner,
            long address,
            byte storageWidth,
            boolean bigEndian,
            int length,
            byte coder,
            int javaHash,
            long canonicalId,
            long structuralHash64) {
        super(ATOM, length, coder, javaHash, structuralHash64);
        if (length != 0 && address == 0L) throw new IllegalArgumentException("M3 atom address");
        if (storageWidth != 1 && storageWidth != 2) throw new IllegalArgumentException("M3 atom width");
        this.payloadOwner = payloadOwner;
        this.address = address;
        this.storageWidth = storageWidth;
        this.bigEndian = bigEndian;
        this.canonicalId = canonicalId;
    }

    static M3StringAtom local(
            byte[] compactValue, byte coder, long canonicalId, long structuralHash64) {
        int length = compactValue.length >> coder;
        int javaHash =
                coder == String.LATIN1
                        ? StringLatin1.hashCode(compactValue)
                        : StringUTF16.hashCode(compactValue);
        byte width = coder == String.LATIN1 ? (byte) 1 : (byte) 2;
        long bytes = Math.max(1L, (long) length * width);
        long address = UNSAFE.allocateMemory(bytes);
        boolean completed = false;
        try {
            if (length == 0) {
                UNSAFE.putByte(address, (byte) 0);
            } else if (width == 1) {
                for (int index = 0; index < length; index++) {
                    UNSAFE.putByte(address + index, compactValue[index]);
                }
            } else {
                for (int index = 0; index < length; index++) {
                    char unit = StringUTF16.charAt(compactValue, index);
                    long at = address + ((long) index << 1);
                    UNSAFE.putByte(at, (byte) (unit >>> 8));
                    UNSAFE.putByte(at + 1L, (byte) unit);
                }
            }
            M3StringAtom created = new M3StringAtom(
                    null, address, width, true, length, coder, javaHash, canonicalId, structuralHash64);
            completed = true;
            return created;
        } finally {
            if (!completed) UNSAFE.freeMemory(address);
        }
    }

    static M3StringAtom localCodePoints(
            int[] source,
            int offset,
            int count,
            int utf16Length,
            byte coder,
            long canonicalId,
            long structuralHash64) {
        Objects.requireNonNull(source, "source");
        Objects.checkFromIndexSize(offset, count, source.length);
        if (coder != String.LATIN1 && coder != String.UTF16) {
            throw new IllegalArgumentException("invalid String coder");
        }
        byte width = coder == String.LATIN1 ? (byte) 1 : (byte) 2;
        long bytes = Math.max(1L, (long) utf16Length * width);
        long address = UNSAFE.allocateMemory(bytes);
        boolean completed = false;
        try {
            int javaHash = 0;
            int output = 0;
            for (int index = 0; index < count; index++) {
                int cp = source[offset + index];
                if (Character.isBmpCodePoint(cp)) {
                    char unit = (char) cp;
                    if (coder == String.LATIN1 && unit > 0xff) {
                        throw new IllegalArgumentException("Latin1 unit out of range");
                    }
                    if (output >= utf16Length) {
                        throw new InternalError("M3 code-point UTF16 length mismatch");
                    }
                    javaHash = 31 * javaHash + unit;
                    putUnit(address, width, output++, unit);
                } else if (Character.isValidCodePoint(cp)) {
                    if (coder == String.LATIN1) {
                        throw new IllegalArgumentException("Latin1 unit out of range");
                    }
                    if ((long) output + 2L > utf16Length) {
                        throw new InternalError("M3 code-point UTF16 length mismatch");
                    }
                    char high = Character.highSurrogate(cp);
                    char low = Character.lowSurrogate(cp);
                    javaHash = 31 * javaHash + high;
                    javaHash = 31 * javaHash + low;
                    putUnit(address, width, output++, high);
                    putUnit(address, width, output++, low);
                } else {
                    throw new IllegalArgumentException(Integer.toString(cp));
                }
            }
            if (output != utf16Length) {
                throw new InternalError("M3 code-point UTF16 length mismatch");
            }
            M3StringAtom created = new M3StringAtom(
                    null,
                    address,
                    width,
                    true,
                    utf16Length,
                    coder,
                    javaHash,
                    canonicalId,
                    structuralHash64);
            completed = true;
            return created;
        } finally {
            if (!completed) UNSAFE.freeMemory(address);
        }
    }

    /** Copies heap bytes to the payload at {@code target} and returns the address after them. */
    private static long copyOut(byte[] chunk, int count, long target) {
        UNSAFE.copyMemory(chunk, Unsafe.ARRAY_BYTE_BASE_OFFSET, null, target, count);
        return target + count;
    }

    private static void putUnit(long address, byte width, int index, char unit) {
        if (width == 1) {
            UNSAFE.putByte(address + index, (byte) unit);
        } else {
            long at = address + ((long) index << 1);
            UNSAFE.putByte(at, (byte) (unit >>> 8));
            UNSAFE.putByte(at + 1L, (byte) unit);
        }
    }

    /**
     * Copies {@code bytes} bytes of units, read from {@code from} in {@code source}, to the
     * payload at {@code address} in one copy. Two-byte units ({@code scale} 1) are stored high
     * byte first, so on a little-endian machine the two bytes of each unit are swapped.
     */
    private static void storeUnits(Object source, long from, long bytes, int scale, long address) {
        if (scale == 0 || UNSAFE.isBigEndian()) {
            UNSAFE.copyMemory(source, from, null, address, bytes);
        } else {
            UNSAFE.copySwapMemory(source, from, null, address, bytes, 2L);
        }
    }

    /**
     * Stores the {@code length} units of a String value that start at unit {@code offset} in
     * their own {@code coder}, and returns their String hash code. Each unit is read once, into
     * a window that is hashed and then stored, so the hash is the one of the stored units even
     * if another thread changes the source meanwhile (the value of a StringBuilder).
     */
    private static int storeSameCoder(
            byte[] source, int offset, int length, byte coder, long address) {
        int units = COPY_CHUNK_BYTES >> coder;
        boolean wide = coder == String.UTF16;
        int capacity = Math.min(length, units);
        Object window = wide ? new char[capacity] : new byte[capacity];
        long base = wide ? Unsafe.ARRAY_CHAR_BASE_OFFSET : Unsafe.ARRAY_BYTE_BASE_OFFSET;
        int type = wide ? ArraysSupport.T_CHAR : ArraysSupport.T_BOOLEAN;
        int hash = 0;
        for (int index = 0, size; index < length; index += size) {
            size = Math.min(units, length - index);
            long bytes = (long) size << coder;
            long at = Unsafe.ARRAY_BYTE_BASE_OFFSET + ((long) (offset + index) << coder);
            UNSAFE.copyMemory(source, at, window, base, bytes);
            hash = ArraysSupport.vectorizedHashCode(window, 0, size, hash, type);
            storeUnits(window, base, bytes, coder, address + ((long) index << coder));
        }
        return hash;
    }

    /**
     * Stores {@code length} chars from {@code offset} on as two-byte units and returns their
     * hash; like storeSameCoder, it reads each char once, into a window it hashes and stores.
     */
    private static int storeWideChars(char[] source, int offset, int length, long address) {
        char[] window = new char[Math.min(length, COPY_CHUNK_BYTES >> 1)];
        int hash = 0;
        for (int index = 0, size; index < length; index += size) {
            size = Math.min(window.length, length - index);
            System.arraycopy(source, offset + index, window, 0, size);
            hash = ArraysSupport.vectorizedHashCode(window, 0, size, hash, ArraysSupport.T_CHAR);
            storeUnits(window, Unsafe.ARRAY_CHAR_BASE_OFFSET, (long) size << 1, 1,
                    address + ((long) index << 1));
        }
        return hash;
    }

    static M3StringAtom localCompactBytes(
            byte[] source,
            int sourceOffset,
            int length,
            byte sourceCoder,
            byte targetCoder,
            long canonicalId,
            long structuralHash64) {
        Objects.requireNonNull(source, "source");
        if (sourceCoder != String.LATIN1 && sourceCoder != String.UTF16) {
            throw new IllegalArgumentException("invalid source String coder");
        }
        if (targetCoder != String.LATIN1 && targetCoder != String.UTF16) {
            throw new IllegalArgumentException("invalid target String coder");
        }
        Objects.checkFromIndexSize(sourceOffset, length, source.length >> sourceCoder);

        byte width = targetCoder == String.LATIN1 ? (byte) 1 : (byte) 2;
        long bytes = Math.max(1L, (long) length * width);
        long address = UNSAFE.allocateMemory(bytes);
        boolean completed = false;
        try {
            int javaHash = 0;
            if (sourceCoder == targetCoder) {
                javaHash = storeSameCoder(source, sourceOffset, length, sourceCoder, address);
            } else {
                byte[] chunk = new byte[(int) Math.min(bytes, COPY_CHUNK_BYTES)];
                long target = address;
                int used = 0;
                for (int index = 0; index < length; index++) {
                    char unit =
                            sourceCoder == String.LATIN1
                                    ? (char) (source[sourceOffset + index] & 0xff)
                                    : StringUTF16.getChar(source, sourceOffset + index);
                    if (targetCoder == String.LATIN1 && unit > 0xff) {
                        throw new IllegalArgumentException("Latin1 unit out of range");
                    }
                    javaHash = 31 * javaHash + unit;
                    if (used == chunk.length) {
                        target = copyOut(chunk, used, target);
                        used = 0;
                    }
                    if (width != 1) chunk[used++] = (byte) (unit >>> 8);
                    chunk[used++] = (byte) unit;
                }
                copyOut(chunk, used, target);
            }
            M3StringAtom created = new M3StringAtom(
                    null,
                    address,
                    width,
                    true,
                    length,
                    targetCoder,
                    javaHash,
                    canonicalId,
                    structuralHash64);
            completed = true;
            return created;
        } finally {
            if (!completed) UNSAFE.freeMemory(address);
        }
    }

    static M3StringAtom localLatin1Bytes(
            byte[] source,
            int offset,
            int length,
            byte coder,
            long canonicalId,
            long structuralHash64) {
        Objects.requireNonNull(source, "source");
        Objects.checkFromIndexSize(offset, length, source.length);
        if (coder != String.LATIN1 && coder != String.UTF16) {
            throw new IllegalArgumentException("invalid String coder");
        }
        byte width = coder == String.LATIN1 ? (byte) 1 : (byte) 2;
        long bytes = Math.max(1L, (long) length * width);
        long address = UNSAFE.allocateMemory(bytes);
        boolean completed = false;
        try {
            int javaHash = 0;
            if (coder == String.LATIN1) {
                javaHash = storeSameCoder(source, offset, length, coder, address);
            } else {
                byte[] chunk = new byte[(int) Math.min(bytes, COPY_CHUNK_BYTES)];
                long target = address;
                int used = 0;
                for (int index = 0; index < length; index++) {
                    char unit = (char) (source[offset + index] & 0xff);
                    javaHash = 31 * javaHash + unit;
                    if (used == chunk.length) {
                        target = copyOut(chunk, used, target);
                        used = 0;
                    }
                    chunk[used++] = 0;
                    chunk[used++] = (byte) unit;
                }
                copyOut(chunk, used, target);
            }
            M3StringAtom created = new M3StringAtom(
                    null,
                    address,
                    width,
                    true,
                    length,
                    coder,
                    javaHash,
                    canonicalId,
                    structuralHash64);
            completed = true;
            return created;
        } finally {
            if (!completed) UNSAFE.freeMemory(address);
        }
    }

    static M3StringAtom localChars(
            char[] source,
            int offset,
            int length,
            byte coder,
            long canonicalId,
            long structuralHash64) {
        Objects.requireNonNull(source, "source");
        Objects.checkFromIndexSize(offset, length, source.length);
        if (coder != String.LATIN1 && coder != String.UTF16) {
            throw new IllegalArgumentException("invalid String coder");
        }
        byte width = coder == String.LATIN1 ? (byte) 1 : (byte) 2;
        long bytes = Math.max(1L, (long) length * width);
        long address = UNSAFE.allocateMemory(bytes);
        boolean completed = false;
        try {
            int javaHash = 0;
            if (coder == String.UTF16) {
                javaHash = storeWideChars(source, offset, length, address);
            } else {
                byte[] chunk = new byte[(int) Math.min(bytes, COPY_CHUNK_BYTES)];
                long target = address;
                int used = 0;
                for (int index = 0; index < length; index++) {
                    char unit = source[offset + index];
                    if (unit > 0xff) {
                        throw new IllegalArgumentException("Latin1 unit out of range");
                    }
                    javaHash = 31 * javaHash + unit;
                    if (used == chunk.length) {
                        target = copyOut(chunk, used, target);
                        used = 0;
                    }
                    chunk[used++] = (byte) unit;
                }
                copyOut(chunk, used, target);
            }
            M3StringAtom created = new M3StringAtom(
                    null,
                    address,
                    width,
                    true,
                    length,
                    coder,
                    javaHash,
                    canonicalId,
                    structuralHash64);
            completed = true;
            return created;
        } finally {
            if (!completed) UNSAFE.freeMemory(address);
        }
    }

    static M3StringAtom localUnit(
            char unit, byte coder, long canonicalId, long structuralHash64) {
        if (coder != String.LATIN1 && coder != String.UTF16) {
            throw new IllegalArgumentException("invalid String coder");
        }
        if (coder == String.LATIN1 && unit > 0xff) {
            throw new IllegalArgumentException("Latin1 unit out of range");
        }
        byte width = coder == String.LATIN1 ? (byte) 1 : (byte) 2;
        long address = UNSAFE.allocateMemory(width);
        boolean completed = false;
        try {
            if (width == 1) {
                UNSAFE.putByte(address, (byte) unit);
            } else {
                UNSAFE.putByte(address, (byte) (unit >>> 8));
                UNSAFE.putByte(address + 1L, (byte) unit);
            }
            M3StringAtom created = new M3StringAtom(
                    null,
                    address,
                    width,
                    true,
                    1,
                    coder,
                    unit,
                    canonicalId,
                    structuralHash64);
            completed = true;
            return created;
        } finally {
            if (!completed) UNSAFE.freeMemory(address);
        }
    }

    static M3StringAtom mapped(
            Object payloadOwner,
            long address,
            byte storageWidth,
            boolean bigEndian,
            int length,
            byte coder,
            int javaHash,
            long canonicalId,
            long structuralHash64) {
        return new M3StringAtom(
                payloadOwner,
                address,
                storageWidth,
                bigEndian,
                length,
                coder,
                javaHash,
                canonicalId,
                structuralHash64);
    }

    @Override
    char charAt(int index) {
        Objects.checkIndex(index, length);
        try {
            return unitAt(index);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    /**
     * Compare existing native runs without materializing either spelling. The bulk primitive accepts
     * null bases for direct memory and reports a logical element index, including unaligned runs.
     * Equal storage layouts can share its word-at-a-time scan; differing widths or byte orders decode
     * UTF-16 units. Both owners remain reachable through the last native read.
     */
    int compareRange(int start, M3StringAtom other, int otherStart, int count) {
        Objects.requireNonNull(other, "other");
        Objects.checkFromIndexSize(start, count, length);
        Objects.checkFromIndexSize(otherStart, count, other.length);
        if (count == 0 || (this == other && start == otherStart)) return 0;
        try {
            int index = 0;
            if (storageWidth == other.storageWidth
                    && (storageWidth == 1 || bigEndian == other.bigEndian)) {
                int scale = storageWidth - 1;
                int mismatch = ArraysSupport.vectorizedMismatch(
                        null, address + ((long) start << scale),
                        null, other.address + ((long) otherStart << scale),
                        count, scale);
                if (mismatch >= 0) {
                    return unitAt(start + mismatch) - other.unitAt(otherStart + mismatch);
                }
                // A negative result is the complement of the untested tail element count.
                index = count - ~mismatch;
            }
            for (; index < count; index++) {
                int difference = unitAt(start + index) - other.unitAt(otherStart + index);
                if (difference != 0) return difference;
            }
            return 0;
        } finally {
            Reference.reachabilityFence(this);
            Reference.reachabilityFence(other);
        }
    }

    /** Caller checks bounds and retains this owner through the last read. */
    private char unitAt(int index) {
        if (storageWidth == 1) return (char) (UNSAFE.getByte(address + index) & 0xff);
        long at = address + ((long) index << 1);
        int first = UNSAFE.getByte(at) & 0xff;
        int second = UNSAFE.getByte(at + 1L) & 0xff;
        return bigEndian
                ? (char) ((first << 8) | second)
                : (char) (first | (second << 8));
    }

    /** Copies checked one-byte units through a heap chunk, not with a native call for each. */
    private void copyNarrowUnits(int start, int end, char[] destination, int target) {
        byte[] chunk = new byte[Math.min(end - start, COPY_CHUNK_BYTES)];
        for (int at = start, count; at < end; at += count, target += count) {
            count = Math.min(chunk.length, end - at);
            UNSAFE.copyMemory(
                    null, address + at, chunk, Unsafe.ARRAY_BYTE_BASE_OFFSET, count);
            StringLatin1.inflate(chunk, 0, destination, target, count);
        }
    }

    /**
     * Widens checked one-byte units into the UTF-16 bytes of the destination range, in place:
     * one copy puts the units in the upper half of the range, and each is then widened downward.
     * Unit {@code i} is read from byte {@code count + i} before bytes {@code 2i} and
     * {@code 2i + 1} are written, so no unread unit is overwritten and no byte outside the range
     * is touched.
     */
    private void inflateNarrowUnits(int start, int count, byte[] destination, int target) {
        long base = (long) target << 1;
        UNSAFE.copyMemory(null, address + start,
                destination, Unsafe.ARRAY_BYTE_BASE_OFFSET + base + count, count);
        int low = UNSAFE.isBigEndian() ? 1 : 0;
        for (int index = 0, at = (int) base; index < count; index++, at += 2) {
            byte unit = destination[at - index + count];
            destination[at + low] = unit;
            destination[at + 1 - low] = 0;
        }
    }

    /**
     * Narrows checked two-byte units into the Latin-1 bytes of the destination range, in place,
     * keeping the low byte as {@code (byte) unit}. The unwritten rest of the range is the
     * buffer: half of the remaining units are copied into it and their low bytes moved down, so
     * the payload is read in about log2(count) copies and no byte outside the range is touched.
     */
    private void keepLowBytes(int start, int count, byte[] destination, int target) {
        int low = bigEndian ? 1 : 0;
        while (count > 1) {
            int half = count >> 1;
            UNSAFE.copyMemory(null, address + ((long) start << 1),
                    destination, Unsafe.ARRAY_BYTE_BASE_OFFSET + (long) target, (long) half << 1);
            for (int index = 0; index < half; index++) {
                destination[target + index] = destination[target + (index << 1) + low];
            }
            start += half;
            target += half;
            count -= half;
        }
        if (count == 1) {
            UNSAFE.copyMemory(null, address + ((long) start << 1) + low,
                    destination, Unsafe.ARRAY_BYTE_BASE_OFFSET + (long) target, 1L);
        }
    }

    /** Copy checked, equal-width UTF-16 units to a heap array in native byte order. */
    private void copyWideUnits(int start, int count, Object destination, long target) {
        long source = address + ((long) start << 1);
        long bytes = (long) count << 1;
        if (bigEndian == UNSAFE.isBigEndian()) {
            UNSAFE.copyMemory(null, source, destination, target, bytes);
        } else {
            UNSAFE.copySwapMemory(null, source, destination, target, bytes, 2L);
        }
    }

    @Override
    void getChars(int start, int end, char[] destination, int destinationStart) {
        Objects.checkFromToIndex(start, end, length);
        Objects.checkFromIndexSize(destinationStart, end - start, destination.length);
        try {
            if (storageWidth == 1) {
                if (end - start >= BULK_COPY_THRESHOLD) {
                    copyNarrowUnits(start, end, destination, destinationStart);
                    return;
                }
                long source = address + start;
                for (int target = destinationStart; start < end; start++, target++, source++) {
                    destination[target] = (char) (UNSAFE.getByte(source) & 0xff);
                }
                return;
            }
            int count = end - start;
            if (count >= BULK_COPY_THRESHOLD) {
                long target = Unsafe.ARRAY_CHAR_BASE_OFFSET + ((long) destinationStart << 1);
                copyWideUnits(start, count, destination, target);
                return;
            }
            long source = address + ((long) start << 1);
            for (int target = destinationStart; start < end; start++, target++, source += 2L) {
                int first = UNSAFE.getByte(source) & 0xff;
                int second = UNSAFE.getByte(source + 1L) & 0xff;
                destination[target] = bigEndian
                        ? (char) ((first << 8) | second)
                        : (char) (first | (second << 8));
            }
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    @Override
    void getBytes(
            int start,
            int end,
            byte[] destination,
            int destinationStart,
            byte destinationCoder) {
        Objects.checkFromToIndex(start, end, length);
        int count = end - start;
        checkByteDestination(destination, destinationStart, count, destinationCoder);

        // A range of at least BULK_COPY_THRESHOLD units is copied out of the payload in bulk: in
        // one copy when the widths agree, else straight into the destination and widened or
        // narrowed there, so no other heap copy of the payload is made.
        try {
            if (storageWidth == 1 && destinationCoder == String.LATIN1) {
                long source = address + start;
                if (count >= BULK_COPY_THRESHOLD) {
                    long target = Unsafe.ARRAY_BYTE_BASE_OFFSET + destinationStart;
                    UNSAFE.copyMemory(null, source, destination, target, count);
                    return;
                }
                for (int target = destinationStart; start < end; start++, target++, source++) {
                    destination[target] = UNSAFE.getByte(source);
                }
                return;
            }

            if (storageWidth == 2 && destinationCoder == String.UTF16 && count >= BULK_COPY_THRESHOLD) {
                long target = Unsafe.ARRAY_BYTE_BASE_OFFSET + ((long) destinationStart << 1);
                copyWideUnits(start, count, destination, target);
                return;
            }

            if (count >= BULK_COPY_THRESHOLD) {
                if (storageWidth == 1) {
                    inflateNarrowUnits(start, count, destination, destinationStart);
                } else {
                    keepLowBytes(start, count, destination, destinationStart);
                }
                return;
            }

            long source = address + (storageWidth == 1 ? start : ((long) start << 1));
            for (int target = destinationStart; start < end; start++, target++) {
                char unit;
                if (storageWidth == 1) {
                    unit = (char) (UNSAFE.getByte(source++) & 0xff);
                } else {
                    int first = UNSAFE.getByte(source) & 0xff;
                    int second = UNSAFE.getByte(source + 1L) & 0xff;
                    unit = bigEndian
                            ? (char) ((first << 8) | second)
                            : (char) (first | (second << 8));
                    source += 2L;
                }
                if (destinationCoder == String.LATIN1) {
                    destination[target] = (byte) unit;
                } else {
                    StringUTF16.putChar(destination, target, unit);
                }
            }
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    long nativePayloadBytes() {
        return Math.max(1L, Math.multiplyExact((long) length, storageWidth));
    }

    boolean contentEqualsCodePoints(
            int[] source, int offset, int count, int utf16Length, byte targetCoder) {
        Objects.requireNonNull(source, "source");
        Objects.checkFromIndexSize(offset, count, source.length);
        if (targetCoder != coder || utf16Length != length) return false;
        int at = 0;
        for (int index = 0; index < count; index++) {
            int cp = source[offset + index];
            if (Character.isBmpCodePoint(cp)) {
                if (charAt(at++) != (char) cp) return false;
            } else if (Character.isValidCodePoint(cp)) {
                if (charAt(at++) != Character.highSurrogate(cp)
                        || charAt(at++) != Character.lowSurrogate(cp)) {
                    return false;
                }
            } else {
                return false;
            }
        }
        return at == length;
    }

    boolean contentEqualsCompactBytes(
            byte[] source,
            int sourceOffset,
            int count,
            byte sourceCoder,
            byte targetCoder) {
        Objects.requireNonNull(source, "source");
        if (sourceCoder != String.LATIN1 && sourceCoder != String.UTF16) return false;
        Objects.checkFromIndexSize(sourceOffset, count, source.length >> sourceCoder);
        if (targetCoder != coder || count != length) return false;
        return matchesBytes(source, sourceOffset, count, sourceCoder);
    }

    boolean contentEqualsLatin1Bytes(
            byte[] source, int offset, int count, byte valueCoder) {
        Objects.requireNonNull(source, "source");
        Objects.checkFromIndexSize(offset, count, source.length);
        if (valueCoder != coder || count != length) return false;
        return matchesBytes(source, offset, count, String.LATIN1);
    }

    boolean contentEquals(char[] source, int offset, int count, byte valueCoder) {
        Objects.requireNonNull(source, "source");
        Objects.checkFromIndexSize(offset, count, source.length);
        if (valueCoder != coder || count != length) return false;
        try {
            long origin = Unsafe.ARRAY_CHAR_BASE_OFFSET + ((long) offset << 1);
            int index = matchingHeapPrefix(source, origin, count, String.UTF16);
            if (index < 0) return false;
            if (count - index >= BULK_COPY_THRESHOLD) {
                return matchesWindows(source, offset, index, count);
            }
            for (; index < count; index++) {
                if (source[offset + index] != unitAt(index)) return false;
            }
            return true;
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    boolean contentEquals(byte[] compactValue, byte valueCoder) {
        if (valueCoder != coder || (compactValue.length >> valueCoder) != length) return false;
        if (valueCoder == String.LATIN1 || valueCoder == String.UTF16) {
            return matchesBytes(compactValue, 0, length, valueCoder);
        }
        // A nonstandard coder has no matching raw array layout.
        for (int i = 0; i < length; i++) {
            if (StringUTF16.charAt(compactValue, i) != charAt(i)) return false;
        }
        return true;
    }

    /** Compare a checked heap slice while retaining the native payload through the last read. */
    private boolean matchesBytes(byte[] source, int offset, int count, byte sourceCoder) {
        try {
            long origin = Unsafe.ARRAY_BYTE_BASE_OFFSET + ((long) offset << sourceCoder);
            int index = matchingHeapPrefix(source, origin, count, sourceCoder);
            if (index < 0) return false;
            if (count - index >= BULK_COPY_THRESHOLD) {
                return matchesWindows(source, offset, index, count, sourceCoder);
            }
            for (; index < count; index++) {
                char candidate = sourceCoder == String.LATIN1
                        ? (char) (source[offset + index] & 0xff)
                        : StringUTF16.charAt(source, offset + index);
                if (candidate != unitAt(index)) return false;
            }
            return true;
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    /** Compares the units from {@code index} on through a heap window, many for a native call. */
    private boolean matchesWindows(char[] source, int offset, int index, int count) {
        char[] window = new char[Math.min(count - index, COPY_CHUNK_BYTES >> 1)];
        for (int size; index < count; index += size) {
            size = Math.min(window.length, count - index);
            getChars(index, index + size, window, 0);
            for (int at = 0; at < size; at++) {
                if (source[offset + index + at] != window[at]) return false;
            }
        }
        return true;
    }

    private boolean matchesWindows(
            byte[] source, int offset, int index, int count, byte sourceCoder) {
        char[] window = new char[Math.min(count - index, COPY_CHUNK_BYTES >> 1)];
        for (int size; index < count; index += size) {
            size = Math.min(window.length, count - index);
            getChars(index, index + size, window, 0);
            for (int at = 0; at < size; at++) {
                int place = offset + index + at;
                char candidate = sourceCoder == String.LATIN1
                        ? (char) (source[place] & 0xff)
                        : StringUTF16.getChar(source, place);
                if (candidate != window[at]) return false;
            }
        }
        return true;
    }

    /** Return a verified equal prefix length, or -1 if the bulk comparison found a mismatch. */
    private int matchingHeapPrefix(Object source, long origin, int count, int scale) {
        if (count <= 7 || storageWidth != (1 << scale)
                || (scale != 0 && bigEndian != UNSAFE.isBigEndian())) {
            return 0;
        }
        int mismatch = ArraysSupport.vectorizedMismatch(null, address, source, origin, count, scale);
        // A negative value encodes the number of trailing elements the primitive did not inspect.
        return mismatch >= 0 ? -1 : count - ~mismatch;
    }

    @Override
    M3StringFacts computeFacts() {
        return M3StringFacts.scan(M3String.whole(this));
    }

    @Override
    M3StringFacts computeRangeFacts(int start, int length) {
        Objects.checkFromIndexSize(start, length, this.length);
        if (start == 0 && length == this.length) return facts();
        return M3StringFacts.scan(M3String.range(this, start, length));
    }
}
