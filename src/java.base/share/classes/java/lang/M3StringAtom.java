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
    private static final int BULK_COPY_THRESHOLD = 64;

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

    private static void putUnit(long address, byte width, int index, char unit) {
        if (width == 1) {
            UNSAFE.putByte(address + index, (byte) unit);
        } else {
            long at = address + ((long) index << 1);
            UNSAFE.putByte(at, (byte) (unit >>> 8));
            UNSAFE.putByte(at + 1L, (byte) unit);
        }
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
            for (int index = 0; index < length; index++) {
                char unit =
                        sourceCoder == String.LATIN1
                                ? (char) (source[sourceOffset + index] & 0xff)
                                : StringUTF16.charAt(source, sourceOffset + index);
                if (targetCoder == String.LATIN1 && unit > 0xff) {
                    throw new IllegalArgumentException("Latin1 unit out of range");
                }
                javaHash = 31 * javaHash + unit;
                if (width == 1) {
                    UNSAFE.putByte(address + index, (byte) unit);
                } else {
                    long at = address + ((long) index << 1);
                    UNSAFE.putByte(at, (byte) (unit >>> 8));
                    UNSAFE.putByte(at + 1L, (byte) unit);
                }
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
            for (int index = 0; index < length; index++) {
                char unit = (char) (source[offset + index] & 0xff);
                javaHash = 31 * javaHash + unit;
                if (width == 1) {
                    UNSAFE.putByte(address + index, (byte) unit);
                } else {
                    long at = address + ((long) index << 1);
                    UNSAFE.putByte(at, (byte) 0);
                    UNSAFE.putByte(at + 1L, (byte) unit);
                }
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
            for (int index = 0; index < length; index++) {
                char unit = source[offset + index];
                if (coder == String.LATIN1 && unit > 0xff) {
                    throw new IllegalArgumentException("Latin1 unit out of range");
                }
                javaHash = 31 * javaHash + unit;
                if (width == 1) {
                    UNSAFE.putByte(address + index, (byte) unit);
                } else {
                    long at = address + ((long) index << 1);
                    UNSAFE.putByte(at, (byte) (unit >>> 8));
                    UNSAFE.putByte(at + 1L, (byte) unit);
                }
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

        try {
            if (storageWidth == 1 && destinationCoder == String.LATIN1) {
                long source = address + start;
                if (count >= BULK_COPY_THRESHOLD) {
                    long target = (long) Unsafe.ARRAY_BYTE_BASE_OFFSET + destinationStart;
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
