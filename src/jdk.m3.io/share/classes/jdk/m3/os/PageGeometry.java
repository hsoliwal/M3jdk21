// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.os;

import java.util.Objects;
import java.util.Optional;

/**
 * Exact, read-only OS-page alignment calculations for M3FS, mapped M3 String
 * segments, native memory and other owners of file-backed byte ranges.
 *
 * <p>There is no 4096-byte default. A measured instance must come from an
 * ABI-qualified {@link OSCapabilities.Snapshot}; an explicitly supplied page
 * size is <em>planning input</em>, not hardware discovery or native admission.
 * This class never opens/maps a file, allocates pages, or enables a backend.
 * In particular, a FileChannel mapping may use the unrounded {@code mapBytes}
 * while the kernel covers {@code pageSpanBytes} of address space: extending a
 * file to the rounded span is neither required nor authorized here. Native
 * mapping offset granularity is a <em>separate input</em> from page size:
 * Windows MapViewOfFile commonly requires 64-KiB allocation granularity even
 * when memory pages are 4 KiB. No default or guessed granularity is used.</p>
 *
 * <p>Methods accept nonnegative byte offsets. Arithmetic overflow is refused
 * rather than wrapping into another file coordinate or mapping size.</p>
 */
public final class PageGeometry {
    private static final int MIN_PAGE_BYTES = 512;
    private static final int MAX_PAGE_BYTES = 1 << 20;
    private final int pageBytes;
    private final long pageMask;

    private PageGeometry(int pageBytes) {
        this.pageBytes = pageBytes;
        this.pageMask = pageBytes - 1L;
    }

    /**
     * For deterministic, caller-declared planning and tests only: does not
     * establish the actual page size of any OS or authorize native calls.
     */
    public static PageGeometry forPlanning(int pageBytes) {
        if (pageBytes < MIN_PAGE_BYTES || pageBytes > MAX_PAGE_BYTES ||
                (pageBytes & (pageBytes - 1)) != 0) {
            throw new IllegalArgumentException("page size must be a power of two in [512, 1048576]");
        }
        return new PageGeometry(pageBytes);
    }

    /**
     * Returns empty when the actual process page size has not been measured
     * by the qualified native backend. Android, iOS and BSD do not
     * inherit a presumed Linux page size or a caller-supplied planning size.
     */
    public static Optional<PageGeometry> measured(OSCapabilities.Snapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        int pageSize = snapshot.pageSizeBytes();
        return !snapshot.nativeLoaded() || pageSize == 0
                ? Optional.empty() : Optional.of(forPlanning(pageSize));
    }

    public int pageBytes() { return pageBytes; }

    public boolean isPageAligned(long byteOffset) {
        nonnegative(byteOffset, "byteOffset");
        return (byteOffset & pageMask) == 0;
    }

    public long alignDown(long byteOffset) {
        nonnegative(byteOffset, "byteOffset");
        return byteOffset & ~pageMask;
    }

    /** Rounds up without sign overflow; an unrepresentable result throws. */
    public long alignUp(long byteOffset) {
        nonnegative(byteOffset, "byteOffset");
        long remainder = byteOffset & pageMask;
        return remainder == 0 ? byteOffset
                : Math.addExact(byteOffset, pageBytes - remainder);
    }

    /** Offset inside a page, never a guessed physical page address. */
    public int offsetInPage(long byteOffset) {
        nonnegative(byteOffset, "byteOffset");
        return (int) (byteOffset & pageMask);
    }

    /** Nonnegative logical page number; not an OS physical page-frame number. */
    public long logicalPageIndex(long byteOffset) {
        nonnegative(byteOffset, "byteOffset");
        return byteOffset / pageBytes;
    }

    /**
     * Plans a nonempty file-backed range without mapping it. The caller MUST
     * supply the native mapping-offset granularity from a qualified backend,
     * e.g. a positive {@link OSCapabilities.Snapshot#mappingOffsetGranularityBytes()} result.
     * On POSIX this is commonly the page size; on Windows it can be 64 KiB
     * when the physical page size is 4 KiB. The actual mapping length is
     * measured from the granularity-aligned start to the logical end, not
     * the rounded virtual page span. This avoids treating the last partial
     * page as additional file content.
     *
     * @param mappingOffsetGranularityBytes actual backend alignment (power of
     *        two, at least pageBytes), supplied explicitly by the caller
     * @throws IllegalArgumentException for negative coordinates, zero length,
     *                                  or invalid mapping alignment
     * @throws ArithmeticException if an end, map length or rounded span
     *                             exceeds the signed-long address space
     */
    public MappingWindow planWindow(long bytePosition, long requestedBytes,
                                    int mappingOffsetGranularityBytes) {
        nonnegative(bytePosition, "bytePosition");
        if (requestedBytes <= 0) {
            throw new IllegalArgumentException("requestedBytes must be positive");
        }
        // Mapping offset granularity can exceed the page size on Windows.
        // A POSIX caller may supply the measured page size after qualifying
        // its native mapping backend. Never derive a Windows value from pageBytes.
        if (mappingOffsetGranularityBytes < pageBytes ||
                (mappingOffsetGranularityBytes & (mappingOffsetGranularityBytes - 1)) != 0 ||
                mappingOffsetGranularityBytes > (1 << 30)) {
            throw new IllegalArgumentException("invalid native mapping offset granularity");
        }
        long logicalEnd = Math.addExact(bytePosition, requestedBytes);
        long mappingMask = mappingOffsetGranularityBytes - 1L;
        long alignedStart = bytePosition & ~mappingMask;
        int viewOffset = (int) (bytePosition & mappingMask);
        long mapBytes = Math.addExact(requestedBytes, (long) viewOffset);
        long spanBytes = alignUp(mapBytes);
        // Verify the absolute end of the rounded virtual span too: a length
        // that fits a long can still overflow when added to the file offset.
        Math.addExact(alignedStart, spanBytes);
        if (Math.addExact(alignedStart, mapBytes) != logicalEnd) {
            throw new AssertionError("inconsistent mapping span");
        }
        return new MappingWindow(alignedStart, viewOffset, requestedBytes,
                mapBytes, spanBytes);
    }

    private static void nonnegative(long value, String label) {
        if (value < 0) throw new IllegalArgumentException(label + " must be nonnegative");
    }

    /** Immutable result: no native address, lifetime ownership, or file handle. */
    public static final class MappingWindow {
        private final long alignedFileOffset;
        private final int viewOffsetBytes;
        private final long requestedBytes;
        private final long mapBytes;
        private final long pageSpanBytes;

        private MappingWindow(long alignedFileOffset, int viewOffsetBytes,
                              long requestedBytes, long mapBytes, long pageSpanBytes) {
            this.alignedFileOffset = alignedFileOffset;
            this.viewOffsetBytes = viewOffsetBytes;
            this.requestedBytes = requestedBytes;
            this.mapBytes = mapBytes;
            this.pageSpanBytes = pageSpanBytes;
        }

        public long alignedFileOffset() { return alignedFileOffset; }
        public int viewOffsetBytes() { return viewOffsetBytes; }
        public long requestedBytes() { return requestedBytes; }
        /** Bytes requested from an OS mapper; not rounded up beyond EOF. */
        public long mapBytes() { return mapBytes; }
        /** Rounded virtual coverage for page-level accounting only. */
        public long pageSpanBytes() { return pageSpanBytes; }
    }
}
