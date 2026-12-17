/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * GPLv2 with the Classpath exception.
 */
package java.lang;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReferenceArray;
import jdk.internal.mindex.M3TQ;
import jdk.internal.misc.Unsafe;

/**
 * Bounded length-proportional operation precompute for canonical M3 String patterns.
 *
 * <p>Unlike {@link M3StringFacts}, this cache may retain O(pattern length) primitive metadata.
 * It never owns pattern text: entries weakly reference the canonical owner and key the exact
 * packed coordinate. Eviction or absence changes performance only.</p>
 */
final class M3StringSearchPrecompute {
    private static final int SLOTS = 256;
    private static final int SLOT_MASK = SLOTS - 1;
    private static final int MAX_PATTERN_UNITS = 8_192;
    private static final int SOURCE_SLOTS = 64;
    private static final int SOURCE_SLOT_MASK = SOURCE_SLOTS - 1;
    private static final int MIN_TRIGRAM_SOURCE_UNITS = 256;
    private static final int MAX_TRIGRAM_SOURCE_UNITS = 32_768;
    /**
     * A flat needle's exact-trigram gate (A42) serves sources of this many units and up: below,
     * the stock search over the whole source costs about what the probes do.
     */
    private static final int FLAT_NEEDLE_GATE_UNITS = 2048;

    private static final AtomicReferenceArray<Entry> CACHE =
            new AtomicReferenceArray<>(SLOTS);
    private static final AtomicReferenceArray<SourceEntry> SOURCE_CACHE =
            new AtomicReferenceArray<>(SOURCE_SLOTS);

    static {
        // A search must not be the first use of these, see System.initPhase3.
        Unsafe.getUnsafe().ensureClassInitialized(FlatFactors.class);
        Unsafe.getUnsafe().ensureClassInitialized(Utf16Order.class);
        Unsafe.getUnsafe().ensureClassInitialized(M3TQ.class);
    }

    private M3StringSearchPrecompute() {}

    /** A maximal suffix and its period, packed as (critical position, period). */
    private static long factor(CharSequence needle, byte[] needleBytes, byte needleCoder,
            int length, boolean backwards, boolean oppositeOrder) {
        int suffix = -1;
        int candidate = 0;
        int offset = 1;
        int period = 1;
        while (offset < length - candidate) {
            char next = needleUnit(needle, needleBytes, needleCoder, length, candidate + offset, backwards);
            char previous = needleUnit(needle, needleBytes, needleCoder, length, suffix + offset, backwards);
            if (next == previous) {
                if (offset == period) {
                    candidate += period;
                    offset = 1;
                } else {
                    offset++;
                }
            } else if ((next < previous) != oppositeOrder) {
                candidate += offset;
                offset = 1;
                period = candidate - suffix;
            } else {
                suffix = candidate;
                candidate = suffix + 1;
                offset = period = 1;
            }
        }
        return ((long) (suffix + 1) << Integer.SIZE) | (period & 0xffff_ffffL);
    }

    private static char needleUnit(CharSequence needle, byte[] needleBytes, byte needleCoder,
            int length, int index, boolean backwards) {
        int at = backwards ? length - 1 - index : index;
        return needleBytes == null ? needle.charAt(at) : rawUnit(needleBytes, needleCoder, at);
    }

    private static char searchUnit(byte[] flat, byte flatCoder, int length,
            M3StringBuilderLane lane, M3String canonical,
            M3String.CodeUnitCursor cursor, int index, boolean backwards) {
        int at = backwards ? length - 1 - index : index;
        if (canonical != null) return sourceUnit(canonical, cursor, at);
        return lane == null ? rawUnit(flat, flatCoder, at) : lane.charAt(flat, flatCoder, at);
    }

    /**
     * Shared builder/flat-source critical factorization with constant auxiliary space.
     * The caller validates a nonempty needle and first candidate. A reversed result is
     * an offset in the reversed source; the caller maps it back to its original coordinate.
     * Reads never flatten a canonical needle or detach a builder's composite lane.
     */
    static int twoWay(byte[] flat, byte flatCoder, int length, M3StringBuilderLane lane,
            CharSequence needle, int first, boolean backwards) {
        return twoWay(flat, flatCoder, length, lane, null, null, needle, first, backwards);
    }

    /** Bounded, weak identity metadata for repeated searches of immutable flat needles. */
    private static final class FlatFactors {
        private static final int SLOTS = 64;
        private static final int MIN_UNITS = 16;
        // Separate forward and reverse slots; no cache entry owns text or an array.
        static final AtomicReferenceArray<FlatFactor> ENTRIES = allocate();

        private static AtomicReferenceArray<FlatFactor> allocate() {
            try {
                return new AtomicReferenceArray<>(2 * SLOTS);
            } catch (OutOfMemoryError unavailable) {
                return null;
            }
        }
    }

    private static final class FlatFactor extends WeakReference<String> {
        final long packed;

        FlatFactor(String needle, long packed) {
            super(needle);
            this.packed = packed;
        }
    }

    private static long flatFactorization(CharSequence needle, byte[] needleBytes,
            byte needleCoder, int size, boolean backwards) {
        // Mutable CharSequences and canonical coordinates retain the original calculation.
        if (needleBytes == null || size < FlatFactors.MIN_UNITS || size > MAX_PATTERN_UNITS) {
            return factorization(needle, needleBytes, needleCoder, size, backwards);
        }
        AtomicReferenceArray<FlatFactor> entries = FlatFactors.ENTRIES;
        if (entries == null) return factorization(needle, needleBytes, needleCoder, size, backwards);
        String text = (String) needle;
        int slot = (System.identityHashCode(text) & (FlatFactors.SLOTS - 1))
                + (backwards ? FlatFactors.SLOTS : 0);
        FlatFactor cached = entries.get(slot);
        if (cached != null && cached.refersTo(text)) return cached.packed;
        long packed = factorization(needle, needleBytes, needleCoder, size, backwards);
        try {
            entries.set(slot, new FlatFactor(text, packed));
        } catch (OutOfMemoryError unavailable) {
            // Metadata is optional; the exact calculation has already succeeded.
        }
        return packed;
    }

    /** Pack the exact critical position, period and periodicity, without a temporary object. */
    private static long factorization(CharSequence needle, byte[] needleBytes,
            byte needleCoder, int size, boolean backwards) {
        long normal = factor(needle, needleBytes, needleCoder, size, backwards, false);
        long opposite = factor(needle, needleBytes, needleCoder, size, backwards, true);
        long selected = (normal >>> Integer.SIZE) >= (opposite >>> Integer.SIZE)
                ? normal : opposite;
        int critical = (int) (selected >>> Integer.SIZE);
        int period = (int) selected;
        boolean periodic = period <= size - critical;
        for (int index = 0; periodic && index < critical; index++) {
            periodic = needleUnit(needle, needleBytes, needleCoder, size, index, backwards)
                    == needleUnit(needle, needleBytes, needleCoder, size, index + period, backwards);
        }
        if (!periodic) period = Math.max(critical - 1, size - critical) + 1;
        return ((long) critical << Integer.SIZE) | (period & 0xffff_ffffL)
                | (periodic ? Long.MIN_VALUE : 0L);

    }

    /** One exact matcher for flat bytes, builder coordinates and canonical text. */
    private static int twoWay(byte[] flat, byte flatCoder, int length,
            M3StringBuilderLane lane, M3String canonical, M3String.CodeUnitCursor cursor,
            CharSequence needle, int first, boolean backwards) {
        int size = needle.length();
        byte[] needleBytes = null;
        byte needleCoder = 0;
        if (needle instanceof String text && text.m3() == null) {
            needleBytes = text.value();
            needleCoder = text.coder();
        }
        long plan = flatFactorization(needle, needleBytes, needleCoder, size, backwards);
        int critical = (int) ((plan & Long.MAX_VALUE) >>> Integer.SIZE);
        int period = (int) plan;
        boolean periodic = plan < 0;

        int memory = 0;
        int position = first;
        int limit = length - size;
        while (position <= limit) {
            int index = Math.max(critical, memory);
            while (index < size && needleUnit(needle, needleBytes, needleCoder, size, index, backwards)
                    == searchUnit(flat, flatCoder, length, lane, canonical, cursor,
                            position + index, backwards)) {
                index++;
            }
            int shift;
            if (index < size) {
                shift = index - critical + 1;
                memory = 0;
            } else {
                index = critical;
                while (index > memory && needleUnit(needle, needleBytes, needleCoder, size, index - 1, backwards)
                        == searchUnit(flat, flatCoder, length, lane, canonical, cursor,
                                position + index - 1, backwards)) {
                    index--;
                }
                if (index <= memory) return position;
                shift = period;
                memory = periodic ? size - period : 0;
            }
            // Avoid overflow at the maximum legal StringBuilder length.
            if (shift > limit - position) return -1;
            position += shift;
        }
        return -1;
    }

    /**
     * Conservative upper bound for primitive metadata retained by the bounded direct-mapped caches.
     * Object/reference overhead is intentionally excluded; cache cardinality is separately fixed.
     */
    static long maximumRetainedPrimitiveBytes() {
        long patternBytes =
                (long) SLOTS * (
                        (long) MAX_PATTERN_UNITS * (2L * Integer.BYTES + Long.BYTES)
                                + 256L * Integer.BYTES);
        long sourceBytes =
                (long) SOURCE_SLOTS * MAX_TRIGRAM_SOURCE_UNITS * Long.BYTES;
        long flatFactorBytes = (long) 2 * FlatFactors.SLOTS * Long.BYTES;
        return Math.addExact(Math.addExact(patternBytes, sourceBytes), flatFactorBytes);
    }

    static Plan prepare(M3String pattern) {
        int length = pattern.length();
        if (length < 2 || length > MAX_PATTERN_UNITS) return null;

        try {
            return prepareAllocated(pattern, length);
        } catch (OutOfMemoryError unavailable) {
            // Precompute is never semantic authority. Under memory pressure, fall back to the
            // allocation-free exact search path instead of changing String.indexOf behavior.
            return null;
        }
    }

    private static Plan prepareAllocated(M3String pattern, int length) {
        M3StringOwner owner = pattern.owner();
        long coordinate = pattern.coordinate();
        int slot = slot(owner, coordinate);
        Entry entry = CACHE.get(slot);
        if (entry != null
                && entry.owner.get() == owner
                && entry.coordinate == coordinate
                && entry.plan.patternLength == length) {
            return entry.plan;
        }

        M3String.CodeUnitCursor units = new M3String.CodeUnitCursor(pattern);
        int[] prefix = new int[length];
        for (int index = 1; index < length; index++) {
            int matched = prefix[index - 1];
            char unit = units.at(index);
            while (matched > 0 && unit != units.at(matched)) {
                matched = prefix[matched - 1];
            }
            if (unit == units.at(matched)) matched++;
            prefix[index] = matched;
        }

        int[] reversePrefix = new int[length];
        for (int index = 1; index < length; index++) {
            int matched = reversePrefix[index - 1];
            char unit = units.at(length - 1 - index);
            while (matched > 0 && unit != units.at(length - 1 - matched)) {
                matched = reversePrefix[matched - 1];
            }
            if (unit == units.at(length - 1 - matched)) matched++;
            reversePrefix[index] = matched;
        }

        int[] skip256 = new int[256];
        Arrays.fill(skip256, Math.max(1, length));
        for (int index = 0; index < length - 1; index++) {
            skip256[units.at(index) & 255] = length - 1 - index;
        }

        M3TQ.Facts trigrams =
                length >= 3 ? precomputeTrigrams(pattern, MAX_PATTERN_UNITS) : null;
        Plan plan = new Plan(length, prefix, reversePrefix, skip256, trigrams);
        CACHE.set(slot, new Entry(new WeakReference<>(owner), coordinate, plan));
        return plan;
    }

    static boolean mayContain(M3String source, Plan plan) {
        if (plan.trigrams == null
                || source.length() < MIN_TRIGRAM_SOURCE_UNITS
                || source.length() > MAX_TRIGRAM_SOURCE_UNITS) {
            return true;
        }
        try {
            return sourceFacts(source).containsAll(plan.trigrams);
        } catch (OutOfMemoryError unavailable) {
            // Exact trigram facts are optional. KMP remains authoritative.
            return true;
        }
    }

    /**
     * Exact-trigram absence gate for a flat needle over {@code source} (A42): the source's
     * trigram facts, the ones of the M3 needle's lane, are probed with the needle's middle
     * trigram key and then its first (its last, for a four-unit needle), packed on the fly as
     * {@link M3TQ} packs them, without allocation; a key the source lacks proves the needle
     * absent. A source's first flat-needle search registers it without facts and its next one
     * builds them ({@link #repeatSourceFacts}), so a source searched once never pays the scan.
     * {@code true} for a needle under three units, a source outside the gate's band, a source
     * searched for the first time, and whenever the facts are unavailable: the exact search
     * remains authoritative. The facts cover the whole source, so absence from the whole proves
     * absence from any range of it. The plan of an M3 needle holds all its trigrams, which are
     * then tested too.
     */
    static boolean mayContain(M3String source, String needle) {
        int needleLength = needle.length();
        int length = source.length();
        if (needleLength < 3 || length < FLAT_NEEDLE_GATE_UNITS || length > MAX_TRIGRAM_SOURCE_UNITS) {
            return true;
        }
        M3TQ.Facts facts;
        try {
            facts = repeatSourceFacts(source);
        } catch (OutOfMemoryError unavailable) {
            return true;
        }
        if (facts == null) return true;
        int last = needleLength - 3;
        int middle = last >>> 1;
        if (!facts.test(trigramKey(needle, middle))
                || last != 0 && !facts.test(trigramKey(needle, middle == 0 ? last : 0))) {
            return false;
        }
        M3String storage = needle.m3();
        Plan plan = storage == null ? null : prepare(storage);
        return plan == null || facts.containsAll(plan.trigrams);
    }

    /**
     * The whole-String exact trigram facts of an M3-backed String inside the source band, for the
     * literal-absence gate of {@link java.util.regex.Matcher} (A18): the per-owner facts that the
     * M3 needle's lane and the flat-needle gate already share, so matchers over one subject reuse
     * one precompute instead of each building its own region facts. A subject's first request
     * registers it without facts and a repeated one builds them ({@link #repeatSourceFacts}, the
     * A34/A42 register-then-build rule), so a subject matched once never pays the build.
     * {@code null} for a flat String, a length outside the band, a first request, or when the
     * facts are unavailable: the caller keeps its existing exact path. The facts cover exactly the
     * whole String; absence of a trigram proves absence, presence proves nothing.
     */
    static M3TQ.Facts trigramFacts(String text) {
        M3String source = text.m3();
        if (source == null
                || source.length() < MIN_TRIGRAM_SOURCE_UNITS
                || source.length() > MAX_TRIGRAM_SOURCE_UNITS) {
            return null;
        }
        try {
            return repeatSourceFacts(source);
        } catch (OutOfMemoryError unavailable) {
            return null;
        }
    }

    /** The packed 48-bit key of the trigram of {@code needle} at {@code at}, as {@link M3TQ} packs it. */
    private static long trigramKey(String needle, int at) {
        return ((long) needle.charAt(at) << 32)
                | ((long) needle.charAt(at + 1) << 16)
                | needle.charAt(at + 2);
    }

    /**
     * The trigram facts of a source searched before by a flat needle, or {@code null} when this
     * search should run without them (A42, the A34 register-then-build rule): a first use
     * registers the source in its slot without facts, the next use of the same source builds
     * them through {@link #sourceFacts}, which the M3 needle's lane shares.
     */
    private static M3TQ.Facts repeatSourceFacts(M3String source) {
        M3StringOwner owner = source.owner();
        long coordinate = source.coordinate();
        int slot = sourceSlot(owner, coordinate);
        SourceEntry entry = SOURCE_CACHE.get(slot);
        if (entry != null
                && entry.owner.get() == owner
                && entry.coordinate == coordinate
                && entry.utf16Length == source.length()) {
            return entry.facts != null ? entry.facts : sourceFacts(source);
        }
        SOURCE_CACHE.set(
                slot,
                new SourceEntry(
                        new WeakReference<>(owner),
                        coordinate,
                        source.length(),
                        null));
        return null;
    }

    /**
     * The trigram facts of {@code source}, built on its first use by the M3 needle's lane; an
     * entry registered without facts by the flat-needle gate (A42) is built here as well.
     */
    private static M3TQ.Facts sourceFacts(M3String source) {
        M3StringOwner owner = source.owner();
        long coordinate = source.coordinate();
        int slot = sourceSlot(owner, coordinate);
        SourceEntry entry = SOURCE_CACHE.get(slot);
        if (entry != null
                && entry.facts != null
                && entry.owner.get() == owner
                && entry.coordinate == coordinate
                && entry.utf16Length == source.length()) {
            return entry.facts;
        }

        M3TQ.Facts facts = precomputeTrigrams(source, MAX_TRIGRAM_SOURCE_UNITS);
        SOURCE_CACHE.set(
                slot,
                new SourceEntry(
                        new WeakReference<>(owner),
                        coordinate,
                        source.length(),
                        facts));
        return facts;
    }

    /**
     * Computes exact trigram facts with sequential reads through the current tuple leaf.
     * The cursor-backed view is temporary; M3TQ.Facts retains no source or cursor reference.
     */
    private static M3TQ.Facts precomputeTrigrams(M3String value, int maxUtf16Units) {
        return M3TQ.precompute(new CursorCharSequence(value), maxUtf16Units);
    }

    private static final class CursorCharSequence implements CharSequence {
        private final M3String.CodeUnitCursor cursor;
        private final int start;
        private final int length;

        private CursorCharSequence(M3String value) {
            this(new M3String.CodeUnitCursor(value), 0, value.length());
        }

        private CursorCharSequence(M3String.CodeUnitCursor cursor, int start, int length) {
            this.cursor = cursor;
            this.start = start;
            this.length = length;
        }

        @Override
        public int length() {
            return length;
        }

        @Override
        public char charAt(int index) {
            Objects.checkIndex(index, length);
            return cursor.at(start + index);
        }

        @Override
        public CharSequence subSequence(int beginIndex, int endIndex) {
            Objects.checkFromToIndex(beginIndex, endIndex, length);
            return new CursorCharSequence(cursor, start + beginIndex, endIndex - beginIndex);
        }

        @Override
        public String toString() {
            StringBuilder text = new StringBuilder(length);
            for (int index = 0; index < length; index++) text.append(charAt(index));
            return text.toString();
        }
    }

    /**
     * Exact search of a flat needle over canonical text. The bridge has already checked the
     * non-empty needle, range and optional facts. Sparse candidates and early matches use no
     * prefix table. Dense failures use bounded KMP; unavailable metadata and oversized
     * needles use the shared constant-scratch matcher. No needle is interned or retained.
     */
    static int indexOf(M3String source, String pattern, int fromIndex, int endIndex) {
        int patternLength = pattern.length();
        int maximumStart = endIndex - patternLength;
        M3String.CodeUnitCursor units = flatSearchCursor(source, endIndex - fromIndex);
        if (patternLength > MAX_PATTERN_UNITS) {
            return twoWayCanonical(source, units, pattern, fromIndex, endIndex, false);
        }
        char first = pattern.charAt(0);
        long failedComparisonWork = 0L;
        int failedCandidates = 0;
        boolean watching = patternLength > 1 && patternLength <= MAX_PATTERN_UNITS;
        for (int candidate = fromIndex; candidate <= maximumStart; candidate++) {
            if (sourceUnit(source, units, candidate) != first) continue;
            int matched = 1;
            while (matched < patternLength
                    && sourceUnit(source, units, candidate + matched) == pattern.charAt(matched)) {
                matched++;
            }
            if (matched == patternLength) return candidate;
            if (watching) {
                failedComparisonWork += matched;
                if (++failedCandidates >= DENSE_CANDIDATES
                        && failedComparisonWork
                                > patternLength + 2L * (candidate - fromIndex + 1)) {
                    int[] prefix = flatPrefix(pattern, false);
                    if (prefix == null) {
                        return twoWayCanonical(source, units, pattern,
                                candidate + 1, endIndex, false);
                    } else {
                        // Starts through candidate have been ruled out. Restart with no matched
                        // prefix at the next start so overlaps are still considered exactly.
                        return flatKmp(source, pattern, units, prefix, candidate + 1, endIndex);
                    }
                }
            }
        }
        return -1;
    }

    /** Exact reverse counterpart; maximumStart is a validated candidate start, not an end. */
    static int lastIndexOf(M3String source, String pattern, int maximumStart) {
        int patternLength = pattern.length();
        int last = patternLength - 1;
        M3String.CodeUnitCursor units =
                flatSearchCursor(source, maximumStart + patternLength);
        if (patternLength > MAX_PATTERN_UNITS) {
            return twoWayCanonical(source, units, pattern, maximumStart,
                    maximumStart + patternLength, true);
        }
        char lastUnit = pattern.charAt(last);
        long failedComparisonWork = 0L;
        int failedCandidates = 0;
        boolean watching = patternLength > 1 && patternLength <= MAX_PATTERN_UNITS;
        for (int candidate = maximumStart; candidate >= 0; candidate--) {
            int end = candidate + last;
            if (sourceUnit(source, units, end) != lastUnit) continue;
            int matched = 1;
            while (matched < patternLength
                    && sourceUnit(source, units, end - matched) == pattern.charAt(last - matched)) {
                matched++;
            }
            if (matched == patternLength) return candidate;
            if (watching) {
                failedComparisonWork += matched;
                if (++failedCandidates >= DENSE_CANDIDATES
                        && failedComparisonWork
                                > patternLength + 2L * (maximumStart - candidate + 1)) {
                    int[] prefix = flatPrefix(pattern, true);
                    if (prefix == null) {
                        return twoWayCanonical(source, units, pattern, candidate - 1,
                                maximumStart + patternLength, true);
                    } else {
                        // Every candidate at or above this one failed. The next possible match
                        // ends one code unit earlier, even when adjacent candidates overlap.
                        return flatReverseKmp(source, pattern, units, prefix, end - 1);
                    }
                }
            }
        }
        return -1;
    }

    /**
     * A tuple cursor amortizes leaf lookup over a nontrivial scan. Scalar owners and short
     * ranges keep their allocation-free reads. Cursor allocation is optional, as is the table.
     */
    private static M3String.CodeUnitCursor flatSearchCursor(M3String source, int scanUnits) {
        if (scanUnits < 64 || !(source.owner() instanceof M3StringTuple)) return null;
        try {
            return new M3String.CodeUnitCursor(source);
        } catch (OutOfMemoryError unavailable) {
            return null;
        }
    }

    /**
     * Search only the caller-validated prefix/range without materializing canonical text.
     * Reuse an available tuple cursor; null preserves the allocation-free scalar fallback.
     * No prefix table, text copy, retained field or new owner is required.
     */
    private static int twoWayCanonical(M3String source, M3String.CodeUnitCursor cursor,
            CharSequence pattern, int candidate, int endIndex, boolean backwards) {
        int size = pattern.length();
        if (backwards ? candidate < 0 : candidate > endIndex - size) return -1;
        int first = backwards ? endIndex - size - candidate : candidate;
        int found = twoWay(null, (byte) 0, endIndex, null, source, cursor,
                pattern, first, backwards);
        return found < 0 || !backwards ? found : endIndex - size - found;
    }

    /**
     * Exact no-plan search after M3String has validated its range, facts and needle.
     * The canonical needle is read directly, never flattened or re-interned. The
     * optional source cursor is bounded; failure to allocate it keeps scalar reads.
     */
    static int indexOfNoPlan(M3String source, M3String pattern, int fromIndex, int endIndex) {
        M3String.CodeUnitCursor cursor = flatSearchCursor(source, endIndex - fromIndex);
        return twoWayCanonical(source, cursor, pattern, fromIndex, endIndex, false);
    }

    /** Reverse no-plan counterpart; the caller supplies a validated candidate start. */
    static int lastIndexOfNoPlan(M3String source, M3String pattern, int maximumStart) {
        int endIndex = maximumStart + pattern.length();
        M3String.CodeUnitCursor cursor = flatSearchCursor(source, endIndex);
        return twoWayCanonical(source, cursor, pattern, maximumStart, endIndex, true);
    }

    private static char sourceUnit(
            M3String source, M3String.CodeUnitCursor units, int index) {
        return units == null ? source.charAt(index) : units.at(index);
    }

    /** Bounded failure links only; no byte/char copy or reference to the flat needle survives. */
    private static int[] flatPrefix(String pattern, boolean reverse) {
        int length = pattern.length();
        if (length < 2 || length > MAX_PATTERN_UNITS) return null;
        int[] prefix;
        try {
            prefix = new int[length];
        } catch (OutOfMemoryError unavailable) {
            // Exact scalar/cursor search remains available under metadata allocation pressure.
            return null;
        }
        for (int index = 1; index < length; index++) {
            int matched = prefix[index - 1];
            char unit = pattern.charAt(reverse ? length - 1 - index : index);
            while (matched > 0
                    && unit != pattern.charAt(reverse ? length - 1 - matched : matched)) {
                matched = prefix[matched - 1];
            }
            if (unit == pattern.charAt(reverse ? length - 1 - matched : matched)) matched++;
            prefix[index] = matched;
        }
        return prefix;
    }

    private static int flatKmp(
            M3String source, String pattern, M3String.CodeUnitCursor units,
            int[] prefix, int fromIndex, int endIndex) {
        int patternLength = pattern.length();
        int matched = 0;
        for (int index = fromIndex; index < endIndex; index++) {
            char unit = sourceUnit(source, units, index);
            while (matched > 0 && unit != pattern.charAt(matched)) {
                matched = prefix[matched - 1];
            }
            if (unit == pattern.charAt(matched)) matched++;
            if (matched == patternLength) return index - patternLength + 1;
        }
        return -1;
    }

    private static int flatReverseKmp(
            M3String source, String pattern, M3String.CodeUnitCursor units,
            int[] prefix, int scanStart) {
        int last = pattern.length() - 1;
        int matched = 0;
        for (int index = scanStart; index >= 0; index--) {
            char unit = sourceUnit(source, units, index);
            while (matched > 0 && unit != pattern.charAt(last - matched)) {
                matched = prefix[matched - 1];
            }
            if (unit == pattern.charAt(last - matched)) matched++;
            if (matched > last) return index;
        }
        return -1;
    }

    static int indexOf(
            M3String source,
            M3String pattern,
            Plan plan,
            int fromIndex,
            int endIndex) {
        if (plan.patternLength >= 8) {
            return adaptiveBmh(source, pattern, plan, fromIndex, endIndex);
        }
        return kmp(source, pattern, plan, fromIndex, endIndex);
    }

    private static int kmp(
            M3String source,
            M3String pattern,
            Plan plan,
            int fromIndex,
            int endIndex) {
        M3String.CodeUnitCursor sourceUnits = new M3String.CodeUnitCursor(source);
        M3String.CodeUnitCursor patternUnits = new M3String.CodeUnitCursor(pattern);
        int matched = 0;
        for (int index = fromIndex; index < endIndex; index++) {
            char unit = sourceUnits.at(index);
            while (matched > 0 && unit != patternUnits.at(matched)) {
                matched = plan.prefix[matched - 1];
            }
            if (unit == patternUnits.at(matched)) matched++;
            if (matched == plan.patternLength) {
                return index - plan.patternLength + 1;
            }
        }
        return -1;
    }

    private static int adaptiveBmh(
            M3String source,
            M3String pattern,
            Plan plan,
            int fromIndex,
            int endIndex) {
        M3String.CodeUnitCursor sourceUnits = new M3String.CodeUnitCursor(source);
        M3String.CodeUnitCursor patternUnits = new M3String.CodeUnitCursor(pattern);
        int maximumStart = endIndex - plan.patternLength;
        int at = fromIndex;
        long failedComparisonWork = 0L;
        while (at <= maximumStart) {
            int index = plan.patternLength - 1;
            while (index >= 0 && patternUnits.at(index) == sourceUnits.at(at + index)) {
                index--;
            }
            if (index < 0) return at;

            int shift = plan.skip256[sourceUnits.at(at + plan.patternLength - 1) & 255];
            if (shift > maximumStart - at) return -1;
            at += shift;

            failedComparisonWork += plan.patternLength - index;
            if (failedComparisonWork > (long) plan.patternLength + 2L * (at - fromIndex)) {
                return kmp(source, pattern, plan, at, endIndex);
            }
        }
        return -1;
    }

    static int indexOf(
            byte[] source,
            byte sourceCoder,
            int sourceCount,
            M3String pattern,
            int fromIndex) {
        int from = Math.clamp(fromIndex, 0, sourceCount);
        int patternLength = pattern.length();
        if (patternLength == 0) return from;
        if (patternLength > sourceCount - from) return -1;
        if (patternLength == 1) {
            char wanted = pattern.charAt(0);
            for (int index = from; index < sourceCount; index++) {
                if (sourceUnit(source, sourceCoder, index) == wanted) return index;
            }
            return -1;
        }

        Plan plan = prepare(pattern);
        if (plan != null) {
            return plan.patternLength >= 8
                    ? adaptiveBmh(source, sourceCoder, sourceCount, pattern, plan, from)
                    : kmp(source, sourceCoder, sourceCount, pattern, plan, from);
        }

        return twoWay(source, sourceCoder, sourceCount, null, pattern, from, false);
    }

    private static int kmp(
            byte[] source,
            byte sourceCoder,
            int sourceCount,
            M3String pattern,
            Plan plan,
            int fromIndex) {
        int matched = 0;
        for (int index = fromIndex; index < sourceCount; index++) {
            char unit = sourceUnit(source, sourceCoder, index);
            while (matched > 0 && unit != pattern.charAt(matched)) {
                matched = plan.prefix[matched - 1];
            }
            if (unit == pattern.charAt(matched)) matched++;
            if (matched == plan.patternLength) {
                return index - plan.patternLength + 1;
            }
        }
        return -1;
    }

    private static int adaptiveBmh(
            byte[] source,
            byte sourceCoder,
            int sourceCount,
            M3String pattern,
            Plan plan,
            int fromIndex) {
        int maximumStart = sourceCount - plan.patternLength;
        int at = fromIndex;
        long failedComparisonWork = 0L;
        while (at <= maximumStart) {
            int index = plan.patternLength - 1;
            while (index >= 0
                    && pattern.charAt(index)
                            == sourceUnit(source, sourceCoder, at + index)) {
                index--;
            }
            if (index < 0) return at;

            int shift =
                    plan.skip256[
                            sourceUnit(source, sourceCoder, at + plan.patternLength - 1) & 255];
            if (shift > maximumStart - at) return -1;
            at += shift;

            failedComparisonWork += plan.patternLength - index;
            if (failedComparisonWork
                    > (long) plan.patternLength + 2L * (at - fromIndex)) {
                return kmp(source, sourceCoder, sourceCount, pattern, plan, at);
            }
        }
        return -1;
    }

    /**
     * Candidates of the reverse search (its needle's last unit found) before the scan may hand
     * the rest to the reverse KMP (A43): the hand-off fires once the units verified at the
     * candidates reach the units walked, the sign of a text whose candidates verify long and
     * often, where the stock shape degrades and the KMP never does.
     */
    private static final int DENSE_CANDIDATES = 8;

    static int lastIndexOf(
            byte[] source,
            byte sourceCoder,
            int sourceCount,
            M3String pattern,
            int fromIndex) {
        int patternLength = pattern.length();
        int maximumStart = Math.min(fromIndex, sourceCount - patternLength);
        if (maximumStart < 0) return -1;
        if (patternLength == 0) return maximumStart;
        if (patternLength > MAX_PATTERN_UNITS) {
            return twoWayLastIndexOf(source, sourceCoder, sourceCount, pattern, maximumStart);
        }
        char[] needle = units(pattern);
        if (needle == null) {
            return perUnitLastIndexOf(
                    source, sourceCoder, sourceCount, pattern, patternLength, maximumStart);
        }
        if (sourceCoder == String.LATIN1 && !latin1(needle)) return -1;
        if (patternLength == 1) return seekBackwards(source, sourceCoder, maximumStart, 0, needle[0]);

        // The stock reverse search's shape (A43): the needle's last unit sought backwards in a
        // tight loop per coder, each candidate verified backwards, the source read raw inside the
        // bounds the arguments fix. A text whose candidates verify long and often hands the rest
        // of the scan to the reverse KMP of the plan, which never degrades; it continues below
        // the failed candidate with nothing matched, every match ending above it ruled out.
        int last = patternLength - 1;
        char lastUnit = needle[last];
        int scanStart = maximumStart + last;
        int compares = 0;
        int candidates = 0;
        boolean watching = true;
        for (int index = scanStart; ; index--) {
            index = seekBackwards(source, sourceCoder, index, last, lastUnit);
            if (index < 0) return -1;
            int matched = 1;
            while (matched < patternLength
                    && rawUnit(source, sourceCoder, index - matched) == needle[last - matched]) {
                matched++;
            }
            if (matched == patternLength) return index - last;
            if (watching) {
                compares += matched;
                if (++candidates >= DENSE_CANDIDATES && compares >= scanStart - index + 1) {
                    Plan plan = prepare(pattern);
                    if (plan == null) {
                        return twoWayLastIndexOf(
                                source, sourceCoder, sourceCount, pattern, index - patternLength);
                    }
                    return reverseSkipSearch(source, sourceCoder, needle, plan, index - 1);
                }
            }
        }
    }

    /**
     * The needle's units read once in bulk (A43), or {@code null} when the copy cannot be
     * allocated or exceeds the plan budget. The exact no-copy fallback then answers.
     */
    private static char[] units(M3String pattern) {
        if (pattern.length() > MAX_PATTERN_UNITS) return null;
        try {
            char[] out = new char[pattern.length()];
            pattern.getChars(0, out.length, out, 0);
            return out;
        } catch (OutOfMemoryError unavailable) {
            return null;
        }
    }

    /** Whether every unit fits Latin-1: a needle with a wider unit is absent from a Latin-1 source. */
    private static boolean latin1(char[] units) {
        for (char unit : units) {
            if (unit > 0xff) return false;
        }
        return true;
    }

    /**
     * The highest index in {@code [floor, index]} holding {@code unit}, or -1 (A43): the stock
     * reverse search's seek loop, tight per coder, reading the source raw.
     */
    private static int seekBackwards(byte[] source, byte sourceCoder, int index, int floor, char unit) {
        if (sourceCoder == String.LATIN1) {
            while (index >= floor && (source[index] & 0xff) != unit) index--;
        } else {
            // UTF-16 String bytes use native byte order. Compute the two bytes
            // once and compare the pair without decoding every rejected unit.
            boolean bigEndian = Utf16Order.BIG_ENDIAN;
            byte first = (byte) (bigEndian ? unit >>> 8 : unit);
            byte second = (byte) (bigEndian ? unit : unit >>> 8);
            int offset = index << 1;
            int bottom = floor << 1;
            while (offset >= bottom) {
                if (source[offset] == first && source[offset + 1] == second) {
                    return offset >>> 1;
                }
                offset -= 2;
            }
            return -1;
        }
        return index >= floor ? index : -1;
    }

    /**
     * The reverse KMP of the plan over {@code [0, scanStart]} of the source: the index of the
     * rightmost match of the needle whose last unit is at or below {@code scanStart}, or -1.
     */
    private static int reverseSkipSearch(byte[] source, byte sourceCoder, char[] needle, Plan plan,
            int scanStart) {
        int patternLength = needle.length;
        int matched = 0;
        for (int index = scanStart; index >= 0; index--) {
            char unit = rawUnit(source, sourceCoder, index);
            while (matched > 0 && unit != needle[patternLength - 1 - matched]) {
                matched = plan.reversePrefix[matched - 1];
            }
            if (unit == needle[patternLength - 1 - matched]) matched++;
            if (matched == patternLength) return index;
        }
        return -1;
    }

    /**
     * A unit of the flat source read raw (A43): the reverse lane keeps {@code index} inside
     * {@code [0, sourceCount)} by construction, so the stock bounds checks of
     * {@link #sourceUnit} are not repeated per unit there.
     */
    private static char rawUnit(byte[] source, byte sourceCoder, int index) {
        if (sourceCoder == String.LATIN1) return (char) (source[index] & 0xff);
        int offset = index << 1;
        int first = source[offset] & 0xff;
        int second = source[offset + 1] & 0xff;
        return (char) (Utf16Order.BIG_ENDIAN ? (first << 8) | second : first | (second << 8));
    }

    /** The native order is initialized only on use of the UTF-16 lane. */
    private static final class Utf16Order {
        static final boolean BIG_ENDIAN = jdk.internal.misc.Unsafe.getUnsafe().isBigEndian();
    }

    /** The per-unit reverse search of master, kept for a needle whose units cannot be copied. */
    private static int perUnitLastIndexOf(byte[] source, byte sourceCoder, int sourceCount,
            M3String pattern, int patternLength, int maximumStart) {
        if (patternLength == 1) {
            char wanted = pattern.charAt(0);
            for (int index = maximumStart; index >= 0; index--) {
                if (sourceUnit(source, sourceCoder, index) == wanted) return index;
            }
            return -1;
        }

        Plan plan = prepare(pattern);
        if (plan != null) {
            int matched = 0;
            int scanStart = maximumStart + plan.patternLength - 1;
            for (int index = scanStart; index >= 0; index--) {
                char unit = sourceUnit(source, sourceCoder, index);
                while (matched > 0 && unit != reverseUnit(pattern, matched)) {
                    matched = plan.reversePrefix[matched - 1];
                }
                if (unit == reverseUnit(pattern, matched)) matched++;
                if (matched == plan.patternLength) return index;
            }
            return -1;
        }

        return twoWayLastIndexOf(source, sourceCoder, sourceCount, pattern, maximumStart);
    }

    /** Map reverse search coordinates without a needle-sized temporary array. */
    private static int twoWayLastIndexOf(byte[] source, byte sourceCoder, int sourceCount,
            M3String pattern, int maximumStart) {
        if (maximumStart < 0) return -1;
        int patternLength = pattern.length();
        int first = sourceCount - patternLength - maximumStart;
        int found = twoWay(source, sourceCoder, sourceCount, null, pattern, first, true);
        return found < 0 ? -1 : sourceCount - patternLength - found;
    }

    private static char sourceUnit(byte[] source, byte sourceCoder, int index) {
        return sourceCoder == String.LATIN1
                ? StringLatin1.charAt(source, index)
                : StringUTF16.charAt(source, index);
    }

    static int lastIndexOf(
            M3String source,
            M3String pattern,
            Plan plan,
            int maximumStart) {
        M3String.CodeUnitCursor sourceUnits = new M3String.CodeUnitCursor(source);
        M3String.CodeUnitCursor patternUnits = new M3String.CodeUnitCursor(pattern);
        int matched = 0;
        int scanStart = maximumStart + plan.patternLength - 1;
        for (int index = scanStart; index >= 0; index--) {
            char unit = sourceUnits.at(index);
            while (matched > 0 && unit != patternUnits.at(plan.patternLength - 1 - matched)) {
                matched = plan.reversePrefix[matched - 1];
            }
            if (unit == patternUnits.at(plan.patternLength - 1 - matched)) matched++;
            if (matched == plan.patternLength) {
                return index;
            }
        }
        return -1;
    }

    private static char reverseUnit(M3String pattern, int reverseIndex) {
        return pattern.charAt(pattern.length() - 1 - reverseIndex);
    }

    private static int slot(M3StringOwner owner, long coordinate) {
        long mixed = Integer.toUnsignedLong(System.identityHashCode(owner));
        mixed ^= Long.rotateLeft(coordinate, 19);
        mixed ^= Long.rotateLeft(owner.structuralHash64, 37);
        mixed ^= mixed >>> 33;
        mixed *= 0xff51afd7ed558ccdL;
        mixed ^= mixed >>> 33;
        return ((int) mixed) & SLOT_MASK;
    }

    static final class Plan {
        final int patternLength;
        final int[] prefix;
        final int[] reversePrefix;
        final int[] skip256;
        final M3TQ.Facts trigrams;

        Plan(
                int patternLength,
                int[] prefix,
                int[] reversePrefix,
                int[] skip256,
                M3TQ.Facts trigrams) {
            this.patternLength = patternLength;
            this.prefix = prefix;
            this.reversePrefix = reversePrefix;
            this.skip256 = skip256;
            this.trigrams = trigrams;
        }

        long retainedPrimitiveBytes() {
            return (long) (prefix.length + reversePrefix.length + skip256.length) * Integer.BYTES
                    + (trigrams == null ? 0L : (long) trigrams.keyCount() * Long.BYTES);
        }
    }

    private static int sourceSlot(M3StringOwner owner, long coordinate) {
        long mixed = Long.rotateLeft(coordinate, 11)
                ^ Long.rotateLeft(owner.structuralHash64, 29)
                ^ Integer.toUnsignedLong(System.identityHashCode(owner));
        mixed ^= mixed >>> 33;
        mixed *= 0xc4ceb9fe1a85ec53L;
        mixed ^= mixed >>> 33;
        return ((int) mixed) & SOURCE_SLOT_MASK;
    }

    private static final class SourceEntry {
        final WeakReference<M3StringOwner> owner;
        final long coordinate;
        final int utf16Length;
        final M3TQ.Facts facts;

        SourceEntry(
                WeakReference<M3StringOwner> owner,
                long coordinate,
                int utf16Length,
                M3TQ.Facts facts) {
            this.owner = owner;
            this.coordinate = coordinate;
            this.utf16Length = utf16Length;
            this.facts = facts;
        }
    }

    private static final class Entry {
        final WeakReference<M3StringOwner> owner;
        final long coordinate;
        final Plan plan;

        Entry(WeakReference<M3StringOwner> owner, long coordinate, Plan plan) {
            this.owner = owner;
            this.coordinate = coordinate;
            this.plan = plan;
        }
    }
}
