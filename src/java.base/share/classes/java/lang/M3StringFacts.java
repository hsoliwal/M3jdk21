/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * GPLv2 with the Classpath exception.
 */
package java.lang;

/**
 * Internal, fixed-size precompute facts for one canonical M3 String owner/range.
 *
 * <p>This object never owns text, byte/char arrays, token arrays, native buffers, or
 * length-proportional search state. It is an implementation detail, not a Java API.</p>
 *
 * <p>The fixed record carries the mature Synexia donor fact bundle adapted to M3JDK:
 * UTF-16/code-point geometry, Java/hash geometry, character and n-gram candidate filters,
 * packed prefix/suffix units, ASCII case hashes, and trim/strip boundaries. Candidate facts may
 * reject impossible work, but exact M3 String comparison remains semantic authority.</p>
 */
final class M3StringFacts implements java.util.function.LongPredicate {
    private static final int UTF8_REPLACEMENT_BYTES =
            java.nio.charset.StandardCharsets.UTF_8.newEncoder().replacement().length;

    final int utf16Length;
    /** Standard UTF-8 length, or -1 when the byte length exceeds Integer.MAX_VALUE. */
    final int utf8Length;
    /** Java/JNI modified UTF-8 length: NUL takes 2 bytes; each UTF-16 surrogate takes 3. */
    final int modifiedUtf8Length;
    final int codePointCount;
    final int unpairedSurrogateCount;
    final int javaHash;
    final int hash31Power;
    final char firstUtf16Unit;
    final char lastUtf16Unit;
    final long bitSignal64;
    final boolean ascii;
    final boolean latin1;

    // Exact class facts, independent of collision-prone character/ngram signals.
    static final int REGEX_DIGIT = 1;
    static final int REGEX_WORD = 1 << 1;
    static final int REGEX_SPACE = 1 << 2;
    static final int REGEX_LOWER = 1 << 3;
    static final int REGEX_UPPER = 1 << 4;
    static final int REGEX_ALPHA = 1 << 5;
    static final int REGEX_ALNUM = 1 << 6;
    static final int REGEX_HEX = 1 << 7;
    static final int REGEX_ASCII = 1 << 8;
    static final int REGEX_LOWER_HEX = 1 << 9;
    static final int REGEX_UPPER_HEX = 1 << 10;
    static final int REGEX_DOT = 1 << 11;
    static final int REGEX_HORIZONTAL = 1 << 12;
    static final int REGEX_VERTICAL = 1 << 13;
    static final int REGEX_CLASSES = (1 << 14) - 1;

    /** Intersection of classes matching every unit; REGEX_CLASSES for empty text. */
    final int regexAllClasses;
    /** Union of classes matching any unit; zero for empty text. */
    final int regexAnyClasses;

    final int asciiUpperHash;
    final int asciiLowerHash;
    final int asciiTitleHash;
    /** First four UTF-16 units, left aligned. */
    final long prefix4;
    /** Last four UTF-16 units, right aligned. */
    final long suffix4;
    final long bigramSignal64;
    final long trigramSignal64;

    /** First code-unit index not removed by legacy String.trim(). */
    final int trimStart;
    /** End-exclusive code-unit index not removed by legacy String.trim(). */
    final int trimEnd;
    /** First code-unit index whose code point is not Character.isWhitespace. */
    final int stripStart;
    /** End-exclusive code-unit index whose code point is not Character.isWhitespace. */
    final int stripEnd;
    /**
     * Number of line terminators as {@link String#lines()} defines them: LF, CR, or CR LF as
     * one. Zero means the whole value is a single line.
     */
    final int lineTerminatorCount;

    private M3StringFacts(
            int utf16Length,
            int utf8Length,
            int modifiedUtf8Length,
            int codePointCount,
            int unpairedSurrogateCount,
            int javaHash,
            int hash31Power,
            char firstUtf16Unit,
            char lastUtf16Unit,
            long bitSignal64,
            boolean ascii,
            boolean latin1,
            int asciiUpperHash,
            int asciiLowerHash,
            int asciiTitleHash,
            long prefix4,
            long suffix4,
            long bigramSignal64,
            long trigramSignal64,
            int trimStart,
            int trimEnd,
            int stripStart,
            int stripEnd,
            int regexAllClasses,
            int regexAnyClasses,
            int lineTerminatorCount) {
        this.utf16Length = utf16Length;
        this.utf8Length = utf8Length;
        this.modifiedUtf8Length = modifiedUtf8Length;
        this.codePointCount = codePointCount;
        this.unpairedSurrogateCount = unpairedSurrogateCount;
        this.javaHash = javaHash;
        this.hash31Power = hash31Power;
        this.firstUtf16Unit = firstUtf16Unit;
        this.lastUtf16Unit = lastUtf16Unit;
        this.bitSignal64 = bitSignal64;
        this.ascii = ascii;
        this.latin1 = latin1;
        this.asciiUpperHash = asciiUpperHash;
        this.asciiLowerHash = asciiLowerHash;
        this.asciiTitleHash = asciiTitleHash;
        this.prefix4 = prefix4;
        this.suffix4 = suffix4;
        this.bigramSignal64 = bigramSignal64;
        this.trigramSignal64 = trigramSignal64;
        this.trimStart = trimStart;
        this.trimEnd = trimEnd;
        this.stripStart = stripStart;
        this.stripEnd = stripEnd;
        this.regexAllClasses = regexAllClasses;
        this.regexAnyClasses = regexAnyClasses;
        this.lineTerminatorCount = lineTerminatorCount;
    }

    /**
     * Bounded materialization window for {@link #scan}: facts are folded over bulk-read UTF-16
     * units, never through per-unit owner dispatch. The window is transient scratch, not a shadow.
     */
    private static final int SCAN_WINDOW = 1024;

    /** Bound the distance before adding it, including the final partial window at MAX_VALUE. */
    private static int scanWindowEnd(int base, int length) {
        return base + Math.min(SCAN_WINDOW, length - base);
    }

    /**
     * Code-unit signal bits for every Latin-1 unit, folded once at class initialization: the
     * per-unit scan and the flat-needle folds read the table instead of mixing twice per unit.
     * Units above U+00FF are mixed on demand. Pure cache of {@link #addSignal}; no output changes.
     */
    private static final long[] LATIN1_UNIT_SIGNAL = latin1UnitSignals();
    // One shared bounded table with the classes of each Latin-1 unit; the per-string facts retain
    // only two primitive words.
    private static final int[] ASCII_REGEX_CLASSES = asciiRegexClasses();

    /**
     * Folds every fact over bulk-read windows, which {@link #compose} joins. The VM interprets
     * this code, so one loop does the work of a unit without a method call for each of them.
     */
    static M3StringFacts scan(M3String value) {
        int length = value.length();
        char[] window = new char[Math.min(length, SCAN_WINDOW)];
        M3StringFacts facts = windowFacts(window, 0, 0L, 0L);
        for (int base = 0, end; base < length; base = end) {
            end = scanWindowEnd(base, length);
            value.getChars(base, end, window, 0);
            facts = compose(facts, windowFacts(
                    window, end - base, facts.bigramSignal64, facts.trigramSignal64));
        }
        return facts;
    }

    /** Facts of a window that also has the n-gram signals of the units before it. */
    private static M3StringFacts windowFacts(char[] units, int count, long bigrams, long trigrams) {
        long[] signals = LATIN1_UNIT_SIGNAL;
        int[] classTable = ASCII_REGEX_CLASSES;
        long signal = 0L;
        int all = REGEX_CLASSES;
        int any = 0;
        int nuls = 0;
        int extra = 0; // UTF-8 bytes beyond one for each unit; three in all for a surrogate
        int surrogates = 0;
        int hash = 0;
        int lowerUnits = 0; // 31-polynomials of one class bit: the letters that change case
        int upperUnits = 0;
        for (int index = 0; index < count; index++) {
            char unit = units[index];
            int classes;
            if (unit <= 0xff) {
                signal |= signals[unit];
                classes = classTable[unit];
            } else {
                signal = addSignal(signal, unit);
                classes = unit > '\u3000' ? REGEX_DOT : wideRegexClasses(unit);
                extra += unit <= 0x7ff ? 1 : 2;
                if ((unit & 0xf800) == Character.MIN_SURROGATE) surrogates++;
            }
            if (unit == 0) nuls++;
            all &= classes;
            any |= classes;
            hash = 31 * hash + unit;
            lowerUnits = 31 * lowerUnits + (classes & REGEX_LOWER);
            upperUnits = 31 * upperUnits + (classes & REGEX_UPPER);
        }
        boolean ascii = (all & REGEX_ASCII) != 0;
        boolean latin1 = extra == 0;
        if (!ascii) extra += highLatin1Units(units, count);
        int pairs = surrogates < 2 ? 0 : surrogatePairs(units, count);
        int unpaired = surrogates - 2 * pairs;
        char first = count == 0 ? 0 : units[0];
        int lowerHash = hash + ('a' - 'A') / REGEX_UPPER * upperUnits;
        int trimEnd = blankEnd(units, count, true);
        int stripEnd = blankEnd(units, count, false);
        return new M3StringFacts(
                count,
                count + extra - 2 * pairs - (3 - UTF8_REPLACEMENT_BYTES) * unpaired,
                count + extra + nuls,
                count - pairs,
                unpaired,
                hash,
                pow31(count),
                first,
                count == 0 ? 0 : units[count - 1],
                signal,
                ascii,
                latin1,
                hash - ('a' - 'A') / REGEX_LOWER * lowerUnits,
                lowerHash,
                lowerHash + (asciiUpper(first) - asciiLower(first)) * pow31(count - 1),
                packed(units, 0, Math.min(count, 4)) << 16 * Math.max(4 - count, 0),
                packed(units, Math.max(count - 4, 0), count),
                ngramSignals(units, count, 1, bigrams),
                ngramSignals(units, count, 2, trigrams),
                trimEnd == 0 ? count : blankStart(units, true),
                trimEnd,
                stripEnd == 0 ? count : blankStart(units, false),
                stripEnd,
                all,
                any,
                (any & REGEX_VERTICAL) == 0 ? 0 : lineTerminators(units, count));
    }

    /** The number of units from U+0080 to U+00FF. */
    private static int highLatin1Units(char[] units, int count) {
        int high = 0;
        for (int index = 0; index < count; index++) {
            if (units[index] > 0x7f && units[index] <= 0xff) high++;
        }
        return high;
    }

    private static int surrogatePairs(char[] units, int count) {
        int pairs = 0;
        for (int index = 1; index < count; index++) {
            // A low surrogate belongs to no other pair, so no unit is counted twice.
            if ((units[index] & 0xfc00) == Character.MIN_LOW_SURROGATE
                    && (units[index - 1] & 0xfc00) == Character.MIN_HIGH_SURROGATE) {
                pairs++;
            }
        }
        return pairs;
    }

    /**
     * Adds {@link #addBigramSignal} (one round of mixing) or {@link #addTrigramSignal} (two) of
     * the units to {@code signal}, until each bit is set: that is soon so in most texts.
     */
    private static long ngramSignals(char[] units, int count, int rounds, long signal) {
        long mask = (1L << 16 * (rounds + 1)) - 1;
        long packed = packed(units, 0, Math.min(count, rounds));
        for (int index = rounds; index < count && signal != -1L; index++) {
            packed = (packed << 16 | units[index]) & mask;
            long mixed = packed;
            for (int round = 0; round < rounds; round++) {
                mixed = (mixed ^ mixed >>> 30) * 0xbf58476d1ce4e5b9L;
                mixed = (mixed ^ mixed >>> 27) * 0x94d049bb133111ebL;
                mixed ^= mixed >>> 31;
            }
            signal |= 1L << mixed | 1L << (mixed >>> 32);
        }
        return signal;
    }

    /** Up to four units, the last one in the lowest bits. */
    private static long packed(char[] units, int from, int to) {
        long packed = 0L;
        for (int index = from; index < to; index++) packed = packed << 16 | units[index];
        return packed;
    }

    /** The end without trailing blanks of {@code trim()} or of {@code strip()}. */
    private static int blankEnd(char[] units, int count, boolean trim) {
        int end = count;
        while (end > 0 && isBlank(units[end - 1], trim)) end--;
        return end;
    }

    /** The start without leading blanks; the caller knows that another unit follows. */
    private static int blankStart(char[] units, boolean trim) {
        int start = 0;
        while (isBlank(units[start], trim)) start++;
        return start;
    }

    /** No supplementary code point is whitespace, so a unit is enough. */
    private static boolean isBlank(char unit, boolean trim) {
        return trim ? unit <= ' ' : Character.isWhitespace(unit);
    }

    private static int lineTerminators(char[] units, int count) {
        int terminators = 0;
        for (int index = 0; index < count; index++) {
            if (units[index] > '\r') continue;
            terminators += lineTerminatorStep(index == 0 ? 0 : units[index - 1], units[index]);
        }
        return terminators;
    }

    /**
     * One step of the line-terminator fold. LF directly after CR completes the CR LF terminator
     * that the CR already counted.
     */
    static int lineTerminatorStep(char previous, char unit) {
        if (unit == '\n') return previous == '\r' ? 0 : 1;
        return unit == '\r' ? 1 : 0;
    }

    /**
     * Seam rule of the line-terminator measure for two non-empty sides. CR ending the left side
     * and LF starting the right side were counted once on each side and are one terminator.
     */
    static int lineTerminatorSeam(int leftCount, char leftLast, int rightCount, char rightFirst) {
        return leftCount + rightCount - (leftLast == '\r' && rightFirst == '\n' ? 1 : 0);
    }


    /**
     * Exact zero-flags Java regex classes. Every admitted class gives a supplementary
     * code point the same membership as both of its surrogate units. This makes the
     * masks seam-independent; repetition cardinality still uses codePointCount.
     */
    private static int wideRegexClasses(char unit) {
        boolean vertical = unit == '\u0085' || unit == '\u2028' || unit == '\u2029';
        int classes = vertical ? REGEX_VERTICAL : REGEX_DOT;
        if (unit == '\u00a0' || unit == '\u1680' || unit == '\u180e'
                || (unit >= '\u2000' && unit <= '\u200a')
                || unit == '\u202f' || unit == '\u205f' || unit == '\u3000') {
            classes |= REGEX_HORIZONTAL;
        }
        return classes;
    }

    private static int[] asciiRegexClasses() {
        int[] table = new int[0x100];
        for (int unit = 0x80; unit < table.length; unit++) {
            table[unit] = wideRegexClasses((char) unit);
        }
        for (int unit = 0; unit < 0x80; unit++) {
            int classes = REGEX_ASCII;
            if (unit >= '0' && unit <= '9') {
                classes |= REGEX_DIGIT | REGEX_WORD | REGEX_ALNUM | REGEX_HEX
                        | REGEX_LOWER_HEX | REGEX_UPPER_HEX;
            } else if (unit >= 'a' && unit <= 'z') {
                classes |= REGEX_LOWER | REGEX_ALPHA | REGEX_ALNUM | REGEX_WORD;
                if (unit <= 'f') classes |= REGEX_HEX | REGEX_LOWER_HEX;
            } else if (unit >= 'A' && unit <= 'Z') {
                classes |= REGEX_UPPER | REGEX_ALPHA | REGEX_ALNUM | REGEX_WORD;
                if (unit <= 'F') classes |= REGEX_HEX | REGEX_UPPER_HEX;
            } else if (unit == '_') {
                classes |= REGEX_WORD;
            }
            if (unit == ' ' || (unit >= '\t' && unit <= '\r')) classes |= REGEX_SPACE;
            if (unit == ' ' || unit == '\t') classes |= REGEX_HORIZONTAL;
            if (unit >= '\n' && unit <= '\r') classes |= REGEX_VERTICAL;
            if (unit != '\n' && unit != '\r') classes |= REGEX_DOT;
            table[unit] = classes;
        }
        return table;
    }

    static M3StringFacts compose(M3StringFacts left, M3StringFacts right) {
        if (left.utf16Length == 0) return right;
        if (right.utf16Length == 0) return left;

        boolean seamPair =
                Character.isHighSurrogate(left.lastUtf16Unit)
                        && Character.isLowSurrogate(right.firstUtf16Unit);
        int length = Math.addExact(left.utf16Length, right.utf16Length);
        long utf8 = -1L;
        if (left.utf8Length >= 0 && right.utf8Length >= 0) {
            utf8 = (long) left.utf8Length + right.utf8Length;
            if (seamPair) {
                utf8 += 4L - 2L * UTF8_REPLACEMENT_BYTES;
            }
        }

        int trimStart =
                left.trimStart == left.utf16Length
                        ? Math.addExact(left.utf16Length, right.trimStart)
                        : left.trimStart;
        int trimEnd =
                right.trimEnd == 0
                        ? left.trimEnd
                        : Math.addExact(left.utf16Length, right.trimEnd);

        int stripStart =
                left.stripStart == left.utf16Length
                        ? Math.addExact(left.utf16Length, right.stripStart)
                        : left.stripStart;
        int stripEnd =
                right.stripEnd == 0
                        ? left.stripEnd
                        : Math.addExact(left.utf16Length, right.stripEnd);

        long prefix = left.utf16Length >= 4
                ? left.prefix4
                : left.prefix4 | (right.prefix4 >>> (left.utf16Length << 4));
        long suffix = right.utf16Length >= 4
                ? right.suffix4
                : (left.suffix4 << (right.utf16Length << 4)) | right.suffix4;
        long bigrams = addBigramSignal(
                left.bigramSignal64 | right.bigramSignal64,
                left.lastUtf16Unit,
                right.firstUtf16Unit);
        long trigrams = left.trigramSignal64 | right.trigramSignal64;
        if (left.utf16Length >= 2) {
            trigrams = addTrigramSignal(
                    trigrams,
                    (char) (left.suffix4 >>> 16),
                    left.lastUtf16Unit,
                    right.firstUtf16Unit);
        }
        if (right.utf16Length >= 2) {
            trigrams = addTrigramSignal(
                    trigrams,
                    left.lastUtf16Unit,
                    right.firstUtf16Unit,
                    (char) (right.prefix4 >>> 32));
        }

        return new M3StringFacts(
                length,
                utf8 > Integer.MAX_VALUE ? -1 : (int) utf8,
                // Modified UTF-8 is additive even when a surrogate pair crosses this seam.
                left.modifiedUtf8Length < 0 || right.modifiedUtf8Length < 0
                                || (long) left.modifiedUtf8Length + right.modifiedUtf8Length
                                        > Integer.MAX_VALUE
                        ? -1
                        : left.modifiedUtf8Length + right.modifiedUtf8Length,
                Math.addExact(left.codePointCount, right.codePointCount) - (seamPair ? 1 : 0),
                Math.addExact(left.unpairedSurrogateCount, right.unpairedSurrogateCount)
                        - (seamPair ? 2 : 0),
                left.javaHash * right.hash31Power + right.javaHash,
                left.hash31Power * right.hash31Power,
                left.firstUtf16Unit,
                right.lastUtf16Unit,
                left.bitSignal64 | right.bitSignal64,
                left.ascii && right.ascii,
                left.latin1 && right.latin1,
                left.asciiUpperHash * right.hash31Power + right.asciiUpperHash,
                left.asciiLowerHash * right.hash31Power + right.asciiLowerHash,
                left.asciiTitleHash * right.hash31Power + right.asciiLowerHash,
                prefix,
                suffix,
                bigrams,
                trigrams,
                trimStart,
                trimEnd,
                stripStart,
                stripEnd,
                left.regexAllClasses & right.regexAllClasses,
                left.regexAnyClasses | right.regexAnyClasses,
                lineTerminatorSeam(
                        left.lineTerminatorCount,
                        left.lastUtf16Unit,
                        right.lineTerminatorCount,
                        right.firstUtf16Unit));
    }

    /**
     * Conservative membership for a packed unsigned 48-bit UTF-16 trigram.
     * Reuse the exact signal fold used by scan/compose; collisions remain candidates.
     */
    @Override
    public boolean test(long key) {
        if ((key & ~0xffff_ffff_ffffL) != 0L) return true;
        long required = addTrigramSignal(
                0L, (char) (key >>> 32), (char) (key >>> 16), (char) key);
        return (trigramSignal64 & required) == required;
    }

    boolean mayContain(M3StringFacts needle) {
        if (needle.utf16Length > utf16Length) return false;
        if ((bitSignal64 & needle.bitSignal64) != needle.bitSignal64) return false;
        if (needle.utf16Length >= 3
                && (trigramSignal64 & needle.trigramSignal64) != needle.trigramSignal64) {
            return false;
        }
        return needle.utf16Length < 2
                || (bigramSignal64 & needle.bigramSignal64) == needle.bigramSignal64;
    }

    boolean prefixMayMatch(M3StringFacts prefix) {
        int width = Math.min(4, prefix.utf16Length);
        if (width == 0) return true;
        long mask = width == 4 ? -1L : -1L << (64 - width * 16);
        return (prefix4 & mask) == (prefix.prefix4 & mask);
    }

    boolean suffixMayMatch(M3StringFacts suffix) {
        int width = Math.min(4, suffix.utf16Length);
        if (width == 0) return true;
        long mask = width == 4 ? -1L : (1L << (width * 16)) - 1L;
        return (suffix4 & mask) == (suffix.suffix4 & mask);
    }

    /**
     * Necessary-condition gate for a flat (non-M3) needle such as a String literal: the needle's
     * code-unit, bigram and trigram signals are folded on the fly, without allocation, and must be
     * covered by this record's signals. Rejection proves absence; acceptance proves nothing.
     */
    boolean mayContain(String needle) {
        int length = needle.length();
        if (length > utf16Length) return false;
        long units = 0L;
        long bigrams = 0L;
        long trigrams = 0L;
        char previous2 = 0;
        char previous1 = 0;
        for (int index = 0; index < length; index++) {
            char unit = needle.charAt(index);
            units |= unitSignal(unit);
            if (index >= 1) bigrams = addBigramSignal(bigrams, previous1, unit);
            if (index >= 2) trigrams = addTrigramSignal(trigrams, previous2, previous1, unit);
            previous2 = previous1;
            previous1 = unit;
        }
        if ((bitSignal64 & units) != units) return false;
        if (length >= 3 && (trigramSignal64 & trigrams) != trigrams) return false;
        return length < 2 || (bigramSignal64 & bigrams) == bigrams;
    }

    /** Flat-prefix form of {@link #prefixMayMatch(M3StringFacts)}: first four UTF-16 units. */
    boolean prefixMayMatch(String prefix) {
        int width = Math.min(4, prefix.length());
        if (width == 0) return true;
        long packed = 0L;
        for (int index = 0; index < width; index++) {
            packed |= (long) prefix.charAt(index) << (48 - (index << 4));
        }
        long mask = width == 4 ? -1L : -1L << (64 - width * 16);
        return (prefix4 & mask) == (packed & mask);
    }

    /** Flat-suffix form of {@link #suffixMayMatch(M3StringFacts)}: last four UTF-16 units. */
    boolean suffixMayMatch(String suffix) {
        int length = suffix.length();
        int width = Math.min(4, length);
        if (width == 0) return true;
        long packed = 0L;
        for (int index = length - width; index < length; index++) {
            packed = (packed << 16) | suffix.charAt(index);
        }
        long mask = width == 4 ? -1L : (1L << (width * 16)) - 1L;
        return (suffix4 & mask) == (packed & mask);
    }

    boolean mayContainCodeUnit(char unit) {
        long required = codeUnitSignal(unit);
        return (bitSignal64 & required) == required;
    }

    static long codeUnitSignal(char unit) {
        return unitSignal(unit);
    }

    private static long unitSignal(char unit) {
        return unit < 0x100 ? LATIN1_UNIT_SIGNAL[unit] : addSignal(0L, unit);
    }

    private static long[] latin1UnitSignals() {
        long[] table = new long[0x100];
        for (int unit = 0; unit < table.length; unit++) {
            table[unit] = addSignal(0L, (char) unit);
        }
        return table;
    }

    private static int pow31(int length) {
        int result = 1;
        int base = 31;
        for (int remaining = length; remaining != 0; remaining >>>= 1) {
            if ((remaining & 1) != 0) result *= base;
            base *= base;
        }
        return result;
    }

    private static long addSignal(long signal, char value) {
        int folded = value >= 'A' && value <= 'Z' ? value | 0x20 : value;
        int first = mix32(folded);
        int second = mix32(folded ^ 0x9e3779b9);
        return signal | (1L << (first & 63)) | (1L << (second & 63));
    }

    /** Required bigram mask uses the same canonical text fact mixer; no new index. */
    static long bigramSignal(char first, char second) {
        return addBigramSignal(0L, first, second);
    }

    /** Required trigram mask uses the canonical UTF-16 sequence fact mixer. */
    static long trigramSignal(char first, char second, char third) {
        return addTrigramSignal(0L, first, second, third);
    }

    private static long addBigramSignal(long signal, char first, char second) {
        return addNgramSignal(signal, ((long) first << 16) | second);
    }

    private static long addTrigramSignal(long signal, char first, char second, char third) {
        long packed = ((long) first << 32) | ((long) second << 16) | third;
        return addNgramSignal(signal, mix64(packed));
    }

    private static long addNgramSignal(long signal, long value) {
        long mixed = mix64(value);
        int first = (int) mixed & 63;
        int second = (int) (mixed >>> 32) & 63;
        return signal | (1L << first) | (1L << second);
    }

    private static long mix64(long value) {
        long mixed = value;
        mixed ^= mixed >>> 30;
        mixed *= 0xbf58476d1ce4e5b9L;
        mixed ^= mixed >>> 27;
        mixed *= 0x94d049bb133111ebL;
        return mixed ^ (mixed >>> 31);
    }

    private static int mix32(int value) {
        int mixed = value;
        mixed ^= mixed >>> 16;
        mixed *= 0x7feb352d;
        mixed ^= mixed >>> 15;
        mixed *= 0x846ca68b;
        return mixed ^ (mixed >>> 16);
    }

    private static char asciiUpper(char value) {
        return value >= 'a' && value <= 'z' ? (char) (value - ('a' - 'A')) : value;
    }

    /**
     * ASCII-lower hash of a flat region, the same 31-polynomial fold as {@link #asciiLowerHash}, as
     * a non-negative value; -1 when a unit above U+007F occurs (the gate then proves nothing, because
     * non-ASCII units can equal ASCII units ignoring case). Allocation-free.
     */
    static long asciiLowerHashOrNegative(String value, int from, int to) {
        int hash = 0;
        for (int index = from; index < to; index++) {
            char unit = value.charAt(index);
            if (unit > 0x7f) return -1L;
            hash = 31 * hash + asciiLower(unit);
        }
        return hash & 0xffffffffL;
    }

    private static char asciiLower(char value) {
        return value >= 'A' && value <= 'Z' ? (char) (value + ('a' - 'A')) : value;
    }
}
