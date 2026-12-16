/*
 * Copyright (c) 2026, Hitesh Soliwal and Contributors to the Synexia Project.
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software distributed under
 * the License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS
 * OF ANY KIND, either express or implied. See the License for the specific language
 * governing permissions and limitations under the License.
 */

/*
 * @test
 * @summary Case-insensitive String comparison consumes complete bounded code points
 * @run main/othervm -XX:+CompactStrings StringCaseInsensitiveSurrogateTest
 * @run main/othervm -XX:-CompactStrings StringCaseInsensitiveSurrogateTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      -XX:+CompactStrings StringCaseInsensitiveSurrogateTest
 * @run main/othervm -Xint -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      -XX:-CompactStrings StringCaseInsensitiveSurrogateTest
 */

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class StringCaseInsensitiveSurrogateTest {
    private static long checks;
    private static long regions;
    private static long wholePairs;

    public static void main(String[] args) {
        oracleControls();
        fixedRegressions();
        exhaustiveRegions();
        supplementaryCasePairs();
        bounds();
        orderedControls();
        System.out.println("STRING_CASE_INSENSITIVE_SURROGATE_PASS checks=" + checks
                + " regions=" + regions + " wholePairs=" + wholePairs);
    }

    private static void oracleControls() {
        decoded(new char[] {'\ud800', '\udc00'}, 0, 2, 0x10000);
        decoded(new char[] {'\ud800', '\ud800', '\udc00'}, 0, 3, 0xd800, 0x10000);
        decoded(new char[] {'\ud800', '\udc00'}, 0, 1, 0xd800);
        decoded(new char[] {'\ud800', '\udc00'}, 1, 1, 0xdc00);
        decoded(new char[] {'\ud801', '\udc00'}, 0, 2, 0x10428);
        decoded(new char[] {'\ud83d', '\ud83d', '\ude42', 'a', '\u2003', '\u2003'},
                1, 5, 0x1f642, 'a', 0x2003, 0x2003);
        decoded(new char[] {'\ud83d', '\ud83d', '\ude42', 'a', '\u2003', '\u2002'},
                0, 5, 0xd83d, 0x1f642, 'a', 0x2003);
        decoded(new char[0], 0, 0);
    }

    private static void fixedRegressions() {
        Fixture trialLeft = fixture('\ud83d', '\ud83d', '\ude42', 'a', '\u2003', '\u2003');
        Fixture trialRight = fixture('\ud83d', '\ud83d', '\ude42', 'a', '\u2003', '\u2002');
        require(!samePoints(trialLeft.units, 1, trialRight.units, 0, 5),
                "trial 1300 has different bounded code-point sequences");
        region(trialLeft, 1, trialRight, 0, 5, "trial 1300");
        region(trialRight, 0, trialLeft, 1, 5, "trial 1300 reverse");
        whole(new Fixture(Arrays.copyOfRange(trialLeft.units, 1, 6)),
                new Fixture(Arrays.copyOfRange(trialRight.units, 0, 5)), "trial 1300 slices");

        Fixture paired = fixture('\ud800', '\udc00', 'x');
        Fixture staggered = fixture('\ud800', '\ud800', '\udc00');
        require(!samePoints(paired.units, 0, staggered.units, 0, 3),
                "paired and unpaired prefixes have different code-point sequences");
        whole(paired, staggered, "minimal forward");
        whole(staggered, paired, "minimal reverse");
        allRegions(paired, staggered, "minimal bounded");
        allRegions(staggered, paired, "minimal bounded reverse");

        Fixture longLeft = fixture('p', '\ud800', '\udc00', 'x', '\ud800', '\udc00', 'z');
        Fixture longRight = fixture('P', '\ud800', '\ud800', '\udc00', 'x', '\ud800', '\udc00');
        allRegions(longLeft, longRight, "repeated staggered pairs");
        allRegions(longRight, longLeft, "repeated staggered pairs reverse");
    }

    private static void exhaustiveRegions() {
        List<Fixture> corpus = new ArrayList<>();
        char[] alphabet = {'a', 'A', '\ud800', '\udc00'};
        for (int length = 0; length <= 3; length++) {
            enumerate(corpus, new char[length], 0, alphabet);
        }
        require(corpus.size() == 85, "complete four-unit alphabet through length three");
        long initialRegions = regions;
        for (Fixture left : corpus) {
            for (Fixture right : corpus) {
                whole(left, right, "exhaustive whole strings");
                allRegions(left, right, "exhaustive bounded regions");
            }
        }
        require(regions - initialRegions == 174785,
                "every legal equal-length region of the exhaustive corpus");
    }

    private static void enumerate(List<Fixture> corpus, char[] units, int offset, char[] alphabet) {
        if (offset == units.length) {
            corpus.add(new Fixture(units.clone()));
            return;
        }
        for (char unit : alphabet) {
            units[offset] = unit;
            enumerate(corpus, units, offset + 1, alphabet);
        }
    }

    private static void supplementaryCasePairs() {
        for (int letter = 0; letter < 40; letter++) {
            char upperLow = (char) (0xdc00 + letter);
            char lowerLow = (char) (0xdc28 + letter);
            Fixture upper = fixture('\ud801', upperLow);
            Fixture lower = fixture('\ud801', lowerLow);
            require(samePoints(upper.units, 0, lower.units, 0, 2),
                    "Deseret upper/lower code-point fold " + letter);
            whole(upper, lower, "Deseret case pair");
            allRegions(upper, lower, "Deseret clipped pair");
            allRegions(lower, upper, "Deseret clipped pair reverse");

            Fixture wrappedUpper = fixture('\ud800', '\ud801', upperLow, 'X', '\udc00');
            Fixture wrappedLower = fixture('\ud800', '\ud801', lowerLow, 'x', '\udc00');
            whole(wrappedUpper, wrappedLower, "Deseret with unpaired neighbors");
            allRegions(wrappedUpper, wrappedLower, "Deseret bounded neighbors");
            allRegions(wrappedLower, wrappedUpper, "Deseret bounded neighbors reverse");
        }

        Fixture[] bmp = {
                fixture('i'), fixture('I'), fixture('\u0130'), fixture('\u0131'),
                fixture('\u03d1'), fixture('\u03f4'), fixture('\u00b5'), fixture('\u039c'),
                fixture('\u10d0'), fixture('\u1c90'), fixture('\u0000'), fixture('\uffff')
        };
        for (Fixture left : bmp) {
            for (Fixture right : bmp) {
                whole(left, right, "BMP case folding");
                allRegions(left, right, "BMP bounded case folding");
            }
        }
    }

    private static void bounds() {
        Fixture[] corpus = {
                fixture(), fixture('a'), fixture('A', 'b'), fixture('\ud800'),
                fixture('\udc00'), fixture('\ud800', '\udc00'),
                fixture('\ud800', '\ud800', '\udc00')
        };
        int[] lengths = {Integer.MIN_VALUE, -2, -1, 0, 1, 2, 3, Integer.MAX_VALUE};
        for (Fixture left : corpus) {
            int[] leftStarts = {-1, 0, 1, left.units.length, left.units.length + 1, Integer.MAX_VALUE};
            for (Fixture right : corpus) {
                int[] rightStarts = {-1, 0, 1, right.units.length, right.units.length + 1, Integer.MAX_VALUE};
                for (int leftStart : leftStarts) {
                    for (int rightStart : rightStarts) {
                        for (int length : lengths) {
                            region(left, leftStart, right, rightStart, length, "bounds");
                        }
                    }
                }
            }
        }
    }

    private static void orderedControls() {
        ordered(fixture('A'), fixture('b'), -1);
        ordered(fixture('x'), fixture('X', 'y'), -1);
        ordered(fixture('\u0130'), fixture('i'), 0);
        ordered(fixture('\ud801', '\udc00'), fixture('\ud801', '\udc29'), -1);
        ordered(fixture('\ud800', '\udc00', 'X'), fixture('\ud800', '\udc00', 'y'), -1);
        ordered(fixture('\ud800', 'A'), fixture('\ud800', 'b'), -1);
    }

    private static void ordered(Fixture left, Fixture right, int expectedSign) {
        require(Integer.signum(left.text.compareToIgnoreCase(right.text)) == expectedSign,
                "ordered control " + describe(left, 0, right, 0, left.units.length));
        require(Integer.signum(right.text.compareToIgnoreCase(left.text)) == -expectedSign,
                "reversed ordered control " + describe(left, 0, right, 0, right.units.length));
    }

    private static void allRegions(Fixture left, Fixture right, String label) {
        for (int leftStart = 0; leftStart <= left.units.length; leftStart++) {
            for (int rightStart = 0; rightStart <= right.units.length; rightStart++) {
                int maximum = Math.min(left.units.length - leftStart, right.units.length - rightStart);
                for (int length = 0; length <= maximum; length++) {
                    region(left, leftStart, right, rightStart, length, label);
                }
            }
        }
    }

    private static void whole(Fixture left, Fixture right, String label) {
        boolean same = Arrays.equals(foldedPoints(left.units, 0, left.units.length),
                foldedPoints(right.units, 0, right.units.length));
        boolean expectedEquals = left.units.length == right.units.length && same;
        boolean actualEquals = left.text.equalsIgnoreCase(right.text);
        boolean comparisonZero = left.text.compareToIgnoreCase(right.text) == 0;
        boolean comparatorZero = String.CASE_INSENSITIVE_ORDER.compare(left.text, right.text) == 0;
        checks += 3;
        wholePairs++;
        if (actualEquals != expectedEquals || comparisonZero != same || comparatorZero != same) {
            throw new AssertionError(label + " expectedEquals=" + expectedEquals + " samePoints=" + same
                    + " actualEquals=" + actualEquals + " comparisonZero=" + comparisonZero
                    + " comparatorZero=" + comparatorZero
                    + describe(left, 0, right, 0, left.units.length));
        }
    }

    private static void region(Fixture left, int leftStart, Fixture right, int rightStart,
            int length, String label) {
        boolean valid = leftStart >= 0 && rightStart >= 0
                && (long) leftStart + length <= left.units.length
                && (long) rightStart + length <= right.units.length;
        boolean expectedCI = valid && (length <= 0
                || samePoints(left.units, leftStart, right.units, rightStart, length));
        boolean expectedExact = valid;
        if (valid) {
            for (int index = 0; index < length; index++) {
                if (left.units[leftStart + index] != right.units[rightStart + index]) {
                    expectedExact = false;
                    break;
                }
            }
        }
        boolean actualCI = left.text.regionMatches(true, leftStart, right.text, rightStart, length);
        boolean actualExact = left.text.regionMatches(false, leftStart, right.text, rightStart, length);
        checks += 2;
        regions++;
        if (actualCI != expectedCI || actualExact != expectedExact) {
            throw new AssertionError(label + " expectedCI=" + expectedCI + " actualCI=" + actualCI
                    + " expectedExact=" + expectedExact + " actualExact=" + actualExact
                    + describe(left, leftStart, right, rightStart, length));
        }
    }

    private static boolean samePoints(char[] left, int leftStart, char[] right, int rightStart, int length) {
        return Arrays.equals(foldedPoints(left, leftStart, length),
                foldedPoints(right, rightStart, length));
    }

    // Independent forward decoder over test-owned units; region edges never borrow a neighbor.
    // Character's int case mappings are the normalization required by the String contract.
    private static int[] foldedPoints(char[] units, int start, int length) {
        int limit = start + length;
        int[] points = new int[length];
        int count = 0;
        while (start < limit) {
            int point = units[start++];
            if (point >= 0xd800 && point <= 0xdbff && start < limit) {
                int next = units[start];
                if (next >= 0xdc00 && next <= 0xdfff) {
                    point = 0x10000 + ((point - 0xd800) << 10) + next - 0xdc00;
                    start++;
                }
            }
            points[count++] = Character.toLowerCase(Character.toUpperCase(point));
        }
        return Arrays.copyOf(points, count);
    }

    private static void decoded(char[] units, int start, int length, int... expected) {
        require(Arrays.equals(foldedPoints(units, start, length), expected),
                "independent decoder control " + Arrays.toString(units));
    }

    private static Fixture fixture(char... units) {
        return new Fixture(units);
    }

    private static String describe(Fixture left, int leftStart, Fixture right, int rightStart, int length) {
        return " left=" + Arrays.toString(left.units) + " leftStart=" + leftStart
                + " right=" + Arrays.toString(right.units) + " rightStart=" + rightStart
                + " length=" + length;
    }

    private static void require(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }

    private static final class Fixture {
        final char[] units;
        final String text;

        Fixture(char[] units) {
            this.units = units;
            this.text = new String(units);
        }
    }
}
