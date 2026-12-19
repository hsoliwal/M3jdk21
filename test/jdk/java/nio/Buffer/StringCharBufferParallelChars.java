/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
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
 */

/*
 * @test
 * @summary A parallel stream over the chars of a wrapped string reads the right chars
 * @run main StringCharBufferParallelChars
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      StringCharBufferParallelChars
 */

import java.nio.CharBuffer;
import java.util.Arrays;

public class StringCharBufferParallelChars {

    private static final int PIECES = 40;
    private static final int ROUNDS = 200;

    public static void main(String[] args) {
        // Joined from many pieces, so a string with joined storage has many parts.
        String text = "";
        for (int i = 0; i < PIECES; i++) {
            text = text.concat(String.valueOf((char) ('a' + i % 26)).repeat(300 + i));
        }
        char[] expected = text.toCharArray();
        int from = 7;
        int to = expected.length - 5;

        for (int round = 0; round < ROUNDS; round++) {
            check(CharBuffer.wrap(text), expected, 0, expected.length);
            check(CharBuffer.wrap(text, from, to), expected, from, to);
            check(CharBuffer.wrap(text, from, to).slice(), expected, from, to);
        }
    }

    private static void check(CharBuffer buffer, char[] chars, int from, int to) {
        int[] expected = new int[to - from];
        Arrays.setAll(expected, i -> chars[from + i]);
        int[] actual = buffer.chars().parallel().toArray();
        int difference = Arrays.mismatch(expected, actual);
        if (difference >= 0) {
            throw new AssertionError("wrong char at " + difference + ", lengths "
                    + expected.length + " and " + actual.length);
        }
    }
}
