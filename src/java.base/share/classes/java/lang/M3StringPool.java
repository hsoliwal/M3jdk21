/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 * Modified 2026-11-15: share canonical immediate owners for eligible single-unit admission.
 * Modified 2026-11-17: in-memory lexicon coordinate (Lexicon.pack, lexiconId, entryId),
 * ported from Synexia dictshared LexiconCoordinate (Apache-2.0, same owner).
 * Modified 2026-12-05: admit M3LEX001 version 3 and reuse its verified mapped direct-index
 * geometry (M3LXIDX2), restored from unmerged M3JDK 21 commit ee826c01803a; the heap
 * buildExact path remains the fallback.
 * Modified 2026-12-18: copyBytesFromPath reports whether it copied a whole UTF-16 leaf.
 * Modified 2026-12-18: LOCAL buckets are found without a lambda, so the VM also starts with
 * M3 String storage and without compact strings.
 * Modified 2026-12-18: copyBytesFromPath copies the repeated half of a high tuple once.
 * Modified 2026-12-19: internCompactBytes mixes two-byte units from a char window.
 * GPLv2 with the Classpath exception.
 */
package java.lang;

import java.io.FileInputStream;
import java.io.IOException;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.CRC32C;
import jdk.internal.access.JavaLangRefAccess;
import jdk.internal.access.SharedSecrets;
import jdk.internal.misc.Unsafe;
import jdk.internal.misc.VM;
import sun.nio.ch.DirectBuffer;

/**
 * Canonical owner pool for M3String.
 *
 * <p>Scalar payload is either read-only mapped storage or weakly interned VM-local native memory. Java
 * byte[]/char[] values are admission or compatibility shadows only and are never retained here.
 * Tuple nodes retain only child M3 coordinates and form a persistent immutable DAG.</p>
 *
 * <p>Bounds. The native bytes retained by VM-local scalar owners are capped by
 * {@code -Dm3.string.pool.maxBytes} (default {@code Runtime.maxMemory()}, the MaxDirectMemorySize
 * default); every multi-unit admission reserves its bytes before allocating and a reclaimed block
 * returns them through the local reference queue. On exhaustion the admission takes the
 * {@code java.nio.Bits.reserveMemory} route (drain the queue, wait for reference processing, one
 * {@code System.gc()}, bounded back-off retries) and, if the budget is still short, it is refused:
 * the intern methods return {@code null} and the String keeps its flat spelling (lineage invariant
 * 8: precompute absence never changes semantics; no OutOfMemoryError is introduced). A refused
 * cycle holds further GC-assisted cycles off for one second so sustained pressure stays cheap. The
 * single-unit lane is bounded by construction (at most 65,536 atoms, 128 KiB) and never refuses.
 * Canonical tuple retention is capped by {@code -Dm3.string.pool.maxTuples} (default 1,048,576
 * registered entries); beyond the cap a composition still forms its tuple, only without canonical
 * reuse. A lexicon that fails to open is reported once on {@code System.err}, never per call.</p>
 */
final class M3StringPool {
    private static final long LEXICON_MAGIC = 0x4d334c4558303031L;
    private static final int LEXICON_HEADER = 64;
    /** Version-3 optional direct-index trailer: magic, header bytes and binding digest offset. */
    private static final long LEXICON_INDEX_MAGIC = 0x4d334c5849445832L; // M3LXIDX2
    private static final int LEXICON_INDEX_HEADER = 64;
    private static final int LEXICON_INDEX_DIGEST = 32;
    private static final int MAX_LEXICON_BYTES = 1 << 30;
    private static final Unsafe UNSAFE = Unsafe.getUnsafe();

    static final String MAX_LOCAL_BYTES_PROPERTY = "m3.string.pool.maxBytes";
    static final String MAX_RETAINED_TUPLES_PROPERTY = "m3.string.pool.maxTuples";
    static final long DEFAULT_MAX_RETAINED_TUPLES = 1L << 20;
    static final String IMMEDIATE_PROPERTY = "m3.string.immediate";
    /**
     * Short Latin-1 / identifier text is admitted as an {@link M3StringImmediate} owner (no native
     * payload, no bucket) unless {@code -Dm3.string.immediate=false}.
     */
    static final boolean IMMEDIATE_STRINGS = !"false".equals(
            VM.initLevel() >= 1 ? VM.getSavedProperty(IMMEDIATE_PROPERTY) : null);
    /** Native byte budget of the VM-local scalar lane; {@code 0} admits no multi-unit local atom. */
    static final long MAX_LOCAL_BYTES =
            bound(MAX_LOCAL_BYTES_PROPERTY, Runtime.getRuntime().maxMemory());
    /** Registered canonical tuple entries (live or awaiting expunge) the pool keeps at most. */
    static final long MAX_RETAINED_TUPLES =
            bound(MAX_RETAINED_TUPLES_PROPERTY, DEFAULT_MAX_RETAINED_TUPLES);
    /** Bits.reserveMemory uses 9 (about 0.5 s); String admission refuses after 1+2+4+8 ms. */
    private static final int MAX_SLEEPS = 4;
    private static final long SLOW_RESERVE_HOLDOFF_NANOS = 1_000_000_000L;
    /** A range of a tuple this high is copied half by half; the leaf cursor copies lower ones. */
    private static final int HALVES_MIN_HEIGHT = 4;
    /** Chars of the heap window that two-byte units are copied into before they are mixed. */
    private static final int MIX_WINDOW_CHARS = 1 << 11;

    private static final AtomicLong NEXT_LOCAL_ID = new AtomicLong(1L);
    private static final AtomicLong NEXT_TUPLE_ID = new AtomicLong(1L << 40);
    private static final AtomicLong LOCAL_NATIVE_BYTES = new AtomicLong();
    private static final AtomicLong RETAINED_TUPLES = new AtomicLong();

    private static final ConcurrentHashMap<Fingerprint, LocalBucket> LOCAL =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, TupleBucket> TUPLES =
            new ConcurrentHashMap<>();
    private static final ReferenceQueue<M3StringAtom> LOCAL_QUEUE = new ReferenceQueue<>();
    private static final ReferenceQueue<M3StringTuple> TUPLE_QUEUE = new ReferenceQueue<>();

    private static volatile Lexicon lexicon;
    /** Guarded by the class lock: the lexicon failure report is emitted once per VM. */
    private static boolean lexiconFailureReported;
    /** Deadline before which a budget miss is refused without another GC-assisted cycle. */
    private static volatile long nextSlowReserveNanos = System.nanoTime();

    private M3StringPool() {}

    /** Admission only: ordinary String lookup never crosses JNI. */
    private static native ByteBuffer mapLexicon0(
            int descriptor, long handle, long address, long length) throws IOException;

    /** Only an unpublished mapping owned by this admission may be released. */
    private static native boolean unmapLexicon0(long address, long length);

    /**
     * JNI batch concatenation over existing canonical M3String owner/range references.
     *
     * <p>The native code uses a fixed 32-slot stack to combine the already-interned
     * coordinates through this pool's normal canonical concat operation. The Java
     * input array contains references, never a copied joined text payload. Mapped
     * lexicon/OS-shared atoms remain owned by their original retained mapping,
     * and short immediate words remain in their fixed long[] pages. Materialization
     * remains an explicit String/JNI compatibility operation.</p>
     *
     * <p>This is an internal opt-in batch entry point. Normal String concatenation
     * keeps its Java path until installed-image/native performance qualification.</p>
     */
    // FLLDCIM: ATOM - canonical native batch join over fixed-array/view coordinates
    static native M3String concatViewsNative0(M3String[] parts);

    private static String savedProperty(String name) {
        return VM.initLevel() >= 1 ? VM.getSavedProperty(name) : null;
    }

    static void initializeLexicon(String file) {
        if (file == null || file.isEmpty() || lexicon != null) return;
        synchronized (M3StringPool.class) {
            if (lexicon != null) return;
            try {
                lexicon = Lexicon.open(Path.of(file));
            } catch (IOException | RuntimeException failure) {
                if (savedProperty("m3.string.lexicon.baseAddress") != null) {
                    throw new IllegalStateException("Configured fixed M3 lexicon unavailable", failure);
                }
                lexicon = Lexicon.unavailable();
                reportLexiconFailure(file, failure);
            }
        }
    }

    /** Once per VM (class lock held): a missing or corrupt lexicon is a degraded mode, not an error. */
    private static void reportLexiconFailure(String file, Exception failure) {
        if (lexiconFailureReported) return;
        lexiconFailureReported = true;
        java.io.PrintStream err = System.err;
        if (err != null) {
            err.println("M3StringPool: lexicon " + file + " unavailable, continuing without it: "
                    + failure);
        }
    }

    /** Saved-property bound; absent, negative or unparsable values fall back (as MaxDirectMemorySize). */
    static long bound(String property, long fallback) {
        return parseBound(VM.initLevel() >= 1 ? VM.getSavedProperty(property) : null, fallback);
    }

    static long parseBound(String value, long fallback) {
        if (value == null) return fallback;
        try {
            long parsed = Long.parseLong(value);
            return parsed < 0L ? fallback : parsed;
        } catch (NumberFormatException invalid) {
            return fallback;
        }
    }

    static M3String internScalar(byte[] value, byte coder) {
        Objects.requireNonNull(value, "value");
        if (coder != String.LATIN1 && coder != String.UTF16) {
            throw new IllegalArgumentException("invalid String coder");
        }
        if ((value.length >> coder << coder) != value.length) {
            throw new IllegalArgumentException("misaligned String payload");
        }
        return internCompactBytes(value, 0, value.length >> coder, coder);
    }

    static M3String internCodePoints(int[] source, int offset, int count) {
        Objects.requireNonNull(source, "source");
        Objects.checkFromIndexSize(offset, count, source.length);
        if (count == 0) return M3String.empty();

        long utf16LengthLong = 0L;
        boolean latin1 = String.COMPACT_STRINGS;
        for (int index = 0; index < count; index++) {
            int cp = source[offset + index];
            if (Character.isBmpCodePoint(cp)) {
                utf16LengthLong++;
                if (cp > 0xff) latin1 = false;
            } else if (Character.isValidCodePoint(cp)) {
                utf16LengthLong += 2L;
                latin1 = false;
            } else {
                throw new IllegalArgumentException(Integer.toString(cp));
            }
        }

        if (utf16LengthLong > Integer.MAX_VALUE) {
            throw new OutOfMemoryError("UTF16 String size is " + utf16LengthLong);
        }
        int utf16Length = (int) utf16LengthLong;
        byte coder = latin1 ? String.LATIN1 : String.UTF16;
        if (coder == String.UTF16 && utf16Length > StringUTF16.MAX_LENGTH) {
            throw new OutOfMemoryError(
                    "UTF16 String size is " + utf16Length
                            + ", should be less than " + StringUTF16.MAX_LENGTH);
        }

        Lexicon active = lexicon;
        if (active != null && active.available()) {
            int row = active.findCodePoints(source, offset, count, utf16Length);
            if (row >= 0) return M3String.whole(active.atom(row));
        }
        if (IMMEDIATE_STRINGS && coder == String.LATIN1 && utf16Length == count) {
            long packed = M3StringImmediate.packCodePoints(source, offset, count);
            if (packed != M3StringImmediate.NONE) {
                return M3String.whole(M3StringImmediate.of(packed));
            }
        }

        int byteLength = utf16Length << coder;
        long hash64 =
                mix64(0x9e3779b97f4a7c15L ^ coder ^ Integer.toUnsignedLong(byteLength));
        for (int index = 0; index < count; index++) {
            int cp = source[offset + index];
            if (Character.isBmpCodePoint(cp)) {
                hash64 = mix64(hash64 ^ (char) cp);
            } else {
                hash64 = mix64(hash64 ^ Character.highSurrogate(cp));
                hash64 = mix64(hash64 ^ Character.lowSurrogate(cp));
            }
        }
        Fingerprint fingerprint = new Fingerprint(coder, byteLength, hash64);

        expungeLocals();
        long reserved = 0L;
        for (;;) {
            LocalBucket bucket = localBucket(fingerprint);
            synchronized (bucket) {
                if (bucket.retired) continue;
                try {
                    for (Iterator<LocalRef> iterator = bucket.values.iterator(); iterator.hasNext();) {
                        LocalRef reference = iterator.next();
                        M3StringAtom existing = reference.get();
                        if (existing == null) {
                            iterator.remove();
                            reference.releaseNative();
                        } else if (existing.contentEqualsCodePoints(
                                source, offset, count, utf16Length, coder)) {
                            return found(existing, reserved);
                        }
                    }

                    if (reserved != 0L || tryReserve(byteLength)) {
                        M3StringAtom created = null;
                        try {
                            long id = nextId(NEXT_LOCAL_ID, "M3 scalar ID");
                            created = M3StringAtom.localCodePoints(
                                    source, offset, count, utf16Length, coder, id, hash64);
                        } finally {
                            if (created == null) release(byteLength);
                        }
                        return retain(bucket, fingerprint, created, byteLength);
                    }
                } finally {
                    retireEmptyLocalBucket(fingerprint, bucket);
                }
            }
            reserved = reserveSlow(byteLength);
            if (reserved == 0L) return null;
        }
    }

    static M3String internCompactBytes(
            byte[] source, int sourceOffset, int length, byte sourceCoder) {
        Objects.requireNonNull(source, "source");
        if (sourceCoder != String.LATIN1 && sourceCoder != String.UTF16) {
            throw new IllegalArgumentException("invalid source String coder");
        }
        Objects.checkFromIndexSize(sourceOffset, length, source.length >> sourceCoder);
        if (length == 0) return M3String.empty();

        boolean latin1 = String.COMPACT_STRINGS;
        if (latin1 && sourceCoder == String.UTF16) {
            for (int index = 0; index < length; index++) {
                if (StringUTF16.getChar(source, sourceOffset + index) > 0xff) {
                    latin1 = false;
                    break;
                }
            }
        }
        byte targetCoder = latin1 ? String.LATIN1 : String.UTF16;
        if (targetCoder == String.UTF16 && length > StringUTF16.MAX_LENGTH) {
            throw new OutOfMemoryError(
                    "UTF16 String size is " + length
                            + ", should be less than " + StringUTF16.MAX_LENGTH);
        }

        Lexicon active = lexicon;
        if (active != null && active.available()) {
            int row = active.findCompactBytes(source, sourceOffset, length, sourceCoder);
            if (row >= 0) return M3String.whole(active.atom(row));
        }
        if (IMMEDIATE_STRINGS && targetCoder == String.LATIN1) {
            long packed = M3StringImmediate.packCompactBytes(source, sourceOffset, length, sourceCoder);
            if (packed != M3StringImmediate.NONE) {
                return M3String.whole(M3StringImmediate.of(packed));
            }
        }

        int byteLength = length << targetCoder;
        long hash64 =
                mix64(0x9e3779b97f4a7c15L ^ targetCoder ^ Integer.toUnsignedLong(byteLength));
        hash64 = sourceCoder == String.LATIN1
                ? mixLatin1(source, sourceOffset, length, hash64)
                : mixWide(source, sourceOffset, length, hash64);
        Fingerprint fingerprint = new Fingerprint(targetCoder, byteLength, hash64);

        expungeLocals();
        long reserved = 0L;
        for (;;) {
            LocalBucket bucket = localBucket(fingerprint);
            synchronized (bucket) {
                if (bucket.retired) continue;
                try {
                    for (Iterator<LocalRef> iterator = bucket.values.iterator(); iterator.hasNext();) {
                        LocalRef reference = iterator.next();
                        M3StringAtom existing = reference.get();
                        if (existing == null) {
                            iterator.remove();
                            reference.releaseNative();
                        } else if (existing.contentEqualsCompactBytes(
                                source, sourceOffset, length, sourceCoder, targetCoder)) {
                            return found(existing, reserved);
                        }
                    }

                    if (reserved != 0L || tryReserve(byteLength)) {
                        M3StringAtom created = null;
                        try {
                            long id = nextId(NEXT_LOCAL_ID, "M3 scalar ID");
                            created = M3StringAtom.localCompactBytes(
                                    source, sourceOffset, length, sourceCoder, targetCoder, id, hash64);
                        } finally {
                            if (created == null) release(byteLength);
                        }
                        return retain(bucket, fingerprint, created, byteLength);
                    }
                } finally {
                    retireEmptyLocalBucket(fingerprint, bucket);
                }
            }
            reserved = reserveSlow(byteLength);
            if (reserved == 0L) return null;
        }
    }

    static M3String internLatin1Bytes(byte[] source, int offset, int length) {
        Objects.requireNonNull(source, "source");
        Objects.checkFromIndexSize(offset, length, source.length);
        if (length == 0) return M3String.empty();

        byte coder = String.COMPACT_STRINGS ? String.LATIN1 : String.UTF16;
        if (coder == String.UTF16 && length > StringUTF16.MAX_LENGTH) {
            throw new OutOfMemoryError(
                    "UTF16 String size is " + length
                            + ", should be less than " + StringUTF16.MAX_LENGTH);
        }

        Lexicon active = lexicon;
        if (active != null && active.available()) {
            int row = active.findLatin1Bytes(source, offset, length);
            if (row >= 0) return M3String.whole(active.atom(row));
        }
        if (IMMEDIATE_STRINGS && coder == String.LATIN1) {
            long packed = M3StringImmediate.packCompactBytes(source, offset, length, String.LATIN1);
            if (packed != M3StringImmediate.NONE) {
                return M3String.whole(M3StringImmediate.of(packed));
            }
        }

        int byteLength = length << coder;
        long hash64 =
                mix64(0x9e3779b97f4a7c15L ^ coder ^ Integer.toUnsignedLong(byteLength));
        for (int index = 0; index < length; index++) {
            hash64 ^= source[offset + index] & 0xffL;
            hash64 = (hash64 ^ hash64 >>> 30) * 0xbf58476d1ce4e5b9L; // mix64, written out
            hash64 = (hash64 ^ hash64 >>> 27) * 0x94d049bb133111ebL;
            hash64 ^= hash64 >>> 31;
        }
        Fingerprint fingerprint = new Fingerprint(coder, byteLength, hash64);

        expungeLocals();
        long reserved = 0L;
        for (;;) {
            LocalBucket bucket = localBucket(fingerprint);
            synchronized (bucket) {
                if (bucket.retired) continue;
                try {
                    for (Iterator<LocalRef> iterator = bucket.values.iterator(); iterator.hasNext();) {
                        LocalRef reference = iterator.next();
                        M3StringAtom existing = reference.get();
                        if (existing == null) {
                            iterator.remove();
                            reference.releaseNative();
                        } else if (existing.contentEqualsLatin1Bytes(
                                source, offset, length, coder)) {
                            return found(existing, reserved);
                        }
                    }

                    if (reserved != 0L || tryReserve(byteLength)) {
                        M3StringAtom created = null;
                        try {
                            long id = nextId(NEXT_LOCAL_ID, "M3 scalar ID");
                            created = M3StringAtom.localLatin1Bytes(
                                    source, offset, length, coder, id, hash64);
                        } finally {
                            if (created == null) release(byteLength);
                        }
                        return retain(bucket, fingerprint, created, byteLength);
                    }
                } finally {
                    retireEmptyLocalBucket(fingerprint, bucket);
                }
            }
            reserved = reserveSlow(byteLength);
            if (reserved == 0L) return null;
        }
    }

    static M3String internChars(char[] source, int offset, int length) {
        Objects.requireNonNull(source, "source");
        Objects.checkFromIndexSize(offset, length, source.length);
        if (length == 0) return M3String.empty();

        boolean latin1 = String.COMPACT_STRINGS;
        if (latin1) {
            for (int index = 0; index < length; index++) {
                if (source[offset + index] > 0xff) {
                    latin1 = false;
                    break;
                }
            }
        }
        byte coder = latin1 ? String.LATIN1 : String.UTF16;
        if (coder == String.UTF16 && length > StringUTF16.MAX_LENGTH) {
            throw new OutOfMemoryError(
                    "UTF16 String size is " + length
                            + ", should be less than " + StringUTF16.MAX_LENGTH);
        }

        Lexicon active = lexicon;
        if (active != null && active.available()) {
            int row = active.find(source, offset, length);
            if (row >= 0) return M3String.whole(active.atom(row));
        }
        if (IMMEDIATE_STRINGS && coder == String.LATIN1) {
            long packed = M3StringImmediate.packChars(source, offset, length);
            if (packed != M3StringImmediate.NONE) {
                return M3String.whole(M3StringImmediate.of(packed));
            }
        }

        int byteLength = length << coder;
        long hash64 =
                mix64(0x9e3779b97f4a7c15L ^ coder ^ Integer.toUnsignedLong(byteLength));
        for (int index = 0; index < length; index++) {
            hash64 ^= source[offset + index];
            hash64 = (hash64 ^ hash64 >>> 30) * 0xbf58476d1ce4e5b9L; // mix64, written out
            hash64 = (hash64 ^ hash64 >>> 27) * 0x94d049bb133111ebL;
            hash64 ^= hash64 >>> 31;
        }
        Fingerprint fingerprint = new Fingerprint(coder, byteLength, hash64);

        expungeLocals();
        long reserved = 0L;
        for (;;) {
            LocalBucket bucket = localBucket(fingerprint);
            synchronized (bucket) {
                if (bucket.retired) continue;
                try {
                    for (Iterator<LocalRef> iterator = bucket.values.iterator(); iterator.hasNext();) {
                        LocalRef reference = iterator.next();
                        M3StringAtom existing = reference.get();
                        if (existing == null) {
                            iterator.remove();
                            reference.releaseNative();
                        } else if (existing.contentEquals(source, offset, length, coder)) {
                            return found(existing, reserved);
                        }
                    }

                    if (reserved != 0L || tryReserve(byteLength)) {
                        M3StringAtom created = null;
                        try {
                            long id = nextId(NEXT_LOCAL_ID, "M3 scalar ID");
                            created = M3StringAtom.localChars(source, offset, length, coder, id, hash64);
                        } finally {
                            if (created == null) release(byteLength);
                        }
                        return retain(bucket, fingerprint, created, byteLength);
                    }
                } finally {
                    retireEmptyLocalBucket(fingerprint, bucket);
                }
            }
            reserved = reserveSlow(byteLength);
            if (reserved == 0L) return null;
        }
    }

    /**
     * Single-unit lane: bounded by construction (at most 65,536 native atoms, 128 KiB), so its
     * native form is accounted but never refused. Eligible Latin-1 units reuse the same immediate
     * owners as array admission, without native payload. Compositions rely on a non-null result.
     */
    static M3String internUnit(char unit) {
        Lexicon active = lexicon;
        if (active != null && active.available()) {
            int row = active.findUnit(unit);
            if (row >= 0) return M3String.whole(active.atom(row));
        }

        byte coder =
                String.COMPACT_STRINGS && StringLatin1.canEncode(unit)
                        ? String.LATIN1
                        : String.UTF16;
        if (IMMEDIATE_STRINGS && coder == String.LATIN1) {
            long packed = M3StringImmediate.TAG_LATIN1
                    | (1L << M3StringImmediate.LATIN1_LENGTH_SHIFT) | unit;
            return M3String.whole(M3StringImmediate.of(packed));
        }
        int byteLength = 1 << coder;
        long hash64 = mix64(0x9e3779b97f4a7c15L ^ coder ^ Integer.toUnsignedLong(byteLength));
        hash64 = mix64(hash64 ^ unit);
        Fingerprint fingerprint = new Fingerprint(coder, byteLength, hash64);

        expungeLocals();
        for (;;) {
            LocalBucket bucket = localBucket(fingerprint);
            synchronized (bucket) {
                if (bucket.retired) continue;
                try {
                    for (Iterator<LocalRef> iterator = bucket.values.iterator(); iterator.hasNext();) {
                        LocalRef reference = iterator.next();
                        M3StringAtom existing = reference.get();
                        if (existing == null) {
                            iterator.remove();
                            reference.releaseNative();
                        } else if (existing.length == 1
                                && existing.coder == coder
                                && existing.charAt(0) == unit) {
                            return M3String.whole(existing);
                        }
                    }

                    long id = nextId(NEXT_LOCAL_ID, "M3 scalar ID");
                    M3StringAtom created = M3StringAtom.localUnit(unit, coder, id, hash64);
                    long retainedBytes = created.nativePayloadBytes();
                    LOCAL_NATIVE_BYTES.addAndGet(retainedBytes);
                    return retain(bucket, fingerprint, created, retainedBytes);
                } finally {
                    retireEmptyLocalBucket(fingerprint, bucket);
                }
            }
        }
    }

    static M3String concat(M3String left, M3String right) {
        Objects.requireNonNull(left, "left");
        Objects.requireNonNull(right, "right");
        if (left.length() == 0) return right;
        if (right.length() == 0) return left;
        // An M3 DAG may represent the largest legal logical String without a flat byte array.
        // Reject an unrepresentable combined length with the JDK-compatible size failure
        // before either adjacent-range coalescing or tuple Math.addExact can overflow.
        if ((long) left.length() + right.length() > Integer.MAX_VALUE) {
            throw new OutOfMemoryError("Required length exceeds implementation limit");
        }
        if (left.owner() == right.owner() && left.end() == right.start()) {
            return M3String.range(
                    left.owner(), left.start(), Math.addExact(left.length(), right.length()));
        }
        return concatBalanced(wholeParts(left), wholeParts(right));
    }

    /**
     * A range of a tuple as a composition of whole tuples and scalar ranges. The range itself
     * would keep the tuple it was cut from below the new one: a text that is cut and extended
     * again and again would become a chain with one more link each time.
     */
    private static M3String wholeParts(M3String value) {
        M3StringOwner owner = value.owner();
        int start = value.start();
        int end = value.end();
        while (owner instanceof M3StringTuple tuple && end - start != tuple.length) {
            int split = tuple.left.length();
            if (start < split && end > split) {
                return concat(tuple.left.slice(start, split), tuple.right.slice(0, end - split));
            }
            M3String child = start < split ? tuple.left : tuple.right;
            int shift = start < split ? child.start() : child.start() - split;
            start += shift;
            end += shift;
            owner = child.owner();
        }
        return owner == value.owner() ? value : M3String.range(owner, start, end - start);
    }

    private static M3String concatBalanced(M3String left, M3String right) {
        int leftHeight = height(left);
        int rightHeight = height(right);
        if (leftHeight > rightHeight + 1) {
            M3StringTuple branch = (M3StringTuple) left.owner();
            return balance(branch.left, concatBalanced(branch.right, right));
        }
        if (rightHeight > leftHeight + 1) {
            M3StringTuple branch = (M3StringTuple) right.owner();
            return balance(concatBalanced(left, branch.left), branch.right);
        }
        return internTuple(left, right);
    }

    private static M3String balance(M3String left, M3String right) {
        int leftHeight = height(left);
        int rightHeight = height(right);
        if (leftHeight > rightHeight + 1) {
            M3StringTuple branch = (M3StringTuple) left.owner();
            if (height(branch.left) >= height(branch.right)) {
                return internTuple(branch.left, internTuple(branch.right, right));
            }
            M3StringTuple middle = (M3StringTuple) branch.right.owner();
            return internTuple(
                    internTuple(branch.left, middle.left),
                    internTuple(middle.right, right));
        }
        if (rightHeight > leftHeight + 1) {
            M3StringTuple branch = (M3StringTuple) right.owner();
            if (height(branch.right) >= height(branch.left)) {
                return internTuple(internTuple(left, branch.left), branch.right);
            }
            M3StringTuple middle = (M3StringTuple) branch.left.owner();
            return internTuple(
                    internTuple(left, middle.left),
                    internTuple(middle.right, branch.right));
        }
        return internTuple(left, right);
    }

    private static int height(M3String value) {
        M3StringOwner owner = value.owner();
        return value.start() == 0
                        && value.length() == owner.length
                        && owner instanceof M3StringTuple tuple
                ? tuple.height
                : 0;
    }

    /**
     * Parenthesization-independent tuple interning.
     *
     * <p>The route key is candidate-only. Exact normalized terminal M3 atom owner/range
     * coordinates decide canonical reuse, so route collisions affect lookup cost only. The key
     * covers these coordinates as well as the text: equal texts cut from different offsets are
     * distinct tuples, and a key of the text alone would put them all in one bucket.</p>
     */
    private static M3String internTuple(M3String left, M3String right) {
        expungeTuples();
        int totalLength = Math.addExact(left.length(), right.length());
        int javaHash =
                left.hashCodeValue() * M3String.pow31(right.length()) + right.hashCodeValue();
        byte coder = (byte) (left.coder() | right.coder());
        Long routeKey = tupleRouteKey(left, right, javaHash, totalLength, coder);

        for (;;) {
            TupleBucket bucket = tupleBucket(routeKey);
            synchronized (bucket) {
                if (bucket.retired) continue;
                try {
                    for (Iterator<TupleRef> iterator = bucket.values.iterator(); iterator.hasNext();) {
                        TupleRef reference = iterator.next();
                        M3StringTuple existing = reference.get();
                        if (existing == null) {
                            iterator.remove();
                            RETAINED_TUPLES.decrementAndGet();
                        } else if (existing.length == totalLength
                                && existing.coder == coder
                                && existing.javaHash == javaHash
                                // Identical immutable child coordinates are already an exact proof.
                                // Keep normalized leaf comparison for different parenthesizations.
                                && ((existing.left.sameCoordinate(left)
                                        && existing.right.sameCoordinate(right))
                                    || sameLeafSequence(M3String.whole(existing), left, right))) {
                            return M3String.whole(existing);
                        }
                    }
                    long id = nextId(NEXT_TUPLE_ID, "M3 tuple ID");
                    M3StringTuple created = new M3StringTuple(left, right, id,
                            tupleTextHash64(left, right, javaHash, totalLength, coder));
                    // Retention cap: past it the tuple composes and lives with its String, uncanonical.
                    if (RETAINED_TUPLES.incrementAndGet() <= MAX_RETAINED_TUPLES) {
                        boolean retained = false;
                        try {
                            bucket.values.add(new TupleRef(created, routeKey, bucket));
                            retained = true;
                        } finally {
                            if (!retained) RETAINED_TUPLES.decrementAndGet();
                        }
                    } else {
                        RETAINED_TUPLES.decrementAndGet();
                    }
                    return M3String.whole(created);
                } finally {
                    retireEmptyTupleBucket(routeKey, bucket);
                }
            }
        }
    }

    /** Caller holds this bucket's monitor, including the retired-bucket retry guard. */
    private static void retireEmptyLocalBucket(Fingerprint fingerprint, LocalBucket bucket) {
        if (bucket.values.isEmpty() && LOCAL.remove(fingerprint, bucket)) {
            bucket.retired = true;
        }
    }

    /** Caller holds this bucket's monitor; uncached tuples do not retain empty metadata. */
    private static void retireEmptyTupleBucket(Long routeKey, TupleBucket bucket) {
        if (bucket.values.isEmpty() && TUPLES.remove(routeKey, bucket)) {
            bucket.retired = true;
        }
    }

    /**
     * Returns the bucket of a fingerprint, made if absent, without a lambda: a String can
     * be made here while java.lang.invoke is still being initialized, and a lambda would
     * need it.
     */
    private static LocalBucket localBucket(Fingerprint fingerprint) {
        LocalBucket bucket = LOCAL.get(fingerprint);
        if (bucket == null) {
            LocalBucket made = new LocalBucket();
            bucket = LOCAL.putIfAbsent(fingerprint, made);
            if (bucket == null) {
                bucket = made;
            }
        }
        return bucket;
    }

    /**
     * Returns the bucket of a tuple route key, made if absent, without a lambda, for the
     * reason given at {@code localBucket}. Concatenation reaches here while the class loader
     * builds a class file name, and with system assertions enabled
     * InvokerBytecodeGenerator's initializer concatenates through here as well.
     */
    private static TupleBucket tupleBucket(Long routeKey) {
        TupleBucket bucket = TUPLES.get(routeKey);
        if (bucket == null) {
            TupleBucket made = new TupleBucket();
            bucket = TUPLES.putIfAbsent(routeKey, made);
            if (bucket == null) {
                bucket = made;
            }
        }
        return bucket;
    }

    private static void expungeLocals() {
        LocalRef reference;
        while ((reference = (LocalRef) LOCAL_QUEUE.poll()) != null) {
            LocalBucket bucket = reference.bucket;
            synchronized (bucket) {
                bucket.values.remove(reference);
                reference.releaseNative();
                if (bucket.values.isEmpty() && LOCAL.remove(reference.fingerprint, bucket)) {
                    bucket.retired = true;
                }
            }
        }
    }

    private static void expungeTuples() {
        TupleRef reference;
        while ((reference = (TupleRef) TUPLE_QUEUE.poll()) != null) {
            TupleBucket bucket = reference.bucket;
            synchronized (bucket) {
                if (bucket.values.remove(reference)) RETAINED_TUPLES.decrementAndGet();
                if (bucket.values.isEmpty() && TUPLES.remove(reference.hash64, bucket)) {
                    bucket.retired = true;
                }
            }
        }
    }

    static long localNativeBytes() {
        expungeLocals();
        return LOCAL_NATIVE_BYTES.get();
    }

    static long retainedTuples() {
        expungeTuples();
        return RETAINED_TUPLES.get();
    }

    /** Fast budget reservation (CAS); the caller allocates only after it succeeds. */
    private static boolean tryReserve(long bytes) {
        for (;;) {
            long current = LOCAL_NATIVE_BYTES.get();
            if (bytes > MAX_LOCAL_BYTES - current) return false;
            if (LOCAL_NATIVE_BYTES.compareAndSet(current, current + bytes)) return true;
        }
    }

    private static void release(long bytes) {
        LOCAL_NATIVE_BYTES.addAndGet(-bytes);
    }

    /** A bucket hit while a slow-path reservation is held hands the reservation back. */
    private static M3String found(M3StringAtom existing, long reserved) {
        if (reserved != 0L) release(reserved);
        return M3String.whole(existing);
    }

    /** Publishes a freshly allocated local atom whose bytes are already reserved (bucket lock held). */
    private static M3String retain(
            LocalBucket bucket, Fingerprint fingerprint, M3StringAtom created, long bytes) {
        LocalRef reference = null;
        boolean retained = false;
        try {
            reference = new LocalRef(created, fingerprint, bucket, bytes);
            bucket.values.add(reference);
            // Once published, the queue owns cleanup even if the result wrapper cannot allocate.
            retained = true;
            return M3String.whole(created);
        } finally {
            if (!retained) {
                if (reference == null) {
                    UNSAFE.freeMemory(created.address);
                    release(bytes);
                } else {
                    // Mark the existing record released: a later queue delivery must be harmless.
                    reference.releaseNative();
                }
            }
        }
    }

    private static boolean reserveAfterDrain(long bytes) {
        expungeLocals();
        return tryReserve(bytes);
    }

    /**
     * Back-pressure in the shape of {@code java.nio.Bits.reserveMemory} (adapted: no bucket lock is
     * held, and the terminal step refuses with {@code 0} instead of throwing OutOfMemoryError).
     * Drains the local queue, waits for pending reference processing, triggers one collection and
     * retries with bounded exponential back-off. A failed cycle arms a one-second hold-off during
     * which further misses are refused without another collection. Interrupts are deferred.
     *
     * @return the reserved byte count, or {@code 0} when admission is refused
     */
    private static long reserveSlow(long bytes) {
        if (System.nanoTime() - nextSlowReserveNanos < 0L) return 0L;
        JavaLangRefAccess references = SharedSecrets.getJavaLangRefAccess();
        boolean interrupted = false;
        try {
            for (boolean active = true; active;) {
                try {
                    active = references.waitForReferenceProcessing();
                } catch (InterruptedException deferred) {
                    interrupted = true;
                }
                if (reserveAfterDrain(bytes)) return bytes;
            }
            System.gc();
            for (int sleeps = 0, sleep = 1;;) {
                if (reserveAfterDrain(bytes)) return bytes;
                if (sleeps >= MAX_SLEEPS) break;
                try {
                    if (!references.waitForReferenceProcessing()) {
                        Thread.sleep(sleep);
                        sleep <<= 1;
                        sleeps++;
                    }
                } catch (InterruptedException deferred) {
                    interrupted = true;
                }
            }
            nextSlowReserveNanos = System.nanoTime() + SLOW_RESERVE_HOLDOFF_NANOS;
            return 0L;
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    private static long nextId(AtomicLong sequence, String label) {
        long id = sequence.getAndIncrement();
        if (id <= 0L) throw new IllegalStateException(label + " exhausted");
        return id;
    }

    static long mix64(long value) {
        long mixed = value;
        mixed ^= mixed >>> 30;
        mixed *= 0xbf58476d1ce4e5b9L;
        mixed ^= mixed >>> 27;
        mixed *= 0x94d049bb133111ebL;
        return mixed ^ (mixed >>> 31);
    }

    /**
     * Mixes {@code count} chars of {@code units} from {@code from} on into {@code hash64}, each as
     * mix64 written out: a call costs more than the mixing when interpreted.
     */
    private static long mixChars(char[] units, int from, int count, long hash64) {
        for (int index = from, end = from + count; index < end; index++) {
            hash64 ^= units[index];
            hash64 = (hash64 ^ hash64 >>> 30) * 0xbf58476d1ce4e5b9L;
            hash64 = (hash64 ^ hash64 >>> 27) * 0x94d049bb133111ebL;
            hash64 ^= hash64 >>> 31;
        }
        return hash64;
    }

    /** As mixChars, for {@code count} one-byte units of {@code source} from {@code from} on. */
    private static long mixLatin1(byte[] source, int from, int count, long hash64) {
        for (int index = from, end = from + count; index < end; index++) {
            hash64 ^= source[index] & 0xffL;
            hash64 = (hash64 ^ hash64 >>> 30) * 0xbf58476d1ce4e5b9L;
            hash64 = (hash64 ^ hash64 >>> 27) * 0x94d049bb133111ebL;
            hash64 ^= hash64 >>> 31;
        }
        return hash64;
    }

    /**
     * As mixChars, for {@code count} two-byte units of a String value from unit {@code from} on.
     * The units are copied to a char window a chunk at a time, so no call is made for each unit.
     */
    private static long mixWide(byte[] source, int from, int count, long hash64) {
        char[] window = new char[Math.min(count, MIX_WINDOW_CHARS)];
        for (int index = 0, size; index < count; index += size) {
            size = Math.min(window.length, count - index);
            long at = Unsafe.ARRAY_BYTE_BASE_OFFSET + ((long) (from + index) << 1);
            UNSAFE.copyMemory(source, at, window, Unsafe.ARRAY_CHAR_BASE_OFFSET, (long) size << 1);
            hash64 = mixChars(window, 0, size, hash64);
        }
        return hash64;
    }

    /** Equal normalized leaf coordinates give equal keys, however the parts are grouped. */
    private static long tupleRouteKey(
            M3String left, M3String right, int javaHash, int totalLength, byte coder) {
        long geometry = Long.rotateLeft(Integer.toUnsignedLong(totalLength), 32) ^ coder;
        long route = mix64(Integer.toUnsignedLong(javaHash) ^ geometry);
        return mix64(route ^ M3StringTuple.leafHash(left, right));
    }

    /** Structural hash of a composition: a function of its text and coder only. */
    private static long tupleTextHash64(
            M3String left, M3String right, int javaHash, int totalLength, byte coder) {
        long route = mix64(Integer.toUnsignedLong(javaHash));
        route = mix64(route ^ Long.rotateLeft(Integer.toUnsignedLong(totalLength), 17));
        route = mix64(route ^ coder);

        int edge = Math.min(4, totalLength);
        for (int index = 0; index < edge; index++) {
            route = mix64(route ^ joinedCharAt(left, right, index));
        }
        for (int index = Math.max(edge, totalLength - 4); index < totalLength; index++) {
            route = mix64(route ^ Long.rotateLeft(joinedCharAt(left, right, index), 23));
        }
        return route;
    }

    private static char joinedCharAt(M3String left, M3String right, int index) {
        int leftLength = left.length();
        return index < leftLength
                ? left.charAt(index)
                : right.charAt(index - leftLength);
    }

    /** Leaf identity for canonical tuple comparison; immediate owners are equal by packed text. */
    private static boolean sameLeaf(M3StringOwner left, M3StringOwner right) {
        return left == right || M3StringImmediate.sameText(left, right);
    }

    private static boolean sameLeafSequence(
            M3String existing, M3String left, M3String right) {
        // Identical retained child coordinates already prove this tuple's exact sequence.
        // Re-expanding a shared repeated DAG here can visit billions of logical leaves.
        // Other shapes still use the normalized, collision-safe leaf comparison below.
        if (existing.owner() instanceof M3StringTuple tuple
                && existing.start() == 0 && existing.length() == tuple.length
                && sameLeaf(tuple.left.owner(), left.owner())
                && tuple.left.coordinate() == left.coordinate()
                && sameLeaf(tuple.right.owner(), right.owner())
                && tuple.right.coordinate() == right.coordinate()) {
            return true;
        }
        M3StringLeafCursor candidate = new M3StringLeafCursor(existing, null, true);
        M3StringLeafCursor requested = new M3StringLeafCursor(left, right, true);
        for (;;) {
            boolean candidateNext = candidate.next();
            boolean requestedNext = requested.next();
            if (candidateNext != requestedNext) return false;
            if (!candidateNext) return true;
            if (!sameLeaf(candidate.owner(), requested.owner())
                    || candidate.start() != requested.start()
                    || candidate.length() != requested.length()) {
                return false;
            }
        }
    }

    private static boolean mappedLatin1(long address, int length, boolean bigEndian) {
        for (int index = 0; index < length; index++) {
            long at = address + ((long) index << 1);
            int first = UNSAFE.getByte(at) & 0xff;
            int second = UNSAFE.getByte(at + 1L) & 0xff;
            char unit = bigEndian ? (char) ((first << 8) | second) : (char) (first | (second << 8));
            if (unit > 0xff) return false;
        }
        return true;
    }

    /** The generated methods of a record run through method handles, slow when interpreted. */
    private record Fingerprint(byte coder, int byteLength, long hash64) {
        @Override
        public int hashCode() {
            return 31 * (31 * coder + byteLength) + Long.hashCode(hash64);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Fingerprint that && hash64 == that.hash64
                    && byteLength == that.byteLength && coder == that.coder;
        }
    }

    private static final class LocalBucket {
        final ArrayList<LocalRef> values = new ArrayList<>();
        boolean retired;
    }

    private static final class LocalRef extends WeakReference<M3StringAtom> {
        final Fingerprint fingerprint;
        final LocalBucket bucket;
        final long address;
        final long retainedBytes;
        private boolean released;

        LocalRef(
                M3StringAtom value,
                Fingerprint fingerprint,
                LocalBucket bucket,
                long retainedBytes) {
            super(value, LOCAL_QUEUE);
            this.fingerprint = fingerprint;
            this.bucket = bucket;
            this.address = value.address;
            this.retainedBytes = retainedBytes;
        }

        void releaseNative() {
            if (!released) {
                released = true;
                if (address != 0L) UNSAFE.freeMemory(address);
                release(retainedBytes);
            }
        }
    }

    /**
     * Normalized, immutable owner/range sequence walker for canonical tuple interning.
     *
     * <p>The old walker allocated an M3String.range wrapper for every visited tuple child.
     * Those objects were not payload owners, but on long concatenation DAGs they caused
     * allocation pressure during every exact canonical-identity comparison. Two small
     * private lanes now carry the same strong owner references and primitive coordinates.
     * No native address, Java byte/char payload, or child M3String is retained or copied.
     * The stack grows only when the tuple depth requires it.</p>
     */
    /**
     * The JNI shadow allocation already owns the one contiguous output array.
     * Reuse this pool's canonical owner/range cursor to transfer exact scalar
     * subranges without recursive tuple calls or intermediate text payloads.
     */
    static void copyCharsFromPath(M3StringOwner root, int from, int end,
            char[] destination, int destinationStart) {
        if (from == end) return;
        M3StringLeafCursor path = new M3StringLeafCursor(root, from, end - from, true);
        int target = destinationStart;
        while (path.next()) {
            int count = path.length();
            path.owner().getChars(path.start(), Math.addExact(path.start(), count),
                    destination, target);
            target = Math.addExact(target, count);
        }
    }

    /**
     * {@link #copyCharsFromPath} for bytes in {@code coder}. Returns whether a whole UTF-16
     * scalar owner was copied: owners have the canonical coder, so the text then holds a unit
     * above Latin-1.
     */
    static boolean copyBytesFromPath(M3StringOwner root, int from, int end,
            byte[] destination, int destinationStart, byte coder) {
        if (from == end) return false;
        if (root instanceof M3StringTuple tuple && (from == 0 && end == tuple.length
                || tuple.height >= HALVES_MIN_HEIGHT)) {
            return copyBytesByHalves(tuple, from, end, destination, destinationStart, coder);
        }
        M3StringLeafCursor path = new M3StringLeafCursor(root, from, end - from, true);
        int target = destinationStart;
        boolean wide = false;
        while (path.next()) {
            int count = path.length();
            path.owner().getBytes(path.start(), Math.addExact(path.start(), count),
                    destination, target, coder);
            wide |= path.owner().coder == String.UTF16 && path.start() == 0
                    && count == path.owner().length;
            target = Math.addExact(target, count);
        }
        return wide;
    }

    /**
     * {@link #copyBytesFromPath} of a whole tuple, or of a range of a high one, one half at a
     * time. When both halves are one coordinate, the right half is a copy of the text just
     * copied for the left one, and is copied from {@code destination}: its leaves are not
     * walked again. repeat() builds such tuples, and runs of equal pieces share one canonical
     * tuple. The calls nest as deep as the tuple is high, which is logarithmic in its leaves;
     * a leaf is copied without a cursor.
     */
    private static boolean copyBytesByHalves(M3StringTuple tuple, int from, int end,
            byte[] destination, int destinationStart, byte coder) {
        M3String left = tuple.left;
        int split = left.length();
        if (end <= split) {
            return copyBytesOfPart(left, from, end, destination, destinationStart, coder);
        }
        M3String right = tuple.right;
        if (from >= split) {
            return copyBytesOfPart(right, from - split, end - split,
                    destination, destinationStart, coder);
        }
        boolean wide = copyBytesOfPart(left, from, split, destination, destinationStart, coder);
        int target = destinationStart + split - from;
        if (from == 0 && left.sameCoordinate(right)) {
            System.arraycopy(destination, destinationStart << coder,
                    destination, target << coder, (end - split) << coder);
            return wide;
        }
        return copyBytesOfPart(right, 0, end - split, destination, target, coder) | wide;
    }

    /** Units [from, end) of a child of a tuple, to {@code destination} at {@code target}. */
    private static boolean copyBytesOfPart(M3String part, int from, int end,
            byte[] destination, int target, byte coder) {
        M3StringOwner owner = part.owner();
        int start = part.start();
        if (owner instanceof M3StringTuple) {
            return copyBytesFromPath(owner, start + from, start + end, destination, target, coder);
        }
        owner.getBytes(start + from, start + end, destination, target, coder);
        return owner.coder == String.UTF16 && start + from == 0 && start + end == owner.length;
    }

    private static final class TupleBucket {
        final ArrayList<TupleRef> values = new ArrayList<>();
        boolean retired;
    }

    private static final class TupleRef extends WeakReference<M3StringTuple> {
        final long hash64;
        final TupleBucket bucket;
        TupleRef(M3StringTuple value, long hash64, TupleBucket bucket) {
            super(value, TUPLE_QUEUE);
            this.hash64 = hash64;
            this.bucket = bucket;
        }
    }

    private static final class Lexicon {
        /** Empty compatibility view when optional direct-address metadata is unavailable. */
        private static final int[] NO_EXACT_INDEX = new int[0];
        /** Packed validation geometry: Java hash in bits 0..31, Latin-1 eligibility in bit 32. */
        private static final long LATIN1_GEOMETRY = 1L << Integer.SIZE;
        private final ByteBuffer mapping;
        private final long baseAddress;
        private final int payloadOffset;
        private final int[] offsets;
        private final int[] lengths;
        private final int[] javaHashes;
        private final byte[] coders;
        private final M3FrozenLexiconIndex exactIndex;
        /** Heap row view of {@link #exactIndex}; empty when absent or mapped. */
        private final int[] exactRows;
        private final M3StringAtom[] atoms;
        private final long generation64;
        private final boolean available;
        private boolean bigEndian;
        private long namespaceHigh, namespaceLow;
        private int[] recordOffsets;

        private Lexicon() {
            mapping = null;
            baseAddress = 0L;
            payloadOffset = 0;
            offsets = lengths = javaHashes = new int[0];
            coders = null;
            exactIndex = M3FrozenLexiconIndex.empty();
            exactRows = NO_EXACT_INDEX;
            atoms = new M3StringAtom[0];
            generation64 = 0L;
            available = false;
        }

        private Lexicon(
                ByteBuffer mapping,
                int payloadOffset,
                int[] offsets,
                int[] lengths,
                int[] javaHashes,
                M3StringAtom[] atoms,
                byte[] coders,
                long generation64) {
            this(mapping, payloadOffset, offsets, lengths, javaHashes,
                    atoms, coders, generation64, false);
        }

        private Lexicon(
                ByteBuffer mapping,
                int payloadOffset,
                int[] offsets,
                int[] lengths,
                int[] javaHashes,
                M3StringAtom[] atoms,
                byte[] coders,
                long generation64,
                boolean bigEndian) {
            this(mapping, payloadOffset, offsets, lengths, javaHashes, atoms, coders,
                    generation64, bigEndian, null);
        }

        /**
         * A non-null prepared index is mapped geometry read from the same image. The
         * caller must still prove it with {@link #exactIndexSelectsEveryRow()} before
         * publishing this owner; null builds the heap geometry as before.
         */
        private Lexicon(
                ByteBuffer mapping,
                int payloadOffset,
                int[] offsets,
                int[] lengths,
                int[] javaHashes,
                M3StringAtom[] atoms,
                byte[] coders,
                long generation64,
                boolean bigEndian,
                M3FrozenLexiconIndex preparedIndex) {
            this.mapping = Objects.requireNonNull(mapping, "mapping");
            this.baseAddress = ((DirectBuffer) mapping).address();
            this.payloadOffset = payloadOffset;
            this.offsets = offsets;
            this.lengths = lengths;
            this.javaHashes = javaHashes;
            this.coders = coders;
            this.atoms = atoms;
            this.bigEndian = bigEndian;
            if (preparedIndex != null) {
                this.exactIndex = preparedIndex;
            } else {
                FreezeRows freezeRows = new FreezeRows(this);
                this.exactIndex =
                        M3FrozenLexiconIndex.buildExact(offsets.length, freezeRows, freezeRows);
            }
            // Heap geometry keeps its historical row view. Mapped geometry stays in the
            // image and has no heap row mirror, so this view is then empty.
            this.exactRows = exactIndex.rows();
            this.generation64 = generation64;
            this.available = true;
        }

        static Lexicon unavailable() {
            return new Lexicon();
        }

        boolean available() {
            return available;
        }

        static Lexicon open(Path path) throws IOException {
            String fixed = savedProperty("m3.string.lexicon.baseAddress");
            if (fixed != null) return openFixed(path, fixed);
            try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
                long size = channel.size();
                checkImageSize(size);
                ByteBuffer mapped = channel.map(FileChannel.MapMode.READ_ONLY, 0, size);
                return readMapped(mapped, size);
            }
        }

        private static void checkImageSize(long size) throws IOException {
            if (size < LEXICON_HEADER || size > MAX_LEXICON_BYTES) {
                throw new IOException("MIndex lexicon image size out of bounds");
            }
        }

        /**
         * Opt-in fixed-address admission for an immutable, externally published image.
         * A successful view has VM lifetime; neither a GC cleaner nor file close unmaps it.
         * The publisher must keep the admitted file bytes and length immutable for that lifetime.
         */
        private static Lexicon openFixed(Path path, String fixed) throws IOException {
            final long address;
            try {
                address = Long.decode(fixed);
            } catch (NumberFormatException invalid) {
                throw new IOException("Invalid fixed M3 lexicon base address", invalid);
            }
            if (address <= 0L || (address & 0xffffL) != 0L) {
                throw new IOException("Fixed M3 lexicon base must be positive and 64 KiB aligned");
            }
            String pin = savedProperty("m3.string.lexicon.sha256");
            if (pin == null || pin.length() != 64) {
                throw new IOException("Fixed M3 lexicon requires a full-image SHA-256 pin");
            }
            final byte[] expected;
            try {
                expected = HexFormat.of().parseHex(pin);
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Invalid fixed M3 lexicon SHA-256 pin", invalid);
            }
            ByteBuffer raw = null;
            boolean ownsMapping = false;
            boolean published = false;
            try {
                final Lexicon result;
                // This Java-opened descriptor is the only native input; JNI never reopens a name.
                try (FileInputStream input = new FileInputStream(path.toFile())) {
                    long size = input.getChannel().size();
                    checkImageSize(size);
                    var access = SharedSecrets.getJavaIOFileDescriptorAccess();
                    raw = mapLexicon0(access.get(input.getFD()), access.getHandle(input.getFD()),
                            address, size);
                    if (raw == null || !raw.isDirect() || raw.capacity() != size
                            || ((DirectBuffer) raw).address() != address) {
                        throw new IOException("Native M3 lexicon mapping violated its exact-address contract");
                    }
                    // Own cleanup before any allocation or descriptor-close failure can occur.
                    ownsMapping = true;
                    ByteBuffer mapped = raw.asReadOnlyBuffer();
                    if (!MessageDigest.isEqual(expected, digestFullImage(mapped))) {
                        throw new IOException("Fixed M3 lexicon full-image SHA-256 mismatch");
                    }
                    result = readMapped(mapped, size);
                    if (result.offsets.length != 0 && !result.exactIndex.available()) {
                        throw new IOException(
                                "Fixed M3 lexicon direct-address index unavailable");
                    }
                }
                published = true;
                return result;
            } finally {
                if (ownsMapping && !published) unmapLexicon0(address, raw.capacity());
            }
        }

        private static byte[] digestFullImage(ByteBuffer mapped) {
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                digest.update(mapped.asReadOnlyBuffer());
                return digest.digest();
            } catch (NoSuchAlgorithmException impossible) {
                throw new AssertionError(impossible);
            }
        }

        private static Lexicon readMapped(ByteBuffer mapped, long size) throws IOException {
            mapped.order(ByteOrder.BIG_ENDIAN);
            if (mapped.getLong(0) == 0x53594e4152523031L) {
                return openSharedArena(mapped);
            }
            if (mapped.getLong(0) != LEXICON_MAGIC) {
                throw new IOException("unsupported MIndex lexicon image");
            }
            int version = mapped.getInt(8);
            if (version != 1 && version != 2 && version != 3) {
                throw new IOException("unsupported MIndex lexicon version");
            }
            int count = mapped.getInt(12);
            int directoryBytes = version == 1 ? 8 : 12;
            long payload = mapped.getLong(16);
            long units = mapped.getLong(24);
            long textEnd = size;
            if (version == 3) {
                // Version 3 keeps the v2 directory and payload, then an optional trailer.
                try {
                    textEnd = Math.addExact(payload, Math.multiplyExact(2L, units));
                } catch (ArithmeticException malformed) {
                    throw new IOException("invalid MIndex lexicon dimensions", malformed);
                }
                if (count < 0
                        || payload != LEXICON_HEADER + (long) directoryBytes * count
                        || units < 0
                        || textEnd > size) {
                    throw new IOException("invalid MIndex lexicon dimensions");
                }
            } else if (count < 0
                    || payload != LEXICON_HEADER + (long) directoryBytes * count
                    || payload > size
                    || units < 0
                    || units > (size - payload) / 2
                    || payload + 2L * units != size) {
                throw new IOException("invalid MIndex lexicon dimensions");
            }

            byte[] expected = new byte[32];
            mapped.get(32, expected);
            // The version-3 digest covers the canonical payload only, so its generation
            // identity does not depend on the derived trailer.
            byte[] actual = version == 3
                    ? digestImage(mapped, (int) textEnd)
                    : digestImage(mapped);
            if (!MessageDigest.isEqual(expected, actual)) {
                throw new IOException("MIndex lexicon checksum mismatch");
            }

            int[] offsets = new int[count];
            int[] lengths = new int[count];
            int[] javaHashes = new int[count];
            M3StringAtom[] atoms = new M3StringAtom[count];
            byte[] coders = allocateCoders(count);
            int consumedUnits = 0;
            for (int row = 0; row < count; row++) {
                int entry = LEXICON_HEADER + row * directoryBytes;
                int offset = mapped.getInt(entry);
                int length = mapped.getInt(entry + 4);
                if (offset < 0 || length < 0 || (long) offset + length > units) {
                    throw new IOException("invalid MIndex lexicon record");
                }
                // All v2/v3 UTF-16 payload units must belong to exactly one word.
                // Retain the original v1 record semantics for compatibility.
                if (version >= 2 && offset != consumedUnits) {
                    throw new IOException("noncontiguous MIndex lexicon UTF-16 records");
                }
                consumedUnits = offset + length;
                offsets[row] = offset;
                lengths[row] = length;
                long geometry = scanMappedGeometry(
                        mapped, (int) payload + (offset << 1), length, false);
                int actualHash = (int) geometry;
                javaHashes[row] = version >= 2 ? mapped.getInt(entry + 8) : actualHash;
                if (javaHashes[row] != actualHash) {
                    throw new IOException("MIndex lexicon Java hash mismatch");
                }
                if (coders != null) coders[row] = coderFromGeometry(geometry);
                if (row > 0
                        && compareRecords(
                                        mapped,
                                        (int) payload,
                                        offsets[row - 1],
                                        lengths[row - 1],
                                        offset,
                                        length)
                                >= 0) {
                    throw new IOException("MIndex lexicon must be UTF-16 sorted");
                }
            }
            if (version >= 2 && consumedUnits != units) {
                throw new IOException("unreferenced MIndex lexicon UTF-16 payload");
            }
            long generation64 = ByteBuffer.wrap(actual).getLong();
            if (version == 3) {
                M3FrozenLexiconIndex prepared =
                        mappedExactIndex(mapped, size, (int) textEnd, count, actual);
                if (prepared != null) {
                    Lexicon result = new Lexicon(
                            mapped, (int) payload, offsets, lengths, javaHashes, atoms, coders,
                            generation64, false, prepared);
                    if (result.exactIndexSelectsEveryRow()) return result;
                }
                // Absent, refused or unproven derived geometry: build it in heap as v2 does.
            }
            return new Lexicon(
                    mapped, (int) payload, offsets, lengths, javaHashes, atoms, coders, generation64);
        }

        /**
         * Reads the optional version-3 trailer at {@code indexStart}, the end of the
         * authenticated UTF-16 payload. Returns null, never throws, for an absent,
         * truncated, unknown, malformed or unbound trailer: the geometry is derived
         * metadata, so its refusal leaves the canonical payload admitted.
         *
         * <p>Layout (big-endian): magic M3LXIDX2, seed, displacement count, row slot
         * count, indexed rows (= directory rows), flags (0), then at +32 a SHA-256
         * over the payload digest, trailer bytes [0, 32) and both lanes; the
         * displacement lane and the row lane follow at +64.</p>
         */
        private static M3FrozenLexiconIndex mappedExactIndex(
                ByteBuffer mapped, long size, int indexStart, int count, byte[] payloadDigest) {
            if (size - indexStart < LEXICON_INDEX_HEADER
                    || mapped.getLong(indexStart) != LEXICON_INDEX_MAGIC) {
                return null;
            }
            long seed = mapped.getLong(indexStart + 8);
            int displacementCount = mapped.getInt(indexStart + 16);
            int rowSlotCount = mapped.getInt(indexStart + 20);
            int indexedRows = mapped.getInt(indexStart + 24);
            int flags = mapped.getInt(indexStart + 28);
            if (displacementCount <= 0
                    || rowSlotCount < 2
                    || Integer.bitCount(displacementCount) != 1
                    || Integer.bitCount(rowSlotCount) != 1
                    || rowSlotCount > M3FrozenLexiconIndex.MAX_SLOTS
                    || indexedRows != count
                    || flags != 0) {
                return null;
            }
            long displacementBytes = (long) displacementCount * Integer.BYTES;
            long rowBytes = (long) rowSlotCount * Integer.BYTES;
            if (indexStart + LEXICON_INDEX_HEADER + displacementBytes + rowBytes != size) {
                return null;
            }
            byte[] bound = new byte[32];
            mapped.get(indexStart + LEXICON_INDEX_DIGEST, bound);
            if (!MessageDigest.isEqual(bound, digestIndex(mapped, indexStart, payloadDigest))) {
                return null;
            }
            int displacementOffset = indexStart + LEXICON_INDEX_HEADER;
            M3FrozenLexiconIndex prepared;
            try {
                prepared = M3FrozenLexiconIndex.mapped(
                        mapped,
                        seed,
                        displacementOffset,
                        displacementCount,
                        Math.toIntExact(displacementOffset + displacementBytes),
                        rowSlotCount);
            } catch (IllegalArgumentException | ArithmeticException malformed) {
                return null;
            }
            // Every slot names no row or one directory row, and exactly one slot per row
            // is occupied; the caller then proves that each row selects its own slot.
            int occupied = 0;
            for (int slot = 0; slot < rowSlotCount; slot++) {
                int encoded = prepared.rowAtSlot(slot);
                if (encoded < 0 || encoded > count) return null;
                if (encoded != 0) occupied++;
            }
            return occupied == count ? prepared : null;
        }

        /** Full proof of prepared geometry: every row's own exact key selects that row. */
        private boolean exactIndexSelectsEveryRow() {
            long seed = exactIndex.seed();
            for (int row = 0; row < offsets.length; row++) {
                if (exactIndex.candidateExact(exactKeyForRow(row, seed)) != row + 1) {
                    return false;
                }
            }
            return true;
        }

        int findUnit(char unit) {
            if (!exactIndex.available()) return findUnitBinary(unit);
            int hash = unit;
            long exact = M3FrozenLexiconIndex.exactHashStart(exactIndex.seed(), 1);
            exact = M3FrozenLexiconIndex.exactHashUnit(exact, unit);
            int encoded =
                    exactIndex.candidateExact(M3FrozenLexiconIndex.exactHashFinish(exact));
            if (encoded == 0) return -1;
            int row = (encoded & Integer.MAX_VALUE) - 1;
            if (javaHashes[row] != hash || lengths[row] != 1
                    || mappedUnit(offsets[row], 0) != unit) return -1;
            return encoded < 0 ? findUnitBinary(unit) : row;
        }

        private int findUnitBinary(char unit) {
            int low = 0;
            int high = offsets.length - 1;
            while (low <= high) {
                int middle = (low + high) >>> 1;
                int length = lengths[middle];
                int comparison;
                if (length == 0) {
                    comparison = 1;
                } else {
                    comparison = unit - mappedUnit(offsets[middle], 0);
                    if (comparison == 0) comparison = 1 - length;
                }
                if (comparison == 0) {
                    return middle;
                }
                if (comparison < 0) {
                    high = middle - 1;
                } else {
                    low = middle + 1;
                }
            }
            return -1;
        }

        int findCodePoints(int[] value, int offset, int count, int utf16Length) {
            if (!exactIndex.available()) {
                return findCodePointsBinary(value, offset, count, utf16Length);
            }
            int hash = 0;
            long exact =
                    M3FrozenLexiconIndex.exactHashStart(exactIndex.seed(), utf16Length);
            for (int index = 0; index < count; index++) {
                int point = value[offset + index];
                if (Character.isBmpCodePoint(point)) {
                    char unit = (char) point;
                    hash = 31 * hash + unit;
                    exact = M3FrozenLexiconIndex.exactHashUnit(exact, unit);
                } else {
                    char high = Character.highSurrogate(point);
                    char low = Character.lowSurrogate(point);
                    hash = 31 * hash + high;
                    hash = 31 * hash + low;
                    exact = M3FrozenLexiconIndex.exactHashUnit(exact, high);
                    exact = M3FrozenLexiconIndex.exactHashUnit(exact, low);
                }
            }
            int encoded =
                    exactIndex.candidateExact(M3FrozenLexiconIndex.exactHashFinish(exact));
            if (encoded == 0) return -1;
            int row = (encoded & Integer.MAX_VALUE) - 1;
            if (javaHashes[row] != hash || lengths[row] != utf16Length
                    || compareCodePoints(
                                    value,
                                    offset,
                                    count,
                                    utf16Length,
                                    offsets[row],
                                    lengths[row])
                            != 0) {
                return -1;
            }
            return encoded < 0
                    ? findCodePointsBinary(value, offset, count, utf16Length)
                    : row;
        }

        private int findCodePointsBinary(
                int[] value, int offset, int count, int utf16Length) {
            int low = 0;
            int high = offsets.length - 1;
            while (low <= high) {
                int middle = (low + high) >>> 1;
                int comparison =
                        compareCodePoints(
                                value,
                                offset,
                                count,
                                utf16Length,
                                offsets[middle],
                                lengths[middle]);
                if (comparison == 0) return middle;
                if (comparison < 0) high = middle - 1;
                else low = middle + 1;
            }
            return -1;
        }

        private int compareCodePoints(
                int[] value,
                int offset,
                int count,
                int utf16Length,
                int mappedOffset,
                int mappedLength) {
            int common = Math.min(utf16Length, mappedLength);
            int cpIndex = 0;
            int sourceUnit = 0;
            char pendingLow = 0;
            boolean hasPendingLow = false;

            for (int index = 0; index < common; index++) {
                char left;
                if (hasPendingLow) {
                    left = pendingLow;
                    hasPendingLow = false;
                } else {
                    int cp = value[offset + cpIndex++];
                    if (Character.isBmpCodePoint(cp)) {
                        left = (char) cp;
                    } else {
                        left = Character.highSurrogate(cp);
                        pendingLow = Character.lowSurrogate(cp);
                        hasPendingLow = true;
                    }
                }
                char right = mappedUnit(mappedOffset, index);
                if (left != right) return left - right;
                sourceUnit++;
            }
            return utf16Length - mappedLength;
        }

        int findCompactBytes(byte[] value, int sourceOffset, int logicalLength, byte sourceCoder) {
            if (!exactIndex.available()) {
                return findCompactBytesBinary(value, sourceOffset, logicalLength, sourceCoder);
            }
            int hash = 0;
            long exact =
                    M3FrozenLexiconIndex.exactHashStart(exactIndex.seed(), logicalLength);
            for (int index = 0; index < logicalLength; index++) {
                char unit = sourceCoder == String.LATIN1
                        ? (char) (value[sourceOffset + index] & 0xff)
                        : StringUTF16.charAt(value, sourceOffset + index);
                hash = 31 * hash + unit;
                exact = M3FrozenLexiconIndex.exactHashUnit(exact, unit);
            }
            int encoded =
                    exactIndex.candidateExact(M3FrozenLexiconIndex.exactHashFinish(exact));
            if (encoded == 0) return -1;
            int row = (encoded & Integer.MAX_VALUE) - 1;
            if (javaHashes[row] != hash || lengths[row] != logicalLength
                    || !equalsCompactBytes(
                            value, sourceOffset, logicalLength, sourceCoder, offsets[row])) {
                return -1;
            }
            return encoded < 0
                    ? findCompactBytesBinary(
                            value, sourceOffset, logicalLength, sourceCoder)
                    : row;
        }

        private int findCompactBytesBinary(
                byte[] value, int sourceOffset, int logicalLength, byte sourceCoder) {
            int low = 0;
            int high = offsets.length - 1;
            while (low <= high) {
                int middle = (low + high) >>> 1;
                int common = Math.min(logicalLength, lengths[middle]);
                int comparison = 0;
                for (int index = 0; index < common; index++) {
                    char left =
                            sourceCoder == String.LATIN1
                                    ? (char) (value[sourceOffset + index] & 0xff)
                                    : StringUTF16.charAt(value, sourceOffset + index);
                    comparison = left - mappedUnit(offsets[middle], index);
                    if (comparison != 0) break;
                }
                if (comparison == 0) comparison = logicalLength - lengths[middle];
                if (comparison == 0) return middle;
                if (comparison < 0) high = middle - 1;
                else low = middle + 1;
            }
            return -1;
        }

        int findLatin1Bytes(byte[] value, int offset, int logicalLength) {
            // The exact compact-string atom handles the same Latin-1 source shape;
            // reuse its primitive hash probe and its original binary fallback.
            return findCompactBytes(value, offset, logicalLength, String.LATIN1);
        }

        private int findLatin1BytesBinary(byte[] value, int offset, int logicalLength) {
            int low = 0;
            int high = offsets.length - 1;
            while (low <= high) {
                int middle = (low + high) >>> 1;
                int common = Math.min(logicalLength, lengths[middle]);
                int comparison = 0;
                for (int index = 0; index < common; index++) {
                    comparison =
                            (value[offset + index] & 0xff)
                                    - mappedUnit(offsets[middle], index);
                    if (comparison != 0) break;
                }
                if (comparison == 0) comparison = logicalLength - lengths[middle];
                if (comparison == 0) {
                    return middle;
                }
                if (comparison < 0) {
                    high = middle - 1;
                } else {
                    low = middle + 1;
                }
            }
            return -1;
        }

        int find(char[] value, int offset, int logicalLength) {
            if (!exactIndex.available()) return findBinary(value, offset, logicalLength);
            int hash = 0;
            long exact =
                    M3FrozenLexiconIndex.exactHashStart(exactIndex.seed(), logicalLength);
            for (int index = 0; index < logicalLength; index++) {
                char unit = value[offset + index];
                hash = 31 * hash + unit;
                exact = M3FrozenLexiconIndex.exactHashUnit(exact, unit);
            }
            int encoded =
                    exactIndex.candidateExact(M3FrozenLexiconIndex.exactHashFinish(exact));
            if (encoded == 0) return -1;
            int row = (encoded & Integer.MAX_VALUE) - 1;
            if (javaHashes[row] != hash || lengths[row] != logicalLength
                    || !equalsChars(value, offset, logicalLength, offsets[row])) {
                return -1;
            }
            return encoded < 0 ? findBinary(value, offset, logicalLength) : row;
        }

        private int findBinary(char[] value, int offset, int logicalLength) {
            int low = 0;
            int high = offsets.length - 1;
            while (low <= high) {
                int middle = (low + high) >>> 1;
                int common = Math.min(logicalLength, lengths[middle]);
                int comparison = 0;
                for (int index = 0; index < common; index++) {
                    comparison = value[offset + index] - mappedUnit(offsets[middle], index);
                    if (comparison != 0) break;
                }
                if (comparison == 0) comparison = logicalLength - lengths[middle];
                if (comparison == 0) {
                    return middle;
                }
                if (comparison < 0) {
                    high = middle - 1;
                } else {
                    low = middle + 1;
                }
            }
            return -1;
        }

        /** Exact payload authority after hash/length candidate selection. */
        private boolean equalsCompactBytes(
                byte[] value, int offset, int length, byte coder, int mappedOffset) {
            for (int index = 0; index < length; index++) {
                char unit = coder == String.LATIN1
                        ? (char) (value[offset + index] & 0xff)
                        : StringUTF16.charAt(value, offset + index);
                if (unit != mappedUnit(mappedOffset, index)) return false;
            }
            return true;
        }

        private boolean equalsChars(char[] value, int offset, int length, int mappedOffset) {
            for (int index = 0; index < length; index++) {
                if (value[offset + index] != mappedUnit(mappedOffset, index)) return false;
            }
            return true;
        }

        /**
         * Compatibility test hook: returns the precomputed row lane of the one-candidate index.
         */
        private static int[] buildExactIndex(int[] hashes, int[] lengths) {
            return M3FrozenLexiconIndex.build(hashes, lengths).rows();
        }

        private static byte[] allocateCoders(int count) {
            try {
                return new byte[count];
            } catch (OutOfMemoryError unavailable) {
                return null;
            }
        }

        private static byte coderFromGeometry(long geometry) {
            return String.COMPACT_STRINGS && (geometry & LATIN1_GEOMETRY) != 0L
                    ? String.LATIN1 : String.UTF16;
        }

        M3StringAtom atom(int row) {
            M3StringAtom result = atoms[row];
            if (result != null) {
                return result;
            }
            synchronized (this) {
                result = atoms[row];
                if (result == null) {
                    long address = baseAddress + payloadOffset + (bigEndian ? offsets[row] : ((long) offsets[row] << 1));
                    long id = Long.MIN_VALUE
                            | (generation64 & 0x3fff_ffff_0000_0000L)
                            | Integer.toUnsignedLong(row + 1);
                    result =
                            M3StringAtom.mapped(
                                    mapping,
                                    address,
                                    (byte) 2,
                                    bigEndian,
                                    lengths[row],
                                    coders != null
                                            ? coders[row]
                                            : String.COMPACT_STRINGS
                                                            && mappedLatin1(address, lengths[row], bigEndian)
                                                    ? String.LATIN1
                                                    : String.UTF16,
                                    javaHashes[row],
                                    id,
                                    M3StringPool.mix64(id ^ lengths[row]));
                    atoms[row] = result;
                }
                return result;
            }
        }

        /**
         * In-memory lexicon coordinate: the registry lexicon number in bits 63..32 and the
         * entry, frequency rank + 1, in bits 31..0. Both ids are positive, so 0 is never a
         * coordinate. Ported from the pure functions of the Synexia dictshared
         * LexiconCoordinate (Apache-2.0, same owner); the wire and image-lane codecs are in
         * jdk.m3.text.SharedLexiconExport.
         */
        static long pack(int lexiconId, int entryId) {
            if (lexiconId <= 0 || entryId <= 0) {
                throw new IllegalArgumentException("lexicon coordinate ids must be positive");
            }
            return (long) lexiconId << 32 | entryId;
        }

        /** The registry lexicon number of a coordinate; refuses any value pack cannot return. */
        static int lexiconId(long coordinate) {
            checkCoordinate(coordinate);
            return (int) (coordinate >>> 32);
        }

        /** The entry (rank + 1) of a coordinate; refuses any value pack cannot return. */
        static int entryId(long coordinate) {
            checkCoordinate(coordinate);
            return (int) coordinate;
        }

        private static void checkCoordinate(long coordinate) {
            if ((int) (coordinate >>> 32) <= 0 || (int) coordinate <= 0) {
                throw new IllegalArgumentException("not a lexicon coordinate");
            }
        }

        /** Cold admission hash over the complete immutable row spelling. */
        private long exactKeyForRow(int row, long seed) {
            long hash = M3FrozenLexiconIndex.exactHashStart(seed, lengths[row]);
            for (int index = 0; index < lengths[row]; index++) {
                hash = M3FrozenLexiconIndex.exactHashUnit(
                        hash, mappedUnit(offsets[row], index));
            }
            return M3FrozenLexiconIndex.exactHashFinish(hash);
        }

        /** Exact duplicate test used only while freezing the immutable index. */
        private boolean sameExactRows(int leftRow, int rightRow) {
            int length = lengths[leftRow];
            if (length != lengths[rightRow]) return false;
            int leftOffset = offsets[leftRow];
            int rightOffset = offsets[rightRow];
            for (int index = 0; index < length; index++) {
                if (mappedUnit(leftOffset, index) != mappedUnit(rightOffset, index)) {
                    return false;
                }
            }
            return true;
        }

        /**
         * The row key and duplicate test of a lexicon being frozen. A class, not method
         * references: a lexicon can open while java.lang.invoke is still being initialized
         * (see {@code localBucket}).
         */
        private static final class FreezeRows
                implements M3FrozenLexiconIndex.ExactKeySource, M3FrozenLexiconIndex.ExactEquality {
            private final Lexicon lexicon;

            FreezeRows(Lexicon lexicon) {
                this.lexicon = lexicon;
            }

            @Override
            public long key(int row, long seed) {
                return lexicon.exactKeyForRow(row, seed);
            }

            @Override
            public boolean same(int leftRow, int rightRow) {
                return lexicon.sameExactRows(leftRow, rightRow);
            }
        }

        private char mappedUnit(int offset, int index) {
            long at = bigEndian
                    ? baseAddress + offset + ((long) index << 1)
                    : baseAddress + payloadOffset + ((long) (offset + index) << 1);
            int a = UNSAFE.getByte(at) & 255;
            int b = UNSAFE.getByte(at + 1L) & 255;
            return bigEndian ? (char) ((a << 8) | b) : (char) (a | (b << 8));
        }

        /** Read the existing owner format without creating another arena or copying payloads.
         * Publication contract matches SharedArrayPool: trusted directory, immutable committed
         * records, no external truncation or mutation. This is a fixed snapshot, not a writer.
         * Only language-0 UTF16 scalar records enter ordinary String's language-neutral plane.
         */
        private static Lexicon openSharedArena(ByteBuffer map) throws IOException {
            CRC32C crc = new CRC32C();
            crc.update(map.asReadOnlyBuffer().slice(0, 56));
            if (map.getInt(8) != 1 || map.getLong(56) != crc.getValue()
                    || map.getLong(32) < map.limit() || map.getInt(40) < 0) {
                throw new IOException("invalid SYNARR01 header");
            }
            ArrayList<int[]> records = new ArrayList<>();
            java.util.HashMap<Long, int[]> prior = new java.util.HashMap<>();
            int position = 64, count = 0;
            while (position < map.limit()) {
                if (map.limit() - position < 88) throw new IOException("incomplete SYNARR01 record");
                int total = map.getInt(position+4), width = map.getInt(position+8);
                int language = map.getInt(position+12), units = map.getInt(position+16);
                int parts = map.getInt(position+20), payload = map.getInt(position+28);
                long expected = parts < 0 ? (long)width * units : (long)parts * 16;
                if (map.getInt(position) != 0x41525231 || (width != 1 && width != 2)
                        || units < 0 || parts < -1 || payload < 0 || payload > 64*1024*1024
                        || expected != payload || 88L+payload != total || total > map.limit()-position
                        || map.getLong(position+72) != 0 || (width == 1 && language != 0)
                        || ++count > map.getInt(40)
                        || map.getLong(position+total-8) != (0x434f4d4d49543031L ^ position ^ total)) {
                    throw new IOException("invalid SYNARR01 record");
                }
                crc.reset();crc.update(map.asReadOnlyBuffer().slice(position,64));
                crc.update(map.asReadOnlyBuffer().slice(position+80,payload));
                if (crc.getValue() != map.getLong(position+64)) throw new IOException("SYNARR01 CRC mismatch");
                if (parts >= 0) {
                    long length = 0;
                    for (int i=0;i<parts;i++) {
                        int at=position+80+i*16;int[] atom=prior.get(map.getLong(at));
                        int start=map.getInt(at+8), size=map.getInt(at+12);
                        if(atom==null || atom[0]!=width || atom[2]!=-1 || start<0 || size<=0
                                || (long)start+size>atom[1]) throw new IOException("invalid SYNARR01 tuple");
                        length += size;
                    }
                    if(length!=units)throw new IOException("invalid SYNARR01 tuple length");
                } else if (width==2 && language==0 && units>0) {
                    long geometry = scanMappedGeometry(map, position + 80, units, true);
                    int hash = (int) geometry;
                    if(hash!=map.getInt(position+24))throw new IOException("SYNARR01 hash mismatch");
                    // Every record offset is below the 1 GiB image limit. Its spare sign bit
                    // carries transient validated geometry without increasing per-record scratch.
                    int packedRecord = position | ((geometry & LATIN1_GEOMETRY) != 0L
                            ? Integer.MIN_VALUE : 0);
                    records.add(new int[]{position+80,units,hash,packedRecord});
                }
                prior.put((long)position,new int[]{width,units,parts});position+=total;
            }
            records.sort(new ArenaRecordOrder(map));
            int n=records.size();int[] offsets=new int[n],lengths=new int[n],hashes=new int[n],ids=new int[n];
            M3StringAtom[] atoms = new M3StringAtom[n];
            byte[] coders = allocateCoders(n);
            for(int i=0;i<n;i++){int[] r=records.get(i);offsets[i]=r[0];lengths[i]=r[1];hashes[i]=r[2];ids[i]=r[3]&Integer.MAX_VALUE;if(coders!=null)coders[i]=String.COMPACT_STRINGS&&r[3]<0?String.LATIN1:String.UTF16;}
            Lexicon result=new Lexicon(map,0,offsets,lengths,hashes,atoms,coders,
                    map.getLong(16)^map.getLong(24),true);
            result.namespaceHigh=map.getLong(16);result.namespaceLow=map.getLong(24);
            result.recordOffsets=ids;return result;
        }

        /**
         * Orders arena records {payload offset, units, ...} by their big-endian UTF-16 units,
         * then by length. A class, not a lambda (see {@code localBucket}).
         */
        private static final class ArenaRecordOrder implements Comparator<int[]> {
            private final ByteBuffer map;

            ArenaRecordOrder(ByteBuffer map) {
                this.map = map;
            }

            @Override
            public int compare(int[] a, int[] b) {
                int common = Math.min(a[1], b[1]);
                for (int i = 0; i < common; i++) {
                    int diff = map.getChar(a[0] + i * 2) - map.getChar(b[0] + i * 2);
                    if (diff != 0) return diff;
                }
                return Integer.compare(a[1], b[1]);
            }
        }

        private static int compareRecords(
                ByteBuffer mapped,
                int payloadOffset,
                int leftOffset,
                int leftLength,
                int rightOffset,
                int rightLength) {
            int common = Math.min(leftLength, rightLength);
            for (int index = 0; index < common; index++) {
                char left = mappedChar(mapped, payloadOffset, leftOffset + index);
                char right = mappedChar(mapped, payloadOffset, rightOffset + index);
                if (left != right) {
                    return left - right;
                }
            }
            return leftLength - rightLength;
        }

        /** One validation scan; the packed result is transient and owns no spelling. */
        private static long scanMappedGeometry(
                ByteBuffer mapped, int byteOffset, int length, boolean bigEndian) {
            int hash = 0;
            boolean latin1 = true;
            for (int index = 0; index < length; index++) {
                int at = byteOffset + (index << 1);
                int first = mapped.get(at) & 0xff;
                int second = mapped.get(at + 1) & 0xff;
                char unit = bigEndian
                        ? (char) ((first << 8) | second)
                        : (char) (first | (second << 8));
                hash = 31 * hash + unit;
                latin1 &= unit <= 0xff;
            }
            return Integer.toUnsignedLong(hash) | (latin1 ? LATIN1_GEOMETRY : 0L);
        }

        private static char mappedChar(ByteBuffer mapped, int payloadOffset, int unit) {
            int at = payloadOffset + (unit << 1);
            int low = mapped.get(at) & 0xff;
            int high = mapped.get(at + 1) & 0xff;
            return (char) (low | (high << 8));
        }

        private static byte[] digestImage(ByteBuffer bytes) {
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                digest.update(bytes.asReadOnlyBuffer().slice(0, 32));
                digest.update(
                        bytes.asReadOnlyBuffer()
                                .slice(LEXICON_HEADER, bytes.limit() - LEXICON_HEADER));
                return digest.digest();
            } catch (NoSuchAlgorithmException impossible) {
                throw new AssertionError(impossible);
            }
        }

        /** Version-3 payload digest: header bytes [0, 32) and [64, textEnd). */
        private static byte[] digestImage(ByteBuffer bytes, int textEnd) {
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                digest.update(bytes.asReadOnlyBuffer().slice(0, 32));
                digest.update(
                        bytes.asReadOnlyBuffer().slice(LEXICON_HEADER, textEnd - LEXICON_HEADER));
                return digest.digest();
            } catch (NoSuchAlgorithmException impossible) {
                throw new AssertionError(impossible);
            }
        }

        /**
         * Version-3 trailer binding: the payload digest, trailer bytes [0, 32) and both
         * geometry lanes. It ties the derived index to one exact payload generation.
         */
        private static byte[] digestIndex(ByteBuffer bytes, int indexStart, byte[] payloadDigest) {
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                digest.update(payloadDigest);
                digest.update(bytes.asReadOnlyBuffer().slice(indexStart, LEXICON_INDEX_DIGEST));
                int lanes = indexStart + LEXICON_INDEX_HEADER;
                digest.update(bytes.asReadOnlyBuffer().slice(lanes, bytes.limit() - lanes));
                return digest.digest();
            } catch (NoSuchAlgorithmException impossible) {
                throw new AssertionError(impossible);
            }
        }

        @SuppressWarnings("unused")
        String generation() {
            return HexFormat.of().toHexDigits(generation64);
        }
    }
}
