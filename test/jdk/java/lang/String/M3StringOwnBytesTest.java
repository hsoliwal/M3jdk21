/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

/*
 * @test
 * @summary Encoding and searches work on the bytes of the String itself and do not prepare the
 *          facts of an M3-backed String. Concatenation, join, repeat and ranges of an M3-backed
 *          String copy the value of the result from its storage, never from the values of the
 *          operands. Every result has the bytes and the coder of a String made from the same
 *          chars, and a String that grows piece by piece costs bounded CPU time and allocation.
 *          A large repeat copies the repeated text into its value once per doubling
 * @modules java.base/java.lang:+open
 *          java.management
 *          jdk.management
 * @run main M3StringOwnBytesTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage M3StringOwnBytesTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage -XX:-CompactStrings
 *                   M3StringOwnBytesTest
 */

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.Function;

public class M3StringOwnBytesTest {
    private static final com.sun.management.ThreadMXBean THREADS =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    /** Units above which neither facts nor position blocks are kept for a String. */
    private static final int LONG_TEXT = 400_000;
    /** Pieces of the Strings that grow piece by piece. */
    private static final int STEPS = 4_000;
    private static Field value;
    private static Field coder;
    private static Field m3;
    private static Field owner;
    private static Field left;
    private static Method factsIfPrepared;
    private static Method materialize;

    public static void main(String[] args) throws Exception {
        value = field("String", "value");
        coder = field("String", "coder");
        m3 = field("String", "m3");
        owner = field("M3String", "owner");
        left = field("M3StringTuple", "left");
        factsIfPrepared = Class.forName("java.lang.M3String").getDeclaredMethod("factsIfPrepared");
        factsIfPrepared.setAccessible(true);
        materialize = Class.forName("java.lang.M3String").getDeclaredMethod("materialize");
        materialize.setAccessible(true);
        for (int seed = 0; seed < 15; seed++) {
            sameBytes(new Random(seed));
        }
        valueFromStorage();
        noFacts("getBytes()", String::getBytes);
        noFacts("getBytes(ISO_8859_1)", s -> s.getBytes(StandardCharsets.ISO_8859_1));
        noFacts("getBytes(US_ASCII)", s -> s.getBytes(StandardCharsets.US_ASCII));
        noFacts("getBytes(UTF_16)", s -> s.getBytes(StandardCharsets.UTF_16));
        noFacts("getBytes(UTF_8) of a long text", LONG_TEXT,
                s -> s.getBytes(StandardCharsets.UTF_8));
        noFacts("trim", String::trim);
        noFacts("strip", String::strip);
        noFacts("stripLeading", String::stripLeading);
        noFacts("stripTrailing", String::stripTrailing);
        noFacts("isBlank", String::isBlank);
        manySmallPieces();
        largeRepeat();
        longTextSearch();
    }

    /** Every result has the same value bytes and coder as a String built from its chars. */
    private static void sameBytes(Random random) throws Exception {
        String[] parts = new String[2 + random.nextInt(5)];
        for (int i = 0; i < parts.length; i++) {
            parts[i] = text(random.nextInt(200), random.nextInt(), random.nextInt(4) == 0);
        }
        String first = parts[0];
        String second = parts[1];
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            builder.append(part).append(random.nextInt(100));
        }
        String long1 = builder.toString();
        String[] results = {first + second, first.concat(second), second + 7 + first + 'x',
                String.join(first, parts), String.join("-", List.of(parts)), first.repeat(3),
                long1.repeat(2), long1, new String(builder), " " + long1 + "  "};
        for (String result : results) {
            canonical(result);
            canonical((" \t" + result + " ").strip());
            canonical(("  " + result + " ").trim());
            for (int i = 0; i < 6; i++) {
                int from = random.nextInt(result.length() + 1);
                canonical(result.substring(from));
                canonical(result.substring(0, from));
                int size = random.nextInt(result.length() - from + 1);
                canonical(result.substring(from, from + size));
            }
        }
        check(results[0].equals(results[1]), "concat");
        check(results[3].length() == Arrays.stream(parts).mapToInt(String::length).sum()
                + first.length() * (parts.length - 1), "join length");
        check(results[6].equals(long1 + long1), "repeat");
    }

    private static void canonical(String actual) throws Exception {
        String expected = new String(actual.toCharArray());
        check(actual.equals(expected) && actual.hashCode() == expected.hashCode(), "content");
        check(coder.getByte(actual) == coder.getByte(expected), "coder of " + actual.length());
        check(Arrays.equals((byte[]) value.get(actual), (byte[]) value.get(expected)),
                "bytes of " + actual.length() + " units");
        fromStorage(actual, "a result of " + actual.length() + " units");
    }

    /** The value of an M3-backed String equals materialize() of its storage, byte for byte. */
    private static void fromStorage(String actual, String label) throws Exception {
        Object storage = m3.get(actual);
        check(storage == null || Arrays.equals((byte[]) value.get(actual),
                (byte[]) materialize.invoke(storage)), label + ": value is not its storage");
    }

    /**
     * The value of an M3-backed result is a copy of its storage, not of the values of the
     * operands: once the values of the operands are overwritten, each result still holds the
     * text of its storage. Overwriting a value breaks String on purpose; it only shows where
     * the bytes of the result come from.
     */
    private static void valueFromStorage() throws Exception {
        String latin1 = text(120, 1, false);
        String wide = text(90, 2, true);
        String tail = text(70, 3, false);
        String tuple = latin1 + wide;
        String padded = new String((" \t" + tuple + "  ").toCharArray());
        if (m3.get(latin1) == null || m3.get(padded) == null) {
            System.out.println("no M3 storage; the value source is not checked");
            return;
        }
        List<Function<Integer, String>> operations = List.of(
                i -> latin1 + tail,
                i -> latin1.concat(wide),
                i -> latin1 + i + tail + 'x',
                i -> String.join("-", latin1, wide, tail),
                i -> latin1.repeat(3),
                i -> tuple.substring(5, 150),
                i -> padded.strip(),
                i -> padded.stripLeading(),
                i -> padded.stripTrailing(),
                i -> padded.trim(),
                i -> new StringBuilder().append(latin1).append(wide).toString());
        String[] expected = new String[operations.size()];
        for (int i = 0; i < expected.length; i++) {
            expected[i] = new String(operations.get(i).apply(7).toCharArray());
        }
        for (String operand : List.of(latin1, wide, tail, tuple, padded)) {
            Arrays.fill((byte[]) value.get(operand), (byte) 'Z');
        }
        for (int i = 0; i < expected.length; i++) {
            String result = operations.get(i).apply(7);
            String label = "operation " + i;
            check(m3.get(result) != null, label + ": the result is not M3-backed");
            fromStorage(result, label);
            check(Arrays.equals(result.toCharArray(), expected[i].toCharArray()),
                    label + ": the result holds bytes of an operand, not of its storage");
        }
    }

    /** Facts measure the whole text in many ways: one call must not pay for them. */
    private static void noFacts(String name, Consumer<String> operation) throws Exception {
        noFacts(name, 5_000, operation);
    }

    private static void noFacts(String name, int units, Consumer<String> operation)
            throws Exception {
        for (boolean wide : new boolean[] {false, true}) {
            String subject = text(units, name.hashCode(), wide);
            String blanks = " ".repeat(300);
            subject = new String((blanks + subject + blanks).toCharArray());
            Object storage = m3.get(subject);
            operation.accept(subject);
            check(storage == null || factsIfPrepared.invoke(storage) == null,
                    name + " prepared the facts of the whole text");
        }
    }

    /**
     * A String of n pieces that grows by one piece at a time: n copies of its bytes, not n walks
     * over all pieces. Both bounds are far above the first and far below the second.
     */
    private static void manySmallPieces() throws Exception {
        grow("+ char", "a", s -> s + 'a');
        grow("char +", "b", s -> 'b' + s);
        grow("concat", "c", s -> s.concat("c"));
        grow("substring", "d", s -> (s + "dx").substring(0, s.length() + 1));
        window();
        StringBuilder builder = new StringBuilder();
        String piece = text(80, 3, false);
        long start = THREADS.getCurrentThreadCpuTime();
        for (int i = 0; i < 500; i++) {
            check(builder.append(piece).toString().length() == 80 * (i + 1), "toString");
            inTime("StringBuilder.toString", start);
        }
        used("StringBuilder.toString", start);
    }

    private static void grow(String name, String unit, Function<String, String> step) {
        String text = unit;
        long before = allocated();
        long start = THREADS.getCurrentThreadCpuTime();
        for (int i = 0; i < STEPS; i++) {
            text = step.apply(text);
            inTime(name, start);
        }
        used(name, start);
        long copies = (allocated() - before) / text.length() / STEPS;
        check(copies <= 5, name + ": each step allocated " + copies + " copies of the text");
        check(text.equals(unit.repeat(STEPS + 1)), name + ": content");
    }

    /**
     * The value of a large repeat is copied from its storage once per doubling. Both halves of
     * a doubled text are one tuple; its leaves are walked once, not once for each repetition.
     */
    private static void largeRepeat() throws Exception {
        int count = 1 << 23;
        for (boolean wide : new boolean[] {false, true}) {
            String unit = text(1, 7, wide);
            long start = THREADS.getCurrentThreadCpuTime();
            String result = unit.repeat(count);
            long seconds = (THREADS.getCurrentThreadCpuTime() - start) / 1_000_000_000L;
            used("repeat(" + count + ")", start);
            check(seconds < 5, "repeat(" + count + ") used " + seconds + " s of CPU time");
            check(result.length() == count, "repeat: length");
            check(coder.getByte(result) == coder.getByte(unit), "repeat: coder");
            byte[] bytes = (byte[]) value.get(result);
            byte[] once = (byte[]) value.get(unit);
            for (int i = 0; i < bytes.length; i++) {
                if (bytes[i] != once[i % once.length]) check(false, "repeat: byte " + i);
            }
            fromStorage(result, "repeat");
        }
    }

    /** A text of constant length that loses a unit at one end and gets one at the other. */
    private static void window() throws Exception {
        String text = text(150, 5, false);
        String expected = text;
        long start = THREADS.getCurrentThreadCpuTime();
        for (int i = 0; i < STEPS; i++) {
            char unit = (char) ('a' + i % 19);
            text = (text + unit).substring(1);
            expected += i >= STEPS - 150 ? unit : "";
            inTime("window", start);
        }
        used("window", start);
        check(text.equals(expected.substring(150)), "window: content");
        int depth = leftDepth(text);
        check(depth < 40, "window: each text keeps the one before it, depth " + depth);
    }

    /** Compositions below each other on the left edge of the storage of a String. */
    private static int leftDepth(String text) throws Exception {
        Object storage = m3.get(text);
        Object root = storage == null ? null : owner.get(storage);
        int depth = 0;
        for (Object at = root; left.getDeclaringClass().isInstance(at); depth++) {
            at = owner.get(left.get(at));
        }
        return depth;
    }

    private static void longTextSearch() {
        String text = text(LONG_TEXT, 11, false);
        long before = THREADS.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 5; i++) {
            check(text.indexOf('#') == -1 && text.lastIndexOf('#') == -1, "absent char");
            check(text.indexOf('b', LONG_TEXT / 2) > 0, "indexOf(int, int)");
            check(text.lastIndexOf('b', LONG_TEXT / 2) > 0, "lastIndexOf(int, int)");
            check(text.indexOf('#', 10, LONG_TEXT - 10) == -1, "indexOf(int, int, int)");
        }
        long used = THREADS.getCurrentThreadAllocatedBytes() - before;
        check(used < 20_000, "searches for a char allocated " + used + " bytes");
        long start = THREADS.getCurrentThreadCpuTime();
        for (int i = 0; i < 4; i++) {
            check(text.indexOf("ab#") == -1 && text.lastIndexOf("#ab") == -1, "absent String");
            check(!text.contains("ab#"), "contains");
            inTime("search for a String", start);
        }
        used("search for a String", start);
    }

    private static void inTime(String name, long start) {
        long seconds = (THREADS.getCurrentThreadCpuTime() - start) / 1_000_000_000L;
        check(seconds < 60, name + " used " + seconds + " s of CPU time");
    }

    private static void used(String name, long start) {
        long micros = (THREADS.getCurrentThreadCpuTime() - start) / 1_000;
        System.out.println(name + " used " + micros + " us of CPU time");
    }

    /** Bytes allocated by this thread: a measure of work that does not depend on the machine. */
    private static long allocated() {
        return THREADS.getCurrentThreadAllocatedBytes();
    }

    /** A String made at run time, so that it is admitted when M3 storage is on. */
    private static String text(int units, int seed, boolean wide) {
        char[] chars = new char[units];
        for (int i = 0; i < units; i++) {
            chars[i] = (char) ('a' + Math.floorMod(i * 7 + seed + i / 26, 26));
        }
        if (wide && units > 0) {
            chars[units / 2] = '€';
        }
        return new String(chars);
    }

    private static Field field(String type, String name) throws Exception {
        Field field = Class.forName("java.lang." + type).getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
