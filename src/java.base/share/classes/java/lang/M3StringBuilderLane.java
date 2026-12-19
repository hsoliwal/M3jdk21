/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 * GPLv2 with the Classpath exception.
 */
package java.lang;

import jdk.internal.util.ArraysSupport;

import static java.lang.String.LATIN1;
import static java.lang.String.UTF16;

//FLLDCIM: R5-BUILDER \u2014 composite lane (pieces + flat chunks; bounded search/reverse/middle edits)
/**
 * Composite lane of an {@link AbstractStringBuilder}: appended M3 Strings are kept as pieces
 * (references to the caller's immutable String plus a packed range) instead of being copied into
 * the flat buffer, and {@code toString()} composes the pieces and the flat chunks between them into
 * one balanced M3 tuple through {@link M3StringPool#concat} with no flat copy of piece content.
 *
 * <p>While a lane is attached, the builder's {@code value}/{@code count} hold only the flat chunks,
 * in order; piece {@code i} sits logically just before flat offset {@code flatAt[i]}. Flat appends
 * (chars, numbers, short Strings) therefore run the stock code unchanged. Indexed code-unit and
 * code-point readers translate positions through {@code logicalEnd} without copying piece text.
 * Search reads these coordinates without materializing them, and reverse publishes immutable
 * bounded chunks only after the complete replacement lane has been staged successfully.
 * String middle edits retain unaffected immutable ranges and snapshot surviving flat chunks.
 * Other readers and editors call {@link #flatten}, which materializes the logical content into a
 * buffer of the capacity the stock builder would have had ({@link #virtualCapacity}) and detaches
 * the lane, or read a detached copy ({@link #detached}, {@link #copyOut}) when they must not mutate
 * the builder.</p>
 *
 * <p>DOOP: parallel lanes ({@code text}, {@code span}, {@code flatAt}, {@code logicalEnd}) plus one
 * int of state bits; no per-piece objects. Pattern donor: apple/swift-collections
 * {@code Rope.Builder} (Apache-2.0, Swift, pattern only): undersized items coalesce into the pending
 * chunk, committed items stack, {@code finalize} folds the stack into one rope. Indexed reads use
 * the separate occurrence-coordinate and binary-search concepts reviewed in Apache NetBeans
 * {@code OffsetGapList}/{@code FlyOffsetGapList}; no NetBeans source body is copied.</p>
 */
final class M3StringBuilderLane {
    /** Smallest appended range that becomes a piece; shorter ranges are copied as stock. */
    static final int LIFT_UNITS = 64;
    /** A range must cover at least 1/PIN_RATIO of its source String (pool-bounds rule). */
    static final int PIN_RATIO = 8;
    /** Upper bound on transient UTF-16 scratch and each copied immutable edit/reverse chunk. */
    private static final int COPY_CHUNK_UNITS = 1024;

    /** Some piece is UTF16-coded (its content may still be Latin-1 when it is a range). */
    private static final int UTF16_PIECE = 1;

    private String[] text;
    private long[] span;
    private int[] flatAt;
    /** Nondecreasing logical end offsets, including forced empty pieces. */
    private int[] logicalEnd;
    private int pieces;
    /** Sum of piece lengths. */
    int units;
    /** Capacity, in chars, that the stock builder would report for the same call sequence. */
    int virtualCapacity;
    private int state;

    private M3String composed;
    private int composedFlat;
    private int composedPieces;
    /** Flat offset where the last flat chunk of the composition starts, if it ends with one. */
    private int composedTail;
    /** Only this thread keeps a composition: one by a racing reader may have missed an edit. */
    private final long maker = Thread.currentThread().threadId();

    /** Pieces and flat units that edits in the middle have visited so far. */
    private long edited;
    /** Visits that a builder may spend on such edits before it becomes flat. */
    private static final int EDIT_VISITS = 1 << 16;

    M3StringBuilderLane(int flatCapacity) {
        this.virtualCapacity = flatCapacity;
        this.text = new String[4];
        this.span = new long[4];
        this.flatAt = new int[4];
        this.logicalEnd = new int[4];
    }

    /** Lift predicate: only admitted M3 Strings, above the threshold, without pinning a huge owner. */
    static boolean liftable(String s, int start, int end) {
        int length = end - start;
        return String.M3_JOINED_STRINGS
                && length >= LIFT_UNITS
                && (long) length * PIN_RATIO >= s.length()
                && s.m3() != null
                && jdk.internal.misc.VM.isBooted()
                && M3String.admissionEnabled();
    }

    /** Appends {@code s[start, start + length)} as a piece before flat offset {@code flatCount}. */
    void push(String s, int start, int length, int flatCount, byte flatCoder) {
        long end = (long) flatCount + units + length;
        checkLength(end, s.coder() == UTF16 ? UTF16 : logicalCoder(flatCoder));
        reserveLogical((int) end, flatCoder);
        if (pieces == text.length) {
            grow();
        }
        text[pieces] = s;
        span[pieces] = ((long) start << 32) | (length & 0xffff_ffffL);
        flatAt[pieces] = flatCount;
        logicalEnd[pieces] = (int) end;
        pieces++;
        units += length;
        if (s.coder() == UTF16) {
            state |= UTF16_PIECE;
        }
    }

    /** Publish replacement lanes only after every allocation and copy succeeds. */
    private void grow() {
        int grown = ArraysSupport.newLength(text.length, 1, text.length);
        String[] newText = java.util.Arrays.copyOf(text, grown);
        long[] newSpan = java.util.Arrays.copyOf(span, grown);
        int[] newFlatAt = java.util.Arrays.copyOf(flatAt, grown);
        int[] newLogicalEnd = java.util.Arrays.copyOf(logicalEnd, grown);
        text = newText;
        span = newSpan;
        flatAt = newFlatAt;
        logicalEnd = newLogicalEnd;
    }

    /**
     * Read one already bounds-checked logical UTF-16 unit without changing the lane or flat buffer.
     * A strict upper bound skips empty pieces and selects either the next piece or its flat prefix.
     */
    char charAt(byte[] flat, byte flatCoder, int index) {
        int piece = firstPieceEndingAfter(index);
        if (piece == pieces) {
            return flatCharAt(flat, flatCoder, index - units);
        }
        long packed = span[piece];
        int start = logicalEnd[piece] - (int) packed;
        if (index >= start) {
            return text[piece].charAt((int) (packed >>> 32) + (index - start));
        }
        int precedingUnits = start - flatAt[piece];
        return flatCharAt(flat, flatCoder, index - precedingUnits);
    }

    private int firstPieceEndingAfter(int index) {
        int low = 0;
        int high = pieces;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (index < logicalEnd[mid]) {
                high = mid;
            } else {
                low = mid + 1;
            }
        }
        return low;
    }

    private static char flatCharAt(byte[] flat, byte flatCoder, int index) {
        return flatCoder == LATIN1
                ? (char) (flat[index] & 0xff)
                : StringUTF16.charAt(flat, index); // checked, for a racing edit
    }

    /**
     * Move over logical code points without flattening. The caller has checked the starting
     * index. A Latin-1 run has one unit per point; a UTF-16 pair may cross a run boundary.
     */
    int offsetByCodePoints(byte[] flat, byte flatCoder, int length, int index, int offset) {
        if (offset < -index || offset > length - index) {
            throw new IndexOutOfBoundsException();
        }
        if (offset == 0 || logicalCoder(flatCoder) == LATIN1) {
            return index + offset;
        }
        boolean forward = offset > 0;
        int remaining = Math.abs(offset); // The bounds above exclude Integer.MIN_VALUE.
        int piece = firstPieceEndingAfter(forward ? index : index - 1);
        while (remaining > 0) {
            int unit = forward ? index : index - 1;
            if (unit < 0 || unit >= length) {
                throw new IndexOutOfBoundsException();
            }
            if (forward) {
                while (piece < pieces && logicalEnd[piece] <= unit) piece++;
            } else {
                while (piece > 0 && logicalEnd[piece - 1] > unit) piece--;
            }

            int lo = piece == 0 ? 0 : logicalEnd[piece - 1];
            int hi = length;
            byte[] bytes = flat;
            byte coder = flatCoder;
            int origin;
            if (piece == pieces) {
                origin = lo - units;
            } else {
                long packed = span[piece];
                int start = logicalEnd[piece] - (int) packed;
                if (unit < start) {
                    hi = start;
                    origin = flatAt[piece] - (hi - lo);
                } else {
                    lo = start;
                    hi = logicalEnd[piece];
                    String source = text[piece];
                    bytes = source.value();
                    coder = source.coder();
                    origin = (int) (packed >>> 32);
                }
            }

            if (coder == LATIN1) {
                int take = Math.min(remaining, forward ? hi - index : index - lo);
                index += forward ? take : -take;
                remaining -= take;
            } else {
                int physical = origin + (index - lo);
                int limit = origin + (hi - lo);
                StringUTF16.checkBoundsBeginEnd(origin, limit, bytes); // for a racing edit
                if (forward) {
                    while (remaining > 0 && physical < limit) {
                        char first = StringUTF16.getChar(bytes, physical++);
                        if (Character.isHighSurrogate(first) && physical < limit
                                && Character.isLowSurrogate(StringUTF16.getChar(bytes, physical))) {
                            physical++;
                        }
                        remaining--;
                    }
                    index = lo + (physical - origin);
                    if (index == hi && index < length
                            && Character.isHighSurrogate(StringUTF16.getChar(bytes, physical - 1))
                            && Character.isLowSurrogate(charAt(flat, flatCoder, index))) {
                        index++;
                    }
                } else {
                    while (remaining > 0 && physical > origin) {
                        char last = StringUTF16.getChar(bytes, --physical);
                        if (Character.isLowSurrogate(last) && physical > origin
                                && Character.isHighSurrogate(
                                        StringUTF16.getChar(bytes, physical - 1))) {
                            physical--;
                        }
                        remaining--;
                    }
                    index = lo + (physical - origin);
                    if (index == lo && index > 0
                            && Character.isLowSurrogate(StringUTF16.getChar(bytes, origin))
                            && Character.isHighSurrogate(charAt(flat, flatCoder, index - 1))) {
                        index--;
                    }
                }
            }
        }
        return index;
    }

    /**
     * Count a checked logical range. Count inside each intersecting storage span
     * with the flat JDK kernel. A high/low pair split across two nonempty spans
     * counts once across their join. Neither endpoint can pair outside the range.
     */
    int codePointCount(byte[] flat, byte flatCoder, int begin, int end) {
        int count = end - begin;
        if (count < 2 || logicalCoder(flatCoder) == LATIN1) {
            return count;
        }
        int piece = firstPieceEndingAfter(begin);
        boolean previousHigh = false;
        for (int pos = begin; pos < end; ) {
            byte[] bytes = flat;
            byte coder = flatCoder;
            int preparedCount = -1;
            int offset;
            int limit;
            if (piece == pieces) {
                offset = pos - units;
                limit = end;
            } else {
                long packed = span[piece];
                int pieceStart = logicalEnd[piece] - (int) packed;
                if (pos < pieceStart) {
                    offset = flatAt[piece] - (pieceStart - pos);
                    limit = Math.min(end, pieceStart);
                } else {
                    limit = Math.min(end, logicalEnd[piece]);
                    if (pos == limit) {
                        piece++;
                        continue;
                    }
                    String owner = text[piece++];
                    bytes = owner.value();
                    coder = owner.coder();
                    offset = (int) (packed >>> 32) + (pos - pieceStart);
                    if (String.M3_JOINED_STRINGS && coder == UTF16) {
                        preparedCount = preparedWholeCount(owner, offset, limit - pos);
                    }
                }
            }
            if (coder == UTF16) {
                int size = limit - pos;
                int to = offset + size;
                count -= size - (preparedCount >= 0 ? preparedCount
                        : StringUTF16.codePointCountSB(bytes, offset, to));
                if (previousHigh && Character.isLowSurrogate(StringUTF16.getChar(bytes, offset))) {
                    count--;
                }
                previousHigh = Character.isHighSurrogate(StringUTF16.getChar(bytes, to - 1));
            } else {
                previousHigh = false;
            }
            pos = limit;
        }
        return count;
    }

    /** A complete immutable String may already have a count for its exact M3 descriptor. */
    private static int preparedWholeCount(String owner, int offset, int size) {
        if (offset != 0 || size != owner.length()) return -1;
        M3String storage = owner.m3();
        if (storage == null) return -1;
        M3StringFacts facts = storage.factsIfPrepared();
        return facts == null ? -1 : facts.codePointCount;
    }

    /** Snapshot a checked range without detaching the builder or copying unrelated units. */
    String substring(byte[] flat, byte flatCoder, int from, int end) {
        if (from == end) return "";
        int size = end - from;
        int piece = firstPieceEndingAfter(from);
        if (piece == pieces) {
            return newRangeString(flat, flatCoder, from - units, size);
        }
        long packed = span[piece];
        int pieceEnd = logicalEnd[piece];
        int pieceStart = pieceEnd - (int) packed;
        if (end <= pieceStart) {
            int offset = flatAt[piece] - (pieceStart - from);
            return newRangeString(flat, flatCoder, offset, size);
        }
        if (from >= pieceStart && end <= pieceEnd) {
            String owner = text[piece];
            int offset = (int) (packed >>> 32) + (from - pieceStart);
            return newRangeString(owner.value(), owner.coder(), offset, size);
        }
        byte resultCoder = logicalCoder(flatCoder);
        byte[] result = resultCoder == LATIN1 ? new byte[size] : StringUTF16.newBytesFor(size);
        copyLogical(flat, flatCoder, from, end, result, resultCoder);
        if (String.COMPACT_STRINGS && resultCoder == UTF16) {
            byte[] compressed = new byte[size];
            if (StringUTF16.compress(result, 0, compressed, 0, size) == size) {
                return new String(compressed, LATIN1);
            }
        }
        return new String(result, resultCoder);
    }

    private static String newRangeString(byte[] bytes, byte coder, int offset, int size) {
        return coder == LATIN1 ? StringLatin1.newString(bytes, offset, size)
                : StringUTF16.newString(bytes, offset, size);
    }

    /** Copy a checked logical range from the interleaved flat buffer and immutable pieces. */
    void getChars(byte[] flat, byte flatCoder, int from, int end, char[] dst, int out) {
        if (from == end) {
            return;
        }
        for (int i = firstPieceEndingAfter(from); i < pieces && from < end; i++) {
            long packed = span[i];
            int pieceEnd = logicalEnd[i];
            int pieceStart = pieceEnd - (int) packed;
            if (from < pieceStart) {
                int length = Math.min(end, pieceStart) - from;
                int flatStart = flatAt[i] - (pieceStart - from);
                copyChars(flat, flatCoder, flatStart, length, dst, out);
                from += length;
                out += length;
            }
            if (from < end && from < pieceEnd) {
                int length = Math.min(end, pieceEnd) - from;
                int sourceStart = (int) (packed >>> 32) + (from - pieceStart);
                String source = text[i];
                copyChars(source.value(), source.coder(), sourceStart, length, dst, out);
                from += length;
                out += length;
            }
        }
        if (from < end) {
            copyChars(flat, flatCoder, from - units, end - from, dst, out);
        }
    }

    private static void copyChars(byte[] value, byte coder, int start, int length,
                                  char[] dst, int out) {
        if (coder == LATIN1) {
            StringLatin1.getChars(value, start, start + length, dst, out);
        } else {
            StringUTF16.getChars(value, start, start + length, dst, out);
        }
    }

    /**
     * Exact UTF-16 search without changing the builder. The facts of an existing composed owner
     * may prove that the needle is absent; otherwise an exact search decides. The String search
     * looks at the places inside a long flat chunk or piece in its own bytes, and at the other
     * places in bounded copies of the text. A needle longer than such a copy keeps the two-way
     * search, which needs constant scratch, also for needles too large for bounded precompute.
     * Admission refusal is immaterial.
     */
    int indexOf(byte[] flat, byte flatCoder, int flatCount, String needle, int fromIndex,
            boolean backwards) {
        int needleLength = needle.length(); // Preserve null validation even for an empty source.
        int length = flatCount + units;
        int start;
        if (backwards) {
            start = Math.min(fromIndex, length - needleLength);
            if (start < 0) return -1;
            if (needleLength == 0) return start;
        } else {
            start = Math.max(0, fromIndex);
            if (needleLength == 0) return Math.min(start, length);
            if (start > length - needleLength) return -1;
        }
        M3String cached = composed;
        if (cached != null && composedFlat == flatCount && composedPieces == pieces
                && M3StringPrecomputeBridge.provesAbsent(cached, needle)) {
            return -1;
        }
        if (needleLength <= COPY_CHUNK_UNITS) {
            return backwards ? lastIndexOfSpans(flat, flatCoder, length, needle, start)
                    : indexOfSpans(flat, flatCoder, length, needle, start);
        }
        int first = backwards ? length - needleLength - start : start;
        int found = M3StringSearchPrecompute.twoWay(
                flat, flatCoder, length, this, needle, first, backwards);
        return found < 0 || !backwards ? found : length - needleLength - found;
    }

    // Span k is the flat chunk before piece k / 2 when k is even (the last chunk when k is
    // 2 * pieces), and piece k / 2 when k is odd. Its units are logical [spanStart, spanEnd).

    private int spanStart(int k) {
        int i = k >> 1;
        if ((k & 1) != 0) return logicalEnd[i] - (int) span[i];
        return i == 0 ? 0 : logicalEnd[i - 1];
    }

    private int spanEnd(int k, int length) {
        int i = k >> 1;
        if ((k & 1) != 0) return logicalEnd[i];
        return i < pieces ? logicalEnd[i] - (int) span[i] : length;
    }

    /** The index in its bytes of the first unit of span k. */
    private int spanOrigin(int k) {
        int i = k >> 1;
        if ((k & 1) != 0) return (int) (span[i] >>> 32);
        return i == 0 ? 0 : flatAt[i - 1];
    }

    private byte[] spanBytes(int k, byte[] flat) {
        return (k & 1) == 0 ? flat : text[k >> 1].value();
    }

    private byte spanCoder(int k, byte flatCoder) {
        return (k & 1) == 0 ? flatCoder : text[k >> 1].coder();
    }

    /** The span that holds unit {@code at}, or span 0 when {@code at} is negative. */
    private int spanHolding(int at) {
        int i = firstPieceEndingAfter(at);
        return i < pieces && logicalEnd[i] - (int) span[i] <= at ? 2 * i + 1 : 2 * i;
    }

    /**
     * The first place from {@code next} on. The places are searched in copies, at first of a few
     * places and then of more, as a match may be near. A copy reaches to the end of the span that
     * holds its last unit, as the spans before that one are shorter than a copy. When that span
     * has more than COPY_CHUNK_UNITS places inside it, the copy stops before it and the span is
     * searched in its bytes. Each place is looked at once and in order.
     */
    private int indexOfSpans(byte[] flat, byte flatCoder, int length, String needle, int next) {
        int size = needle.length();
        int chunk = Math.max(64, size); // places for the next copy
        while (next <= length - size) {
            int k = spanHolding(next + Math.min(chunk + size - 2, length - 1 - next));
            int begin = Math.max(next, spanStart(k));
            int end = spanEnd(k, length);
            boolean inPlace = end - begin - size >= COPY_CHUNK_UNITS;
            int high = inPlace ? begin - 1 : end - size;
            int found = next <= high ? copiedIndexOf(flat, flatCoder, needle, next, high) : -1;
            if (found < 0 && inPlace) found = firstInSpan(k, flat, flatCoder, needle, begin, end);
            if (found >= 0) return found;
            next = Math.max(next + 1, end - size + 1); // moves on also when an edit raced
            chunk = Math.min(2 * chunk, COPY_CHUNK_UNITS);
        }
        return -1;
    }

    /**
     * The last place up to {@code next}, like indexOfSpans from the other end. The String
     * search has no lower bound and may also look at the units before a span, so a long span is
     * searched in its bytes only when the units before it there are at most an eighth of its
     * places.
     */
    private int lastIndexOfSpans(byte[] flat, byte flatCoder, int length, String needle, int next) {
        int size = needle.length();
        int chunk = Math.max(64, size); // places for the next copy
        while (next >= 0) {
            int k = spanHolding(next - chunk + 1);
            int begin = spanStart(k);
            int top = Math.min(next, spanEnd(k, length) - size);
            boolean inPlace = top - begin >= COPY_CHUNK_UNITS && spanOrigin(k) <= (top - begin) / 8;
            int low = inPlace ? top + 1 : begin;
            int found = low <= next ? copiedLastIndexOf(flat, flatCoder, needle, low, next) : -1;
            if (found < 0 && inPlace) found = lastInSpan(k, flat, flatCoder, needle, begin, top);
            if (found >= 0) return found;
            next = Math.min(next - 1, begin - 1); // moves on also when an edit raced
            chunk = Math.min(2 * chunk, COPY_CHUNK_UNITS);
        }
        return -1;
    }

    /** The first place of [begin, end - needle length] in the bytes of span k. */
    private int firstInSpan(int k, byte[] flat, byte flatCoder, String needle, int begin, int end) {
        byte[] bytes = spanBytes(k, flat);
        byte coder = spanCoder(k, flatCoder);
        int shift = checkedShift(k, bytes, coder, begin, end);
        int found = String.indexOf(bytes, coder, end + shift, needle, begin + shift);
        return found < 0 ? -1 : found - shift;
    }

    /** The last place of [begin, top] in the bytes of span k. */
    private int lastInSpan(int k, byte[] flat, byte flatCoder, String needle, int begin, int top) {
        byte[] bytes = spanBytes(k, flat);
        byte coder = spanCoder(k, flatCoder);
        int end = top + needle.length();
        int shift = checkedShift(k, bytes, coder, begin, end);
        int found = String.lastIndexOf(bytes, coder, end + shift, needle, top + shift);
        return found < begin + shift ? -1 : found - shift; // it may find a place before the span
    }

    /** What to add to a logical index of span k to get its index in the span's bytes. */
    private int checkedShift(int k, byte[] bytes, byte coder, int begin, int end) {
        int shift = spanOrigin(k) - spanStart(k);
        // Compiled String searches do not check their reads, and a racing edit may move a span.
        String.checkBoundsBeginEnd(begin + shift, end + shift, bytes.length >> coder);
        return shift;
    }

    /** The first place in [low, high], searched in copies of up to COPY_CHUNK_UNITS places. */
    private int copiedIndexOf(byte[] flat, byte flatCoder, String needle, int low, int high) {
        byte coder = logicalCoder(flatCoder);
        int size = needle.length();
        byte[] copy = new byte[(Math.min(COPY_CHUNK_UNITS, high - low + 1) + size - 1) << coder];
        for (int at = low, places; at <= high; at += places) {
            places = Math.min(COPY_CHUNK_UNITS, high - at + 1);
            copyLogical(flat, flatCoder, at, at + places + size - 1, copy, coder);
            int found = String.indexOf(copy, coder, places + size - 1, needle, 0);
            if (found >= 0) return at + found;
        }
        return -1;
    }

    /** The last place in [low, high], searched in copies of up to COPY_CHUNK_UNITS places. */
    private int copiedLastIndexOf(byte[] flat, byte flatCoder, String needle, int low, int high) {
        byte coder = logicalCoder(flatCoder);
        int size = needle.length();
        byte[] copy = new byte[(Math.min(COPY_CHUNK_UNITS, high - low + 1) + size - 1) << coder];
        for (int top = high, at; top >= low; top = at - 1) {
            at = Math.max(low, top - COPY_CHUNK_UNITS + 1);
            copyLogical(flat, flatCoder, at, top + size, copy, coder);
            int found = String.lastIndexOf(copy, coder, top + size - at, needle, top - at);
            if (found >= 0) return at + found;
        }
        return -1;
    }

    /** Copies the logical units [from, end) to the start of dst, in the coder dstCoder. */
    private void copyLogical(byte[] flat, byte flatCoder, int from, int end, byte[] dst,
            byte dstCoder) {
        int out = 0;
        for (int i = firstPieceEndingAfter(from); from < end; i++) {
            int start = i < pieces ? logicalEnd[i] - (int) span[i] : end; // where piece i starts
            if (from < start) { // the flat units [from, stop) before piece i
                int stop = end < start ? end : start;
                int at = i < pieces ? flatAt[i] - (start - from) : from - units;
                out = copyFlat(flat, flatCoder, at, at + stop - from, dst, out, dstCoder);
                from = stop;
            }
            if (from < end) { // the units [from, stop) of piece i
                int stop = end < logicalEnd[i] ? end : logicalEnd[i];
                out = copyPiece(i, from - start, stop - from, dst, out, dstCoder);
                from = stop;
            }
        }
    }

    /** Copies count units of piece i, from its unit offset on, to dst at out; the new out. */
    private int copyPiece(int i, int offset, int count, byte[] dst, int out, byte dstCoder) {
        int at = (int) (span[i] >>> 32) + offset;
        return copyFlat(text[i].value(), text[i].coder(), at, at + count, dst, out, dstCoder);
    }

    /**
     * Reverse UTF-16 exactly as AbstractStringBuilder: existing high/low pairs stay together;
     * unpaired units may form new pairs. Only one bounded scratch array is used. Each emitted
     * String snapshots that scratch without M3 storage: admitting the new text would cost many
     * times the reversal, so {@link #compose} admits it when a String of the text is asked for.
     * All allocations finish before publication, so a failure leaves the original builder and
     * its payload untouched. This copies every logical unit; it does not allocate a whole-builder
     * flat shadow.
     */
    void reverse(AbstractStringBuilder builder) {
        int length = builder.count + units;
        if (length < 2) return;
        byte[] flat = builder.value;
        byte flatCoder = builder.coder;
        M3StringBuilderLane replacement = new M3StringBuilderLane(virtualCapacity);
        replacement.state = state | (flatCoder == UTF16 ? UTF16_PIECE : 0);
        char[] chunk = new char[Math.min(COPY_CHUNK_UNITS, length)];
        for (int end = length, start; end > 0; end = start) {
            start = Math.max(0, end - chunk.length);
            if (start > 0 && Character.isLowSurrogate(charAt(flat, flatCoder, start))
                    && Character.isHighSurrogate(charAt(flat, flatCoder, start - 1))) {
                start++;
            }
            getChars(flat, flatCoder, start, end, chunk, 0);
            reverse(chunk, end - start);
            String piece = M3String.unadmitted(chunk, end - start);
            replacement.push(piece, 0, end - start, 0, flatCoder);
        }
        builder.count = 0;
        builder.m3Lane = replacement;
    }

    /** Reverses the units and then puts the units of each surrogate pair back in order. */
    private static void reverse(char[] units, int count) {
        for (int low = 0, high = count - 1; low < high; low++, high--) {
            char unit = units[low];
            units[low] = units[high];
            units[high] = unit;
        }
        for (int index = 1; index < count; index++) {
            char unit = units[index];
            if ((unit & 0xfc00) == 0xd800 && (units[index - 1] & 0xfc00) == 0xdc00) {
                units[index] = units[index - 1];
                units[index - 1] = unit;
                index++;
            }
        }
    }

    /** Whether further edits in the middle would cost more than one flat copy of the text. */
    boolean editedOften() {
        return edited > EDIT_VISITS + 4L * pieces;
    }

    /** Deletes a checked, nonempty range. */
    void delete(AbstractStringBuilder builder, int start, int end) {
        if (end == builder.count + units) {
            truncate(builder, start);
        } else {
            replace(builder, start, end, "");
        }
    }

    /**
     * Cuts the text to its first {@code length} units. Only the pieces after the cut are visited;
     * the capacity stays what it was.
     */
    void truncate(AbstractStringBuilder builder, int length) {
        while (pieces > 0 && logicalEnd[pieces - 1] - (int) span[pieces - 1] >= length) {
            text[--pieces] = null;
        }
        units = 0;
        if (pieces > 0) {
            int last = pieces - 1;
            if (logicalEnd[last] > length) {
                cutPiece(last, logicalEnd[last] - length);
            }
            units = logicalEnd[last] - flatAt[last];
        }
        builder.count = length - units;
        builder.maybeLatin1 = true;
        composed = null;
    }

    /** Takes {@code cut} units off the end of a piece; a small rest is copied out of its owner. */
    private void cutPiece(int piece, int cut) {
        int start = (int) (span[piece] >>> 32);
        int length = (int) span[piece] - cut;
        String source = text[piece];
        if ((long) length * PIN_RATIO < source.length()) {
            text[piece] = newRangeString(source.value(), source.coder(), start, length);
            start = 0;
        }
        span[piece] = ((long) start << 32) | length;
        logicalEnd[piece] -= cut;
    }

    /**
     * Splice an already checked UTF-16 range. Immutable source spans survive by reference;
     * flat chunks and slices that would retain a disproportionately large owner are copied
     * in bounded chunks. All metadata and payload are staged before publication. This is
     * linear in the number of pieces plus copied units, not a tree-based logarithmic edit.
     */
    void replace(AbstractStringBuilder builder, int start, int end, String inserted) {
        int length = builder.count + units;
        long newLength = (long) length - (end - start) + inserted.length();
        checkLength(newLength,
                inserted.coder() == UTF16 ? UTF16 : logicalCoder(builder.coder));
        M3StringBuilderLane replacement = new M3StringBuilderLane(virtualCapacity);
        replacement.state = state | (builder.coder == UTF16 ? UTF16_PIECE : 0);
        replacement.edited = edited + pieces + builder.count;
        // Stock replace/insert grows using the old coder, before the inserted String inflates it.
        replacement.reserveLogical((int) newLength, builder.coder);
        copyRange(builder, 0, start, replacement);
        replacement.pushRange(inserted, 0, inserted.length(), builder.coder);
        copyRange(builder, end, length, replacement);
        if (inserted.coder() == UTF16) replacement.state |= UTF16_PIECE;
        builder.count = 0;
        builder.m3Lane = replacement;
        builder.maybeLatin1 = true;
    }

    /** Transfer surviving intervals in their original interleaved flat/piece order. */
    private void copyRange(AbstractStringBuilder builder, int start, int end,
            M3StringBuilderLane replacement) {
        int logical = 0;
        int flat = 0;
        for (int i = 0; i < pieces && logical < end; i++) {
            int flatEnd = flatAt[i];
            int next = logical + flatEnd - flat;
            int from = Math.max(start, logical);
            int to = Math.min(end, next);
            if (from < to) {
                replacement.pushFlat(builder.value, builder.coder,
                        flat + from - logical, flat + to - logical);
            }
            logical = next;
            flat = flatEnd;
            long packed = span[i];
            next = logical + (int) packed;
            from = Math.max(start, logical);
            to = Math.min(end, next);
            if (from < to) {
                replacement.pushRange(text[i], (int) (packed >>> 32) + from - logical,
                        to - from, builder.coder);
            }
            logical = next;
        }
        int from = Math.max(start, logical);
        if (from < end) {
            replacement.pushFlat(builder.value, builder.coder,
                    flat + from - logical, flat + end - logical);
        }
    }

    /** A small surviving slice never pins an arbitrarily large original String. */
    private void pushRange(String source, int start, int length, byte flatCoder) {
        if (length == 0) return;
        if ((long) length * PIN_RATIO >= source.length()) {
            push(source, start, length, 0, flatCoder);
            return;
        }
        char[] chunk = new char[Math.min(COPY_CHUNK_UNITS, length)];
        for (int copied = 0; copied < length; ) {
            int size = Math.min(chunk.length, length - copied);
            source.getChars(start + copied, start + copied + size, chunk, 0);
            push(new String(chunk, 0, size), 0, size, 0, flatCoder);
            copied += size;
        }
    }

    /** Snapshot only the surviving mutable flat payload, using bounded UTF-16 scratch. */
    private void pushFlat(byte[] flat, byte flatCoder, int from, int to) {
        char[] chunk = new char[Math.min(COPY_CHUNK_UNITS, to - from)];
        while (from < to) {
            int size = Math.min(chunk.length, to - from);
            for (int i = 0; i < size; i++) chunk[i] = flatCharAt(flat, flatCoder, from + i);
            push(new String(chunk, 0, size), 0, size, 0, flatCoder);
            from += size;
        }
    }

    /** Stock capacity growth for a flat-buffer minimum, applied to the logical length. */
    void reserve(int flatMinimum, byte flatCoder) {
        long logical = (long) flatMinimum + units;
        checkLength(logical, LATIN1);
        reserveLogical((int) logical, flatCoder);
    }

    /** Public {@code ensureCapacity}: the argument is already a logical length. */
    void reserveLogical(int minimumCapacity, byte flatCoder) {
        byte coder = logicalCoder(flatCoder);
        checkLength(minimumCapacity, coder);
        int oldCapacity = virtualCapacity;
        if (minimumCapacity - oldCapacity > 0) {
            int oldLength = oldCapacity << coder;
            int growth = (minimumCapacity << coder) - oldLength;
            int length = ArraysSupport.newLength(oldLength, growth, oldLength + (2 << coder));
            if (length == Integer.MAX_VALUE) {
                throw new OutOfMemoryError("Required length exceeds implementation limit");
            }
            virtualCapacity = length >> coder;
        }
    }

    /**
     * JDK-8387541 for the logical length. A UTF-16 builder holds at most
     * {@code Integer.MAX_VALUE >> 1} chars. Without this check the byte arithmetic of
     * {@link #reserveLogical} overflows and leaves the capacity below the logical length.
     */
    private static void checkLength(long length, byte coder) {
        if (length > Integer.MAX_VALUE >> coder) {
            throw new OutOfMemoryError("Required length exceeds implementation limit");
        }
    }

    byte logicalCoder(byte flatCoder) {
        return (state & UTF16_PIECE) != 0 ? UTF16 : flatCoder;
    }

    /** Copies the logical content (flat chunks and pieces, in order) into {@code dst}. */
    void copyOut(byte[] flat, byte flatCoder, int flatCount, byte[] dst, int dstBegin, byte dstCoder) {
        int from = 0;
        int out = dstBegin;
        for (int i = 0; i < pieces; i++) {
            int at = flatAt[i];
            out = copyFlat(flat, flatCoder, from, at, dst, out, dstCoder);
            from = at;
            long packed = span[i];
            int length = (int) packed;
            text[i].getBytes(dst, (int) (packed >>> 32), out, dstCoder, length);
            out += length;
        }
        copyFlat(flat, flatCoder, from, flatCount, dst, out, dstCoder);
    }

    private static int copyFlat(byte[] src, byte srcCoder, int from, int to,
                                byte[] dst, int out, byte dstCoder) {
        int length = to - from;
        if (length != 0) {
            if (srcCoder == dstCoder) {
                System.arraycopy(src, from << srcCoder, dst, out << dstCoder, length << srcCoder);
            } else { // srcCoder == LATIN1 && dstCoder == UTF16
                StringLatin1.inflate(src, from, dst, out, length);
            }
        }
        return out + length;
    }

    /** Exact-length flat copy for readers that must not mutate the builder (streams, peers). */
    byte[] detached(byte[] flat, byte flatCoder, int flatCount, byte logicalCoder) {
        int length = flatCount + units;
        byte[] copy = logicalCoder == LATIN1 ? new byte[length] : StringUTF16.newBytesFor(length);
        copyOut(flat, flatCoder, flatCount, copy, 0, logicalCoder);
        return copy;
    }

    /** Materializes the builder into a stock-shaped flat buffer and detaches this lane. */
    void flatten(AbstractStringBuilder builder) {
        byte coder = logicalCoder(builder.coder);
        int capacity = virtualCapacity;
        byte[] buffer = coder == LATIN1 ? new byte[capacity] : StringUTF16.newBytesFor(capacity);
        int total = builder.count + units;
        copyOut(builder.value, builder.coder, builder.count, buffer, 0, coder);
        builder.value = buffer;
        builder.coder = coder;
        builder.count = total;
        builder.m3Lane = null;
    }

    /**
     * The balanced composition of flat chunks and pieces, or {@code null} when admission is off
     * or the pool refuses a chunk or a piece (the caller then takes the flat path). A piece
     * without M3 storage, such as a reversed one, is admitted here. Text that was appended since
     * the last composition is added to that one. Flat text appended after its last flat chunk
     * replaces that chunk with a longer one while it stays within {@code COPY_CHUNK_UNITS}, so
     * that appends between compositions do not add a leaf each time.
     */
    M3String compose(byte[] flat, byte flatCoder, int flatCount) {
        boolean keeps = Thread.currentThread().threadId() == maker;
        M3String cached = keeps ? composed : null;
        if (cached != null && composedFlat == flatCount && composedPieces == pieces) {
            return cached;
        }
        if (!jdk.internal.misc.VM.isBooted() || !M3String.admissionEnabled()) {
            return null;
        }
        if (cached != null && (flatCount < composedFlat || pieces < composedPieces)) {
            cached = null; // a shorter text: compose it again
        }
        int first = cached == null ? 0 : composedPieces;
        int from = cached == null ? 0 : composedFlat;
        if (cached != null && first == pieces && flatCount - composedTail <= COPY_CHUNK_UNITS) {
            int tail = composedTail;
            M3String chunk = admitFlat(flat, tail, flatCount - tail, flatCoder);
            if (chunk == null) return null;
            M3String result = M3StringPool.concat(
                    cached.slice(0, cached.length() - (from - tail)), chunk);
            composed = result;
            composedFlat = flatCount;
            return result;
        }
        M3String[] parts = new M3String[((pieces - first) << 1) + 1];
        int n = 0;
        for (int i = first; i < pieces; i++) {
            int at = flatAt[i];
            if (at > from) {
                M3String chunk = admitFlat(flat, from, at - from, flatCoder);
                if (chunk == null) return null;
                parts[n++] = chunk;
            }
            from = at;
            M3String storage = storage(text[i]);
            if (storage == null) return null;
            long packed = span[i];
            int start = (int) (packed >>> 32);
            parts[n++] = storage.slice(start, start + (int) packed);
        }
        if (flatCount > from) {
            M3String chunk = admitFlat(flat, from, flatCount - from, flatCoder);
            if (chunk == null) return null;
            parts[n++] = chunk;
        }
        // Rope.Builder.finalize pattern: fold adjacent pairs level by level (balanced).
        while (n > 1) {
            int w = 0;
            for (int r = 0; r < n; r += 2) {
                parts[w++] = r + 1 < n ? M3StringPool.concat(parts[r], parts[r + 1]) : parts[r];
            }
            n = w;
        }
        M3String result = cached == null ? parts[0] : M3StringPool.concat(cached, parts[0]);
        if (keeps) {
            composed = result;
            composedFlat = flatCount;
            composedPieces = pieces;
            composedTail = from; // flatCount when the composition ends with a piece
        }
        return result;
    }

    /**
     * Admits {@code count} flat units from unit {@code from} on. Another thread may still write
     * the builder (JDK-8311906), and the pool decides the coder and copies the units in separate
     * passes, so it admits a copy of the units, read once.
     */
    private static M3String admitFlat(byte[] flat, int from, int count, byte flatCoder) {
        byte[] units = new byte[count << flatCoder];
        System.arraycopy(flat, from << flatCoder, units, 0, units.length);
        return M3String.admitCompactBytes(units, 0, count, flatCoder);
    }

    private static M3String storage(String piece) {
        M3String storage = piece.m3();
        return storage != null ? storage
                : M3String.admitCompactBytes(piece.value(), 0, piece.length(), piece.coder());
    }

    int pieceCount() {
        return pieces;
    }

    // M3NotYetReceived: foreign CharSequence/array middle edits retain their flat callback path.
    // M3NotYetReceived: eager admission of the pending flat chunk at a chunk threshold.
    // M3NotYetReceived: append(AbstractStringBuilder) transfers the source pieces instead of copying.
}
