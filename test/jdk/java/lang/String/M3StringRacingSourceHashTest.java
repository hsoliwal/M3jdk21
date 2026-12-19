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
 * @summary A String made while another thread changes its source has the hash code of its own
 *          chars: the value of a StringBuilder, Latin-1 and UTF-16, a char[] passed to
 *          String.m3JoinCharRanges, and a byte[] decoded as ISO-8859-1 or UTF-8
 * @modules java.base/java.lang:+open
 * @run main/othervm -Xmx256m M3StringRacingSourceHashTest
 * @run main/othervm -Xmx256m -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *                   M3StringRacingSourceHashTest
 * @run main/othervm -Xmx256m -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *                   -XX:-CompactStrings M3StringRacingSourceHashTest
 */

import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;

public class M3StringRacingSourceHashTest {
    private static final int LENGTH = 1 << 15;
    private static final int ROUNDS = 400;

    private static volatile boolean stop;

    public static void main(String[] args) throws Exception {
        builder(false);
        builder(true);
        chars();
        decodedBytes();
    }

    /** The hash code that String.hashCode specifies for the chars of s. */
    private static int hashOfChars(String s) {
        int h = 0;
        for (int i = 0; i < s.length(); i++) h = 31 * h + s.charAt(i);
        return h;
    }

    private static void check(String s, String route, int round) {
        if (s != null && s.hashCode() != hashOfChars(s)) {
            throw new AssertionError(route + ", round " + round + ": hashCode " + s.hashCode()
                    + " but the hash of its chars is " + hashOfChars(s));
        }
    }

    /** Another thread sets random units of the text to a or b while toString runs. */
    private static void builder(boolean wide) throws InterruptedException {
        StringBuilder text = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) text.append('a');
        int first = 0;
        if (wide) {
            text.setCharAt(0, (char) 0x3a9); // keeps the builder and each String UTF-16
            first = 1;
        }
        int from = first;
        Thread writer = start(() -> {
            Random random = new Random(1);
            while (!stop) {
                int at = from + random.nextInt(LENGTH - from);
                text.setCharAt(at, (char) ('a' + random.nextInt(2)));
            }
        });
        try {
            for (int round = 0; round < ROUNDS; round++) {
                check(text.toString(), wide ? "UTF-16 builder" : "Latin-1 builder", round);
            }
        } finally {
            finish(writer);
        }
    }

    /** The same race on a char[] that String.m3JoinCharRanges reads. */
    private static void chars() throws Exception {
        Method join = String.class.getDeclaredMethod("m3JoinCharRanges", char[][].class,
                int[].class, int[].class);
        join.setAccessible(true);
        char[] shared = new char[LENGTH];
        Arrays.fill(shared, 'a');
        shared[0] = (char) 0x3a9;
        Thread writer = start(() -> {
            Random random = new Random(2);
            while (!stop) {
                shared[1 + random.nextInt(LENGTH - 1)] = (char) ('a' + random.nextInt(2));
            }
        });
        try {
            for (int round = 0; round < ROUNDS; round++) {
                String s = (String) join.invoke(null, new char[][] {shared}, new int[] {0},
                        new int[] {LENGTH});
                check(s, "char[] ranges", round);
            }
        } finally {
            finish(writer);
        }
    }

    /** The same race on a byte[] that a String constructor decodes as ISO-8859-1 or UTF-8. */
    private static void decodedBytes() throws InterruptedException {
        byte[] shared = new byte[LENGTH];
        Arrays.fill(shared, (byte) 'a');
        Thread writer = start(() -> editBytes(shared));
        try {
            for (int round = 0; round < ROUNDS; round++) {
                Charset charset = round % 2 == 0 ? StandardCharsets.ISO_8859_1
                        : StandardCharsets.UTF_8;
                check(new String(shared, charset), "decoded " + charset, round);
            }
        } finally {
            finish(writer);
        }
    }

    /** Sets random bytes of shared to a or b until stop is set. */
    private static void editBytes(byte[] shared) {
        Random random = new Random(3);
        while (!stop) shared[random.nextInt(shared.length)] = (byte) ('a' + random.nextInt(2));
    }

    private static Thread start(Runnable edits) {
        stop = false;
        Thread writer = new Thread(edits);
        writer.setDaemon(true);
        writer.start();
        return writer;
    }

    private static void finish(Thread writer) throws InterruptedException {
        stop = true;
        writer.join();
    }
}
