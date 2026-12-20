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
 * @summary Appends that alternate with another operation must not copy the whole builder each
 *          time, appends between toString() calls must not add a leaf to the composition each
 *          time, and an operation that only reads a builder must not change it
 * @modules java.base/java.lang:+open
 *          java.management
 *          jdk.management
 * @run main CompositeBuilderWorkTest
 * @run main/othervm -XX:-CompactStrings CompositeBuilderWorkTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *                   CompositeBuilderWorkTest
 */

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.CharBuffer;
import java.util.Random;
import java.util.function.Consumer;

public class CompositeBuilderWorkTest {
    private static final com.sun.management.ThreadMXBean THREADS =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final int PIECE_UNITS = 100;
    private static final int TEXT_UNITS = 200_000;
    private static final int STEPS = 300;
    /**
     * Calls in each timed sample of bulkRead, so that a sample is many steps of the clock. Even,
     * so that each sample of reverse starts from the same text.
     */
    private static final int REPS = 8;
    private static final String[] PIECES = new String[4];
    private static Field lane;
    private static Field value;
    private static Field composed;
    private static Method storageOwner;
    private static Class<?> tuple;
    private static Field left;
    private static Field right;

    public static void main(String[] args) throws Exception {
        Class<?> owner = Class.forName("java.lang.AbstractStringBuilder");
        lane = owner.getDeclaredField("m3Lane");
        lane.setAccessible(true);
        value = owner.getDeclaredField("value");
        value.setAccessible(true);
        composed = Class.forName("java.lang.M3StringBuilderLane").getDeclaredField("composed");
        composed.setAccessible(true);
        storageOwner = Class.forName("java.lang.M3String").getDeclaredMethod("owner");
        storageOwner.setAccessible(true);
        tuple = Class.forName("java.lang.M3StringTuple");
        left = tuple.getDeclaredField("left");
        left.setAccessible(true);
        right = tuple.getDeclaredField("right");
        right.setAccessible(true);
        for (int i = 0; i < PIECES.length; i++) {
            PIECES[i] = text(PIECE_UNITS, i, 'q');
        }
        appendsBetweenToStrings();
        tailOperations();
        flatteningOperations();
        middleEdits();
        readers();
        bulkReads();
        for (int seed = 0; seed < 12; seed++) {
            randomOperations(seed);
        }
    }

    /**
     * A unit appended between two toString() calls joins the last flat chunk of the composition,
     * so the composition does not get one more leaf for each call.
     */
    private static void appendsBetweenToStrings() throws Exception {
        StringBuilder subject = composite(2_000);
        StringBuilder stock = flat(2_000);
        check(subject.toString().equals(stock.toString()), "toString before the appends");
        Object pieces = lane.get(subject);
        if (pieces == null || composed.get(pieces) == null) {
            System.out.println("no composition without M3 storage; leaf count not checked");
            return;
        }
        int before = leaves(composed.get(pieces));
        int calls = 1_500;
        for (int i = 0; i < calls; i++) {
            char unit = (char) ('a' + i % 26);
            subject.append(unit);
            stock.append(unit);
            String text = subject.toString();
            if (i % 100 == 99) {
                check(text.equals(stock.toString()), "toString after " + (i + 1) + " appends");
            }
        }
        int after = leaves(composed.get(lane.get(subject)));
        check(after <= before + 3, calls + " appends between toString() calls took the composition"
                + " from " + before + " to " + after + " leaves");
        same(subject, stock, "appends between toString() calls");
    }

    /** Leaves of the owners of a composition. */
    private static int leaves(Object storage) throws Exception {
        Object owner = storageOwner.invoke(storage);
        return tuple.isInstance(owner) ? leaves(left.get(owner)) + leaves(right.get(owner)) : 1;
    }

    /** A cut at the end or a longer length moves no text: the steps allocate next to nothing. */
    private static void tailOperations() {
        long limit = 8L * TEXT_UNITS; // one growth of the buffer is allowed, 300 copies are not
        work("setLength(0)", limit, b -> b.setLength(0));
        work("setLength(length - 1)", limit, b -> b.setLength(b.length() - 1));
        work("setLength(length - 150)", limit, b -> b.setLength(Math.max(0, b.length() - 150)));
        work("setLength(length + 1)", limit, b -> b.setLength(b.length() + 1));
        work("setLength(length)", limit, b -> b.setLength(b.length()));
        work("deleteCharAt(length - 1)", limit, b -> b.deleteCharAt(b.length() - 1));
        work("delete to the end", limit, b -> b.delete(b.length() - 30, Integer.MAX_VALUE));
        work("delete all", limit, b -> b.delete(0, b.length()));
        StringBuilder cut = composite(TEXT_UNITS);
        cut.setLength(PIECE_UNITS / 2);
        long before = THREADS.getCurrentThreadAllocatedBytes();
        cut.trimToSize();
        long used = THREADS.getCurrentThreadAllocatedBytes() - before;
        check(used < TEXT_UNITS, "trimToSize after a cut allocated " + used + " bytes");
        check(cut.capacity() == cut.length(), "trimToSize: capacity " + cut.capacity());
    }

    /** These need a flat buffer. The builder becomes flat once and then stays flat. */
    private static void flatteningOperations() {
        long limit = 12L * TEXT_UNITS;
        work("insert(int, char)", limit, b -> b.insert(b.length() - 5, 'c'));
        work("insert(int, char[])", limit, b -> b.insert(b.length() - 5, new char[] {'a', 'b'}));
        work("insert(int, CharSequence)", limit,
                b -> b.insert(b.length() - 5, CharBuffer.wrap("ab")));
        work("append(CharSequence)", limit, b -> b.append(CharBuffer.wrap("ab")));
        work("repeat(CharSequence, int)", limit, b -> b.repeat(CharBuffer.wrap("ab"), 3));
    }

    /** One edit in the middle visits all pieces; a builder with many edits must become flat. */
    private static void middleEdits() {
        long limit = 40L * TEXT_UNITS;
        work("setCharAt", limit, b -> b.setCharAt(b.length() / 2, 'x'));
        work("insert(int, String)", limit, b -> b.insert(b.length() / 2, "xy"));
        work("deleteCharAt", limit, b -> b.deleteCharAt(b.length() / 2));
        work("replace", limit, b -> b.replace(b.length() / 2, b.length() / 2 + 3, "xy"));
        StringBuilder all = composite(20_000);
        long before = THREADS.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < all.length(); i++) {
            all.setCharAt(i, 'z');
        }
        long used = THREADS.getCurrentThreadAllocatedBytes() - before;
        check(used < 40_000_000L, "setCharAt of every unit allocated " + used);
        check(all.toString().equals("z".repeat(all.length())), "setCharAt of every unit");
    }

    private static void work(String name, long limit, Consumer<StringBuilder> operation) {
        StringBuilder subject = composite(TEXT_UNITS);
        StringBuilder stock = flat(TEXT_UNITS);
        long used = 0;
        for (int i = 0; i < STEPS; i++) {
            String piece = PIECES[i & 3];
            long before = THREADS.getCurrentThreadAllocatedBytes();
            subject.append(piece);
            operation.accept(subject);
            used += THREADS.getCurrentThreadAllocatedBytes() - before;
            stock.append(piece.toCharArray());
            operation.accept(stock);
        }
        check(used < limit, name + ": " + STEPS + " steps allocated " + used + " bytes");
        same(subject, stock, name);
    }

    /** Comparing and copying leave the pieces and the flat buffer of the builder as they are. */
    private static void readers() throws Exception {
        StringBuilder subject = composite(TEXT_UNITS).append("tail");
        Object pieces = lane.get(subject);
        Object buffer = value.get(subject);
        String text = subject.toString();
        StringBuilder flat = new StringBuilder().append(text.toCharArray());
        StringBuilder other = new StringBuilder().append(text.toCharArray());
        other.setCharAt(0, '!');
        String changed = other.toString();
        check(subject.compareTo(flat) == 0 && flat.compareTo(subject) == 0, "compareTo equal");
        check(text.contentEquals(subject), "contentEquals equal");
        check(new String(subject).equals(text), "new String(StringBuilder)");
        check(new StringBuffer(subject).toString().equals(text), "new StringBuffer");
        long before = THREADS.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 100; i++) {
            check(subject.compareTo(other) == text.charAt(0) - '!', "compareTo first unit");
            check(!changed.contentEquals(subject), "contentEquals first unit");
        }
        long used = THREADS.getCurrentThreadAllocatedBytes() - before;
        check(used < 10L * TEXT_UNITS, "comparisons with an early difference allocated " + used);
        check(lane.get(subject) == pieces && value.get(subject) == buffer,
                "a reader changed the builder");
    }

    /** Searching and reversing read many units at a time: not a binary search for each unit. */
    private static void bulkReads() {
        StringBuilder subject = composite(30_000);
        StringBuilder stock = flat(30_000);
        bulkRead("indexOf", subject, stock, b -> b.indexOf("no match"));
        bulkRead("lastIndexOf", subject, stock, b -> b.lastIndexOf("no match"));
        bulkRead("reverse", subject, stock, StringBuilder::reverse);
        same(subject, stock, "reverse");
    }

    private static void bulkRead(String name, StringBuilder subject, StringBuilder stock,
            Consumer<StringBuilder> operation) {
        long pieces = Long.MAX_VALUE;
        long flat = Long.MAX_VALUE;
        for (int i = 0; i < 6; i++) {
            pieces = Math.min(pieces, batchTime(subject, operation));
            flat = Math.min(flat, batchTime(stock, operation));
        }
        // No slack of 1 ms any more: it let samples that read 0 pass, and a batch never reads 0.
        String times = name + ": " + pieces + ", flat " + flat + " ns for " + REPS + " calls";
        System.out.println(times);
        check(pieces < 30 * flat, times);
    }

    /**
     * Nanoseconds of REPS calls. System.nanoTime, and REPS calls in each sample: thread CPU time
     * moves in scheduler ticks of 15.6 ms on Windows, so a call shorter than a tick read 0
     * there for both builders, and {@code 0 < 30 * 0 + 1_000_000} passed.
     */
    private static long batchTime(StringBuilder builder, Consumer<StringBuilder> operation) {
        long start = System.nanoTime();
        for (int rep = 0; rep < REPS; rep++) {
            operation.accept(builder);
        }
        return System.nanoTime() - start;
    }

    /** The same random operations on a builder that gets Strings and on one that gets arrays. */
    private static void randomOperations(int seed) {
        Random random = new Random(seed);
        StringBuilder subject = new StringBuilder();
        StringBuilder stock = new StringBuilder();
        String message = "";
        for (int step = 0; step < 250; step++) {
            int length = stock.length();
            int at = random.nextInt(length + 1);
            int to = Math.min(length, at + random.nextInt(220));
            char special = step % 7 == 0 ? '\u1234' : '\u00e9';
            String piece = text(random.nextInt(200), random.nextInt(50), special);
            char unit = piece.length() < 3 ? 'x' : piece.charAt(piece.length() - 3);
            int operation = random.nextInt(13);
            switch (operation) {
                case 0 -> step(subject, stock, b -> b.setLength(at));
                case 1 -> step(subject, stock, b -> b.setLength(length + to - at));
                case 2 -> step(subject, stock, b -> b.delete(at, to));
                case 3 -> step(subject, stock, b -> b.delete(at, length));
                case 4 -> step(subject, stock, b -> b.replace(at, to, piece));
                case 5 -> step(subject, stock, b -> b.insert(at, piece));
                case 6 -> step(subject, stock,
                        b -> b.append(piece, piece.length() / 3, piece.length()));
                case 7 -> {
                    if (at < length) {
                        step(subject, stock, b -> b.setCharAt(at, unit));
                    }
                }
                case 8 -> {
                    if (at < length) {
                        step(subject, stock, b -> b.deleteCharAt(at));
                    }
                }
                case 9 -> {
                    if (step > 180) { // afterwards the builder stays flat
                        step(subject, stock, b -> b.insert(at, 'i'));
                    }
                }
                default -> {
                    subject.append(piece);
                    stock.append(piece.toCharArray());
                }
            }
            message = "seed " + seed + " step " + step + " operation " + operation;
            sameUnits(subject, stock, message);
            if (step % 25 == 24) {
                same(subject, stock, message);
            }
        }
    }

    private static void step(StringBuilder subject, StringBuilder stock,
            Consumer<StringBuilder> operation) {
        operation.accept(subject);
        operation.accept(stock);
    }

    private static void sameUnits(StringBuilder subject, StringBuilder stock, String message) {
        check(subject.length() == stock.length(), message + ": length");
        check(subject.capacity() == stock.capacity(),
                message + ": capacity " + subject.capacity() + " for " + stock.capacity());
        check(subject.compareTo(stock) == 0, message + ": compareTo");
    }

    private static void same(StringBuilder subject, StringBuilder stock, String message) {
        sameUnits(subject, stock, message);
        char[] expected = new char[stock.length()];
        stock.getChars(0, expected.length, expected, 0);
        String text = new String(expected);
        check(text.contentEquals(subject), message + ": contentEquals");
        check(subject.toString().equals(text), message + ": toString");
        check(text.equals(new String(subject)), message + ": new String");
    }

    private static StringBuilder composite(int units) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; builder.length() < units; i++) {
            builder.append(PIECES[i & 3]);
        }
        return builder;
    }

    /** The text of {@link #composite}, appended as arrays, which a builder always copies. */
    private static StringBuilder flat(int units) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; builder.length() < units; i++) {
            builder.append(PIECES[i & 3].toCharArray());
        }
        return builder;
    }

    /** A String made at run time, so that it is admitted when M3 storage is on. */
    private static String text(int units, int seed, char special) {
        char[] chars = new char[units];
        for (int i = 0; i < units; i++) {
            chars[i] = (char) ('a' + (i * 7 + seed) % 26);
        }
        if (units > 40) {
            chars[units - 3] = special;
        }
        return new String(chars);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
