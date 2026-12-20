// SPDX-License-Identifier: Apache-2.0
/*
 * @test
 * @summary The fused single-pass M3StringFacts scan over bulk-read windows equals two independent
 *          oracles on every field: (1) the fold of single-unit atom facts through compose, which
 *          never scans more than one unit, and (2) public String/Character definitions for the
 *          geometry, hash, case-hash, prefix/suffix, trim and strip fields; exercised on atoms and
 *          atom ranges that straddle the window boundaries
 * @modules java.base/java.lang:+open
 * @run main M3StringFactsScanWindowTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage M3StringFactsScanWindowTest
 */

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public class M3StringFactsScanWindowTest {
    private static final String[] ATOMS = {
        "", "a", "bc", "XYZ", " ", "\t", "\n", " ", " ", "é", "ÿ", "Ā",
        "\ud83d", "\ude42", "🙂", "\ud800", "\udc00", "\u0000", "alpha", "  pad  ",
        "\u001f", "\u007f", "Title Case", "🙂\ud83d", "\ude42 \ud83d", "x\u0085y"
    };
    /** Scans in each timed sample of sameWork, so that a sample is many steps of the clock. */
    private static final int SCAN_REPS = 8;
    private static long checks;
    private static Method internChars;
    private static Method slice;
    private static Method facts;
    private static Method scan;
    private static Method compose;
    private static List<Field> fields;
    private static final Map<String, Field> FIELDS = new HashMap<>();
    /** The facts of the atom of each single unit, made once: they depend on the unit alone. */
    private static final Object[] UNIT_FACTS = new Object[Character.MAX_VALUE + 1];
    private static Object emptyFacts;

    public static void main(String[] args) throws Exception {
        bind();
        deterministic();
        randomized();
        sameWork();
        System.out.println("M3StringFactsScanWindowTest checks=" + checks);
    }

    private static void bind() throws Exception {
        Class<?> pool = Class.forName("java.lang.M3StringPool");
        Class<?> m3 = Class.forName("java.lang.M3String");
        Class<?> factsClass = Class.forName("java.lang.M3StringFacts");
        internChars = accessible(pool.getDeclaredMethod("internChars", char[].class, int.class, int.class));
        slice = accessible(m3.getDeclaredMethod("slice", int.class, int.class));
        facts = accessible(m3.getDeclaredMethod("facts"));
        scan = accessible(factsClass.getDeclaredMethod("scan", m3));
        compose = accessible(factsClass.getDeclaredMethod("compose", factsClass, factsClass));
        fields = new ArrayList<>();
        for (Field field : factsClass.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                check(field.getType().isPrimitive(), "facts stay primitive: " + field);
                field.setAccessible(true);
                fields.add(field);
                FIELDS.put(field.getName(), field);
            }
        }
        Field window = factsClass.getDeclaredField("SCAN_WINDOW");
        window.setAccessible(true);
        check(window.getInt(null) == 1024, "declared window");
        checkWindowEnds(factsClass, window.getInt(null));
        emptyFacts = facts.invoke(atom(""));
    }

    // Check every final window width without materializing a multi-gigabyte atom.
    private static void checkWindowEnds(Class<?> factsClass, int capacity) throws Exception {
        Method advance = accessible(factsClass.getDeclaredMethod("scanWindowEnd", int.class, int.class));
        for (int remaining = 0; remaining <= capacity * 2; remaining++) {
            int length = Integer.MAX_VALUE;
            int base = length - remaining;
            int end = (int) advance.invoke(null, base, length);
            long expected = Math.min((long) length, (long) base + capacity);
            check(end == expected, "window base=" + base + " end=" + end);
        }
    }

    private static void deterministic() throws Exception {
        for (String spelling : ATOMS) verify(spelling, "atom");
        // Window boundaries: lengths around 1024 and 2048 with a surrogate pair or a lone high
        // surrogate placed exactly on the boundary, plus whitespace-only and blank-tail shapes.
        for (int length : new int[] {1023, 1024, 1025, 2047, 2048, 2049, 3071}) {
            verify(repeat("ab é", length), "boundary-mixed-" + length);
            verify(repeat(" ", length), "boundary-blank-" + length);
            verify(repeat("x", length - 1) + " ", "boundary-tail-" + length);
            if (length < 1026) continue;
            String pairOnSeam = repeat("q", 1023) + "🙂" + repeat("r", length - 1025);
            verify(pairOnSeam, "boundary-pair-" + length);
            String loneOnSeam = repeat("q", 1023) + "\ud83d" + repeat("r", length - 1024);
            verify(loneOnSeam, "boundary-lone-high-" + length);
            String loneLowOnSeam = repeat("q", 1024) + "\ude42" + repeat("r", length - 1025);
            verify(loneLowOnSeam, "boundary-lone-low-" + length);
            String pairSplitBySeam = repeat("q", 1024) + "\ud83d" + "\ude42" + repeat("r", length - 1026);
            verify(pairSplitBySeam, "boundary-pair-split-" + length);
            String highAtSeamThenHigh = repeat("q", 1023) + "\ud83d\ud83d" + repeat("r", length - 1025);
            verify(highAtSeamThenHigh, "boundary-high-high-" + length);
        }
        verify(repeat("🙂", 1500), "pairs-only-3000");
        verify(repeat("\ud83d", 2100), "lone-high-only-2100");
        for (int bound : new int[] {0x80, 0x100}) {
            String units = everyUnitBelow(bound);
            verify(units, "every-unit-" + bound);
            verify(new StringBuilder(units).reverse().toString(), "every-unit-reversed-" + bound);
            verify(repeat(units + "\r\n\r\r\n ", 2100), "units-2100-" + bound);
        }
        verify(repeat(" ", 2100) + "z", "whitespace-head-2101");
    }

    private static String everyUnitBelow(int bound) {
        StringBuilder units = new StringBuilder();
        for (char unit = 0; unit < bound; unit++) units.append(unit);
        return units.toString();
    }

    /** ASCII and Latin-1 texts only, half of their units blanks or line terminators. */
    private static void latin1Only(Random random) throws Exception {
        String blanks = " \t\r\n\f\u000b\u001c\u0000\u0085\u00a0";
        for (int trial = 0; trial < 1_000; trial++) {
            StringBuilder text = new StringBuilder();
            int bound = trial % 2 == 0 ? 0x80 : 0x100;
            for (int length = 1 + trial % 21; length > 0; length--) {
                char blank = blanks.charAt(random.nextInt(blanks.length()));
                text.append(random.nextBoolean() && blank < bound ? blank
                        : (char) random.nextInt(bound));
            }
            verify(text.toString(), "latin1 " + trial);
        }
    }

    /** One unit above U+007F in a window must not make the facts of the text much dearer. */
    private static void sameWork() throws Exception {
        for (int unit = 0x10000; unit <= Character.MAX_CODE_POINT; unit++) {
            check(!Character.isWhitespace(unit), "scan takes pairs for text, not for blanks");
        }
        String letters = "abcdefghijklmnopqrstuvwxyz";
        Object ascii = atom(repeat(letters, 4_096));
        Object latin1 = atom(repeat(letters + letters.substring(1) + "é", 4_096));
        long asciiTime = Long.MAX_VALUE;
        long latin1Time = Long.MAX_VALUE;
        for (int round = 0; round < 15; round++) {
            asciiTime = Math.min(asciiTime, scanTime(ascii));
            latin1Time = Math.min(latin1Time, scanTime(latin1));
        }
        check(latin1Time < asciiTime * 7 / 4,
                "ASCII " + asciiTime + " ns, with other units " + latin1Time + " ns for "
                        + SCAN_REPS + " scans");
    }

    /**
     * Nanoseconds of SCAN_REPS scans. System.nanoTime, as thread CPU time moves in scheduler
     * ticks of 15.6 ms on Windows: one scan read 0 for both texts, and {@code 0 < 0} failed.
     */
    private static long scanTime(Object text) throws Exception {
        long start = System.nanoTime();
        for (int rep = 0; rep < SCAN_REPS; rep++) scan.invoke(null, text);
        return System.nanoTime() - start;
    }

    private static void randomized() throws Exception {
        Random random = new Random(0x4d33464143545353L);
        latin1Only(new Random(4));
        for (int trial = 0; trial < 4_000; trial++) {
            String spelling = spell(random, 1 + random.nextInt(6));
            if (trial % 40 == 0) {
                int target = 1000 + random.nextInt(2200);
                StringBuilder big = new StringBuilder(target + 8);
                while (big.length() < target) big.append(ATOMS[random.nextInt(ATOMS.length)]);
                spelling = big.toString();
            }
            Object atom = verify(spelling, "random " + trial);
            if (!spelling.isEmpty()) {
                int begin = random.nextInt(spelling.length());
                int end = begin + random.nextInt(spelling.length() - begin + 1);
                Object range = slice.invoke(atom, begin, end);
                sameFacts(facts.invoke(range), spelling.substring(begin, end), "random range " + trial);
            }
        }
    }

    private static Object verify(String spelling, String label) throws Exception {
        Object atom = atom(spelling);
        sameFacts(facts.invoke(atom), spelling, label);
        return atom;
    }

    /** Scanned facts equal the compose fold of single-unit facts and the public definitions. */
    private static void sameFacts(Object scanned, String spelling, String label) throws Exception {
        Object folded = emptyFacts;
        for (int index = 0; index < spelling.length(); index++) {
            folded = compose.invoke(null, folded, unitFacts(spelling.charAt(index)));
        }
        for (Field field : fields) {
            Object left = field.get(scanned);
            Object right = field.get(folded);
            if (failed(left.equals(right))) {
                throw new AssertionError(label + " field=" + field.getName()
                        + " scanned=" + left + " folded=" + right);
            }
        }
        int length = spelling.length();
        int widest = 0;
        for (int index = 0; index < length; index++) {
            widest = Math.max(widest, spelling.charAt(index));
        }
        same(scanned, "utf16Length", length, label);
        same(scanned, "javaHash", spelling.hashCode(), label);
        same(scanned, "codePointCount", spelling.codePointCount(0, length), label);
        same(scanned, "utf8Length", spelling.getBytes(StandardCharsets.UTF_8).length, label);
        same(scanned, "ascii", widest <= 0x7f, label);
        same(scanned, "latin1", widest <= 0xff, label);
        char first = length == 0 ? 0 : spelling.charAt(0);
        char last = length == 0 ? 0 : spelling.charAt(length - 1);
        same(scanned, "firstUtf16Unit", first, label);
        same(scanned, "lastUtf16Unit", last, label);
        same(scanned, "hash31Power", pow31(length), label);
        same(scanned, "asciiUpperHash", asciiHash(spelling, true, false), label);
        same(scanned, "asciiLowerHash", asciiHash(spelling, false, false), label);
        same(scanned, "asciiTitleHash", asciiHash(spelling, false, true), label);
        same(scanned, "prefix4", prefix4(spelling), label);
        same(scanned, "suffix4", suffix4(spelling), label);
        same(scanned, "unpairedSurrogateCount", unpaired(spelling), label);
        int stripStart = length - spelling.stripLeading().length();
        int stripEnd = spelling.isBlank() ? 0 : spelling.stripTrailing().length();
        same(scanned, "stripStart", stripStart, label);
        same(scanned, "stripEnd", stripEnd, label);
        int trimStart = 0;
        while (trimStart < length && spelling.charAt(trimStart) <= ' ') trimStart++;
        int trimEnd = trimStart == length ? 0 : length;
        while (trimEnd > trimStart && spelling.charAt(trimEnd - 1) <= ' ') trimEnd--;
        same(scanned, "trimStart", trimStart, label);
        same(scanned, "trimEnd", trimEnd, label);
    }

    /** The facts of the atom of {@code unit}, from the pool the first time. */
    private static Object unitFacts(char unit) throws Exception {
        Object known = UNIT_FACTS[unit];
        if (known == null) {
            known = facts.invoke(atom(String.valueOf(unit)));
            UNIT_FACTS[unit] = known;
        }
        return known;
    }

    /**
     * Checks one field against its public definition. The message is made only on a failure:
     * in the interpreted M3 run, making it for every check cost more than the checks.
     */
    private static void same(Object prepared, String name, Object expected, String label)
            throws Exception {
        Field field = FIELDS.get(name);
        if (field == null) throw new AssertionError("no field " + name);
        Object actual = field.get(prepared);
        if (failed(actual.equals(expected))) {
            throw new AssertionError(label + " " + name + "=" + actual + ", expected " + expected);
        }
    }

    private static int pow31(int length) {
        int result = 1;
        for (int index = 0; index < length; index++) result *= 31;
        return result;
    }

    private static int asciiHash(String value, boolean upper, boolean title) {
        int hash = 0;
        for (int index = 0; index < value.length(); index++) {
            char unit = value.charAt(index);
            boolean up = title ? index == 0 : upper;
            char mapped = up
                    ? (unit >= 'a' && unit <= 'z' ? (char) (unit - ('a' - 'A')) : unit)
                    : (unit >= 'A' && unit <= 'Z' ? (char) (unit + ('a' - 'A')) : unit);
            hash = 31 * hash + mapped;
        }
        return hash;
    }

    private static long prefix4(String value) {
        long packed = 0L;
        for (int index = 0; index < Math.min(4, value.length()); index++) {
            packed |= (long) value.charAt(index) << (48 - (index << 4));
        }
        return packed;
    }

    private static long suffix4(String value) {
        long packed = 0L;
        for (int index = Math.max(0, value.length() - 4); index < value.length(); index++) {
            packed = (packed << 16) | value.charAt(index);
        }
        return packed;
    }

    private static int unpaired(String value) {
        int count = 0;
        int index = 0;
        while (index < value.length()) {
            char unit = value.charAt(index);
            if (Character.isHighSurrogate(unit) && index + 1 < value.length()
                    && Character.isLowSurrogate(value.charAt(index + 1))) {
                index += 2;
                continue;
            }
            if (Character.isSurrogate(unit)) count++;
            index++;
        }
        return count;
    }

    private static Object atom(String spelling) throws Exception {
        char[] chars = spelling.toCharArray();
        return internChars.invoke(null, chars, 0, chars.length);
    }

    private static String repeat(String unit, int length) {
        StringBuilder out = new StringBuilder(length + unit.length());
        while (out.length() < length) out.append(unit);
        out.setLength(length);
        return out.toString();
    }

    private static String spell(Random random, int parts) {
        StringBuilder out = new StringBuilder();
        for (int index = 0; index < parts; index++) out.append(ATOMS[random.nextInt(ATOMS.length)]);
        return out.toString();
    }

    private static Method accessible(Method method) {
        method.setAccessible(true);
        return method;
    }

    private static void check(boolean ok, String message) {
        if (failed(ok)) throw new AssertionError(message);
    }

    private static boolean failed(boolean ok) {
        checks++;
        return !ok;
    }
}
