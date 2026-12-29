// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary A rope atom of 2^30 UTF-16 units or more has no int byte lane length: it is refused
 *          with ArithmeticException, not a wrapped negative length
 * @modules java.base/jdk.m3.regexcursor
 * @run main/othervm -Xmx256m RopeAtomWideLengthTest
 */

import jdk.m3.regexcursor.RopeAtom;

public class RopeAtomWideLengthTest {
    private static int checks;
    private static int failed;

    /** {@code length} units without storage: 'a', then U+0100, so the atom needs width 2. */
    private static final class Wide implements CharSequence {
        private final int length;

        Wide(int length) {
            this.length = length;
        }

        @Override
        public int length() {
            return length;
        }

        @Override
        public char charAt(int index) {
            return index == 0 ? 'a' : '\u0100';
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String toString() {
            throw new UnsupportedOperationException();
        }
    }

    public static void main(String[] args) {
        for (int length : new int[] {2, 3, 1000}) {
            RopeAtom atom = RopeAtom.of(new Wide(length));
            check(atom.storageWidth() == 2 && atom.length() == length,
                    length + " wide units: width 2 and length " + length);
        }
        for (int length : new int[] {1 << 30, Integer.MAX_VALUE}) {
            try {
                RopeAtom atom = RopeAtom.of(new Wide(length));
                check(false, length + " wide units: expected ArithmeticException, got an atom of "
                        + atom.length());
            } catch (ArithmeticException expected) {
                check(true, length + " wide units");
            } catch (RuntimeException other) {
                check(false, length + " wide units: expected ArithmeticException, got " + other);
            }
        }
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("RopeAtomWideLengthTest PASS checks=" + checks);
    }

    private static void check(boolean result, String what) {
        checks++;
        if (!result) {
            failed++;
            System.out.println("failed: " + what);
        }
    }
}
