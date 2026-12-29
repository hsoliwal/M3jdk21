/*
 * Copyright (c) 2026, Oracle and/or its affiliates. All rights reserved.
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
 * @summary indexOf and lastIndexOf with more than eight units: the results, no objects in an
 *          ordinary search, and a time that does not grow with the product of both lengths
 * @modules jdk.management
 * @run main LongNeedleSearch
 * @run main/othervm -XX:-CompactStrings LongNeedleSearch
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      LongNeedleSearch interpreted
 */

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Random;

public class LongNeedleSearch {
    private static final String WIDE = "Ж";

    public static void main(String[] args) {
        // With the M3 String storage the VM only interprets, and other objects are made.
        boolean interpreted = args.length > 0;
        for (int length : new int[] {8, 9, 64, 65}) {
            for (String period : List.of("a", "ab", "abcdefgh", "aé", WIDE, "a" + WIDE)) {
                checkPlaces(period.repeat(length).substring(0, length));
            }
            checkPlaces(randomText(length, 'a', 2));
            checkPlaces(randomText(length, 'Ж', 2));
        }
        if (!interpreted) {
            checkNoObjects();
        }
        checkManyFalseStarts(interpreted ? 1 << 19 : 1 << 25);
    }

    /** Puts the needle, and needles with one other unit, at all kinds of places of a text. */
    private static void checkPlaces(String needle) {
        int length = needle.length();
        String gap = randomText(21, 'c', 3);
        for (String text : List.of("", gap, needle, needle + gap, gap + needle, gap + needle + gap,
                needle + needle, needle + gap + needle, needle.substring(1) + needle.repeat(3),
                needle.substring(1) + gap + needle.substring(0, length - 1))) {
            checkSearch(text, needle);
            checkSearch(text + WIDE, needle);
            for (int at : new int[] {0, 7, length / 2, length - 1}) {
                checkSearch(text, needle.substring(0, at) + 'z' + needle.substring(at + 1));
            }
        }
    }

    private static void checkSearch(String text, String needle) {
        StringBuilder builder = new StringBuilder(text);
        StringBuffer buffer = new StringBuffer(text);
        int last = text.length() - needle.length();
        for (int from : new int[] {Integer.MIN_VALUE, -1, 0, 1, 20, 21, 22, last - 1, last,
                last + 1, text.length(), text.length() + 1, Integer.MAX_VALUE}) {
            int first = plainIndexOf(text, needle, from);
            check(text, needle, from, text.indexOf(needle, from), first);
            check(text, needle, from, builder.indexOf(needle, from), first);
            check(text, needle, from, buffer.indexOf(needle, from), first);
            int end = plainLastIndexOf(text, needle, from);
            check(text, needle, from, text.lastIndexOf(needle, from), end);
            check(text, needle, from, builder.lastIndexOf(needle, from), end);
            check(text, needle, from, buffer.lastIndexOf(needle, from), end);
        }
    }

    private static int plainIndexOf(String text, String needle, int from) {
        for (int at = Math.max(from, 0); at <= text.length() - needle.length(); at++) {
            if (isAt(text, needle, at)) return at;
        }
        return -1;
    }

    private static int plainLastIndexOf(String text, String needle, int from) {
        for (int at = Math.min(from, text.length() - needle.length()); at >= 0; at--) {
            if (isAt(text, needle, at)) return at;
        }
        return -1;
    }

    private static boolean isAt(String text, String needle, int at) {
        for (int i = 0; i < needle.length(); i++) {
            if (text.charAt(at + i) != needle.charAt(i)) return false;
        }
        return true;
    }

    /**
     * The search for hard texts makes an object for each needle that it sees first. An ordinary
     * text with some false starts must not get there.
     */
    private static void checkNoObjects() {
        String line = "Content-Type: text/html; charset=utf-8, Content-Length: 1024, accepted. ";
        String text = line.repeat(20);
        String[] needles = new String[2000];
        for (int i = 0; i < needles.length; i++) {
            needles[i] = "Content-Length: " + (10_000 + i);
        }
        searchAll(text, needles);
        searchAll(text + WIDE, needles);
        for (int i = 0; i < needles.length; i++) {
            needles[i] = new String(needles[i].toCharArray());
        }
        long bytes = searchAll(text, needles) + searchAll(text + WIDE, needles);
        if (bytes > 8L * needles.length) {
            throw new AssertionError(bytes + " bytes for " + needles.length + " needles");
        }
    }

    private static long searchAll(String text, String[] needles) {
        ThreadMXBean thread = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        StringBuilder builder = new StringBuilder(text);
        long start = thread.getCurrentThreadAllocatedBytes();
        int sum = 0;
        for (String needle : needles) {
            sum += text.indexOf(needle) + text.lastIndexOf(needle);
            sum += builder.indexOf(needle) + builder.lastIndexOf(needle);
        }
        long bytes = thread.getCurrentThreadAllocatedBytes() - start;
        if (sum != -4 * needles.length) {
            throw new AssertionError("sum " + sum);
        }
        return bytes;
    }

    /**
     * Every place of the text is a false start that ends in the middle of the needle. A search
     * that compares them one by one takes hours and ends in the timeout of the test.
     */
    private static void checkManyFalseStarts(int length) {
        String half = "a".repeat(length / 8);
        String needle = half + "b" + half;
        String text = "a".repeat(length);
        check("a...", "a...b...a", 0, text.indexOf(needle), -1);
        check("a...", "a...b...a", length, text.lastIndexOf(needle), -1);
        StringBuilder builder = new StringBuilder(length + needle.length()).append(text);
        check("a...", "a...b...a", 0, builder.indexOf(needle), -1);
        check("a...", "a...b...a", length, builder.lastIndexOf(needle), -1);
        builder.append(needle);
        check("a...", "a...b...a", 0, builder.indexOf(needle), length);
    }

    private static String randomText(int length, char first, int count) {
        Random random = new Random(length);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < length; i++) {
            text.append((char) (first + random.nextInt(count)));
        }
        return text.toString();
    }

    private static void check(String text, String needle, int from, int actual, int expected) {
        if (actual != expected) {
            throw new AssertionError("\"" + needle + "\" in \"" + text + "\" from " + from
                    + ": " + actual + ", expected " + expected);
        }
    }
}
